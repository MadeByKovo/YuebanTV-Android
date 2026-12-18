package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.util.Log;
import android.view.Display;
import java.io.IOException;
import java.util.concurrent.*;

/** One physical fold, one wired sink. A separate, private task owns only display 1.
 * Display 0 keeps its existing task and continues feeding Samsung's wired mirror. */
final class CoverSession implements DisplayManager.DisplayListener {
    private static final String TAG="YuebanCover";
    private static volatile CoverSession instance;
    private final RemoteInput app;
    private final DisplayManager displays;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Runnable check=this::check;
    private final BroadcastReceiver unlock=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){schedule(180);}
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefs=(p,k)->{
        if("enabled".equals(k))schedule(0);
    };
    private int armed=-1;
    private volatile int current=-1;
    private volatile long serial;
    private boolean starting,attempted;
    // Leaving concurrent mode puts the mirrored home to sleep. Its onPause
    // otherwise looks exactly like a second fold to the legacy handoff.
    private final Dismissal dismissal=new Dismissal();
    static final class Dismissal {
        private int output=Display.INVALID_DISPLAY;
        void userExit(int id){output=id;}
        boolean blocks(int id){return id>1 && output==id;}
        void observe(int id,boolean innerOn,boolean coverOn){
            if(id!=output || (innerOn && !coverOn))clear();
        }
        void clear(){output=Display.INVALID_DISPLAY;}
    }
    private long deadline;
    private CoverRemoteActivity panel;
    private HomeActivity manualHome,waitingHome;
    // Short power losses create a new logical display. Keep no package names
    // or display identifiers in storage. A token never grants a key dispatch.
    private String token="",resume="";
    private long resumeUntil;
    // The same physical sink returned after 81.399 s on a folded 731N.
    // Keep only the digest while waiting. Never hold state 4 over a disconnect.
    static final long RECONNECT_WAIT=120_000;
    private static final long GRACE=8000;

    static boolean deferHome(HomeActivity a){
        CoverSession s=instance;
        if(s!=null && s.dismissal.blocks(CoverHost.outputId(a)))return true;
        if(s==null || s.current>1 || s.armed<=1 || !s.allowed(s.armed)
                || (s.attempted && !s.starting))return false;
        s.waitingHome=a;
        s.schedule(0);
        return true;
    }
    static boolean manual(HomeActivity a){
        CoverSession s=instance;
        if(s==null || !s.on(1) || ScreenRoute.target(a)!=1)return false;
        if(s.manualHome==a && (s.starting || s.current>1))return true;
        if(s.starting && s.armed>1 && s.allowed(s.armed)){
            // Don't open a Presentation on top of a pending automatic handoff.
            if(s.manualHome==null && a.isTaskRoot() && a.hasWindowFocus())a.finish();
            return true;
        }
        if(s.current>1 || s.on(0) || s.starting)return false;
        int id=CoverHost.outputId(a);
        if(!s.allowed(id))return false;
        s.dismissal.clear();
        s.forgetResume();
        s.manualHome=a;
        s.armed=id;
        s.deadline=SystemClock.elapsedRealtime()+8000;
        s.begin(id,"");
        return true;
    }

    private void forgetResume(){resume="";resumeUntil=0;}
    // Poll only during the short teardown of an interrupted concurrent session.
    // The delayed restore must never inherit the full reconnect window.
    static boolean draining(long left,boolean innerOn,boolean coverOn){
        return left<=RECONNECT_WAIT && left>RECONNECT_WAIT-2500 && innerOn && coverOn;
    }
    static boolean draining(){
        CoverSession s=instance;
        return s!=null && !s.resume.isEmpty() && CoverExtension.enabled(s.app)
            && draining(s.resumeUntil-SystemClock.elapsedRealtime(),s.on(0),s.on(1));
    }
    private void disconnected(){
        if(panel!=null && !panel.isFinishing() && current>1 && !token.isEmpty()
                && on(1) && !CoverExtension.locked(app) && CoverExtension.enabled(app)){
            resume=token;
            resumeUntil=SystemClock.elapsedRealtime()+RECONNECT_WAIT;
            Log.i(TAG,"HDMI interrupted, released pending same-task check");
        }
        cancel();
    }
    static boolean canResume(String token,long remaining,boolean unlocked,boolean coverOn){
        return remaining>0 && remaining<=GRACE && unlocked && coverOn
                && token!=null && token.matches("[0-9a-f]{64}");
    }
    enum Pending { DROP, WAIT, START }
    static Pending reconnect(String token,long left,int id,boolean inner,boolean cover,boolean unlocked){
        if(left<=0 || left>RECONNECT_WAIT || (inner && !cover) || token==null
                || !token.matches("[0-9a-f]{64}"))return Pending.DROP;
        if(id<=1 || inner || !canResume(token,Math.min(left,GRACE),unlocked,cover))return Pending.WAIT;
        return Pending.START;
    }

    static void install(RemoteInput app){
        if(BuildConfig.COEXIST_TEST || Build.VERSION.SDK_INT<30 || !CoverExtension.supportedDevice(Build.MODEL))return;
        DisplayManager dm=app.getSystemService(DisplayManager.class);
        if(dm!=null && instance==null)instance=new CoverSession(app,dm);
    }
    private CoverSession(RemoteInput app,DisplayManager dm){
        this.app=app; displays=dm;
        dm.registerDisplayListener(this,main);
        CoverExtension.prefs(app).registerOnSharedPreferenceChangeListener(prefs);
        IntentFilter filter=new IntentFilter(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        app.registerReceiver(unlock,filter);
        schedule(300);
    }
    static boolean active(){return instance!=null && instance.current>1;}
    static boolean controls(Activity owner,int id){
        CoverSession s=instance;
        return s!=null && s.panel==owner && id>1 && id==s.current && s.allowed(id)
                && !CoverExtension.locked(owner) && s.on(0) && s.on(1);
    }
    private boolean on(int id){
        Display d=displays.getDisplay(id);
        return d!=null && d.isValid() && d.getState()==Display.STATE_ON;
    }
    private boolean allowed(int id){
        if(id<2 || !CoverExtension.enabled(app) || CoverHost.outputId(app)!=id)return false;
        PackageInfo p=CoverExtension.installed(app);
        if(!CoverHost.hasLayout(p) || p.applicationInfo.metaData.getInt(CoverV2.UI)!=2)return false;
        Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        return WiredHomeRotation.ownsDefaultHome(app,app.getPackageManager().resolveActivity(home,PackageManager.MATCH_DEFAULT_ONLY));
    }
    private void schedule(long delay){
        if(!main.hasCallbacks(check) || delay==0){main.removeCallbacks(check);main.postDelayed(check,delay);}
    }
    public void onDisplayChanged(int id){
        if(id==0 || id==1)schedule(on(0)&&!on(1)?0:140);
        else if(id==current || id==armed)schedule(140);
    }
    public void onDisplayAdded(int id){schedule(200);}
    public void onDisplayRemoved(int id){
        if(id==1){forgetResume();cancel();}
        else if(id==current)disconnected();
        else if(id==armed)cancel();
        schedule(150);
    }
    private void cancel(){
        serial++;starting=false;manualHome=waitingHome=null;token="";armed=-1;deadline=0;attempted=false;
        CoverRemoteActivity old=panel;panel=null;
        if(current>1){current=-1;app.refreshWired();Log.i(TAG,"Concurrent mirror released");}
        if(old!=null && !old.isFinishing())old.finishAndRemoveTask();
    }
    static boolean eligible(int armed,int sink,boolean innerOff,boolean coverOn,boolean unlocked,
                            boolean attempted,long remaining){
        return armed>1 && armed==sink && innerOff && coverOn && unlocked && !attempted && remaining>0;
    }
    private void check(){
        if(!CoverExtension.enabled(app)){dismissal.clear();forgetResume();cancel();return;}
        int id=CoverHost.outputId(app);
        dismissal.observe(id,on(0),on(1));
        if(dismissal.blocks(id))return;
        if(current>1 && id!=current)disconnected();
        if(!resume.isEmpty()){
            long left=resumeUntil-SystemClock.elapsedRealtime();
            Pending next=reconnect(resume,left,id,on(0),on(1),!CoverExtension.locked(app));
            if(next==Pending.DROP){Log.i(TAG,"Ended HDMI wait");forgetResume();}
            else if(next==Pending.WAIT){schedule(500);return;}
            else{
                // A saved key can outlive the Wi-Fi service. Do not consume the
                // original session while Android reports the service as off.
                if(!DisplayHelper.ready() && !SharedHdmiPairing.wirelessEnabled(app)){
                    schedule(500);return;
                }
                String match=resume;
                long expires=resumeUntil;
                forgetResume();
                if(!allowed(id) || CoverHost.showing())return;
                armed=id;
                deadline=Math.min(expires,SystemClock.elapsedRealtime()+GRACE);
                Log.i(TAG,"Checking reconnected output="+id);
                begin(id,match,expires,0);
                return;
            }
        }
        if(id<2){cancel();return;}
        // The last display callback on unfold can also be the one that ends
        // the old session. Arm here, without relying on another notification.
        if(on(0) && !on(1)){
            if(current>1 || starting)cancel();
            armed=id;deadline=0;attempted=false;return;
        }
        if(current>1){
            if(!allowed(current)||!on(0)||!on(1)||CoverExtension.locked(app))cancel();
            else schedule(1200);
            return;
        }
        if(starting){
            if(id!=armed || !on(1) || CoverExtension.locked(app) || CoverHost.showing())cancel();
            return;
        }
        Display inner=displays.getDisplay(0);
        if(id!=armed || attempted || inner==null || inner.getState()!=Display.STATE_OFF)return;
        long now=SystemClock.elapsedRealtime();
        if(deadline==0)deadline=now+45000;
        if(deadline<=now)return;
        if(!eligible(armed,id,true,CoverExtension.panel(app)!=null,!CoverExtension.locked(app),attempted,deadline-now)){
            schedule(500);return;
        }
        if(CoverHost.showing() || !allowed(id))return;
        // One request for this unlock. Only the request itself may wait for
        // the old lock or SubHome focus, never relaunch after a user exit.
        begin(id,"");
    }
    private void begin(int id,String match){
        begin(id,match,0,0);
    }
    static boolean retryBeforeWake(boolean pending,int attempts,long remaining){
        return pending && attempts<2 && remaining>1500 && remaining<=RECONNECT_WAIT;
    }
    private void begin(int id,String match,long expires,int attempts){
        boolean manual=manualHome!=null;
        starting=attempted=true;
        long ticket=++serial;
        long until=deadline;
        io.execute(()->{
            String answer="";
            boolean[] pending={!manual && !match.isEmpty()};
            try{answer=operation(ticket,id,0,until,manual,match,pending);}
            catch(Exception | LinkageError e){Log.w(TAG,"Concurrent mirror unavailable: "+e.getClass().getSimpleName());}
            // The local discovery/connection may have timed out. Never retry
            // an open request, even when it lost its response after waking.
            if("".equals(answer) && retryBeforeWake(pending[0],attempts,expires-SystemClock.elapsedRealtime())){
                main.postDelayed(()->{
                    if(ticket!=serial)return;
                    if(id!=armed || !live(ticket,id,0,expires) || CoverHost.showing()){
                        cancel();return;
                    }
                    deadline=Math.min(expires,SystemClock.elapsedRealtime()+GRACE);
                    Log.i(TAG,"Rechecking mirror before wake, output="+id);
                    begin(id,match,expires,attempts+1);
                },1500);
                return;
            }
            String ready=answer;
            main.post(()->start(ticket,id,ready,0));
        });
    }
    private void start(long ticket,int id,String answer,int wait){
        if(ticket!=serial)return;
        boolean ok=answer!=null && answer.matches("OK( [0-9a-f]{64})?");
        if(ok && (!on(1)||!on(0)) && wait<12){
            main.postDelayed(()->start(ticket,id,answer,wait+1),160);return;
        }
        starting=false;
        if(!ok || id!=armed || !allowed(id) || CoverHost.showing() || !on(0)||!on(1)||CoverExtension.locked(app)){
            HomeActivity manual=manualHome,home=waitingHome;
            boolean fallback=!ok && id==armed && allowed(id) && !CoverHost.showing()
                    && !on(0) && on(1) && !CoverExtension.locked(app);
            cancel();schedule(0);
            if(fallback && manual!=null && !manual.isFinishing() && !manual.isDestroyed()
                    && manual.hasWindowFocus() && ScreenRoute.target(manual)==1){
                Log.i(TAG,"Keeping presentation fallback");
                CoverExtension.launch(manual);
            }else if(fallback && home!=null && !home.isFinishing() && !home.isDestroyed()
                    && ScreenRoute.target(home)==0)CoverExtension.openCoverHome(home);
            return;
        }
        token=answer.length()>3?answer.substring(3):"";
        waitingHome=null;
        current=id;app.refreshWired();
        try{
            Intent i=new Intent(app,CoverRemoteActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                            |Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            app.startActivity(i,ActivityOptions.makeBasic().setLaunchDisplayId(1).toBundle());
            Log.i(TAG,"Requested concurrent remote, output="+id);
            main.postDelayed(()->{if(ticket==serial && panel==null)cancel();},4000);
            schedule(900);
        }catch(RuntimeException denied){cancel();Log.w(TAG,"Concurrent cover not permitted");}
    }
    static boolean attach(CoverRemoteActivity a){
        CoverSession s=instance;
        if(s==null || s.panel!=null || ScreenRoute.target(a)!=1 || !s.allowed(s.current)
                || !s.on(0) || !s.on(1) || CoverExtension.locked(a))return false;
        s.panel=a;
        HomeActivity old=s.manualHome;
        s.manualHome=null;
        if(old!=null && !old.isDestroyed() && ScreenRoute.target(old)==1)old.finish();
        int id=s.current;
        for(int delay:new int[]{250,1800})s.main.postDelayed(()->{
            if(!controls(a,id))return;
            MirrorSettings.connected(a);
            // The first rotation request can precede the concurrent display state.
            if(delay==1800)s.app.refreshWired();
        },delay);
        return true;
    }
    static void closed(CoverRemoteActivity a){
        closed(a,false);
    }
    static void closed(CoverRemoteActivity a,boolean userExit){
        CoverSession s=instance;
        if(s!=null && s.panel==a){
            if(userExit){
                s.dismissal.userExit(s.current);
                s.forgetResume();
                s.cancel();
                Log.i(TAG,"Cover dismissed by user");
            }else if(CoverHost.outputId(a)!=s.current)s.disconnected();
            else s.cancel();
        }
    }
    static void key(Activity owner,int id,int action){
        if(!controls(owner,id)||CoverBridge.command(action)==null)return;
        CoverSession s=instance;
        long ticket=s.serial,until=SystemClock.elapsedRealtime()+1800;
        s.io.execute(()->{
            try{if("OK".equals(s.operation(ticket,id,action,until,false,"",null)))return;}catch(Exception | LinkageError unavailable){}
            s.main.post(()->{if(controls(owner,id))CoverExtension.toast(owner,"电视按键未送达，请检查连接");});
        });
    }
    private boolean live(long ticket,int id,int action,long until){
        return ticket==serial && SystemClock.elapsedRealtime()<until && allowed(id)
                && !CoverExtension.locked(app) && on(1) && (action==0?!on(0):current==id && on(0));
    }
    // On One UI a launcher task on display 1 can migrate to display 0 when
    // concurrent mode starts, replacing the very task we promised to preserve.
    // Release only our own freshly focused cover root after connecting. Then
    // require the same SubHome and task checks as for an automatic fold.
    private boolean releaseLauncher(long ticket,int id,long until)throws Exception{
        FutureTask<Boolean> release=new FutureTask<>(()->{
            HomeActivity a=manualHome;
            if(!live(ticket,id,0,until) || a==null || a.isDestroyed() || a.isFinishing()
                    || !a.hasWindowFocus() || ScreenRoute.target(a)!=1 || !a.isTaskRoot())return false;
            a.coverHandoff.cancel();
            a.finish();
            Log.i(TAG,"Returning cover launcher to SubHome before mirror");
            return true;
        });
        main.post(release);
        try{return release.get(1500,TimeUnit.MILLISECONDS);}
        finally{release.cancel(false);}
    }
    // A sleeping activity gets its next configuration as soon as the inner
    // display wakes. Do not expose the temporary unplugged size on reconnect.
    // Never dispatch a key, restart the task or relax the final WATCH checks.
    private boolean prepare(long ticket,int id,long until,String match,IDisplayHelper helper,
                         WirelessAdbClient.DisplayCommand sh,boolean[] pending){
        try{
            if(!live(ticket,id,0,until))return false;
            boolean same=helper!=null?helper.checkCoverMirror(id,match):probe(id,match,sh);
            if(!same){
                pending[0]=false;
                Log.w(TAG,"Reconnect guard rejected, output="+id);
                return false;
            }
            if(!live(ticket,id,0,until))return false;
            boolean ready=MirrorSettings.beforeWake(app,id,(display,mode)->{
                if(!live(ticket,id,0,until))throw new IOException("副屏会话已变化");
                if(helper!=null){
                    if(!helper.prepareCoverCanvas(id,mode.getModeId()))throw new IOException("画布未确认");
                }else WirelessAdbClient.resumeCanvas(display,mode,sh);
            });
            if(!ready){Log.w(TAG,"Mirror not ready, output="+id);return false;}
            Log.i(TAG,"Mirror verified before wake, output="+id);
            return true;
        }catch(Exception | LinkageError unavailable){
            Log.w(TAG,"Deferred reconnect canvas: "+unavailable.getClass().getSimpleName());
            return false;
        }
    }
    private String operation(long ticket,int id,int action,long until,boolean manual,String match,boolean[] pending)throws Exception{
        if(!live(ticket,id,action,until))return "";
        return MirrorSettings.execute(app,(context,client,port)->{
            String[] answer={""};
            boolean reconnect=action==0 && !manual && match!=null && !match.isEmpty();
            if(port==null){
                DisplayHelper.call(context,h->{
                    if(reconnect){
                        if(!prepare(ticket,id,until,match,h,null,pending) || !live(ticket,id,action,until))return "";
                        pending[0]=false;
                    }
                    if((!manual || releaseLauncher(ticket,id,until)) && live(ticket,id,action,until))
                        answer[0]=action==0?h.openCoverMirror(id,false,match):h.coverSession(id,action);
                    return "";
                });
            }else client.runDisplayOperation(port,sh->{
                if(reconnect){
                    if(!prepare(ticket,id,until,match,null,sh,pending) || !live(ticket,id,action,until))return;
                    pending[0]=false;
                }
                if((!manual || releaseLauncher(ticket,id,until)) && live(ticket,id,action,until))
                    answer[0]=action==0?open(id,false,match,sh):command(id,action,sh);
            });
            return answer[0];
        });
    }

    // Read both displays from one snapshot. A mirrored 731N normally has a
    // null focus window on display 1 even though its focused app is correct.
    static final String WINDOWS="""
        /Display: mDisplayId=/{d=$2;sub("mDisplayId=","",d)}
        /mFocusedApp=ActivityRecord/ && $2=="u0"{split($3,a,"/");p[d]=a[1];c[d]=a[2];t[d]=$4}
        /mCurrentFocus=/{w[d]=($1=="mCurrentFocus=null"?"":($2=="u0"?$3:"?"))}
        d==0 && mode=="before" && $1=="mFocusedApp=null"{asleep=1}
        d==0 && mode=="before" && $1=="*" && $2~/^Task[{]/ && !first{
          visible=($0~/ U=0 / && $0~/ visible=true / && $0~/ mode=fullscreen /)
        }
        d==0 && mode=="before" && $1=="*" && $2~/^ActivityRecord[{]/ && !first{
          first=1
          if(visible && $3=="u0" && $5~/^t[0-9]+[}]/){candidate=$4;task=$5}
        }
        END{
          h="com.android.systemui"
          subhome=p[1]==h && c[1]~/[.]subscreen[.]SubHomeActivity$/
          remote=p[1]=="local.yueban.android" && c[1]=="local.yueban.independent.CoverRemoteActivity"
          if(mode=="watch")exit !remote
          # A sleeping inner display may have no focused app after the
          # launcher leaves. Never use this fallback for ready or key dispatch.
          if(mode=="before" && asleep && p[0]=="" && w[0]=="" && candidate!=""){
            split(candidate,a,"/");p[0]=a[1];c[0]=a[2];t[0]=task
          }
          if(p[0]=="" || p[0]~/^(android|com[.]android[.](systemui|settings|permissioncontroller|packageinstaller|incallui)|com[.]google[.]android[.](permissioncontroller|packageinstaller)|com[.]samsung[.]android[.]incallui|com[.]sec[.]android[.]app[.]launcher)$/)exit 1
          if(mode=="key")exit !(remote && index(w[0],p[0] "/")==1)
          launcher="local.yueban.android/local.yueban.independent.HomeActivity"
          if((p[0]~/^local[.]yueban[.]/ && (p[0] "/" c[0])!=launcher) || t[0]!~/^t[0-9]+[}]/)exit 1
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
        """;
    // No app names, commands or key codes are accepted from callers. The shell
    // lease is bound to the physical fold, the wired output and our visible task.
    private static final int[] KEYS={0,19,20,21,22,23,4,3};
    static String command(int id,int action,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1 || action<0 || action>=KEYS.length)throw new IOException("无效的副屏请求");
        if(action!=0){
            // Drain both producers. An early grep exit can append a broken-pipe
            // diagnostic to the key receipt even when input succeeds.
            String guard="cmd display get-displays | grep '^Display id "+id+":.*type EXTERNAL,' >/dev/null && "
                    +"dumpsys window policy | grep 'inputRestricted=false' >/dev/null";
            return sh.run("("+guard+" && dumpsys device_state | awk '/mBaseState=.*identifier=0,/{b=1}"
                    +"/mCommittedState=.*identifier=4,/{c=1}/mOverrideState=.*identifier=4,/{o=1}END{exit !(b&&c&&o)}'"
                    +" && dumpsys window displays | awk -v mode=key '"+WINDOWS+"'"
                    +" && input -d 0 keyevent "+KEYS[action]+" && echo OK)").trim();
        }
        return open(id,false,"",sh);
    }
    static String open(int id,boolean manual,String match,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1 || match==null || (!match.isEmpty() && (manual || !match.matches("[0-9a-f]{64}"))))
            throw new IOException("无效的副屏重连请求");
        String script=bind(WATCH,id,match);
        if(manual)script=script.replace("windows before","windows manual").replace("windows ready","windows manualready");
        String request="(dir=$(mktemp -d /data/local/tmp/yueban-fold.XXXXXX) || exit 1; "
                +"setsid sh -c '"+script.replace("'","'\\''")+"' yueban-fold \"$dir\" </dev/null >/dev/null 2>&1 & "
                +"for i in $(seq 1 65); do if [ -s \"$dir/ready\" ]; then cat \"$dir/ready\"; break; fi; "
                +"[ -d \"$dir\" ] || break; sleep 0.1; done)";
        return sh.run(request).trim();
    }
    static boolean probe(int id,String match,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1 || match==null || !match.matches("[0-9a-f]{64}"))return false;
        // Legacy ADB merges diagnostics into stdout. Only the checked
        // subshell's exit status may produce our exact success marker.
        return "MATCH".equals(sh.run("(\n"+bind(PRECHECK,id,match)+") 2>/dev/null && echo MATCH || echo MISS").trim());
    }
    private static String bind(String script,int id,String match){
        String guard="cmd display get-displays | grep -q '^Display id "+id+":.*type EXTERNAL,' && "
                +"dumpsys window policy | grep -q 'inputRestricted=false'";
        return script.replace("%CHECK%",guard).replace("%WINDOWS%",WINDOWS)
                .replace("%SINK%",Integer.toString(id)).replace("%TOKEN%",match);
    }
    static final String PRECHECK="""
        exec 0<>/data/local/tmp/yueban-fold.lock
        phone(){ dumpsys device_state | head -6; }
        closed(){ echo "$1" | grep -q 'mBaseState=.*identifier=0, name=.CLOSED'; }
        windows(){ dumpsys window displays | awk -v mode="$1" '%WINDOWS%'; }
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
        closed "$state" || exit 1
        echo "$state" | grep -q 'mOverrideState=Optional.empty' || exit 1
        echo "$state" | grep -q '4=DeviceState{identifier=4, name=.CONCURRENT_INNER_DEFAULT' || exit 1
        # A re-enumeration is valid only for the original physical display AND task.
        for attempt in 1 2 3; do
          physical=$(dumpsys input | awk '!seen && $1=="Viewport" && $2=="EXTERNAL:" && $3=="displayId=%SINK%," && $4~/^uniqueId=local:[0-9]+,$/{print $4;seen=1}')
          [ -z "$physical" ] && [ -n "%TOKEN%" ] && [ "$attempt" != 3 ] || break
          sleep 0.2
        done
        token=""
        if [ -n "$physical" ]; then
          token=$(echo "$physical $original" | sha256sum | cut -d ' ' -f1)
        fi
        [ -z "%TOKEN%" ] || [ "$token" = "%TOKEN%" ] || exit 1
        check && closed "$(phone)" && [ "$(windows before)" = "ok $original" ] || exit 1
        """;
    static final String WATCH="""
        dir=$1
        own=0
        cleanup(){
          if [ "$own" = 1 ] && dumpsys device_state | grep -q 'mOverrideState=.*identifier=4,'; then
            cmd device_state state reset
          fi
          rm -f "$dir/ready"
          rmdir "$dir"
        }
        trap cleanup EXIT
        trap 'exit 1' HUP INT TERM
        """+PRECHECK+"""
        cmd device_state state 4 || exit 1
        own=1
        sleep 1
        state=$(phone)
        closed "$state" && echo "$state" | grep -q 'mCommittedState=.*identifier=4,' || exit 1
        check && [ "$(windows ready)" = "ok $original" ] || exit 1
        echo "OK $token" >"$dir/ready" || exit 1
        grace=9
        while true; do
          sleep 0.7
          state=$(phone)
          closed "$state" || break
          echo "$state" | grep -q 'mOverrideState=.*identifier=4,' || break
          check || break
          if windows watch; then
            grace=1
          else
            grace=$((grace-1))
            [ "$grace" -gt 0 ] || break
          fi
        done
        """;
}
