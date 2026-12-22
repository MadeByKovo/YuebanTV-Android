# Scope power changes to the built-in panel; HDMI stays active.
# A shared launch leaves the RC4 and legacy Shizuku watchers alone.
shared=${1:-}
shared_guard='
    home=$(cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1)
    case "$home" in local.yueban.android.templaterc4/*) return 1;; esac
    if [ -r /data/local/tmp/yb731panel.lock ]; then
        # Android mksh does not pass the high-numbered descriptor to toybox flock.
        (flock -n 0 </data/local/tmp/yb731panel.lock) || return 1
    fi
'
shared_allowed() { eval "$shared_guard"; }
shared_ready() {
    # Some Android pgrep builds miss the trailing name of a long sh -c script.
    # The lock path is near the start. Verify ownership and this APK before reuse.
    [ -n "${current_apk#package:}" ] || return 1
    for pid in $(pgrep -f 'yueban-standard-hdmi-panel[.]lock'); do
        [ "$(readlink /proc/$pid/fd/0)" = /data/local/tmp/yueban-standard-hdmi-panel.lock ] || continue
        [ "$(readlink /proc/$pid/fd/7)" = "${current_apk#package:}" ] || continue
        case "$(readlink /proc/$pid/fd/9)" in
            /data/local/tmp/yueban-physical-panel.*/panel.jar) return 0;;
        esac
    done
    return 1
}
if [ "$shared" = shared ]; then
    if ! shared_allowed; then
        echo YUEBAN_SHARED_PANEL_BUSY
        exit 0
    fi
    current_apk=$(pm path local.yueban.android | head -n 1)
    if shared_ready; then
        echo YUEBAN_SHARED_PANEL_READY
        exit 0
    fi
else
# Replace only a legacy watcher holding this exact lock. Its EXIT trap restores the panel.
for pid in $(pgrep -f "yueban-standard-hdmi-panel.lock"); do
    [ "$(readlink /proc/$pid/fd/0)" = /data/local/tmp/yueban-standard-hdmi-panel.lock ] || continue
    grep -aq "access-walk-panel" /proc/$pid/cmdline && continue
    kill -TERM "$pid" 2>/dev/null || continue
    for wait in 1 2 3 4 5; do
        kill -0 "$pid" 2>/dev/null || break
        sleep 1
    done
done
fi
setsid sh -c '
shared=$1
shared_guard=$2
shared_allowed() { eval "$shared_guard"; }
lock=/data/local/tmp/yueban-standard-hdmi-panel.lock
touch "$lock" || exit 1
exec 0<"$lock"
flock -n 0 || exit 0
umask 077
stage=$(mktemp -d /data/local/tmp/yueban-physical-panel.XXXXXX) || exit 1
apk=$(pm path local.yueban.android | head -n 1)
cleanup() {
    rm -f "$stage/policy.jar" "$stage/panel.jar" "$stage/wrapper.jar"
    rmdir "$stage"
}
trap cleanup EXIT
unzip -p "${apk#package:}" assets/hdmi-physical-panel.jar > "$stage/panel.jar" &&
unzip -p "${apk#package:}" assets/hdmi-display-wrapper.jar > "$stage/wrapper.jar" &&
chmod 400 "$stage/panel.jar" "$stage/wrapper.jar" || exit 1
if [ "$shared" = shared ]; then
    shared_allowed || exit 0
fi
# Confirm the process has loaded both helpers and holds the ordinary monitor lock.
exec 7<"${apk#package:}"
exec 9<"$stage/panel.jar"
panel=
power() {
    CLASSPATH="$stage/panel.jar:$stage/wrapper.jar" app_process / PhonePanel "$panel" "$1"
}
# Share the existing monitor lifetime and coexistence checks, not the legacy DPI watcher.
cutout=
policy="$stage/policy.jar"
if [ "$(getprop ro.product.manufacturer)" = samsung ] &&
    unzip -p "${apk#package:}" assets/hdmi-cutout.jar > "$policy" && chmod 400 "$policy"; then
    cutout=idle
