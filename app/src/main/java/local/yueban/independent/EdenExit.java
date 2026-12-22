package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only an explicit Switch request can start a check. The main thread alone schedules and delivers launches. */
final class EdenExit {
    private static final String TAG="YuebanEdenExit";
    private static long launch, firstReturn;
    private static volatile Visit visit;

    static final class Visit {
        final long start,back,resumed;
        final WeakReference<Activity> owner;
        boolean running,scheduled,finished;
        private long retryAfter;
        Consumer<String> next;

        Visit(Activity host,long start,long back){
            this(host,start,back,back);
        }
        Visit(Activity host,long start,long back,long resumed){
            this.resumed=resumed;
            owner=new WeakReference<>(host);
            this.start=start;
            this.back=back;
        }
        boolean queue(Consumer<String> request){
            if(finished || next!=null)return false;
            next=request;
            return true;
        }
        boolean begin(boolean early){
            if(finished || running || (early && next==null))return false;
            running=true;
            return true;
        }
        // Never cache permission to release a process or to launch another game.
        boolean throttled(long now){
            return now<retryAfter;
        }
        void recordCheck(String outcome,long now){
            retryAfter="no-normal-exit".equals(outcome) ? now+10000 : 0;
        }
        void complete(String outcome){
            finished=canLaunch(outcome);
            running=false;
            Consumer<String> callback=next;
            next=null;
            if(callback!=null)callback.accept(outcome);
        }
    }

    // Only timestamps from this boot are retained. They locate a candidate exit,
    // never an authorization to reclaim a process or to replay a launch.
    private static SharedPreferences session(Context host){
        return host.getSharedPreferences("eden_exit_session",Context.MODE_PRIVATE);
    }
    private static int boot(Context host){
        return Settings.Global.getInt(host.getContentResolver(),Settings.Global.BOOT_COUNT,-1);
    }
    static void cancel(Context host){
        ControlConnection.game(false);
        visit=null;
        firstReturn=launch=0;
        session(host).edit().clear().apply();
    }
    static void launched(Context host,long request){
        ControlConnection.game(true);
        launch=request;
        firstReturn=0;
        session(host).edit().clear().putInt("boot",boot(host)).putLong("launch",request).apply();
    }
    static boolean sameSession(int savedBoot,int currentBoot,long start,long back,long now){
        return currentBoot>=0 && savedBoot==currentBoot && start>0 && start<=now
                && (back==0 || (back>=start && back<=now));
    }
    static long exitAnchor(long previous,long now){
        return previous==0 ? now : previous;
    }
    static void leaving(Activity host){
        Visit v=visit;
        if(v!=null && v.owner.get()==host)visit=null;
    }
    static void returned(Activity host){
        ControlConnection.game(false);
        if(Build.VERSION.SDK_INT<30 || android.os.Process.myUid()>=100000)return;
        long now=System.currentTimeMillis();
        if(launch==0){
            SharedPreferences saved=session(host);
            long start=saved.getLong("launch",0),back=saved.getLong("back",0);
            if(start==0 || !sameSession(saved.getInt("boot",-1),boot(host),start,back,now))return;
            launch=start;
            firstReturn=back;
        }
        if(!WirelessAdbClient.hasSavedIdentity(host))return;
        long anchor=exitAnchor(firstReturn,now);
        if(firstReturn==0){
            firstReturn=anchor;
            session(host).edit().putLong("back",anchor).apply();
        }
        Visit v=new Visit(host,launch,anchor,now);
        visit=v;
        // Resuming Home also happens after RetroArch, HDMI handoff and settings.
        // Keep only the timestamps. A game request is the sole trigger for I/O.
    }

    static boolean retryAtBackground(String result,long age){
        return age>=0 && age<11500 && ("busy".equals(result) || "save-changed".equals(result));
    }
    static boolean cleared(String result){
        return "released".equals(result) || "already-gone".equals(result);
    }
    static boolean canLaunch(String result){
        return cleared(result) || "direct".equals(result);
    }
    private static final long IDLE_LIMIT_MS=30000;

    static String checkReturn(Visit v,boolean early,long now,LongFunction<String> check){
        // After another app returns, never extend the idle deadline of the first
        // visit. A fresh Eden exit after a pause can still match the latest visit.
        if(!early && v.resumed>v.back && now-v.back>IDLE_LIMIT_MS)
            return check.apply(v.resumed);
        String first=check.apply(v.back);
        if(v.resumed!=v.back && ("no-normal-exit".equals(first)
                || (!early && "cancelled".equals(first))))return check.apply(v.resumed);
        return first;
    }

