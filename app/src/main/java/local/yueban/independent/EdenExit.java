package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A return owns one check at a time. The main thread alone schedules and delivers launches. */
final class EdenExit {
    private static final String TAG="YuebanEdenExit";
    private static long launch;
    private static volatile Visit visit;

    static final class Visit {
        final long start,back;
        final WeakReference<Activity> owner;
        boolean running,scheduled;
        Consumer<String> next;

        Visit(Activity host,long start,long back){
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

    static void cancel(){visit=null;launch=0;}
    static void launched(long request){launch=request;}
    static void leaving(Activity host){
        Visit v=visit;
        if(v!=null && v.owner.get()==host)visit=null;
    }
    static void returned(Activity host){
        if(launch==0 || Build.VERSION.SDK_INT<30 || android.os.Process.myUid()>=100000)return;
        // Preserve ordinary launching on devices that have never enabled either helper.
        if(!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(host))return;
        Visit v=new Visit(host,launch,System.currentTimeMillis());
        visit=v;
        new Handler(Looper.getMainLooper()).postDelayed(()->startCheck(v,false),12500);
    }

    static boolean retryAtBackground(String result,long age){
        return age>=0 && age<11500 && ("busy".equals(result) || "save-changed".equals(result));
    }
    static boolean cleared(String result){
        return "released".equals(result) || "already-gone".equals(result);
    }

    // An immediate click joins a running background check or brings it forward.
    // Never interpret an empty/malformed PID response as permission to start.
    static boolean beforeNext(Activity host,Consumer<String> request){
        Visit v=visit;
        if(v==null || v.owner.get()!=host)return false;
        if(v.queue(request) && !v.running && !v.scheduled){
            v.scheduled=true;
            long delay=Math.max(0,2200-Math.max(0,System.currentTimeMillis()-v.back));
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
            String result=run(app,v.start,v.back,()->visit==v,early);
            Log.i(TAG,(early?"switch ":"")+result);
            new Handler(Looper.getMainLooper()).post(()->{
                if(visit!=v)return;
                // A very early request may arrive before onDestroy or the cache transition.
                // Keep one pending launch for the normal check, never bypass a busy guard.
                if(early && v.next!=null && retryAtBackground(result,System.currentTimeMillis()-v.back)){
                    v.running=false;
                    return;
                }
                if(cleared(result))cancel();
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
        test "$(am get-current-user)" = 0 || exit 1
        screens=$(dumpsys activity activities) || exit 1
        echo "$screens" | grep -q 'topResumedActivity=ActivityRecord{[^}]* u0 local[.]yueban[.]android/local[.]yueban[.]independent[.]HomeActivity ' || exit 1
        if echo "$screens" | grep -q 'ActivityRecord{[^}]*dev[.]eden[.]eden_emulator/'; then exit 1; fi
        services=$(dumpsys activity services "$pkg") || exit 1
        test "$(echo "$services" | tail -1)" = '  (nothing)' || exit 1
        state=$(dumpsys activity processes "$pkg") || exit 1
        test "$(echo "$state" | grep -Fc '*APP* UID ')" = 1 || exit 1
        echo "$state" | grep -Fq ' %PID%:dev.eden.eden_emulator/u0a' || exit 1
        echo "$state" | grep -q '^    cached=true ' || exit 1
        if ! echo "$state" | grep -q ' isFrozen=true'; then
            echo "$state" | grep -Fq 'isFreezeExempt=false isPendingFreeze=true isFrozen=false' || exit 1
            file=/sdcard/Android/data/dev.eden.eden_emulator/files/log/eden_log.txt
            stamp=$(stat -c %Y "$file") || exit 1
            test "$stamp" -ge %MIN% && test "$stamp" -le %MAX% || exit 1
            tail -24 "$file" | awk '/~OboeSinkStream: Destroyed Oboe stream/{audio=NR}
              /SerializeVulkanPipelineCache: Vulkan driver pipelines cached at:/{gpu=NR}
              END {exit !(audio && gpu>audio)}' || exit 1
        fi
        test "$(pidof "$pkg")" = %PID% || exit 1
        echo ready)
        """.trim();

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
        if(!fresh(back,live,early))return "cancelled";
        if(ids.length!=2 || !ids[0].matches("[0-9]{1,8}") || !ids[1].matches("[0-9]{1,8}"))return "absent";
        int pid=Integer.parseInt(ids[0]), system=Integer.parseInt(ids[1]);
        // After task switching, a pending freeze alone is insufficient. Require fresh,
        // ordered teardown markers from this exit as well as both save snapshots.
        String guard=GUARD.replace("%PID%",Integer.toString(pid))
                .replace("%MIN%",Long.toString(Math.max(start,back-8000)/1000))
                .replace("%MAX%",Long.toString((back+6000)/1000));
        if(!normal(shell.run(EVENTS),start,back,pid,system))return "no-normal-exit";
        if(!"ready".equals(shell.run(guard+" || echo busy").trim()))return "busy";
        String first=shell.run(SAVES).trim();
        if(!first.matches("[a-f0-9]{64}  -"))return "unknown-save";
        Thread.sleep(2500);
        if(!fresh(back,live,early) || !first.equals(shell.run(SAVES).trim()))return "save-changed";
        if(!normal(shell.run(EVENTS),start,back,pid,system) || !fresh(back,live,early))return "cancelled";
        // Recheck in the same shell. Ask Android to reclaim only background processes.
        // Never force-stop a package or fall back to killing a PID on failure.
        String result=shell.run(guard+" && cmd activity kill --user 0 dev.eden.eden_emulator"
                +" && sleep 0.5 && echo remaining=$(pidof dev.eden.eden_emulator)");
        return result.trim().matches("ready\\r?\\nremaining=")
                && "gone".equals(shell.run(GONE).trim())?"released":"unconfirmed";
    }

    private static boolean fresh(long back,BooleanSupplier live,boolean early){
        long age=System.currentTimeMillis()-back;
        return live.getAsBoolean() && age>=(early?1800:12000) && age<=30000;
    }
}
