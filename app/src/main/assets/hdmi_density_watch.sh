# The standard-edition launcher holds the original exclusive watcher lock.
# An already-running legacy watcher keeps its lock until its session ends.
setsid sh -c '
lock=/data/local/tmp/yueban-standard-hdmi-density.lock
touch "$lock" || exit 1
exec 0<"$lock"
flock -n 0 || exit 0
apk=$(pm path local.yueban.android | head -n 1)
tool=$(unzip -p "${apk#package:}" assets/hdmi_density.sh) && [ -n "$tool" ] || exit 1
trap "exit 0" HUP INT TERM
user=$(am get-current-user) || exit 1
case "$user" in ""|*[!0-9]*) exit 1 ;; esac
same_user() { current=$(am get-current-user) && [ "$current" = "$user" ]; }
# Only the originating display operation can acquire or change density.
# A reconnect, including reuse of a display ID, is never a new request.
density() { same_user && sh -c "$tool" density "$@"; }
wired_count() {
    # No target selection. Count all physical outputs even when logically OFF.
    # A failed or unfamiliar inventory must not look like a disconnect.
    printf "%s\n" "$screens" | awk "
        /^Display id 0:.*type (INTERNAL|BUILT_IN)([,}]|$)/ { primary++ }
        /^Display id [0-9]+:.*type (EXTERNAL|HDMI)([,}]|$)/ { wired++; next }
        /^Display id [0-9]+:.*type (INTERNAL|BUILT_IN|WIFI|VIRTUAL|OVERLAY)([,}]|$)/ { next }
        /^(Displays:|[[:space:]]*)$/ { next }
        { bad=1 }
        END { if (primary!=1 || bad) exit 1; print wired+0 }
    "
}
# During V2 teardown the video activity may still be resumed for a second.
# A density change in that interval destroys the full-screen player. Never
# keep concurrent mode alive, or hold a density transaction while waiting.
settle_player() {
    [ "$last" != unknown ] || return 0
    guard=/data/local/tmp/yueban-fold.lock
    [ -f "$guard" ] || return 0
    state=$(dumpsys device_state | head -6)
    echo "$state" | grep -q "mBaseState=.*identifier=0, name=.CLOSED" || return 0
    if ! echo "$state" | grep -q "mOverrideState=.*identifier=4,"; then
        (exec 0<"$guard"; flock -n 0) && return 0
    fi
    inner=$(dumpsys window displays | sed -n "/Display: mDisplayId=0 /,/Display: mDisplayId=/p")
    echo "$inner" | grep -q "mFocusedApp=ActivityRecord{[^ ]* u0 com[.]phoenix[.]read/com[.]dragon[.]read[.]component[.]shortvideo[.]impl[.]fullscreen[.]ShortSeriesLandActivity t" || return 0
    for step in 1 2 3 4 5 6 7 8 9 10; do
        echo "$screens" | grep -q "^Display id 0:.*state OFF, committedState OFF" && break
        sleep 0.2
        screens=$(cmd display get-displays) || return 1
        [ "$(wired_count)" = 0 ] || return 1
        dumpsys device_state | head -6 | grep -q "mBaseState=.*identifier=0, name=.CLOSED" || break
    done
}
release_owner() {
    [ "$last" != disconnected ] || return 0
    same_user && settle_player || return 1
    sleep 0.2
    screens=$(cmd display get-displays) || return 1
    [ "$(wired_count)" = 0 ] && density disconnect || return 1
    last=disconnected
}
release_if_detached() {
    same_user && screens=$(cmd display get-displays) && [ "$(wired_count)" = 0 ] && release_owner
}
last=unknown
ticks=0
trap release_if_detached EXIT
while :; do
    same_user || exit 0
    screens=$(cmd display get-displays) || { sleep 1; continue; }
    count=$(wired_count) || { sleep 1; continue; }
    if [ "$count" = 0 ]; then
        release_owner || { sleep 1; continue; }
        ticks=0
    else
        last=connected
        ticks=$(( (ticks + 1) % 5 ))
        if [ "$ticks" = 0 ]; then density observe; fi
    fi
    sleep 1
done
' </dev/null >/dev/null 2>&1 &