    static boolean needsExplicitCheck(String result,long age){
        return "busy".equals(result) || "deferred".equals(result)
                || (age>=27000 && ("cancelled".equals(result) || "no-normal-exit".equals(result)));
    }

    // Only an explicit request may start a check. Never leave it waiting for an idle timer.
    // Never interpret an empty/malformed PID response as permission to start.
    static boolean beforeNext(Activity host,Consumer<String> request){
        Visit v=visit;
        if(v==null || v.owner.get()!=host)return false;
        if(v.queue(request) && !v.running && !v.scheduled){
            v.scheduled=true;
            long delay=Math.max(0,2200-Math.max(0,System.currentTimeMillis()-v.resumed));
            new Handler(Looper.getMainLooper()).postDelayed(()->startCheck(v),delay);
        }
        return true;
    }
    private static void startCheck(Visit v){
        Activity host=v.owner.get();
        if(visit!=v || host==null || host.isFinishing() || host.isDestroyed())return;
        v.scheduled=false;
        if(!v.begin(true))return;
        // Deliver through the normal asynchronous callback, so the button resets.
        if(v.throttled(SystemClock.elapsedRealtime())){
            v.complete("no-normal-exit");
            return;
        }
        Context app=host.getApplicationContext();
        new Thread(()->{
            String result=run(app,v);
            Log.i(TAG,"switch "+result);
            new Handler(Looper.getMainLooper()).post(()->{
                if(visit!=v)return;
                v.recordCheck(result,SystemClock.elapsedRealtime());
                if(canLaunch(result))cancel(host);
                v.complete(result);
            });
        },"EdenExitCheck").start();
    }

    private static String run(Context app,Visit v){
        BooleanSupplier live=()->visit==v;
        if(!live.getAsBoolean())return "cancelled";
        try{
            Log.i(TAG,"check via wireless");
            return wireless(app,v,live);
        }catch(Exception unavailable){return "unavailable";}
    }

    private static String wireless(Context app,Visit v,BooleanSupplier live) throws Exception {
        String[] result={"cancelled"};
        String failure=ControlConnection.use(app,5,live,(client,port)->
                client.runDisplayOperation(port,shell->result[0]=prepareSwitch(v.start,v.back,v.resumed,shell,live)));
        return failure==null ? result[0] : failure;
    }

    private static final String GAME="org.yuzu.yuzu_emu.activities.EmulationActivity";
    private static final String COMPONENT=EmulatorCompatibility.EDEN+"/"+GAME;
    private static final Pattern LINE=Pattern.compile(
        "^([0-9]{10})[.]([0-9]{3}) +([0-9]+) +[0-9]+ I (wm_[a-z_]+) *: \\[(.*)\\]$");
    // Keep just the last Eden finish + onDestroy pair. Home, Recents, pause, rotation,
    // crash, another task or a later launch must never authorize a kill.
    static boolean normal(String events,long start,long back,int pid,int system){
        if(start<=0 || back<start || pid<=1 || system<=1 || pid==system)return false;
        String token=null;
        long finish=0;
        boolean destroyed=false;
        for(String raw:events.trim().split("\\r?\\n")){
            Matcher line=LINE.matcher(raw.trim());
            if(!line.matches())return false;
            long time=Long.parseLong(line.group(1)+line.group(2));
            if(time<start)continue;
            String[] args=line.group(5).split(",",-1);
            String from=line.group(3);
            destroyed=false;
            if("wm_finish_activity".equals(line.group(4)) && from.equals(Integer.toString(system))
                    && args.length==5 && "0".equals(args[0]) && args[1].matches("[0-9]+")
                    && COMPONENT.equals(args[3]) && "app-request".equals(args[4])
                    && time>=back-8000 && time<=back+1500){
                token=args[1];finish=time;
            }else{
                destroyed="wm_on_destroy_called".equals(line.group(4)) && token!=null
                        && from.equals(Integer.toString(pid)) && args.length==4 && token.equals(args[0])
                        && GAME.equals(args[1]) && "performDestroy".equals(args[2])
                        && time>=finish && time<=back+6000;
                token=null;
            }
        }
        return destroyed;
    }

