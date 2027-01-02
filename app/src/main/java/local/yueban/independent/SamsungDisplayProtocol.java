package local.yueban.independent;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * Samsung's verified CONCURRENT_INNER_DEFAULT dialect. Only this adapter knows
 * the state IDs, window dump format, SubHome and override ownership protocol.
 * Never substitute an unknown state number or infer permission from a model.
 */
final class SamsungDisplayProtocol {
    private SamsungDisplayProtocol() {}

    interface LauncherStep { boolean run()throws Exception; }
    static String prepareManual(int id,WirelessAdbClient.DisplayCommand sh,LauncherStep release)throws Exception{
        return prepareManual(id,sh,release,null);
    }
    static String prepareManual(int id,WirelessAdbClient.DisplayCommand sh,LauncherStep release,
                                Consumer<String> diagnostic)throws Exception{
        return prepareStable(id,sh,release,diagnostic,null);
    }
    interface Recheck { boolean after(int millis); }
    // Only the initial, read-only status can be transient. Never retry a
    // handoff, a changed task, a rejected source, or an open operation.
    static String prepareStable(int id,WirelessAdbClient.DisplayCommand sh,LauncherStep release,
                                Consumer<String> diagnostic,Recheck recheck)throws Exception{
        if(id<=1)return SamsungEntryDiagnostics.reject(diagnostic,"有线输出编号无效");
        String probe=bind(diagnostic==null?ENTRY:ENTRY_WITH_REASON,id,"").trim();
        String row=sh.run(probe).trim();
        if(recheck!=null)for(int delay:new int[]{140,300}){
            if(!"unavailable-49".equals(row) && !"unavailable-56".equals(row) && !"unavailable-57".equals(row))break;
            if(diagnostic!=null)diagnostic.accept(SamsungEntryDiagnostics.reason(row));
            if(!recheck.after(delay))return "";
            row=sh.run(probe).trim();
        }
        if(!"keep".equals(row)){
            if(!row.matches("(home|samsung) [1-9][0-9]{0,9}"))
                return SamsungEntryDiagnostics.reject(diagnostic,SamsungEntryDiagnostics.reason(row));
            if(Long.parseLong(row.substring(row.indexOf(' ')+1))>Integer.MAX_VALUE)
                return SamsungEntryDiagnostics.reject(diagnostic,"主屏任务编号超出范围");
            if(row.startsWith("samsung ")){
                String confirmed=sh.run(probe).trim();
                if(!row.equals(confirmed))return SamsungEntryDiagnostics.reject(diagnostic,
                        confirmed.startsWith("unavailable-")?"三星桌面复查时"+SamsungEntryDiagnostics.reason(confirmed)
                                :"三星桌面复查结果不一致");
            }
        }
        try{
            if(release.run())return row;
        }catch(Exception e){
            SamsungEntryDiagnostics.reject(diagnostic,"交还副屏临时首页时发生异常");
            throw e;
        }
        return SamsungEntryDiagnostics.reject(diagnostic,"副屏临时首页未满足交还条件");
    }

