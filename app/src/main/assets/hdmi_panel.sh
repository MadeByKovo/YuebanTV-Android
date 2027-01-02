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
elif [ "$shared" != check-home ] && [ "$shared" != check-canvas ]; then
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
# An awake controller and a physically open Flip5 mirror have separate proofs.
# Fail closed on unfamiliar formats. Compare long physical IDs as strings.
panel_route='
function reject(why) { print why; exit 1 }
/^Display id / {
    if (!match($0, /^Display id [0-9]+: DisplayInfo[{]"[^"]*", displayId [0-9]+, /)) { bad=1; next }
    id=$3; sub(/:$/, "", id)
    header=substr($0,1,RLENGTH)
    row=", " substr($0,RLENGTH+1)
    inactive=(id==1 && row ~ /, state OFF, committedState OFF, type INTERNAL, uniqueId "local:[0-9]+",/)
    if (id ~ /^0[0-9]/ || length(id)>10 || header !~ (", displayId " id ", $") || seen[id]++ ||
        row !~ /, FLAG_TRUSTED,/ || row ~ /FLAG_PRIVATE|isValid=false/ || row !~ /, isValid=true$/ ||
        (!inactive && row !~ /, state ON, committedState ON, type (INTERNAL|EXTERNAL), uniqueId "local:[0-9]+",/) ||
        split(row, parts, /, state /)!=2 || split(row, parts, /, committedState /)!=2 ||
        split(row, parts, /, type /)!=2 || split(row, parts, /uniqueId "/)!=2 ||
        split(row, parts, /, address /)!=2 || split(row, parts, /, deviceProductInfo /)!=2 ||
        split(row, parts, /connectionToSinkType=/)!=(row ~ /, deviceProductInfo null,/ ? 1 : 2)) { bad=1; next }
    name=row; sub(/^.*uniqueId "local:/, "", name); sub(/".*$/, "", name)
    if (!match(row, /, address StablePhysical[{]id=[0-9]+, port=[0-9]+[}],/)) { bad=1; next }
    addr=substr(row,RSTART,RLENGTH)
    if (name ~ /^0/ || length(name)>19 || index(addr,"id=" name ",")==0 || physical["id" name]++) { bad=1; next }
    sub(/^.*port=/, "", addr); sub(/[}].*$/, "", addr)
    if (addr ~ /^0[0-9]/ || addr+0>255 || ports[addr]++) { bad=1; next }
    key=id ":" name ":" addr
    if (row ~ /, type INTERNAL,/) {
        # Some single-panel phones publish no product descriptor for INTERNAL.
        # This exception never authorizes power changes or an anonymous sink.
        if ((row !~ /connectionToSinkType=1[,}]/ &&
            !(purpose=="canvas" && id==0 && row ~ /, deviceProductInfo null,/)) || row ~ /canHostTasks false/ ||
            split(row,parts,/, supportedModes /)>2) { bad=1; next }
        # Native hardware modes, never the current (possibly overridden) canvas.
        if (id==0) {
            panel=name; main=key
            primary=(row !~ /, FLAG_(PRESENTATION|REAR_DISPLAY),/ &&
                row ~ /, supportedModes [[][{]id=[0-9]+,[^}]* width=1080, height=2640,/)
        } else {
            localCount++; control=id; localKey=key; opened=inactive
            secondary=(row ~ /, FLAG_PRESENTATION,/ &&
                row ~ /, supportedModes [[][{]id=[0-9]+,[^}]* width=748, height=720,/)
        }
    } else {
        if (id==0 || row !~ /, FLAG_PRESENTATION,/ ||
            (row !~ /connectionToSinkType=[23][,}]/ && row !~ /, deviceProductInfo null,/)) { bad=1; next }
        externalCount++; sink=id; sinkKey=key
        mirrorOnly=(row ~ /, canHostTasks false[}]/ && split(row, parts, /, canHostTasks /)==2)
        known=(row ~ /connectionToSinkType=[23][,}]/)
        if (known) {
            connection=row; sub(/^.*connectionToSinkType=/,"",connection); sub(/[,}].*$/,"",connection)
            sinkKey=sinkKey ":" connection
            if (row ~ /manufacturerPnpId=|productId=/) {
                if (split(row,parts,/manufacturerPnpId=/)!=2 || split(row,parts,/productId=/)!=2 ||
                    !match(row,/manufacturerPnpId=[A-Z][A-Z][A-Z], productId=[0-9]+,/)) { bad=1; next }
                product=substr(row,RSTART,RLENGTH); sub(/^manufacturerPnpId=/,"",product)
                for (i=1;i<=3;i++) sinkKey=sinkKey ":" index("ABCDEFGHIJKLMNOPQRSTUVWXYZ",substr(product,i,1))
                sub(/^.*productId=/,"",product); sub(/,$/,"",product)
                sinkKey=sinkKey ":" product
            }
        }
    }
    next
}
/^(Displays:|[[:space:]]*)$/ { next }
{ bad=1 }
END {
    if (bad || !main || externalCount!=1 || localCount>1 || (localCount && control!=1)) reject("topology")
    if (!localCount && purpose!="canvas") reject("missing-local-1")
    if (!mirrorOnly || (!known && purpose!="home")) reject("mirror")
    if (purpose=="monitor") {
        if (opened) reject("no-control")
        if (!primary || !secondary) reject("panel")
    } else if (localCount && !opened) reject("no-control")
    if (!localCount) { control="-"; localKey="-" }
    print panel, control, sink, main, localKey, sinkKey, (!localCount ? "single" : (opened ? "open" : "cover"))
}'
# The Samsung controller may have a null focus window. Require its actual
# focused Activity on the awake control display and reject any foreign dialog.
panel_owner='
# Only the unfolded canvas can disregard sleeping cover history. Match
# each activity to its own task, even when several apps share the stack.
function coverTask(    i, id, users, types, visible, requested) {
    hidden=""
    if ($2 !~ /^Task[{][0-9a-fA-F]+$/ || $3 !~ /^#[1-9][0-9]*$/) return
    id="t" substr($3,2) "}"
    if (tasks[id]++) { duplicate=1; return }
    for (i=4; i<=NF; i++) {
        if ($i ~ /^U=/ && (++users!=1 || $i!="U=0")) return
        if ($i ~ /^type=/ && (++types!=1 || $i!="type=standard")) return
        if ($i ~ /^visible=/ && (++visible!=1 || $i!="visible=false")) return
        if ($i ~ /^visibleRequested=/ && (++requested!=1 || $i!="visibleRequested=false")) return
    }
    if (users && types && visible && requested && $NF ~ /[}]$/) {
        hidden=id
        depth=index($0,"*")
    }
}
function history(    component) {
    if (homeOnly!=2 || hidden=="" || NF!=5 || $5!=hidden || index($0,"*")<=depth ||
        $2 !~ /^ActivityRecord[{][0-9a-fA-F]+$/ || $3!="u0" || split($4,component,"/")!=2 || component[1]=="" || component[2]=="") return 0
    ignored[hidden]=1
    usedHistory=1
    return 1
}
BEGIN {
    d=-1; pkg="local.yueban.android/local.yueban.independent."
    controller=pkg "CoverRemoteActivity"
    if (mode=="single" && sink!=1) control=1
}
/^PANEL_DUMP_OK$/ { complete=1; next }
/DUMP TIMEOUT|timed out|Permission Denial/ { bad=1 }
$1=="Display:" {
    if ($2 !~ /^mDisplayId=[0-9]+$/) { bad=1; next }
    d=$2; sub(/^mDisplayId=/, "", d)
    if ((d!=0 && d!=control && d!=sink) || d ~ /^0[0-9]/ || seen[d]++) bad=1
    next
}
d==0 || d==control || d==sink {
    if (d==sink && $1=="*" && $2~/^(Task|ActivityRecord)[{]/) bad=1
    if (d==control && mode=="single" && homeOnly==2 && $1=="*" && $2~/^Task[{]/) coverTask()
    if (d==control && mode!="cover" && $1=="*" && $2~/^Task[{]/ && /visibleRequested=true/) bad=1
    if (d==control && mode=="single" && $1=="*" && $2~/^ActivityRecord[{]/ &&
        ($3!="u0" || ($4!="com.android.systemui/.subscreen.SubHomeActivity" &&
        $4!="com.android.systemui/com.android.systemui.subscreen.SubHomeActivity" &&
        $4!="com.sec.android.app.launcher/com.android.quickstep.RecentsActivity")) && !history()) bad=1
    if ($1 ~ /^mSleeping=/) {
        if (sleep[d]++) bad=1
        awake[d]=($1=="mSleeping=false")
        asleep[d]=($1=="mSleeping=true")
    }
    if ($1 ~ /^mFocusedApp=/) {
        if (apps[d]++) bad=1
        if ($1=="mFocusedApp=null" && NF==1) next
        if ($1 !~ /^mFocusedApp=ActivityRecord[{][0-9a-fA-F]+$/ || $2!="u0" ||
            $4 !~ /^t[1-9][0-9]*[}]$/ || NF!=4) bad=1
        app[d]=$3; task[d]=$4
    }
    if ($1 ~ /^mCurrentFocus=/) {
        if (windows[d]++) bad=1
        if ($1=="mCurrentFocus=null" && NF==1) next
        if ($1 !~ /^mCurrentFocus=Window[{][0-9a-fA-F]+$/ || $2!="u0" || NF!=3 || $3 !~ /[}]$/) bad=1
        focus[d]=$3; sub(/[}]$/, "", focus[d])
    }
}
END {
    if (usedHistory && (duplicate || (task[0] in ignored) || (task[control] in ignored))) exit 1
    if (bad || !complete || !awake[0] || !asleep[sink] ||
        app[0]==controller || index(app[0],"/")<2 || focus[0]!=app[0] || task[0]==task[control] ||
        !apps[sink] || app[sink]!="" || !windows[sink] || focus[sink]!="") exit 1
    if (mode!="cover") {
        if (app[0]!=pkg "HomeActivity" && (homeOnly || (app[0]!=pkg "ScreenSettingsActivity" &&
            app[0]!=pkg "PhonePairActivity"))) exit 1
        owner=(app[0]==pkg "HomeActivity" ? 1 : (app[0]==pkg "ScreenSettingsActivity" ? 2 : 3))
        if (mode=="single" && !seen[control]) {
            if (homeOnly==2) exit 1
            print owner ":0"; exit 0
        }
        if (mode=="single" && homeOnly==1) exit 1
        if (!asleep[control] || !apps[control] || !windows[control] || focus[control]!="" ||
            (app[control]!="" && app[control]!="com.android.systemui/.subscreen.SubHomeActivity" &&
             app[control]!="com.android.systemui/com.android.systemui.subscreen.SubHomeActivity")) exit 1
        print owner ":1"
    } else if (app[0] ~ /^(android|com[.]android[.]systemui|com[.]android[.]permissioncontroller)\// ||
               !awake[control] || app[control]!=controller || !windows[control] ||
               (focus[control]!="" && focus[control]!="YuebanCover" && focus[control]!=controller)) exit 1
    else { sub(/^t/,"",task[control]); sub(/[}]$/,"",task[control]); print task[control] }
}'
# On One UI the sensor policy also prints a numeric mBaseState after the
# manager record. Reject conflicting readings, overrides and transitions.
panel_open='
BEGIN {
    sq=sprintf("%c",39)
    opened="^Optional[[]DeviceState[{]identifier=3, name=" sq "OPENED" sq ", [^}]+[}][]]$"
}
/DUMP TIMEOUT|timed out|Permission Denial/ { bad=1 }
{ sub(/^[[:space:]]*/, "") }
/^FoldingSensorPolicy:/ { sensor=1 }
/^mCommittedState=/ { committed++; if (sub(/^mCommittedState=/,"") && $0 !~ opened) bad=1 }
/^mBaseState=/ {
    if (sensor) { if (second++ || $0!="mBaseState=3") bad=1 }
    else { base++; sub(/^mBaseState=/,""); if ($0 !~ opened) bad=1 }
}
/^mPendingState=/ { pending++; if ($0!="mPendingState=Optional.empty") bad=1 }
/^mOverrideState=/ { overrides++; if ($0!="mOverrideState=Optional.empty") bad=1 }
/^Override Request active:/ && $0!="Override Request active: false" { bad=1 }
/^mLidOpen=/ && $0!="mLidOpen=true" { bad=1 }
/^mIsLidOpen / && $0!="mIsLidOpen = true" { bad=1 }
/^mLastReportedState / && $0!="mLastReportedState = 3" { bad=1 }
END {
    if (bad || committed!=1 || base!=1 || pending!=1 || overrides!=1) exit 1
}'
# Match the actual mirror source to the layer of the selected television.
# Before cutting power, also match the hardware primary, both physical ports
# and a live controller surface. A cable, or even an ON display, is not proof.
panel_proof='
BEGIN {
    split(mainKey,m,":"); split(localKey,c,":"); split(sinkKey,s,":")
}
/DUMP TIMEOUT|timed out|Permission Denial/ { bad=1 }
/^PANEL_PROOF_OK$/ { complete++; next }
/^Display [0-9]+ [(]HWC display / {
    if ($0 !~ /^Display [0-9]+ [(]HWC display [0-9]+[)]: port=[0-9]+ / || hwc[$5]++) bad=1
    if ("id" $2=="id" m[2] && $5=="0):" && $6=="port=" m[3]) primary++
    else if ("id" $2=="id" c[2] && $5!="0):" && $6=="port=" c[3]) control++
    else if ("id" $2=="id" s[2] && $5!="0):" && $6=="port=" s[3]) external++
    else bad=1
}
/^RequestedLayerState[{]VRI-local[.]yueban[.]android\/local[.]yueban[.]independent[.]CoverRemoteActivity[$]_[0-9]+#[0-9]+ parentId=[0-9]+[} ]/ { remote++ }
/^RequestedLayerState[{]Display [0-9]+ name=/ {
    display=$2
    if (!sub(/^RequestedLayerState[{]Display [0-9]+ name="[^"]*"#/,"")) { bad=1; next }
    if (index($0,"(MirrorRoot)")) {
        if (display!="0" || $0 !~ /^[0-9]+[(]MirrorRoot[)]#[0-9]+ parentId=[0-9]+[}]$/ || copies++) bad=1
        split($0,a,/[(]MirrorRoot[)]#| parentId=|[}]/)
        source=a[1]; mirror=a[2]; parent=a[3]
    } else if (display=="0") {
        if ($0 !~ /^[0-9]+[}]$/ || roots++) bad=1
        sub(/[}]$/,""); root=$0
    } else if (display==s[1]) {
        if ($0 !~ ("^[0-9]+ layerStack=" s[1] "[}]$") || sinks++) bad=1
        sub(/ .*/,""); sinkLayer=$0
    }
}
END {
    if (complete!=1 || bad || copies!=1 || roots!=1 || sinks!=1 ||
        source!=root || parent!=sinkLayer || root==sinkLayer || mirror==parent || mirror==root) exit 1
    if (power && (primary!=1 || control!=1 || external!=1)) { print "panel"; exit 1 }
    if (power && !remote) { print "no-control"; exit 1 }
    print root ":" mirror ":" parent
}'
# The foreground probe and the monitor share this literal function. All device
# output is data passed to awk or compared directly, never evaluated as shell.
panel_verify='
read_route() {
    parsed=$(printf "%s\n" "$1" | awk -v purpose="$purpose" "$route_check") && return 0
    case "$parsed" in
        missing-local-1|mirror|no-control|panel) reason=$parsed ;;
        *) reason=topology ;;
    esac
    return 1
}
verify_open() {
    reason=posture
    fold_state=$(dumpsys -t 2 device_state) || return 1
    printf "%s\n" "$fold_state" | awk "$open_check"
}
verify_route() {
    phase=first
    read_route "$screens" || return 1
    route=$parsed
    set -- $route
    reason=topology
    [ "$#" = 7 ] && { [ "$purpose" = monitor ] || [ "$3" = "$expected" ]; } || return 1
    if [ "$purpose" = canvas ] && [ "$home_only" != 0 ] && [ "$7" != single ]; then return 1; fi
    [ "$home_only" != 2 ] || [ "$3" -gt 1 ] || return 1
    reason=user
    [ "$panel_user" = 0 ] && current_user=$(am get-current-user) && [ "$current_user" = 0 ] || return 1
    if [ "$purpose" = home ] || [ "$home_only" = 2 ]; then
        reason=model
        [ "$(getprop ro.product.manufacturer)" = samsung ] || return 1
        model=$(getprop ro.product.model) || return 1
        # Same family check as SamsungMirrorFit.flip5, regardless of posture.
        case "$model" in
            SM-F731[A-Z0-9]) ;;
            SM-F731[A-Z0-9][0-9]) [ "$(getprop ro.product.device)" = b5q ] || return 1 ;;
            *) return 1 ;;
        esac
        verify_open || return 1
    fi
    proof=
    if [ "$purpose" != home ]; then
        reason=mirror
        proof=$({
            if [ "$purpose" = monitor ]; then dumpsys -t 2 SurfaceFlinger --display-id || exit 1; fi
            dumpsys -t 2 SurfaceFlinger --list && echo PANEL_PROOF_OK
        } | awk -v power="$power_check" -v mainKey="$4" -v localKey="$5" -v sinkKey="$6" "$proof_check") ||
            { case "$proof" in panel|no-control) reason=$proof;; esac; return 1; }
    fi
    reason=windows
    owner_token=$({ dumpsys -t 2 window displays && echo PANEL_DUMP_OK; } |
        awk -v mode="$7" -v homeOnly="$home_only" -v control="$2" -v sink="$3" "$owner_check") || return 1
    reason=keyguard
    policy_state=$(dumpsys -t 2 window policy) || return 1
    case "$policy_state" in *"DUMP TIMEOUT"*|*"timed out"*|*"Permission Denial"*) return 1;; esac
    [ "$(printf "%s\n" "$policy_state" | grep -E "^[[:space:]]*inputRestricted=" | tr -d "[:space:]")" = inputRestricted=false ] || return 1
    phase=recheck
    reason=displays
    latest=$(cmd display get-displays) || return 1
    read_route "$latest" || return 1
    reason=changed
    [ "$parsed" = "$route" ] || return 1
    reason=user
    current_user=$(am get-current-user) && [ "$current_user" = 0 ] || return 1
    if [ "$home_only" = 2 ]; then verify_open || return 1; fi
    token="$current_user:$4:$5:$6:$proof:$owner_token"
    reason=topology
    [ "${#token}" -le 192 ]
}
'
if [ "$shared" = check-home ] || [ "$shared" = check-canvas ]; then
    skip() { echo "YUEBAN_SKIP $1"; exit 1; }
    purpose=${shared#check-}
    home_only=0
    power_check=0
    case "$purpose/$#" in
        home/2) home_only=1 ;;
        canvas/2) ;;
        # 1 requires a single window display plus the sink. 2 requires a
        # sleeping Flip cover in WindowManager but absent from the route.
        canvas/3) case "$3" in
            home) home_only=1 ;;
            unfolded) home_only=2 ;;
            *) skip first/arguments ;;
        esac ;;
        *) skip first/arguments ;;
    esac
    expected=$2
    case "$expected" in ""|0*|*[!0-9]*) skip first/arguments;; esac
    route_check=$panel_route
    owner_check=$panel_owner
    open_check=$panel_open
    proof_check=$panel_proof
    eval "$panel_verify"
    panel_user=$(am get-current-user) || skip first/user
    screens=$(cmd display get-displays) || skip first/displays
    verify_route || skip "$phase/$reason"
    if [ "$purpose" = home ]; then echo YUEBAN_OPEN_MIRROR
    elif [ "$home_only" = 2 ]; then echo "YUEBAN_UNFOLDED $token"
    else echo "YUEBAN_CANVAS $token"; fi
    exit 0