fi
watch_cutout() {
    [ -n "$cutout" ] || return 0
    if [ "$cutout" != idle ] && kill -0 "$cutout" 2>/dev/null; then return 0; fi
    if [ ! -f /data/local/tmp/yueban-mirror-cutout-active ]; then
        case "$screens" in *"rotation "[13]", state ON,"*"type INTERNAL,"*"type EXTERNAL,"*) ;; *) return 0;; esac
    fi
    # The child must release the panel descriptor and own only the policy lock.
    owner=$$
    (
        lock=/data/local/tmp/yueban-cutout-watcher.lock
        touch "$lock" || exit 1
        exec 0<"$lock"
        flock -n 0 || exit 0
        export CLASSPATH="$policy"
        exec app_process / HdmiCutout "$policy" "$owner"
    ) &
    cutout=$!
}
# An upgrade can leave an owned density lease without its original watcher.
# On a stable disconnect, defer to any live watcher. Never acquire or apply DPI.
release_orphan_density() (
    [ "$shared" = shared ] && [ "$panel_user" = "$(am get-current-user)" ] || return 0
    lock=/data/local/tmp/yueban-standard-hdmi-density.lock
    [ -f "$lock" ] || return 0
    exec 0<"$lock" || return 1
    flock -n 0 || return 0
    lease=$(settings --user "$panel_user" get secure yueban_density_lease_v2) || return 1
    case "$lease" in reset:[0-9]*|[0-9]*:[0-9]*) ;; *) return 0;; esac
    [ "$(settings --user "$panel_user" get secure yueban_before_mirror_density)" = null ] || return 0
    tool=$(unzip -p "${apk#package:}" assets/hdmi_density.sh) && [ -n "$tool" ] || return 1
    current=$(cmd display get-displays) || return 1
    case "$current" in *"type EXTERNAL"*) return 1;; *"Display id 0:"*"type INTERNAL"*) ;; *) return 1;; esac
    [ "$panel_user" = "$(am get-current-user)" ] && shared_allowed || return 1
    sh -c "$tool" density disconnect || return 1
    log -t YuebanPanel "Checked orphan HDMI density on disconnect"
)
panel_user=$(am get-current-user)
detached=no
dark=false
restore() {
    if [ "$dark" = true ]; then
        power on && dark=false && log -t YuebanPanel "Internal panel restored"
    fi
}
trap "restore; cleanup" EXIT
trap "exit 0" HUP INT TERM
while :; do
    if [ "$shared" = shared ]; then
        [ -r "${apk#package:}" ] && shared_allowed || exit 0
    fi
    screens=$(cmd display get-displays) || { restore; sleep 2; continue; }
    watch_cutout
    if echo "$screens" | grep -q "^Display id 0:.*type INTERNAL" &&
       echo "$screens" | grep -q "^Display id .*type EXTERNAL"; then
        detached=no
        lease=/sdcard/Android/data/local.yueban.android/files/access-walk-panel
        if [ -f "$lease" ]; then
            modified=$(stat -c %Y "$lease" 2>/dev/null) || modified=0
            age=$(( $(date +%s) - modified ))
            if [ "$age" -ge 0 ] && [ "$age" -lt 600 ]; then
                restore
                sleep 1
                continue
            fi
        fi
        if [ "$dark" = false ]; then
            panel=$(echo "$screens" | sed -n "/^Display id 0:.*type INTERNAL/s/.*uniqueId \"local:\([0-9]*\)\".*/\1/p")
            [ -n "$panel" ] && power off && dark=true && log -t YuebanPanel "HDMI connected, internal panel off"
        fi
    else
        restore
        if [ "$shared" = shared ]; then
            case "$detached" in
                no) detached=waiting ;;
                waiting) release_orphan_density && detached=done ;;
            esac
        fi
    fi
    sleep 2
done
' yueban-ordinary-hdmi "$shared" "$shared_guard" </dev/null >/dev/null 2>&1 &

if [ "$shared" = shared ]; then
    for attempt in 1 2 3 4 5; do
        if ! shared_allowed; then
            echo YUEBAN_SHARED_PANEL_BUSY
            exit 0
        fi
        if shared_ready; then
            echo YUEBAN_SHARED_PANEL_READY
            exit 0
        fi
        sleep 1
    done
    exit 0
fi

# The standard-edition display helper runs this launcher. The coexist variant
# has no panel registration and invokes only its app-ID-specific manual path.
apk=$(pm path local.yueban.android | head -n 1)
watch=$(unzip -p "${apk#package:}" assets/hdmi_density_watch.sh) && [ -n "$watch" ] || exit 1
sh -c "$watch" || exit 1