    // Only classify old evidence. It cannot authorize reclaim or launch, and
    // the original return time must remain intact for the user's next request.
    private static boolean earlierExit(String events,long start,long back,int pid,int system){
        if(!sameGame(events,start,pid))return false;
        String[] rows=events.trim().split("\\r?\\n");
        Matcher finish=LINE.matcher(rows[rows.length-2].trim());
        if(!finish.matches())return false;
        long time=Long.parseLong(finish.group(1)+finish.group(2));
        return time<back-8000 && normal(events,start,time,pid,system);
    }

    static final String EVENTS="logcat -b events -d -v epoch -s wm_finish_activity wm_on_destroy_called "
        +"wm_on_resume_called wm_create_activity wm_new_intent | grep -F '"+GAME+"' | tail -6";
    static final String IDS="echo $(pidof dev.eden.eden_emulator) : $(pidof system_server)";
    // Only metadata, never read or modify save contents. Refuse inaccessible, changing or custom-only layouts.
    static final String SAVES="""
        (set -o pipefail && cd /sdcard/Android/data/dev.eden.eden_emulator/files &&
         test -d nand/user/save && find nand/user/save -exec stat -c '%i:%s:%y:%z' {} + | sort | sha256sum)
        """.trim();
    static final String GUARD="""
        (
        pkg=dev.eden.eden_emulator
        silentFinish=0
        test "$(am get-current-user)" = 0 || exit 1
        screens=$(dumpsys activity activities) || exit 1
        echo "$screens" | grep -q 'topResumedActivity=ActivityRecord{[^}]* u0 local[.]yueban[.]android/local[.]yueban[.]independent[.]HomeActivity ' || exit 1
        if echo "$screens" | grep -q 'ActivityRecord{[^}]*dev[.]eden[.]eden_emulator/'; then exit 1; fi
        services=$(dumpsys activity services "$pkg") || exit 1
        test "$(echo "$services" | tail -1)" = '  (nothing)' || exit 1
        state=$(dumpsys activity processes "$pkg") || exit 1
        test "$(echo "$state" | grep -Fc '*APP* UID ')" = 1 || exit 1
        echo "$state" | grep -Fq ' %PID%:dev.eden.eden_emulator/u0a' || exit 1
        # On SM-F731N / SDK 37 a finished game can remain pending freeze with
        # cached=false. Require the observed idle state AND fresh teardown below.
        if ! echo "$state" | grep -q '^    cached=true '; then
            test "$(getprop ro.product.model)" = SM-F731N || exit 1
            test "$(getprop ro.build.version.sdk)" = 37 || exit 1
            echo "$state" | grep -qx '    cached=false empty=false' || exit 1
            echo "$state" | grep -q '^    curProcState=18 mRepProcState=18 setProcState=18 ' || exit 1
            test "$(cat /proc/%PID%/oom_score_adj)" = 850 || exit 1
            require_teardown=1
        else
            require_teardown=0
        fi
        if test "$require_teardown" = 1 || ! echo "$state" | grep -q ' isFrozen=true'; then
            if ! echo "$state" | grep -Fq 'isFreezeExempt=false isPendingFreeze=true isFrozen=false'; then
                test "$require_teardown" = 1 || exit 1
                echo "$state" | grep -Fq 'isFreezeExempt=false isPendingFreeze=false isFrozen=true' || exit 1
            fi
            file=/sdcard/Android/data/dev.eden.eden_emulator/files/log/eden_log.txt
            stamp=$(stat -c %Y "$file") || exit 1
            test "$stamp" -ge %MIN% && test "$stamp" -le %MAX% || exit 1
            if test "$silentFinish" -gt 0 || ! tail -24 "$file" | awk '/~OboeSinkStream: Destroyed Oboe stream/{audio=NR}
              /SerializeVulkanPipelineCache: Vulkan driver pipelines cached at:/{gpu=NR}
              END {exit !(audio && gpu>audio)}'; then
                # A quick exit can finish before the first Oboe stream opens.
                # Never accept partial audio teardown or a startup pipeline cache.
                test "$require_teardown" = 1 || exit 1
                echo "$state" | grep -Fq 'isFreezeExempt=false isPendingFreeze=false isFrozen=true' || exit 1
                bytes=$(stat -c %s "$file") || exit 1
                test "$bytes" -gt 0 && test "$bytes" -le 4194304 || exit 1
                awk '/Opened Oboe|Destroyed Oboe/{audio=1}
                  /Auto-selecting the oboe backend/{backend=NR}
                  /SetUserSystemClockContext: called/{user=NR}
                  /SetNetworkSystemClockContext: called/{network=NR}
                  /SerializeVulkanPipelineCache: Vulkan driver pipelines cached at:/{gpu=NR}
                  END {exit !(!audio && backend && user>backend && network>user && gpu>network &&
                              NR-gpu<=1 && gpu-user<=4)}' "$file" || exit 1
                if test "$silentFinish" = 0; then echo verify-stop; exit 1; fi
                test "$stamp" -ge "$((silentFinish-1))" && test "$stamp" -le "$((silentFinish+1))" || exit 1
            fi
        fi
        if test "$silentFinish" -gt 0; then test "$require_teardown" = 1 || exit 1; fi
        test "$(pidof "$pkg")" = %PID% || exit 1
        echo ready)
        """.trim();

