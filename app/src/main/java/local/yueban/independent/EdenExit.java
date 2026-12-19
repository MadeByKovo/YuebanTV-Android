package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A return owns one check at a time. The main thread alone schedules and delivers launches. */
final class EdenExit {
    private static final String TAG="YuebanEdenExit";
    private static long launch, firstReturn;
    private static volatile Visit visit;

    static final class Visit {
        final long start,back,resumed;
        final WeakReference<Activity> owner;
        boolean running,scheduled;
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
            if(next!=null)return false;
            next=request;
            return true;
        }
        boolean begin(boolean early){
            if(running || (early && next==null))return false;
            running=true;
            return true;
        }
        void complete(String outcome){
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
        visit=null;
        firstReturn=launch=0;
        session(host).edit().clear().apply();
    }
    static void launched(Context host,long request){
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
        if(Build.VERSION.SDK_INT<30 || android.os.Process.myUid()>=100000)return;
        long now=System.currentTimeMillis();
        if(launch==0){
            SharedPreferences saved=session(host);
            long start=saved.getLong("launch",0),back=saved.getLong("back",0);
            if(start==0 || !sameSession(saved.getInt("boot",-1),boot(host),start,back,now))return;
            launch=start;
            firstReturn=back;
        }
        // Preserve ordinary launching on devices that have never enabled either helper.
        if(!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(host))return;
        long anchor=exitAnchor(firstReturn,now);
        if(firstReturn==0){
            firstReturn=anchor;
            session(host).edit().putLong("back",anchor).apply();
        }
        Visit v=new Visit(host,launch,anchor,now);
        visit=v;
        new Handler(Looper.getMainLooper()).postDelayed(()->startCheck(v,false),12500);
    }

    static boolean retryAtBackground(String result,long age){
        return age>=0 && age<11500 && ("busy".equals(result) || "save-changed".equals(result));
    }
    static boolean cleared(String result){
        return "released".equals(result) || "already-gone".equals(result);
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

    // An immediate click joins a running background check or brings it forward.
    // Never interpret an empty/malformed PID response as permission to start.
    static boolean beforeNext(Activity host,Consumer<String> request){
        Visit v=visit;
        if(v==null || v.owner.get()!=host)return false;
        if(v.queue(request) && !v.running && !v.scheduled){
            v.scheduled=true;
            long delay=Math.max(0,2200-Math.max(0,System.currentTimeMillis()-v.resumed));
            new Handler(Looper.getMainLooper()).postDelayed(()->startCheck(v,true),delay);
        }
        return true;
    }
    private static void startCheck(Visit v,boolean early){
        Activity host=v.owner.get();
        if(visit!=v || host==null || host.isFinishing() || host.isDestroyed())return;
        v.scheduled=false;
        if(!v.begin(early))return;
        Context app=host.getApplicationContext();
        new Thread(()->{
            String result=checkReturn(v,early,System.currentTimeMillis(),
                    back->run(app,v.start,back,()->visit==v,early));
            Log.i(TAG,(early?"switch ":"")+result);
            new Handler(Looper.getMainLooper()).post(()->{
                if(visit!=v)return;
                // A very early request may arrive before onDestroy or the cache transition.
                // Keep one pending launch for the normal check, never bypass a busy guard.
                if(early && v.next!=null && retryAtBackground(result,System.currentTimeMillis()-v.resumed)){
                    v.running=false;
                    return;
                }
                // A queued click may need the explicit-only frozen-process check,
                // or a late recheck after the automatic window expired.
                if(!early && v.next!=null && needsExplicitCheck(result,System.currentTimeMillis()-v.back)){
                    v.running=false;
                    startCheck(v,true);
                    return;
                }
                if(cleared(result))cancel(host);
                v.complete(result);
            });
        },"EdenExitCheck").start();
    }

    private static String run(Context app,long start,long back,BooleanSupplier live,boolean early){
        if(!live.getAsBoolean())return "cancelled";
        String[] result={"cancelled"};
        try{
            if(DisplayHelper.ready()){
                DisplayHelper.call(app,helper->{
                    if(live.getAsBoolean())result[0]=early?helper.prepareEdenSwitch(start,back):helper.finishIdleEden(start,back);
                    return "";
                });
                return result[0];
            }
            if(!WirelessAdbClient.hasSavedIdentity(app))return "no-pairing";
            try(WirelessDiscovery discovery=new WirelessDiscovery(app);
                WirelessAdbClient client=new WirelessAdbClient(app,true)){
                ArrayBlockingQueue<Integer> ports=new ArrayBlockingQueue<>(1);
                discovery.start(false,ports::offer);
                Integer port=ports.poll(5,TimeUnit.SECONDS);
                if(port==null)return "no-local-port";
                if(live.getAsBoolean())client.runDisplayOperation(port,shell->
                    result[0]=check(start,back,shell,live,early));
                return result[0];
            }
        }catch(Exception unavailable){return "unavailable";}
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
        // After task switching, a pending freeze alone is insufficient. Require fresh,
        // ordered teardown markers from this exit as well as both save snapshots.
        String guard=GUARD.replace("%PID%",Integer.toString(pid))
                .replace("%MIN%",Long.toString(Math.max(start,back-8000)/1000))
                .replace("%MAX%",Long.toString((back+6000)/1000));
        String evidence=shell.run(EVENTS);
        if(!normal(evidence,start,back,pid,system)){
            if(!early && earlierExit(evidence,start,back,pid,system))return "deferred";
            return "no-normal-exit";
        }
        if(delayed && !sameGame(evidence,start,pid))return "no-normal-exit";
        String verdict=shell.run(guard+" || echo busy").trim();
        boolean silent=verdict.matches("verify-stop\\r?\\nbusy");
        if(silent){
            if(!early || !live.getAsBoolean())return "busy";
            long finishSecond=stoppedFinish(evidence,shell.run(STOP),start,pid);
            if(finishSecond<=0)return "busy";
            guard=guard.replace("silentFinish=0","silentFinish="+finishSecond);
            // Reuse the full guard including the PID check before sampling saves.
            if(!"ready".equals(shell.run(guard+" || echo busy").trim()))return "busy";
        }else if(!"ready".equals(verdict))return "busy";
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