    // Read both displays from one snapshot. A mirrored source normally has a
    // null focus window on display 1 even though its focused app is correct.
    static final String WINDOWS="""
        function blocked(pkg){
          return pkg=="" || pkg~/%BLOCKED%/
        }
        # A live cover may navigate the foreground Settings menu. Never bind
        # it as an app target or use it for entry, wake or resume.
        function settingsMenu(    pkg,page,menu){
          pkg="com.android.settings"
          if(mode!="key" || expected!="" || p[0]!=pkg || !remote || !dialog)return 0
          if(apps[0]!=1 || apps[1]!=1 || wins[0]!=1 || wins[1]!=1)return 0
          if(t[0]!~/^t[1-9][0-9]*[}]$/ || t[1]!~/^t[1-9][0-9]*[}]$/ || t[0]==t[1])return 0
          # One UI abbreviates the activity but expands its focused window.
          page=c[0]
          if(index(page,pkg ".")==1)page=substr(page,length(pkg)+1)
          if(w[0]!=(pkg "/" page "}") && w[0]!=(pkg "/" pkg page "}"))return 0
          menu=(page==".Settings" || page==".homepage.SettingsHomepageActivity" ||
                page~/^[.]Settings[$](WifiSettings|BluetoothSettings|StorageDashboard|DisplaySettings|SoundSettings|ConnectionsSettings)Activity$/)
          if(capture)return menu && target=="0" && !coverAction
          if(coverAction<1 || coverAction>7)return 0
          # Other Settings containers may show sensitive subpages. Exit only.
          return menu || ((coverAction==6 || coverAction==7) &&
                 (page==".SubSettings" || page~/^[.]Settings[$][a-zA-Z0-9_]+Activity$/))
        }
        /Display: mDisplayId=/{d=$2;sub("mDisplayId=","",d);if(mode=="entry")seen[d]=1; if((d==0 || d==1) && ++count[d]>1)foreign=1}
        mode=="key" && $1~/^mFocusedApp=/{apps[d]++}
        mode=="key" && $1~/^mCurrentFocus=/{wins[d]++}
        /mFocusedApp=ActivityRecord/ && $2=="u0"{split($3,a,"/");p[d]=a[1];c[d]=a[2];t[d]=$4}
        (d==1 || (d==0 && mode=="key")) && /mFocusedApp=ActivityRecord|mCurrentFocus=Window/ && $2!="u0"{foreign=1}
        /mCurrentFocus=/{w[d]=($1=="mCurrentFocus=null"?"":($2=="u0"?$3:"?"))}
        BEGIN {probe=(mode=="before" || mode=="entry" || mode=="cold")}
        d==0 && mode=="source" && $1=="mSleeping=false"{awake=1}
        mode=="source" && d==0 && /mFocusedApp=ActivityRecord|mCurrentFocus=Window/ && $2!="u0"{foreign=1}
        (mode=="source" || mode=="entry") && d==1 && $1=="mFocusedApp=null"{emptyCoverApp=1}
        (mode=="source" || mode=="entry") && d==1 && $1=="mCurrentFocus=null"{emptyCoverWindow=1}
        d==0 && probe && $1=="mSleeping=true"{sleeping=1}
        d==0 && probe && $1=="mFocusedApp=null"{asleep=1}
        d==0 && (probe || (returned && mode=="ready")) && $1=="*" && $2~/^Task[{]/ && !first{
          visible=($0~/ U=0 / && $0~/ visible=true / && $0~/ mode=fullscreen /)
          topTask=($3~/^#[1-9][0-9]*$/ ? "t" substr($3,2) "}" : "")
          homeTask=($0~/ type=home / && $3~/^#[1-9][0-9]*$/ ? "t" substr($3,2) "}" : "")
        }
        d==0 && (probe || (returned && mode=="ready")) && $1=="*" && $2~/^ActivityRecord[{]/ && !first{
          first=1
          if(visible && $3=="u0" && $5~/^t[0-9]+[}]/){candidate=$4;task=$5}
        }
        END{
          h="com.android.systemui"
          launcher="local.yueban.android/local.yueban.independent.HomeActivity"
          controller="local.yueban.android/local.yueban.independent.CoverRemoteActivity"
          subhome=p[1]==h && c[1]~/[.]subscreen[.]SubHomeActivity$/
          dialog=w[1]=="" || w[1]~/^YuebanCover[}]?$/ || index(w[1],"local.yueban.android/")==1
          remote=!foreign && (p[1] "/" c[1])==controller
          if(mode=="watch"){
            if(remote)exit 0
            # Status 2 permits a bounded recheck, never input. Status 3 is
            # the expected cover launcher only while our activity starts.
            if(!foreign && p[1]=="" && dialog)exit 2
            if(!foreign && subhome && (w[1]=="" || index(w[1],h "/")==1))exit 3
            exit 1
          }
          # A sleeping inner display may have no focused app after the
          # launcher leaves. Never use this fallback for ready or key dispatch.
          if(probe && asleep && p[0]=="" && w[0]=="" && candidate!=""){
            split(candidate,a,"/");p[0]=a[1];c[0]=a[2];t[0]=task
          }
          if(returned && (mode=="before" || mode=="ready")){
            # An unconfirmed, resumed Home may only rejoin the identical
            # visible fullscreen owner task. Require its window after wake.
            if(foreign || !visible || candidate!=launcher || (p[0] "/" c[0])!=launcher ||
                task!=topTask || task!=t[0] ||
                (w[0]!=(launcher "}") && !(mode=="before" && sleeping && w[0]=="")))exit 1
          }
          samsung="com.sec.android.app.launcher/.activities.LauncherActivity"
          asleepHome=sleeping && asleep && w[0]=="" && task==homeTask && homeTask!="" && candidate==samsung
          if(mode=="entry"){
            if(foreign)exit 40
            if((p[1] "/" c[1])!=launcher){
              if(!seen[1])exit 58
              if(p[1]=="" && emptyCoverApp)exit 56
              exit (p[1]==""?41:42)
            }
            if(w[1]!=(launcher "}")){
              if(w[1]=="" && emptyCoverWindow)exit 57
              exit (w[1]==""?43:44)
            }
            if(t[1]!~/^t[1-9][0-9]*[}]/)exit 45
            if(t[0]==t[1])exit 46
            if(asleepHome){
              print "samsung",substr(task,2,length(task)-2)
              exit 0
            }
          }
          if(mode=="cold" || mode=="source"){
            if(foreign || wakeTask!~/^[1-9][0-9]*$/)exit 1
            if(p[1]!="" && !subhome)exit 1
            if(w[1]!="" && !(index(w[1],h "/")==1 && w[1]~/[.]subscreen[.]SubHomeActivity[}]/))exit 1
            same=(t[0]==("t" wakeTask "}") && (p[0] "/" c[0])==samsung)
            if(mode=="cold"){
              if(!asleepHome || !same)exit 1
              print (subhome && w[1]!=""?"ok":"wait"),p[0] ":" t[0]
              exit 0
            }
            # During the concurrent switch One UI may report a SubHome window
            # with no focused app, or both fields explicitly null. Missing
            # display data and other activities/windows are not a focus gap.
            if(!subhome && (!emptyCoverApp || (w[1]=="" && !emptyCoverWindow)))exit 1
            if(p[0]=="" && w[0]==""){print "wait";exit 0}
            if(same){
              if(w[0]!="" && w[0]!=(samsung "}") && w[0]!="com.sec.android.app.launcher/com.sec.android.app.launcher.activities.LauncherActivity}")exit 1
              print (awake && subhome && w[0]!=""?"start":"wait");exit 0
            }
            if((p[0] "/" c[0])==launcher && t[0]~/^t[1-9][0-9]*[}]$/){
              if(w[0]!="" && w[0]!=(launcher "}"))exit 1
              # Bind the task even while waiting for either display to settle.
              print (awake && subhome && w[0]!=""?"ok":"pending"),p[0] ":" t[0];exit 0
            }
            exit 1
          }
          if(blocked(p[0]) && !settingsMenu()){
            if(mode!="entry")exit 1
            if(p[0]==""){
              if(!seen[0])exit 59
              if(w[0]!="")exit 47
              if(first && !visible)exit 48
              exit 49
            }
            if((p[0] "/" c[0])==samsung){
              if(homeTask!="" && task!=homeTask)exit 50
              exit 51
            }
            exit 52
          }
          if(mode=="key"){
            if(!(remote && dialog && (expected=="" || p[0]==expected) && index(w[0],p[0] "/")==1))exit 1
            # Recheck at dispatch. A missing accessibility window must not
            # turn Hongguo navigation into a raw direction or center key.
            if(navigation && p[0]=="%HONGGUO%")exit 1
            if(capture){
              # A generic key probe must never claim the dedicated player is ready.
              if(expected=="" && p[0]=="%HONGGUO%")exit 1
              home=(p[0] "/" c[0])==launcher && w[0]==(launcher "}")
              if((expected!="" || home) && t[0]~/^t[1-9][0-9]*[}]$/)print "OK",t[0]
              else print "OK"
            }
            exit 0
          }
          if(p[0]~/^local[.]yueban[.]/ && (p[0] "/" c[0])!=launcher)exit (mode=="entry"?53:1)
          if(t[0]!~/^t[0-9]+[}]/)exit (mode=="entry"?54:1)
          if(mode=="entry"){
            if(w[0]!="" && (index(w[0],p[0] "/")!=1 || ((p[0] "/" c[0])==launcher && w[0]!=(launcher "}"))))exit 55
            if((p[0] "/" c[0])==launcher)print "home",substr(t[0],2,length(t[0])-2)
            else print "keep"
            exit 0
          }
          if(wakeTask!="" && (foreign || (p[0] "/" c[0])!=launcher || t[0]!=("t" wakeTask "}") ||
              (w[0]!="" && w[0]!=(launcher "}"))))exit 1
          if(mode=="manual" || mode=="manualready"){
            if((p[1] "/" c[1])!=launcher || (w[1]!="" && w[1]!=(launcher "}")))exit 1
            print (mode=="manualready" || w[1]!=""?"ok":"wait"),p[0] ":" t[0]
            exit 0
          }
          if(p[1]!="" && !subhome)exit 1
          if(w[1]!="" && !(index(w[1],h "/")==1 && w[1]~/[.]subscreen[.]SubHomeActivity[}]/))exit 1
          if(mode=="ready" && !subhome)exit 1
          print (subhome && (mode=="ready" || w[1]!="")?"ok":"wait"),p[0] ":" t[0]
        }
        """.replace("%BLOCKED%",CoverTarget.BLOCKED).replace("%HONGGUO%",HongguoPhoneFocus.PACKAGE);
    // No app names, commands or key codes are accepted from callers. The shell
    // lease is bound to the physical fold, the wired output and our visible task.
    private static final int[] KEYS={0,19,20,21,22,23,4,3};
    private static String topology(int id){
        return DisplayCommandGuard.screens(CoverExtension.COVER,id,true);
    }

