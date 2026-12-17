(
# Keep recovery independent of the Shizuku/ADB connection. Report completion only
# after verifying the handoff, so the app holds the mirror lock through restore.
ready=$(mktemp -d /data/local/tmp/yueban-hg-start.XXXXXX) || exit 1
setsid sh -c 'set -eu
tmp=$1
lock=/data/local/tmp/yueban-hongguo-display.lock
pkg=com.phoenix.read
owned=0
focus() {
    timeout 1 dumpsys window displays | awk '"'"'/Display: mDisplayId=/ { main=($2=="mDisplayId=0") } main && /mCurrentFocus=/ { print; exit }'"'"'
}
restore() {
    [ "$owned" = 1 ] || return 0
    for retry in 1 2 3; do
        now=$(wm size) || { sleep 0.1; continue; }
        # A later mode change or a different physical panel owns the new value.
        if [ "$now" != "$expected" ]; then
            [ "$now" = "$sizes" ] && return 0
            case "$now" in "Physical size: "*x*) log -t YuebanHongguo changed; return 0;; esac
            sleep 0.1
            continue
        fi
        wm size "${original:-reset}" || continue
        if [ "$(wm size)" = "$sizes" ]; then log -t YuebanHongguo restored; return 0; fi
    done
    log -t YuebanHongguo restore_failed
    return 1
}
finish() {
    result=$?
    trap - EXIT
    trap "" HUP TERM INT
    set +e
    restore || result=1
    printf "%s\n" "$result" > "$tmp/status"
}
trap finish EXIT
trap '"'"'exit 1'"'"' HUP TERM INT
touch "$lock"
exec 0<"$lock"
flock -n 0 || exit 1
component=$(cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$pkg" | tail -1)
case "$component" in com.phoenix.read/*) ;; *) exit 1;; esac
sizes=$(wm size)
physical=$(echo "$sizes" | sed -n '"'"'s/^Physical size: //p'"'"')
original=$(echo "$sizes" | sed -n '"'"'s/^Override size: //p'"'"')
valid() { echo "$1" | grep -Eq '"'"'^[1-9][0-9]{1,4}x[1-9][0-9]{1,4}$'"'"'; }
valid "$physical" || exit 1
[ -z "$original" ] || valid "$original" || exit 1
current=${original:-$physical}
width=${current%x*}
height=${current#*x}
if [ "$width" -gt "$height" ]; then width=${current#*x}; height=${current%x*}; fi
target=${width}x$((width * 20 / 9))
expected="Physical size: $physical
Override size: $target"
case "$(focus)" in
    *com.phoenix.read/*ShortSeriesLandActivity*) exit 0;;
    *com.phoenix.read/*|*local.yueban.android/*) ;;
    *) exit 1;;
esac
# Stop before resizing. Never touch density, rotation or the saved HDMI mode.
[ -d "$tmp" ] && [ "$(wm size)" = "$sizes" ] || exit 1
timeout 3 am force-stop "$pkg"
[ "$(wm size)" = "$sizes" ] || exit 1
if [ "$height" -lt "$((width * 20 / 9))" ]; then
    owned=1
    wm size "$target"
    [ "$(wm size)" = "$expected" ] || exit 1
fi
timeout 5 am start -W --display 0 -f 0x10200000 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$component" >/dev/null
[ "$owned" = 1 ] || exit 0
# Stop after the launch settling interval, even if no episode is opened.
seen=0
start=${SECONDS:-0}
for i in $(seq 1 16); do
    case "$(focus)" in
        *com.phoenix.read/*ShortSeriesLandActivity*) log -t YuebanHongguo fullscreen; exit 0;;
        *com.phoenix.read/*) seen=1;;
        *mCurrentFocus=null*|"") ;;
        *) [ "$seen" = 0 ] || exit 0;;
    esac
    [ "$((${SECONDS:-0} - start))" -lt 4 ] || break
    sleep 0.25
done
[ "$seen" = 1 ]
' hg "$ready" </dev/null >/dev/null 2>&1 &
ok=1
for i in $(seq 1 180); do
    if [ -s "$ready/status" ]; then
        if [ "$(cat "$ready/status")" = 0 ]; then ok=0; fi
        break
    fi
    sleep 0.1
done
rm -f "$ready/status"
rmdir "$ready"
exit "$ok"
)