fi
setsid sh -c '
shared=$1
shared_guard=$2
route_check=$3
owner_check=$4
open_check=$5
eval "$6"
proof_check=$7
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
panel_user=$(am get-current-user) || panel_user=
detached=no
dark=false
dark_route=
purpose=monitor
home_only=0
power_check=1
stable=
last_status=
# Observation only. A missing/unwritable directory must never block restoration.
# No display IDs, serials, task names or untrusted device strings leave this loop.
status() {
    if [ "$last_status" != "$*" ]; then
        previous=$last_status
        last_status=$*
        logged=false
        log -t YuebanPanel "YUEBAN_PANEL $last_status"
        # Keep the last failed probe for export after unplug. If the panel was
        # dark or restoration failed, always record the actual recovery result.
        case "$previous/$last_status" in *" on/disconnected none on") logged=true;; esac
    fi
    [ "$logged" = false ] || return 0
    [ "$panel_user" = 0 ] || return 0
    files=/sdcard/Android/data/local.yueban.android/files
    [ -d "$files" ] || return 0
    logged=true
    tmp=$(mktemp "$files/.yueban-panel.XXXXXX") || return 0
    printf "301 %s %s\n" "$(date +%s)" "$last_status" >"$tmp" &&
        mv -f "$tmp" "$files/yueban_panel_status" || rm -f "$tmp"
}
restore() {
    stable=
    if [ "$dark" = true ]; then
        power on || return 1
        dark=false
        log -t YuebanPanel "Internal panel restored"
    fi
}
blocked() {
    result=on
    restore || result=restore-failed
    if [ "$1" = first ]; then status "$2" none "$result"; else status ok "$2" "$result"; fi
}
check_panel() {
    verify_route || { blocked "$phase" "$reason"; return; }
    if [ "$dark" = true ]; then
        [ "$dark_route" = "$token" ] && [ "$stable" = "$token" ] || blocked first changed
        return
    fi
    # Two separate polling intervals, each with an independent physical recheck.
    if [ "$stable" != "$token" ]; then
        stable=$token
        status ok ok waiting
        return
    fi
    panel=${route%% *}
    dark_route=$token
    dark=true
    power off || { blocked recheck power; return; }
    status ok ok off
}
trap "restore; cleanup" EXIT
trap "exit 0" HUP INT TERM
while :; do
    if [ "$shared" = shared ]; then
        [ -r "${apk#package:}" ] && shared_allowed || exit 0
    fi
    screens=$(cmd display get-displays) || { blocked first displays; sleep 2; continue; }
    watch_cutout
    if echo "$screens" | grep -q "^Display id 0:.*type INTERNAL" &&
       echo "$screens" | grep -q "^Display id .*type EXTERNAL"; then
        detached=no
        lease=/sdcard/Android/data/local.yueban.android/files/access-walk-panel
        if [ -f "$lease" ]; then
            modified=$(stat -c %Y "$lease" 2>/dev/null) || modified=0
            age=$(( $(date +%s) - modified ))
            if [ "$age" -ge 0 ] && [ "$age" -lt 600 ]; then
                blocked first suspended
                sleep 1
                continue
            fi
        fi
        check_panel
    else
        blocked first disconnected
        if [ "$shared" = shared ]; then
            case "$detached" in
                no) detached=waiting ;;
                waiting) release_orphan_density && detached=done ;;
            esac
        fi
    fi
    sleep 2
done
' yueban-ordinary-hdmi "$shared" "$shared_guard" "$panel_route" "$panel_owner" "$panel_open" "$panel_verify" "$panel_proof" </dev/null >/dev/null 2>&1 &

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
