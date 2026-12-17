# Invoked in the shell identity by both the HDMI watcher and mirror settings.
# One short cross-process transaction per call. The settings entry survives a crash.
set -eu
umask 077
operation=$1
target=${2:-}
manual=false
if [ "$operation" = manual-capture ]; then manual=true; operation=capture; fi
explicit_apply=false
if [ "$operation" = manual-apply ]; then explicit_apply=true; operation=apply; fi
case "$operation" in capture|apply|observe|release|disconnect) ;; *) exit 1 ;; esac
numeric() { case "$1" in ""|*[!0-9]*) return 1 ;; *) return 0 ;; esac; }
if [ "$operation" = apply ]; then numeric "$target" && [ "$target" -gt 0 ] || exit 1; fi
user=$(am get-current-user)
numeric "$user" || exit 1
dir=/data/local/tmp/yueban-density-v2
mkdir -p "$dir"
[ ! -L "$dir" ] && [ "$(stat -c %u "$dir")" = "$(id -u)" ] || exit 1
# Android mksh closes auxiliary descriptors across exec. Standard input
# remains inherited by toybox flock and holds the lock for this shell.
exec 0<>"$dir/transaction.lock"
flock -x 0 || exit 1
[ "$(am get-current-user)" = "$user" ] || exit 1
key=yueban_density_lease_v2
metadata=yueban_density_origin_v2
read_density() {
    wm density | awk '
        /^Physical density: [0-9]+$/ { p++; next }
        /^Override density: [0-9]+$/ { o++; v=$3; next }
        NF { bad=1 }
        END { if (p!=1 || o>1 || bad) exit 1; print o ? v : "reset" }'
}
current=$(read_density) || exit 1
state=$(settings --user "$user" get secure "$key")
save() {
    settings --user "$user" put secure "$key" "$1" &&
        [ "$(settings --user "$user" get secure "$key")" = "$1" ]
}
clear() {
    settings --user "$user" delete secure "$metadata" >/dev/null &&
        settings --user "$user" delete secure "$key" >/dev/null &&
        [ "$(settings --user "$user" get secure "$key")" = null ]
}
write_density() {
    [ "$(am get-current-user)" = "$user" ] && [ "$(read_density)" = "$current" ] &&
        wm density "$1" && [ "$(read_density)" = "$1" ]
}
# The older manual mirror path saved its original override (or "reset").
# Migrate it before release/reset clears the old canvas, or before taking
# a new lease. Never infer ownership merely from a valid saved value.
legacy_key=yueban_before_mirror_density
legacy=$(settings --user "$user" get secure "$legacy_key")
if [ "$legacy" = reset ] || numeric "$legacy"; then
    if [ "$state" = null ]; then
        # The old automatic writer used 320. Its manual sibling used exactly
        # max(72, round(long side of wm size override / 6)) for other modes.
        old_target=$(wm size | awk '
            /^Override size: [0-9]+x[0-9]+$/ {
                split($3, side, "x"); n = side[1]+0 > side[2]+0 ? side[1] : side[2]
                d=int(n/6+0.5); print (d<72 ? 72 : d)
            }')
        case "$current" in
            "$legacy"|320|"$old_target") state="$legacy:$current" ;;
            *) state=user ;;
        esac
        [ "$(read_density)" = "$current" ] && [ "$(am get-current-user)" = "$user" ] || exit 1
        settings --user "$user" put secure "$metadata" "legacy:$legacy" &&
            [ "$(settings --user "$user" get secure "$metadata")" = "legacy:$legacy" ] || exit 1
        save "$state" || exit 1
    fi
    # If interrupted after the journal write, safely finish the same transfer.
    if [ "$(settings --user "$user" get secure "$metadata")" = "legacy:$legacy" ]; then
        [ "$(settings --user "$user" get secure "$legacy_key")" = "$legacy" ] &&
            settings --user "$user" delete secure "$legacy_key" >/dev/null &&
            [ "$(settings --user "$user" get secure "$legacy_key")" = null ] || exit 1
    fi
fi
# Only the user's explicit selection of a new mirror mode may reacquire
# after an outside edit. A detached watcher can never request manual-capture.
if [ "$manual" = true ]; then
    case "$state" in
        user) clear || exit 1; state=null ;;
        *:*)
            owned=${state#*:}
            case "$owned" in
                *:*) before=${owned%:*}; after=${owned##*:} ;;
                *) before=$owned; after=$owned ;;
            esac
            if [ "$current" != "$before" ] && [ "$current" != "$after" ]; then
                clear || exit 1
                state=null
            fi ;;
    esac
fi
case "$state" in
    null)
        case "$operation" in capture|apply) ;; *) exit 0 ;; esac
        # A malformed legacy value cannot describe an original. Leave it
        # untouched and capture today's actual state for this new connection.
        # Record numeric panel density and physical/override pixel size before taking ownership.
        physical=$(wm density | awk '/^Physical density: [0-9]+$/ { print $3 }')
        numeric "$physical" || exit 1
        size=$(wm size | awk '
            /^Physical size: [0-9]+x[0-9]+$/ { p++; native=$3; next }
            /^Override size: [0-9]+x[0-9]+$/ { o++; override=$3; next }
            NF { bad=1 }
            END { if (p!=1 || o>1 || bad) exit 1; print native ":" (o ? override : "reset") }') || exit 1
        snapshot="$physical:$current:$size"
        [ "$(am get-current-user)" = "$user" ] && [ "$(read_density)" = "$current" ] || exit 1
        settings --user "$user" put secure "$metadata" "$snapshot" &&
            [ "$(settings --user "$user" get secure "$metadata")" = "$snapshot" ] || exit 1
        save "$current:$current" || exit 1
        original=$current ;;
    user)
        [ "$explicit_apply" = false ] || exit 1
        if [ "$operation" = disconnect ]; then clear; fi
        exit 0 ;;
    *:*)
        original=${state%%:*}
        owned=${state#*:}
        # During a crash between journal and wm writes, either endpoint may still be active.
        case "$owned" in
            *:*) previous=${owned%:*}; owned=${owned##*:}
                 [ "$previous" = reset ] || numeric "$previous" || exit 1
                 numeric "$owned" || exit 1
                 if [ "$current" = "$previous" ]; then owned=$previous; fi ;;
        esac
        [ "$original" = reset ] || numeric "$original" || exit 1
        [ "$owned" = reset ] || numeric "$owned" || exit 1
        if [ "$current" != "$owned" ]; then
            if [ "$operation" = disconnect ]; then clear; else save user; fi
            [ "$explicit_apply" = false ] || exit 1
            exit 0
        fi ;;
    *) exit 1 ;;
esac
case "$operation" in
    apply)
        if [ "$current" != "$target" ]; then
            save "$original:$current:$target" || exit 1
            write_density "$target" || exit 1
        fi
        save "$original:$target" ;;
    capture|observe) ;;
    release|disconnect)
        if [ "$current" != "$original" ]; then write_density "$original" || exit 1; fi
        if [ "$operation" = disconnect ]; then clear; else save user; fi ;;
esac