    static final String STOP="logcat -b events -d -v epoch -s wm_on_stop_called | grep -F '"+GAME+"' | tail -1";

    // Called after normal() has authenticated the system finish and matching destruction.
    static long stoppedFinish(String events,String stop,long start,int pid){
        if(!sameGame(events,start,pid))return 0;
        String[] rows=events.trim().split("\\r?\\n");
        Matcher finish=LINE.matcher(rows[rows.length-2].trim());
        Matcher destroy=LINE.matcher(rows[rows.length-1].trim());
        Matcher event=LINE.matcher(stop.trim());
        if(!finish.matches() || !destroy.matches() || !event.matches()
                || !"wm_on_stop_called".equals(event.group(4))
                || !Integer.toString(pid).equals(event.group(3)))return 0;
        String[] args=event.group(5).split(",",-1);
        long time=Long.parseLong(event.group(1)+event.group(2));
        return args.length==4 && destroy.group(5).startsWith(args[0]+",")
                && GAME.equals(args[1]) && "LIFECYCLER_STOP_ACTIVITY".equals(args[2])
                && time>=Long.parseLong(finish.group(1)+finish.group(2))
                && time<=Long.parseLong(destroy.group(1)+destroy.group(2)) ? Long.parseLong(finish.group(1)) : 0;
    }

    static String check(long start,long back,WirelessAdbClient.DisplayCommand shell,BooleanSupplier live)throws Exception{
        return check(start,back,shell,live,false);
    }

    static final String GONE="""
        (set -o pipefail && ps -A -o NAME | awk '
          $1=="system_server"{systemSeen=1}
          $1=="dev.eden.eden_emulator" || index($1,"dev.eden.eden_emulator:")==1 {eden=1}
          END {print (systemSeen && !eden)?"gone":"unknown"}')
        """.trim();

    static String check(long start,long back,WirelessAdbClient.DisplayCommand shell,BooleanSupplier live,
                        boolean early)throws Exception{
        return check(start,back,shell,live,early,0);
    }

    static String prepareSwitch(long start,long back,long resumed,WirelessAdbClient.DisplayCommand shell,
                                BooleanSupplier live)throws Exception{
        if(start<=0 || back<start || resumed<back || resumed>System.currentTimeMillis())return "cancelled";
        return check(start,back,shell,live,true,resumed);
    }

