# The standard-edition launcher holds the original exclusive watcher lock.
# An already-running legacy watcher keeps its lock until its session ends.
setsid sh -c '
lock=/data/local/tmp/yueban-standard-hdmi-density.lock
touch "$lock" || exit 1
exec 0<"$lock"
flock -n 0 || exit 0
apk=$(pm path local.yueban.android | head -n 1)
tool=$(unzip -p "${apk#package:}" assets/hdmi_density.sh) && [ -n "$tool" ] || exit 1
density() { sh -c "$tool" density "$@"; }
trap "exit 0" HUP INT TERM
user=$(am get-current-user)
case "$user" in ""|*[!0-9]*) exit 1 ;; esac
release_owner() { [ "$(am get-current-user)" != "$user" ] || density disconnect; }
trap release_owner EXIT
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
        echo "$screens" | grep -q "^Display id .*type EXTERNAL" && return 1
        dumpsys device_state | head -6 | grep -q "mBaseState=.*identifier=0, name=.CLOSED" || break
    done
    [ "$(am get-current-user)" = "$user" ] || return 1
    screens=$(cmd display get-displays) || return 1
    echo "$screens" | grep -q "^Display id 0:.*type INTERNAL" || return 1
    ! echo "$screens" | grep -q "^Display id .*type EXTERNAL"
}
last=unknown
ticks=0
while :; do
    [ "$(am get-current-user)" = "$user" ] || exit 0
    screens=$(cmd display get-displays) || { sleep 1; continue; }
    case "$screens" in *"Display id 0:"*"type INTERNAL"*) ;; *) sleep 1; continue ;; esac
    external=$(echo "$screens" | grep "^Display id .*type EXTERNAL" | head -n 1)
    if [ -z "$external" ]; then
        if [ "$last" != disconnected ]; then
            settle_player || { sleep 1; continue; }
            density disconnect || { sleep 1; continue; }
            last=disconnected
        fi
    else
        ticks=$(( (ticks + 1) % 5 ))
        if [ "$ticks" = 0 ]; then density observe || { sleep 1; continue; }; fi
        connection=${external%%:*}
        case "$external" in
            *"real 1920 x 1080,"*|*"real 1080 x 1920,"*)
                if [ "$last" != "$connection-1080" ]; then
                    density apply 320 || { sleep 1; continue; }
                    last="$connection-1080"
                fi ;;
            *) last="$connection" ;;
        esac
    fi
    sleep 1
done
' </dev/null >/dev/null 2>&1 &