    // Only the named and numbered dialect whose release protocol we know.
    // A reused number, a similarly named mode or two contradictory readings
    // cannot authorize a handoff. Do not probe unknown overrides by setting them.
    // The script itself is single-quoted by sh. Build the two paired quote
    // variants inside awk so even the nested watcher receives the same rules.
    private static final String OVERRIDE_FIELDS="""
        function label(name,    sq,dq){
          sq=sprintf("%c",39);dq=sprintf("%c",34)
          return "(" name "|" sq name sq "|" dq name dq ")[,}]"
        }
        BEGIN{
          device="(Optional[[])?DeviceState[{]identifier="
          mode="4, name=" label("CONCURRENT_INNER_DEFAULT")
        }
        /^[[:space:]]*mOverrideState=/{
          overrides++
          if(NF==1 && $1=="mOverrideState=Optional.empty")empty++
          if($0~("^[[:space:]]*mOverrideState=" device mode))owned++
        }
        """;
    // Cleanup must still work after unfolding, but never reset a pending,
    // missing, ambiguous or different override.
    private static final String OWNED="awk '"+OVERRIDE_FIELDS+"END{exit !(overrides==1 && owned==1)}'";
    private static final String STATE=OVERRIDE_FIELDS+"""
        BEGIN{closed="0, name=" label("CLOSED")}
        # Samsung repeats the numeric base under the folding sensor policy.
        # It can corroborate a closed manager record, never replace it.
        /^[[:space:]]*FoldingSensorPolicy:[[:space:]]*$/ {sensor=1;next}
        sensor && !/^[[:space:]]*m[[:alnum:]_]+=/ {sensor=0}
        /^[[:space:]]*mBaseState=/{
          if(sensor && base==1 && NF==1 && $1=="mBaseState=0" && !seenSensorBase){
            seenSensorBase=1;next
          }
          base++
          if($0~("^[[:space:]]*mBaseState=" device closed))b++
        }
        /^[[:space:]]*mCommittedState=/{
          commits++
          if($0~("^[[:space:]]*mCommittedState=" device mode))active++
        }
        {row=$0;modes+=gsub(/(^|[,{[:space:]])4=DeviceState[{]/,"",row)}
        $0~("(^|[,{[:space:]])4=DeviceState[{]identifier=" mode){known++}
        END{
          if(base!=1 || b!=1)exit (phase=="entry"?(base?34:33):1)
          if(phase=="closed")exit 0
          if(overrides!=1)exit (phase=="entry"?(overrides?36:35):1)
          if(phase=="active")exit !(commits==1 && active==1 && owned==1)
          if(empty!=1)exit 36
          if(modes!=1 || known!=1)exit 37
        }
        """;
    private static final String UNLOCKED="dumpsys window policy | grep 'inputRestricted=false' >/dev/null";