    private static String check(long start,long back,WirelessAdbClient.DisplayCommand shell,BooleanSupplier live,
                        boolean early,long resumed)throws Exception{
        if(!live.getAsBoolean() || (!early && !fresh(back,live,false)))return "cancelled";
        String[] ids=shell.run(IDS).trim().split(" : ");
        if(ids.length==1 && ids[0].matches(": [0-9]{1,8}") && "gone".equals(shell.run(GONE).trim()))
            return "already-gone";
        // An explicit late click starts a bounded new verification, never
        // a new exit window. Require a matching resume as well as the exit pair.
        long checked=System.currentTimeMillis();
        boolean delayed=early && back>0 && checked-back>=27000;
        if(!delayed && !fresh(back,live,early))return "cancelled";
        if(!live.getAsBoolean())return "cancelled";
        if(ids.length!=2 || !ids[0].matches("[0-9]{1,8}") || !ids[1].matches("[0-9]{1,8}"))return "absent";
        int pid=Integer.parseInt(ids[0]), system=Integer.parseInt(ids[1]);
        if(pid<=1 || system<=1 || pid==system)return "absent";
        String evidence=shell.run(EVENTS);
        // Match both possible return times against ONE snapshot. A stale time
        // never authorizes reclaim and never requires a second connection.
        boolean matched=normal(evidence,start,back,pid,system);
        if(resumed>back && !matched
                && normal(evidence,start,resumed,pid,system)){
            matched=true;
            back=resumed;
            delayed=checked-back>=27000;
            if(!delayed && !fresh(back,live,true))return "cancelled";
        }
        if(!matched || (delayed && !sameGame(evidence,start,pid))){
            if(!early && earlierExit(evidence,start,back,pid,system))return "deferred";
            if(resumed>0)return verifyDirect(pid,evidence,shell,live,checked,0);
            return "no-normal-exit";
        }
        // Keep all existing release guards, including the two save snapshots.
        String guard=GUARD.replace("%PID%",Integer.toString(pid))
                .replace("%MIN%",Long.toString(Math.max(start,back-8000)/1000))
                .replace("%MAX%",Long.toString((back+6000)/1000));
        String verdict=shell.run(guard+" || echo busy").trim();
        boolean silent=verdict.matches("verify-stop\\r?\\nbusy");
        if(silent){
            if(!early || !live.getAsBoolean())return "busy";
            long finishSecond=stoppedFinish(evidence,shell.run(STOP),start,pid);
            if(finishSecond<=0)return "busy";
            guard=guard.replace("silentFinish=0","silentFinish="+finishSecond);
            // Reuse the full guard including the PID check before sampling saves.
            if(!"ready".equals(shell.run(guard+" || echo busy").trim()))return "busy";
        }else if(!"ready".equals(verdict)){
            // The reclaim guard also checks audio and GPU teardown. A missing
            // log marker alone must not block a new intent after a confirmed exit.
            if(resumed>0 && "busy".equals(verdict))return verifyDirect(pid,evidence,shell,live,checked,start);
            return "busy";
        }
        String first=shell.run(SAVES).trim();
        if(!first.matches("[a-f0-9]{64}  -"))return "unknown-save";
        Thread.sleep(2500);
        if(!inTime(delayed,checked,back,live,early) || !first.equals(shell.run(SAVES).trim()))return "save-changed";
        String latest=shell.run(EVENTS);
        if(!normal(latest,start,back,pid,system) || ((delayed || silent) && !latest.equals(evidence))
                || !inTime(delayed,checked,back,live,early))return "cancelled";
        // Recheck in the same shell. Ask Android to reclaim only background processes.
        // Never force-stop a package or fall back to killing a PID on failure.
        String result=shell.run(guard+" && cmd activity kill --user 0 dev.eden.eden_emulator"
                +" && sleep 0.5 && echo remaining=$(pidof dev.eden.eden_emulator)");
        return result.trim().matches("ready\\r?\\nremaining=")
                && "gone".equals(shell.run(GONE).trim())?"released":"unconfirmed";
    }

    // Read-only alternative for a stale session. An actual task on ANY screen
    // blocks switching, except Eden's library. Samsung retains a detached,
    // finished (t-1 f) record even after destroying the game window.
    static final String DIRECT="""
        (
        pkg=dev.eden.eden_emulator
        test "$(am get-current-user)" = 0 || exit 1
        screens=$(dumpsys activity activities) || exit 1
        echo "$screens" | grep -q 'topResumedActivity=ActivityRecord{[^}]* u0 local[.]yueban[.]android/local[.]yueban[.]independent[.]HomeActivity ' || exit 1
        mode=$(echo "$screens" | awk '
            /ActivityRecord[{].*dev[.]eden[.]eden_emulator\\// {
                if ($1=="mLastPausedActivity:" && / u0 dev[.]eden[.]eden_emulator\\/org[.]yuzu[.]yuzu_emu[.]activities[.]EmulationActivity t-1 f[}]/) {detached=1;next}
                if ($0 !~ / u0 dev[.]eden[.]eden_emulator\\/org[.]yuzu[.]yuzu_emu[.]ui[.]main[.]MainActivity t[0-9]+/) exit 1
                menu=1
            }
            END {print menu?"menu":(detached?"detached":"idle")}') || exit 1
        state=$(dumpsys activity processes "$pkg") || exit 1
        test "$(echo "$state" | grep -Fc '*APP* UID ')" = 1 || exit 1
        echo "$state" | grep -Fq ' %PID%:dev.eden.eden_emulator/u0a' || exit 1
        services=$(dumpsys activity services "$pkg") || exit 1
        if test "$(echo "$services" | tail -1)" != '  (nothing)'; then
            test "$mode" = idle || exit 1
            test "$(echo "$services" | grep -Fc '* ServiceRecord{')" = 1 || exit 1
            echo "$services" | grep -q 'ServiceRecord{[^}]* u0 dev[.]eden[.]eden_emulator/org[.]yuzu[.]yuzu_emu[.]utils[.]ForegroundService ' || exit 1
            echo "$services" | grep -Fq ' %PID%:dev.eden.eden_emulator/u0a' || exit 1
            echo "$services" | grep -Fq 'createdFromFg=false' || exit 1
            mode=service
        elif test "$mode" != menu; then
            echo "$state" | grep -Eq '^    (cached=true |curProcState=18 mRepProcState=18 setProcState=18 )' || exit 1
        fi
        test "$(pidof "$pkg")" = %PID% || exit 1
        echo "$mode")
        """.trim();

    private static String verifyDirect(int pid,String evidence,WirelessAdbClient.DisplayCommand shell,
                                       BooleanSupplier live,long checked,long matchedStart)throws Exception{
        boolean afterBusy=matchedStart>0;
        String blocked=afterBusy?"busy":"no-normal-exit";
        if(!live.getAsBoolean())return "cancelled";
        String probe=DIRECT.replace("%PID%",Integer.toString(pid))+" || echo blocked";
        String mode=shell.run(probe).trim();
        switch(mode){
            case "menu": case "detached": break;
            case "idle":
                // On 731N a normally finished game can remain cached, pending
                // freeze. Match its resume to the same task using this snapshot.
                if(afterBusy && !sameGame(evidence,matchedStart,pid))return blocked;
                break;
            case "service":
                if(afterBusy || !previousProcess(evidence,pid))return blocked;
                break;
            default: return blocked;
        }
        String first=shell.run(SAVES).trim();
        if(!first.matches("[a-f0-9]{64}  -"))return "unknown-save";
        Thread.sleep(2500);
        if(!live.getAsBoolean() || !first.equals(shell.run(SAVES).trim()))return "save-changed";
        if(!evidence.equals(shell.run(EVENTS)) || !mode.equals(shell.run(probe).trim())
                || !inTime(true,checked,0,live,true))return "cancelled";
        return "direct";
    }

    private static boolean previousProcess(String events,int pid){
        boolean resumed=false;
        for(String raw:events.trim().split("\\r?\\n")){
            Matcher row=LINE.matcher(raw.trim());
            if(!row.matches() || Integer.toString(pid).equals(row.group(3)))return false;
            if("wm_on_resume_called".equals(row.group(4))){
                String[] args=row.group(5).split(",",-1);
                if(args.length!=4 || !GAME.equals(args[1]) || !args[0].matches("[0-9]+"))return false;
                resumed=true;
            }
        }
        return resumed;
    }

    private static boolean inTime(boolean delayed,long checked,long back,BooleanSupplier live,boolean early){
        if(!delayed)return fresh(back,live,early);
        long age=System.currentTimeMillis()-checked;
        return live.getAsBoolean() && age>=0 && age<=30000;
    }

    static boolean sameGame(String events,long start,int pid){
        String[] rows=events.trim().split("\\r?\\n");
        if(rows.length<3)return false;
        Matcher resume=LINE.matcher(rows[rows.length-3].trim());
        Matcher finish=LINE.matcher(rows[rows.length-2].trim());
        if(!resume.matches() || !finish.matches() || !"wm_on_resume_called".equals(resume.group(4))
                || !Integer.toString(pid).equals(resume.group(3)))return false;
        String[] a=resume.group(5).split(",",-1), b=finish.group(5).split(",",-1);
        long when=Long.parseLong(resume.group(1)+resume.group(2));
        return a.length==4 && b.length==5 && a[0].equals(b[1]) && GAME.equals(a[1])
                && when>=start && when<=Long.parseLong(finish.group(1)+finish.group(2));
    }

    private static boolean fresh(long back,BooleanSupplier live,boolean early){
        long age=System.currentTimeMillis()-back;
        return live.getAsBoolean() && age>=(early?1800:12000) && age<=IDLE_LIMIT_MS;
    }
}