    // An auto-start has no manual launcher handoff. Reject an unsupported
    // firmware before claiming a submission, then recheck inside the watcher.
    static boolean available(int id,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1)return false;
        return "READY".equals(sh.run("("+topology(id)+" && "+UNLOCKED
                +" && dumpsys device_state | awk -v phase=entry '"+STATE+"') 2>/dev/null && echo READY || echo WAIT").trim());
    }
    static String folded(){
        return "dumpsys device_state | awk -v phase=closed '"+STATE+"'";
    }
    static String guard(int id){
        return topology(id)+" && "+UNLOCKED
                +" && dumpsys device_state | awk -v phase=active '"+STATE+"'";
    }
    static String command(int id,int action,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1 || action<0 || action>=KEYS.length)throw new IOException("无效的副屏请求");
        if(action!=0){
            return sh.run("("+guard(id)
                    +" && dumpsys window displays | awk -v mode=key -v coverAction="+action
                    +(action<=5?" -v navigation=1":"")+" '"+WINDOWS+"'"
                    +" && input -d 0 keyevent "+KEYS[action]+" && echo OK)").trim();
        }
        return open(id,false,"",sh);
    }
    static String open(int id,boolean manual,String match,WirelessAdbClient.DisplayCommand sh)throws Exception{
        return open(id,manual,match,sh,0);
    }
    static String open(int id,boolean manual,String match,WirelessAdbClient.DisplayCommand sh,int task)throws Exception{
        if(id<=1 || match==null || (!match.isEmpty() && (manual || !(match.matches("[0-9a-f]{64}") || CoverWake.valid(match)))))
            throw new IOException("无效的副屏重连请求");
        if(task<0 || (task>0 && (manual || !match.isEmpty())))throw new IOException("无效的副屏首页任务");
        String script=bind(task==0?WATCH:WATCH.replace("%HOME_TASK%",Integer.toString(task)),id,match);
        if(manual)script=script.replace("windows before","windows manual").replace("windows ready","windows manualready");
        return runWatch(script,sh,null);
    }
    static String openFromSamsung(int id,int task,WirelessAdbClient.DisplayCommand sh,LauncherStep launch)throws Exception{
        if(id<=1 || task<=0 || launch==null)throw new IOException("无效的副屏手动启动");
        String script=bind(COLD_WATCH.replace("%HOME_TASK%",Integer.toString(task)),id,"");
        return runWatch(script,sh,launch);
    }
    private static String runWatch(String script,WirelessAdbClient.DisplayCommand sh,LauncherStep launch)throws Exception{
        String poll="for i in $(seq 1 65); do if [ -s \"$dir/ready\" ]; then cat \"$dir/ready\"; break; fi; ";
        String end="[ -d \"$dir\" ] || break; sleep 0.1; done)";
        String marker=launch==null?"":"if [ -f \"$dir/start\" ]; then echo OPEN \"$dir\"; break; fi; ";
        String request="(dir=$(mktemp -d /data/local/tmp/yueban-fold.XXXXXX) || exit 1; "
                +"setsid sh -c '"+script.replace("'","'\\''")+"' yueban-fold \"$dir\" </dev/null >/dev/null 2>&1 & "
                +poll+marker+end;
        String reply=sh.run(request).trim();
        if(launch==null || !reply.startsWith("OPEN "))return reply;
        // The same short-lived watcher owns the fold lock, task check and
        // cleanup. Never execute a returned command or issue a second start.
        if(!reply.matches("OPEN /data/local/tmp/yueban-fold[.][A-Za-z0-9]{6}") || !launch.run())return "";
        return sh.run("(dir="+reply.substring(5)+"; "+poll+end).trim();
    }
    static boolean probe(int id,String match,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1 || match==null || !match.matches("[0-9a-f]{64}"))return false;
        // Legacy ADB merges diagnostics into stdout. Only the checked
        // subshell's exit status may produce our exact success marker.
        return "MATCH".equals(sh.run("(\n"+bind(PRECHECK,id,match)+") 2>/dev/null && echo MATCH || echo MISS").trim());
    }
    static String bind(String script,int id,String match){
        String output=topology(id);
        String unlocked=UNLOCKED;
        String guard=output+" && "+unlocked;
        boolean waking=CoverWake.valid(match);
        String[] wake=waking?match.split(":"):null;
        return script.replace("%STATE%",STATE).replace("%CHECK%",guard).replace("%WINDOWS%",WINDOWS)
                .replace("%OUTPUT%",output).replace("%UNLOCKED%",unlocked)
                .replace("%SINK%",Integer.toString(id)).replace("%TOKEN%",waking?"":match)
                .replace("%HOME_TASK%",waking?wake[2]:"")
                .replace("%AWAKE%",waking?"[ \"$sink\" = \""+wake[1]+"\" ] && "
                        +"dumpsys power | grep '^[[:space:]]*mWakefulness=Awake[[:space:]]*$' >/dev/null || exit 1":"");
    }
    // Only the manual entry reports the first failed guard. Both formats use
    // one shell request and the same success rows. Never print a system dump.
    static final String ENTRY="""
        (
          %OUTPUT% || exit 31
          %UNLOCKED% || exit 32
          dumpsys device_state | awk -v phase=entry '%STATE%' || exit $?
          dumpsys window displays | awk -v mode=entry '%WINDOWS%'
        ) 2>/dev/null || echo unavailable\
        """;
    private static final String ENTRY_WITH_REASON=ENTRY+"-$?";
    static final String PRECHECK="""
        exec 0<>/data/local/tmp/yueban-fold.lock
        phone(){ dumpsys device_state; }
        verify(){ echo "$1" | awk -v phase="$2" '%STATE%'; }
        closed(){ verify "$1" closed; }
        returned=0
        windows(){ dumpsys window displays | awk -v mode="$1" -v wakeTask="%HOME_TASK%" -v returned="$returned" '%WINDOWS%'; }
        check(){ %CHECK%; }
        for i in 1 2 3 4 5 6; do
          state=$(phone)
          closed "$state" && check || exit 1
          row=$(windows before) || exit 1
          [ "$i" = 1 ] && original=${row#* }
          [ "${row#* }" = "$original" ] || exit 1
          if [ "$row" = "ok $original" ] && flock -n 0; then break; fi
          [ "$i" != 6 ] || exit 1
          sleep 0.2
        done
        state=$(phone)
        verify "$state" entry || exit 1
        # A re-enumeration is valid only for the original physical display AND task.
        for attempt in 1 2 3; do
          physical=$(dumpsys input | awk '!seen && $1=="Viewport" && $2=="EXTERNAL:" && $3=="displayId=%SINK%," && $4~/^uniqueId=local:[0-9]+,$/{print $4;seen=1}')
          [ -z "$physical" ] && [ "$attempt" != 3 ] || break
          check && closed "$(phone)" && [ "$(windows before)" = "ok $original" ] || exit 1
          sleep 0.2
        done
        token=""
        sink=""
        if [ -n "$physical" ]; then
          token=$(echo "$physical $original" | sha256sum | cut -d ' ' -f1)
          sink=$(echo "$physical" | sha256sum | cut -d ' ' -f1)
        fi
        if [ -n "%TOKEN%" ] && [ "$token" != "%TOKEN%" ]; then
          # Updated foreground receipts use the original physical digest.
          # Recompute both the sink and the exact package/task from this snapshot.
          [ -n "$physical" ] && [ -n "$sink" ] || exit 1
          if [ "$(echo "cover-task $sink $original" | sha256sum | cut -d ' ' -f1)" != "%TOKEN%" ]; then
            [ "$(echo "cover-home $sink $original" | sha256sum | cut -d ' ' -f1)" = "%TOKEN%" ] || exit 1
            returned=1
          fi
        fi
        check && closed "$(phone)" && [ "$(windows before)" = "ok $original" ] || exit 1
        if [ -n "%TOKEN%" ]; then
          dumpsys power | grep '^[[:space:]]*mWakefulness=Awake[[:space:]]*$' >/dev/null || exit 1
        fi
        %AWAKE%
        verify "$(phone)" entry || exit 1
        """;
    // A transition can give display 1 no focused app for a snapshot. Once
    // attached, allow two more polls only for that case. No grace for a real
    // replacement, untrusted window, unlock loss, unplug or unfolded device.
    static final String WATCH_LOOP="""
        attached=0
        grace=9
        while true; do
          sleep 0.7
          state=$(phone)
          closed "$state" || break
          echo "$state" | %OWNED% || break
          check || break
          if windows watch; then
            attached=1
            grace=3
          else
            result=$?
            case "$attached:$result" in
              0:3|0:2|1:2) ;;
              *) break ;;
            esac
            grace=$((grace-1))
            [ "$grace" -gt 0 ] || break
          fi
        done
        """.replace("%OWNED%",OWNED);
    private static final String WATCH_SETUP="""
        dir=$1
        own=0
        cleanup(){
          if [ "$own" = 1 ] && dumpsys device_state | %OWNED%; then
            cmd device_state state reset
          fi
          rm -f "$dir/ready" "$dir/start"
          rmdir "$dir"
        }
        trap cleanup EXIT
        trap 'exit 1' HUP INT TERM
        """.replace("%OWNED%",OWNED);
    private static final String WAKE="""
        cmd device_state state 4 || exit 1
        own=1
        sleep 1
        state=$(phone)
        verify "$state" active || exit 1
        """;
    private static final String REPORT="""
        echo "OK $token $sink" >"$dir/ready" || exit 1
        """+WATCH_LOOP;
    static final String WATCH=WATCH_SETUP+PRECHECK+WAKE+"""
        check && [ "$(windows ready)" = "ok $original" ] || exit 1
        """+REPORT;
    // Only this explicit handoff can transition from a verified Samsung task
    // to Yueban. Do not issue any key, launch from shell, or accept a player.
    static final String COLD_WATCH=WATCH_SETUP+PRECHECK.replace("windows before","windows cold")+WAKE+"""
        concurrent(){
          state=$(phone)
          verify "$state" active && check
        }
        candidate=""
        for i in $(seq 1 16); do
          concurrent || exit 1
          row=$(windows source) || exit 1
          if [ "$row" = start ] && [ ! -f "$dir/start" ]; then
            [ -z "$candidate" ] || exit 1
            [ "$(cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1)" = "local.yueban.android/local.yueban.independent.HomeActivity" ] || exit 1
            # One UI can restore Home while we resolve the default launcher.
            # Consume the new observation rather than launching a duplicate.
            concurrent || exit 1
            row=$(windows source) || exit 1
            if [ "$row" = start ]; then
              # Never request an open on the last poll with no time to verify it.
              [ "$i" != 16 ] && : >"$dir/start" || exit 1
            fi
          fi
          case "$row" in
            start) [ -z "$candidate" ] || exit 1 ;;
            wait) ;;
            "pending local.yueban.android:t"*|"ok local.yueban.android:t"*)
              [ -z "$candidate" ] || [ "$candidate" = "${row#* }" ] || exit 1
              candidate=${row#* }
              if [ "$row" = "ok $candidate" ]; then
                concurrent || exit 1
                confirm=$(windows source) || exit 1
                case "$confirm" in
                  "ok $candidate") break ;;
                  "pending $candidate"|wait) ;;
                  *) exit 1 ;;
                esac
              fi ;;
            *) exit 1 ;;
          esac
          [ "$i" != 16 ] || exit 1
          sleep 0.12
        done
        original=$candidate
        token=""
        if [ -n "$physical" ]; then
          token=$(echo "$physical $original" | sha256sum | cut -d ' ' -f1)
        fi
        """+REPORT;
}
