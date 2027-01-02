package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.Display;
import java.io.IOException;
import java.util.concurrent.*;
import static local.yueban.independent.SamsungDisplayProtocol.*;
import local.yueban.independent.DisplayHistory.Origin;
import local.yueban.independent.DisplayHistory.Step;

/** Samsung adapter lifecycle for one verified wired sink. A separate, private task owns only display 1.
 * Display 0 keeps its existing task and continues feeding Samsung's wired mirror. */
final class CoverSession implements DisplayManager.DisplayListener {
    private static volatile CoverSession instance;
    private final RemoteInput app;
    private final DisplayManager displays;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Runnable check=this::check;
    private java.lang.ref.WeakReference<HomeActivity> handoffHome;
    static void rememberHandoff(HomeActivity home){
        home.coverHandoff.rememberOrigin(home);
        CoverSession s=instance;
        if(s!=null && home.coverHandoff.pending(SystemClock.elapsedRealtime()))
            s.handoffHome=new java.lang.ref.WeakReference<>(home);
    }
    private final BroadcastReceiver unlock=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){
                if(waking)cancel();
                if(restoring!=null){returnReceipt(false);cancel();}
                long now=SystemClock.elapsedRealtime();
                // Never convert a cable wait into a Home wake. A real OFF can
                // arrive before PowerManager settles or after controller stop.
                if(!releaseIfSleeping() && current>1 && panel!=null && !panel.isFinishing()
                        && allowed(current) && interactive() && wake.beforePowerOff(
                            homeTask>0?now:pausedAt,now,current,sinkDigest,sleepTask(now))){
                    dismissal.ended(current);
                    cancel();
                    schedule(0);
                }else wake.screenOff(now);
            }else if(Intent.ACTION_SCREEN_ON.equals(i.getAction())){
                wake.screenOn(SystemClock.elapsedRealtime());
            }
            schedule(180);
            // The regular 180/850/2200 ms checks may all have seen the lock.
            // Revisit only a real pending Home handoff, never invent one at unlock.
            if(!Intent.ACTION_SCREEN_OFF.equals(i.getAction()) && handoffHome!=null){
                var pending=handoffHome;
                main.postDelayed(()->{
                    HomeActivity home=pending.get();
                    if(instance==CoverSession.this && handoffHome==pending && home!=null
                            && home.coverHandoff.pending(SystemClock.elapsedRealtime())
                            && interactive())
                        CoverExtension.handoff(home);
                },180);
            }
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefs=(p,k)->{
        if("enabled".equals(k))schedule(0);
    };
    private int armed=-1;
    private final CoverWire wire=new CoverWire();
    private CoverWire.Observation earlyWire;
    private final Runnable verifyWire=this::checkWire;
    private volatile int current=-1;
    private volatile long serial;
    private volatile long queuedKeys;
    private volatile boolean starting;
    private boolean attempted;
    // Leaving concurrent mode puts the mirrored home to sleep. Its onPause
    // otherwise looks exactly like a second fold to the legacy handoff.
    private volatile DisplaySession.Reopen reopening;
    // Guard the short, synchronous interval from panelReady to the first refresh.
    private long mounting=-1;
    private final Dismissal dismissal=new Dismissal();
    static final class Dismissal {
        private int output=Display.INVALID_DISPLAY;
        private DisplaySession.Exit stamp;
        private boolean failedMount;
        void ended(int id){output=id;stamp=null;failedMount=false;}
        void userExit(int id){ended(id);}
        boolean blocks(int id){return id>1 && output==id;}
        void observe(int id,boolean innerOn,boolean coverOn){
            if(id!=output || (innerOn && !coverOn))clear();
        }
        void clear(){ended(Display.INVALID_DISPLAY);}
    }
    private long deadline;
    private volatile CoverRemoteActivity panel;
    private HomeActivity manualHome,waitingHome;
    private volatile long openSent=-1;
    private volatile long routeGeneration;
    // An observation can only ADD a fold check to independent keys. It never
    // authorizes input, an override, or a write on a later connection.
    private volatile long checkedProtocol;
    static boolean observedProtocol(){
        CoverSession s=instance;
        return s!=null && s.checkedProtocol>0 && DisplaySession.sameConnection(s.checkedProtocol);
    }
    private Fallback fallbackHome;
    // Leave the One UI compatibility handoff enabled until hardware comparison.
    // It can run only after an attempt which never submitted an open operation.
    private static final boolean COMPATIBILITY_RETRY=true;
    static final class Fallback {
        final String origin=java.util.UUID.randomUUID().toString();
        final int output;
        final long until;
        private boolean retry;
        Fallback(int id,long deadline,boolean submitted){
            output=id;until=deadline;retry=!submitted;
        }
        boolean take(boolean enabled){
            boolean once=retry;
            retry=false;
            return enabled && once;
        }
    }
    static void markFallback(Intent intent,long ticket,long until){
        CoverSession s=instance;
        if(s==null)return;
        boolean submitted=s.openSent==ticket;
        s.fallbackHome=new Fallback(CoverHost.outputId(s.app),until,submitted);
        intent.putExtra(CoverExtension.Startup.ORIGIN,s.fallbackHome.origin);
        CoverDiagnostics.info(submitted?"Fallback after unconfirmed open":"Fallback before open");
    }
    enum Route { MANUAL, COMPATIBILITY, PRESENT, STOP }
    static Route route(HomeActivity a){
        String origin=a.coverStartup.fallback;
        if(origin==null)return Route.MANUAL;
        CoverSession s=instance;
        Fallback f=s==null?null:s.fallbackHome;
        if(f==null || !origin.equals(f.origin) || SystemClock.elapsedRealtime()>f.until
                || s.starting || s.current>1 || !s.interactive() || s.on(0)
                || !s.allowed(f.output) || blocksHome(f.output))return Route.STOP;
        return f.take(COMPATIBILITY_RETRY)?Route.COMPATIBILITY:Route.PRESENT;
    }
    // Short power losses create a new logical display. Keep no package names
    // or display identifiers in storage. A token never grants a key dispatch.
    private String token="",resume="";
    private long resumeUntil;
    private int resumeAttempts;
    // Move the receipt out of the wait slot while checking it. Only a real
    // loss can recycle an issued open, never a lost or delayed response.
    private static final class Restore {
        final long ticket,expires;
        final String match;
        final int attempts;
        volatile boolean issued,rejected;
        Restore(long ticket,String match,long expires,int attempts){
            this.ticket=ticket;this.match=match;this.expires=expires;this.attempts=attempts;
        }
    }
    private volatile Restore restoring;
    static final String REQUEST="local.yueban.android.cover.REQUEST";
    private final CoverWake wake=new CoverWake();
    private String sinkDigest="";
    private int homeTask=-1;
    private java.lang.ref.WeakReference<HomeActivity> homeOwner=new java.lang.ref.WeakReference<>(null);
    // A pause alone has no effect on wake.pending(), control or app launches.
    // cancel() revokes the association with this serial, sink and controller.
    private int pausedTask=-1;
    private long pausedAt;
    private final Runnable expirePause=()->{pausedTask=-1;pausedAt=0;};
    private String pendingHome="";
    private boolean awaitingReceipt;
    private final Runnable verifyHome=()->{
        if(instance==this && panel!=null && !pendingHome.isEmpty() && exactHome(homeOwner.get(),homeTask)
                && controls(panel,current) && interactive())CoverHost.verifyReturnedHome(panel);
    };
    private volatile boolean waking;
    // The same physical sink returned after 81.399 s on a folded 731N.
    // Keep only the digest while waiting. Never hold state 4 over a disconnect.
    static final long RECONNECT_WAIT=120_000;
    private static final long GRACE=8000;

    // Main-thread callbacks only. Home may already be resumed before the fold,
    // or a player can return to a new Home task. Never inspect a stopped window.
    private static boolean exactHome(HomeActivity a,int task){
        return a!=null && task>0 && a.getClass()==HomeActivity.class && a.getTaskId()==task
                && !a.isInMultiWindowMode() && !a.isChangingConfigurations() && a.projected==null
                && !a.isDestroyed() && !a.isFinishing() && ScreenRoute.target(a)==Display.DEFAULT_DISPLAY;
    }
    private void clearHomeCandidate(){
        main.removeCallbacks(expirePause);
        expirePause.run();
        pendingHome="";
        main.removeCallbacks(verifyHome);
    }
    static void homeResumed(HomeActivity a){
        CoverSession s=instance;
        if(s==null || a.getClass()!=HomeActivity.class || ScreenRoute.target(a)!=Display.DEFAULT_DISPLAY)return;
        s.clearHomeCandidate();
        s.homeOwner=new java.lang.ref.WeakReference<>(a);
        s.homeTask=exactHome(a,a.getTaskId())?a.getTaskId():-1;
        if(s.wake.pending() && !s.wake.sameHome(s.homeTask))s.wake.clear();
        if(s.panel==null || s.current<=1 || s.token.isEmpty() || s.sinkDigest.isEmpty())return;
        // Suppress the old player receipt immediately. This digest is *only*
        // accepted by the additional, exact-Home branch of the precheck.
        s.awaitingReceipt=true;
        s.requestHomeCheck();
    }
    private void requestHomeCheck(){
        if(!awaitingReceipt || homeTask<=0 || panel==null || !interactive() || !controls(panel,current))return;
        if(pendingHome.isEmpty())pendingHome=BindingStatusAccess.digest(("cover-home "+sinkDigest
                +" local.yueban.android:t"+homeTask+"}\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if(!main.hasCallbacks(verifyHome))main.post(verifyHome);
    }
    static void homeFocused(HomeActivity a){
        CoverSession s=instance;
        if(s!=null && s.homeOwner.get()==a)s.requestHomeCheck();
    }
    static void leavingHome(HomeActivity a){
        CoverSession s=instance;
        if(s==null || s.homeOwner.get()!=a)return;
        s.clearHomeCandidate();
        s.homeTask=-1;
        s.wake.clear();
    }
    static void homePaused(HomeActivity a){
        CoverSession s=instance;
        if(s==null || s.homeTask<=0 || s.homeOwner.get()!=a)return;
        s.clearHomeCandidate();
        if(!s.releaseIfSleeping() && s.interactive() && s.current>1 && s.panel!=null
                && !s.panel.isFinishing() && !s.sinkDigest.isEmpty() && s.allowed(s.current)
                && exactHome(a,s.homeTask)){
            s.pausedTask=s.homeTask;
            s.pausedAt=SystemClock.elapsedRealtime();
            s.main.postDelayed(s.expirePause,CoverWake.OFF_DELAY);
        }
        s.homeTask=-1;
    }
    private int sleepTask(long now){
        if(homeTask>0)return exactHome(homeOwner.get(),homeTask)?homeTask:-1;
        return now>=pausedAt && now-pausedAt<CoverWake.OFF_DELAY?pausedTask:-1;
    }
    private boolean interactive(){
        PowerManager power=app.getSystemService(PowerManager.class);
        return power!=null && power.isInteractive();
    }
    private boolean releaseIfSleeping(){
        if(current<=1 || panel==null || panel.isFinishing())return false;
        PowerManager power=app.getSystemService(PowerManager.class);
        if(power==null)return false;
        boolean awake=power.isInteractive();
        if(awake || CoverHost.outputId(app)!=current)return false;
        // Before the restored window is confirmed, a lifecycle stop cannot
        // turn a submitted reconnect into a second Home wake request.
        if(reopening!=null || mounting==serial){cancel();return true;}
        if(restoring!=null)return pauseRestore();
        if(CoverExtension.enabled(app)){
            // Even an ineligible task must not become a fresh fold as the
            // cover turns off ahead of the inner display during system sleep.
            dismissal.ended(current);
            long now=SystemClock.elapsedRealtime();
            if(allowed(current))wake.stopping(homeTask>0?now:pausedAt,current,sinkDigest,sleepTask(now),awake);
        }
        cancel();
        return true;
    }
    static boolean failedMount(int output){
        CoverSession s=instance;
        return s!=null && s.dismissal.failedMount && s.dismissal.blocks(output);
    }
    static boolean blocksHome(int output){
        CoverSession s=instance;
        return s!=null && (s.dismissal.blocks(output) || s.wake.pending() || !s.resume.isEmpty());
    }
    static void lostDefault(HomeActivity home,int id){
        CoverSession s=instance;
        if(s==null || s.current>1 || s.waking || s.manualHome!=null)return;
        if(s.earlyWire!=null && s.earlyWire.output==id)s.forgetWire();
        if(s.armed==id && (!s.starting || s.waitingHome==home))s.cancel();
    }
    static boolean deferHome(HomeActivity a){
        CoverSession s=instance;
        if(s==null)return false;
        int id=CoverHost.outputId(a);
        if(s.current>1 || s.waking || blocksHome(id))return true;
        if(!s.concurrentHome())return false; // existing non-default or pre-v2 compatibility
        if(id!=s.armed || (s.attempted && !s.starting))return true;
        s.waitingHome=a;
        s.schedule(0);
        return true;
    }
    // An explicit retry from the fallback cover UI follows the same guarded
    // handoff as opening Yueban on the cover. Leave an ineligible UI intact.
    static boolean retry(HomeActivity a){
        CoverSession s=instance;
        if(s==null || s.starting || s.current>1 || !CoverHost.showing()
                || a.isFinishing() || a.isDestroyed() || !a.isTaskRoot()
                || ScreenRoute.target(a)!=1 || s.on(0) || CoverExtension.panel(a)==null
                || CoverExtension.locked(a))return false;
        int id=CoverHost.attachedOutput(a);
        if(!s.allowed(id) || DisplaySession.blocked(a,id))return false;
        CoverHost.leaving(a);
        a.coverStartup.fallback=null;
        a.coverStartup.retry();
        s.beginManual(a,id,Origin.RETRY);
        return true;
    }
    static DisplaySession.Reopen icon(HomeActivity a){
        return DisplaySession.icon(a.getTaskId(),SystemClock.elapsedRealtime()+GRACE);
    }
    private boolean eligible(HomeActivity a,int id,DisplaySession.Reopen pass){
        return dismissal.stamp==pass.exit && dismissal.blocks(id)
                && !mirroring() && !waking && panel==null && restoring==null
                && !awaitingReceipt && !wake.pending() && resume.isEmpty()
                && a!=null && !a.isFinishing() && !a.isDestroyed() && a.hasWindowFocus()
                && a.isTaskRoot() && a.getTaskId()==pass.task && ScreenRoute.target(a)==CoverExtension.COVER
                && !CoverHost.showing() && !CoverExtension.locked(a) && interactive()
                && !on(Display.DEFAULT_DISPLAY) && coverReady() && allowed(id);
    }
    static boolean manual(HomeActivity a,DisplaySession.Reopen pass){
        if(pass==null)return manual(a);
        CoverSession s=instance;
        int id=CoverHost.outputId(a);
        if(s==null || !s.eligible(a,id,pass) || !pass.check(a,id,false)){
            pass.reject();return false;
        }
        return s.begin(id,"",0,0,Origin.MANUAL,pass,a);
    }
    static boolean manual(HomeActivity a){
        CoverSession s=instance;
        if(s==null || !CoverExtension.enabled(a) || CoverExtension.panel(a)==null || ScreenRoute.target(a)!=1)return false;
        s.wake.clear();
        if(s.waking)s.cancel();
        if(s.current>1 || (s.manualHome==a && s.starting))return true;
        if(s.starting && s.armed>1 && s.allowed(s.armed)){
            // Don't open a Presentation on top of a pending automatic handoff.
            return true;
        }
        if(s.on(0) || s.starting){
            CoverDiagnostics.observed("小屏直启  "+(s.starting?"已有启动流程":"逻辑主屏仍为 ON"));
            return false;
        }
        int id=CoverHost.outputId(a);
        if(DisplaySession.blocked(a,id) || failedMount(id))return false;
        if(!s.allowed(id)){
            CoverDiagnostics.observed("小屏直启  "+(id<=1?"未找到现行逻辑支持的有线输出":"有线目标或并发桌面条件未通过"));
            return false;
        }
        s.beginManual(a,id,Origin.MANUAL);
        return true;
    }
    private void beginManual(HomeActivity a,int id,Origin origin){
        wake.clear();
        dismissal.clear();
        forgetResume();
        manualHome=a;
        armed=id;
        deadline=SystemClock.elapsedRealtime()+GRACE;
        begin(id,"",0,0,origin);
    }

    private void forgetResume(){resume="";resumeUntil=0;resumeAttempts=0;}
    private void returnReceipt(boolean lost){
        Restore r=restoring;
        if(r!=null && r.ticket==serial && !r.rejected && (lost || !r.issued)
                && SystemClock.elapsedRealtime()<r.expires && !(interactive() && on(0) && !on(1))
                && concurrentHome()){
            resume=r.match;
            resumeUntil=r.expires;
            resumeAttempts=r.attempts;
        }
    }
    // Called only on main. Don't act on display IDs from a previous request.
    private boolean pauseRestore(){
        if(restoring==null)return false;
        if(CoverHost.outputId(app)!=armed){
            disconnected();schedule(150);return true;
        }
        if(!interactive() || CoverExtension.locked(app)){
            returnReceipt(false);
            cancel();
            return true;
        }
        return false;
    }
    // Poll only during the short teardown of an interrupted concurrent session.
    // The delayed restore must never inherit the full reconnect window.
    static boolean draining(long left,boolean innerOn,boolean coverOn){
        return left<=RECONNECT_WAIT && left>RECONNECT_WAIT-2500 && innerOn && coverOn;
    }
    static boolean draining(){
        CoverSession s=instance;
        return s!=null && !s.resume.isEmpty() && CoverExtension.enabled(s.app)
            && draining(s.resumeUntil-SystemClock.elapsedRealtime(),s.on(0),s.coverReady());
    }
    private void disconnected(){
        wake.clear();
        if(reopening!=null || mounting==serial){cancel();return;}
        String match=awaitingReceipt?(exactHome(homeOwner.get(),homeTask)?pendingHome:""):token;
        if(restoring!=null)returnReceipt(true);
        else if(panel!=null && !panel.isFinishing() && current>1 && !match.isEmpty() && interactive()
                && coverReady() && !CoverExtension.locked(app) && CoverExtension.enabled(app)){
            resumeAttempts=0;
            resume=match;
            resumeUntil=SystemClock.elapsedRealtime()+RECONNECT_WAIT;
            CoverDiagnostics.info("HDMI interrupted, released pending same-task check");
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
        if(BuildConfig.COEXIST_TEST || Build.VERSION.SDK_INT<30)return;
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
    // Only a successful, package-checked foreground probe may move the resume
    // marker. The original physical display digest stays fixed for this lease.
    static long receiptLease(int id){
        CoverSession s=instance;
        return s!=null && id>1 && s.current==id && s.panel!=null && !s.sinkDigest.isEmpty()
                ?s.serial:-1;
    }
    static String resumeDigest(String sink,String pkg,String task){
        if(sink==null || !sink.matches("[0-9a-f]{64}") || task==null || !task.matches("t[1-9][0-9]{0,9}[}]")
                || (pkg!=null && !CoverTarget.application(pkg)))return "";
        String name=pkg==null?"local.yueban.android":pkg;
        return BindingStatusAccess.digest(("cover-task "+sink+" "+name+":"+task+"\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    static void rememberForeground(long lease,int id,String pkg,String task){
        CoverSession s=instance;
        if(lease<0 || s==null || lease!=s.serial || s.current!=id || s.panel==null
                || !controls(s.panel,id) || !s.interactive() || s.token.isEmpty())return;
        String refreshed=resumeDigest(s.sinkDigest,pkg,task);
        if(refreshed.isEmpty())return;
        if(!s.pendingHome.isEmpty() && (pkg!=null || !task.equals("t"+s.homeTask+"}")
                || !exactHome(s.homeOwner.get(),s.homeTask)))return;
        if(pkg!=null)s.homeTask=-1;
        // A late probe of the very Home that just paused cannot revoke a
        // still eligible OFF association or revive a pending cable match.
        else if(s.pausedTask>0 || (s.awaitingReceipt && s.homeTask<=0))return;
        s.clearHomeCandidate();
        s.awaitingReceipt=false;
        s.token=refreshed;
    }
    static boolean mirroring(){
        CoverSession s=instance;
        return s!=null && (s.starting || s.current>1);
    }
    static boolean controls(Activity owner,int id){
        CoverSession s=instance;
        return s!=null && owner!=null && s.panel==owner && controlsOutput(id)
                && !owner.isFinishing() && !owner.isDestroyed() && ScreenRoute.target(owner)==1;
    }
    static long controlLease(Activity owner,int id){
        CoverSession s=instance;
        return s!=null && s.panel==owner && s.current==id ? s.serial:-1;
    }
    static void discardKeys(Activity owner){
        CoverSession s=instance;
        if(s!=null && s.panel==owner)s.queuedKeys++;
    }
    // Recheck the lease on a worker without retaining or reading an Activity.
    static boolean controlsOutput(int id){
        CoverSession s=instance;
        return s!=null && id>1 && s.current==id && s.panel!=null && s.allowed(id)
                && s.interactive() && !CoverExtension.locked(s.app) && s.on(0) && s.coverReady()
                && (s.routeGeneration==0 || DisplaySession.sameConnection(s.routeGeneration));
    }
    static long outputLease(int id){
        CoverSession s=instance;
        return s!=null && s.panel!=null && s.current==id ? s.serial:-1;
    }
    static boolean controlsOutput(int id,long lease){
        CoverSession s=instance;
        return s!=null && lease>=0 && controlsOutput(id) && s.serial==lease;
    }
    // An ON display 1 can also be an external screen. Keep raw power checks for
    // unfold/sleep detection, but require a usable cover before acting on it.
    private boolean coverReady(){return CoverExtension.panel(app)!=null;}
    private boolean on(int id){
        Display d=displays.getDisplay(id);
        return d!=null && d.isValid() && d.getState()==Display.STATE_ON;
    }
    private boolean concurrentHome(){
        if(!CoverExtension.enabled(app) || !SamsungCoverCapabilities.protocol(app))return false;
        PackageInfo p=CoverExtension.installed(app);
        if(!CoverHost.hasLayout(p) || p.applicationInfo.metaData.getInt(CoverV2.UI)!=2)return false;
        return CoverExtension.defaultHome(app);
    }
    private boolean allowed(int id){return SamsungCoverCapabilities.output(app,id) && concurrentHome();}
    private void schedule(long delay){
        if(!main.hasCallbacks(check) || delay==0){main.removeCallbacks(check);main.postDelayed(check,delay);}
    }
    // Remember the unfolded posture before the display debounce. The cover can
    // already be on when check() runs. This observation never starts a task.
    private void observeWiredWhileOpen(int id){
        if(id<=1 || id==armed || starting || current>1 || dismissal.blocks(id)
                || wake.pending() || !resume.isEmpty() || !on(0) || on(1)
                || !interactive() || !CoverExtension.enabled(app) || CoverHost.outputId(app)!=id)return;
        armed=id;
        wire.changed(displays.getDisplay(id));
        deadline=0;
        attempted=false;
    }
    // A partial ADDED is evidence only of the open posture. Its object identifies this
    // insertion. A CHANGED event after folding must never create such evidence.
    private void forgetWire(){
        if(earlyWire!=null){main.removeCallbacks(verifyWire);earlyWire=null;}
    }
    private void noticeWire(int id){
        if(id<=1 || armed>1 || starting || current>1 || wake.pending() || !resume.isEmpty()
                || dismissal.blocks(id) || !on(0) || on(1) || !interactive() || !concurrentHome())return;
        Display d=displays.getDisplay(id);
        if(!DeviceCapabilities.coverWireHint(d) || (d.getFlags()&Display.FLAG_PRESENTATION)!=0)return;
        forgetWire();
        earlyWire=new CoverWire.Observation(d,SystemClock.elapsedRealtime());
        if(!earlyWire.valid(displays,SystemClock.elapsedRealtime())){forgetWire();return;}
        for(int delay:new int[]{140,400,800,1000})main.postDelayed(verifyWire,delay);
    }
    private void checkWire(){
        if(earlyWire==null)return;
        int id=earlyWire.output;
        long now=SystemClock.elapsedRealtime();
        if(armed>1 || starting || current>1 || wake.pending() || !resume.isEmpty()
                || dismissal.blocks(id) || !concurrentHome() || !earlyWire.valid(displays,now)){
            forgetWire();return;
        }
        if(CoverHost.outputId(app)==id && DeviceCapabilities.wiredMirror(displays.getDisplay(id))){
            forgetWire();
            wire.changed(displays.getDisplay(id));
            armed=id;deadline=0;attempted=false;
            schedule(0);
        }else if(now>=earlyWire.until)forgetWire();
    }
    static int handoffOutput(HomeActivity a){
        int id=CoverHost.outputId(a);
        CoverSession s=instance;
        if(id<=1 && s!=null && s.earlyWire!=null
                && s.earlyWire.valid(s.displays,SystemClock.elapsedRealtime()))return s.earlyWire.output;
        return id;
    }
    static boolean observing(int id){
        CoverSession s=instance;
        return s!=null && s.earlyWire!=null && s.earlyWire.output==id
                && s.earlyWire.valid(s.displays,SystemClock.elapsedRealtime());
    }
    private void discardHandoff(int id){
        HomeActivity h=handoffHome==null?null:handoffHome.get();
        if(h!=null && h.coverHandoff.owns(id)){h.coverHandoff.cancel();handoffHome=null;}
    }
    private boolean replaced(int id){
        if(id<=1 || (id!=armed && id!=current && !wake.owns(id)
                && (fallbackHome==null || id!=fallbackHome.output))
                || !wire.changed(displays.getDisplay(id)))return false;
        replacedOutput(id);
        return true;
    }
    private void replacedOutput(int id){
        forgetWire();discardHandoff(id);wake.clear();forgetResume();cancel();
    }
    static void replacedOutput(Activity owner,int id){
        CoverSession s=instance;
        if(s!=null && s.panel==owner && s.current==id && id>1)s.replacedOutput(id);
    }
    public void onDisplayChanged(int id){
        // Some sinks receive their public presentation flag after ADDED.
        if(id>1 && (id==current || id==armed) && CoverHost.outputId(app)!=id){
            onDisplayRemoved(id);
            return;
        }
        if(replaced(id)){schedule(0);return;}
        checkWire();
        observeWiredWhileOpen(id);
        if(id==0 || id==1)schedule(on(0)&&!on(1)?0:140);
        else if(id==current || id==armed)schedule(140);
    }
    public void onDisplayAdded(int id){
        if(replaced(id)){schedule(0);return;}
        checkWire();
        observeWiredWhileOpen(id);
        if(earlyWire==null)noticeWire(id);
        schedule(200);
    }
    public void onDisplayRemoved(int id){
        if(fallbackHome!=null && (id<=1 || fallbackHome.output==id))fallbackHome=null;
        if(id<=1 || (earlyWire!=null && earlyWire.output==id))forgetWire();
        if(id>1)discardHandoff(id);
        if(id==armed || id==current || wake.owns(id))wire.clear();
        if(id==0 || id==1 || wake.owns(id))wake.clear();
        if(id==1){forgetResume();cancel();}
        else if(id==current || (id==armed && restoring!=null))disconnected();
        else if(id==armed)cancel();
        schedule(150);
    }
    private void cancel(){
        fallbackHome=null;
        // A stopped remote can put display 0 to sleep just after the cover
        // dialog disappears. Its old Home pause must not start another Home
        // on display 1 and replace the source. A real unplug keeps its token.
        if(panel!=null && current>1 && resume.isEmpty() && on(1)
                && CoverExtension.enabled(app) && CoverHost.outputId(app)==current)
            dismissal.ended(current);
        if(mounting==serial && DisplaySession.sameConnection(routeGeneration)){
            dismissal.ended(current);
            dismissal.failedMount=true;
        }
        mounting=-1;
        if(waking)dismissal.ended(armed);
        restoring=null;
        clearHomeCandidate();
        awaitingReceipt=false;
        if(starting || current>1)CoverDiagnostics.step(serial,Step.INTERRUPTED);
        serial++;
        if(reopening!=null){reopening.reject();reopening=null;}
        starting=waking=false;manualHome=waitingHome=null;token=sinkDigest="";armed=-1;deadline=0;attempted=false;
        CoverRemoteActivity old=panel;panel=null;
        if(current>1){current=-1;app.refreshWired();CoverDiagnostics.info("Concurrent mirror released");}
        if(old!=null && !old.isFinishing())old.finishAndRemoveTask();
    }
    static boolean eligible(int armed,int sink,boolean innerOff,boolean coverOn,boolean unlocked,
                            boolean attempted,long remaining){
        return armed>1 && armed==sink && innerOff && coverOn && unlocked && !attempted && remaining>0;
    }
    private void check(){
        if(!CoverExtension.enabled(app) || !SamsungCoverCapabilities.protocol(app)){
            forgetWire();wake.clear();forgetResume();cancel();dismissal.clear();return;
        }
        checkWire();
        int id=CoverHost.outputId(app);
        if(replaced(id))return;
        if(wake.pending() && !allowed(id))wake.clear();
        if(wake.pending()){
            long now=SystemClock.elapsedRealtime();
            Display inner=displays.getDisplay(0);
            Pending next=wake.check(now,id,interactive(),inner!=null && inner.getState()==Display.STATE_OFF,
                    CoverExtension.panel(app)!=null,!CoverExtension.locked(app));
            if(next==Pending.WAIT){
                // Wait for screen/unlock broadcasts, without polling a sleeping device.
                if(wake.awaitingPower())schedule(120);
                else if(interactive())schedule(400);
                return;
            }
            if(next==Pending.START){
                long remaining=wake.remaining(now);
                String match=wake.take();
                if(!allowed(id) || CoverHost.showing() || !CoverWake.valid(match))return;
                dismissal.clear();
                armed=id;
                deadline=now+Math.min(remaining,GRACE);
                CoverDiagnostics.info("Checking Home after screen on, output="+id);
                begin(id,match);
                return;
            }
        }
        if(!dismissal.blocks(id) || interactive())dismissal.observe(id,on(0),on(1));
        if(reopening!=null){
            // Only monitor this request, never enter wake, resume or fold from it.
            if(!validReopen(serial,id) || dismissal.stamp!=reopening.exit || !allowed(id)
                    || !coverReady() || CoverExtension.locked(app) || !interactive()
                    || (starting && CoverHost.showing()) || (active() && !on(Display.DEFAULT_DISPLAY)))cancel();
            else if(active())schedule(1200);
            return;
        }
        if(dismissal.blocks(id))return;
        if(pauseRestore())return;
        if(current>1 && id!=current)disconnected();
        if(!resume.isEmpty()){
            long left=resumeUntil-SystemClock.elapsedRealtime();
            // During power-off the cover can go dark before the inner panel.
            // Check for a real unfold again when the device becomes interactive.
            boolean awake=interactive();
            Pending next=concurrentHome()?reconnect(resume,left,id,awake && on(0),coverReady(),
                    awake && !CoverExtension.locked(app)):Pending.DROP;
            if(next==Pending.DROP){CoverDiagnostics.info("Ended HDMI wait");forgetResume();}
            else if(next==Pending.WAIT){if(interactive())schedule(500);return;}
            else{
                // A saved key can outlive the Wi-Fi service. Do not consume the
                // original session while Android reports the service as off.
                if(!DisplayHelper.ready() && !SharedHdmiPairing.wirelessEnabled(app)){
                    schedule(500);return;
                }
                String match=resume;
                long expires=resumeUntil;
                int attempts=resumeAttempts;
                forgetResume();
                if(!allowed(id) || CoverHost.showing())return;
                armed=id;
                deadline=Math.min(expires,SystemClock.elapsedRealtime()+GRACE);
                CoverDiagnostics.info("Checking reconnected output="+id);
                begin(id,match,expires,attempts);
                return;
            }
        }
        if(id<2){if(earlyWire==null)cancel();return;}
        if(releaseIfSleeping())return;
        // The last display callback on unfold can also be the one that ends
        // the old session. Arm here, without relying on another notification.
        if(on(0) && !on(1)){
            if(current>1 || starting)cancel();
            wire.changed(displays.getDisplay(id));
            armed=id;deadline=0;attempted=false;return;
        }
        if(current>1){
            if(!allowed(current)||!on(0)||!coverReady()||CoverExtension.locked(app))cancel();
            else schedule(1200);
            return;
        }
        if(starting){
            if(id!=armed || !coverReady() || CoverExtension.locked(app) || CoverHost.showing())cancel();
            return;
        }
        Display inner=displays.getDisplay(0);
        if(id!=armed || attempted || inner==null || inner.getState()!=Display.STATE_OFF)return;
        long now=SystemClock.elapsedRealtime();
        if(deadline==0)deadline=now+45000;
        if(deadline<=now)return;
        // Wait for SCREEN_ON when the panel state leads the power broadcast.
        if(!interactive())return;
        boolean ready=coverReady();
        if(!eligible(armed,id,true,ready,!CoverExtension.locked(app),attempted,deadline-now)){
            // A slow panel may become ON without a second display callback.
            // Keep the original bounded recheck for sleep/unlock, never wait on a missing panel.
            Display cover=displays.getDisplay(CoverExtension.COVER);
            if(ready || (cover!=null && cover.isValid() && cover.getState()!=Display.STATE_ON))schedule(500);
            return;
        }
        if(CoverHost.showing() || !allowed(id))return;
        // One request for this unlock. Only the request itself may wait for
        // the old lock or SubHome focus, never relaunch after a user exit.
        begin(id,"");
    }
    private void begin(int id,String match){
        begin(id,match,0,0,CoverWake.valid(match)?Origin.WAKE:Origin.FOLD);
    }
    static boolean retryBeforeWake(boolean pending,int attempts,long remaining){
        return pending && attempts<2 && remaining>1500 && remaining<=RECONNECT_WAIT;
    }
    private void begin(int id,String match,long expires,int attempts){
        begin(id,match,expires,attempts,Origin.RECONNECT);
    }
    private void begin(int id,String match,long expires,int attempts,Origin origin){
        begin(id,match,expires,attempts,origin,null,null);
    }
    private boolean begin(int id,String match,long expires,int attempts,Origin origin,
                          DisplaySession.Reopen pass,HomeActivity owner){
        if(pass==null){
            if(DisplaySession.blocked(app,id)){cancel();return false;}
        }else if(!eligible(owner,id,pass) || !pass.check(app,id,true)){
            pass.reject();return false;
        }
        long generation=DisplaySession.connection(app);
        if(pass!=null && !pass.matchesRequest(generation,id))return false;
        if(pass!=null){
            manualHome=owner;
            armed=id;
            deadline=pass.until;
        }
        routeGeneration=generation;
        forgetWire();
        wire.changed(displays.getDisplay(id));
        boolean manual=manualHome!=null;
        waking=CoverWake.valid(match);
        starting=attempted=true;
        long ticket=++serial;
        if(pass!=null){
            if(!pass.bind(generation,id,ticket)){cancel();return false;}
            reopening=pass;
        }
        CoverDiagnostics.begin(app,ticket,id,origin);
        restoring=expires>0?new Restore(ticket,match,expires,attempts):null;
        long until=deadline;
        io.execute(()->{
            String answer="";
            boolean[] pending={!manual && !match.isEmpty() && !CoverWake.valid(match)};
            try{answer=operation(ticket,id,0,until,manual,match,pending);}
            catch(Exception | LinkageError e){
                CoverDiagnostics.entry(ticket,"并发请求异常（"+e.getClass().getSimpleName()+"）");
                CoverDiagnostics.warn("Concurrent mirror unavailable: "+e.getClass().getSimpleName());
            }
            // The local discovery/connection may have timed out. Never retry
            // an open request, even when it lost its response after waking.
            if("".equals(answer) && retryBeforeWake(pending[0],attempts,expires-SystemClock.elapsedRealtime())){
                main.postDelayed(()->{
                    if(ticket!=serial || pauseRestore())return;
                    if(id!=armed || !live(ticket,id,0,expires) || CoverHost.showing()){
                        cancel();return;
                    }
                    deadline=Math.min(expires,SystemClock.elapsedRealtime()+GRACE);
                    CoverDiagnostics.info("Rechecking mirror before wake, output="+id);
                    CoverDiagnostics.step(ticket,Step.RETRY);
                    begin(id,match,expires,attempts+1);
                },1500);
                return;
            }
            String ready=answer;
            main.post(()->start(ticket,id,ready,0));
        });
        return true;
    }
    private boolean validReopen(long ticket,int id){
        DisplaySession.Reopen pass=reopening;
        return pass==null || pass.live(routeGeneration,id,ticket);
    }
    private void start(long ticket,int id,String answer,int wait){
        if(ticket!=serial || pauseRestore())return;
        if(routeGeneration!=0 && routeGeneration!=DisplaySession.connection(app)){cancel();return;}
        boolean ok=answer!=null && answer.matches("OK( [0-9a-f]{64}){0,2}");
        if(ok && validReopen(ticket,id) && (!on(1)||!on(0)) && wait<12){
            main.postDelayed(()->start(ticket,id,answer,wait+1),160);return;
        }
        if(!ok || !validReopen(ticket,id) || id!=armed || !allowed(id) || CoverHost.showing() || !on(0)||!coverReady()||CoverExtension.locked(app)
                || !interactive() || ((waking || restoring!=null) && SystemClock.elapsedRealtime()>=deadline)){
            HomeActivity manual=manualHome,home=waitingHome;
            if(openSent==ticket){
                DisplaySession.uncertain(app,id);
                CoverDiagnostics.entry(ticket,ok?"并发启动有回执，窗口未就绪":"已调用并发启动，未收到有效回执");
            }
            boolean fallback=reopening==null && !waking && restoring==null && interactive() && !ok && id==armed && allowed(id) && !CoverHost.showing()
                    && !on(0) && coverReady() && !CoverExtension.locked(app);
            CoverDiagnostics.step(ticket,ok?Step.STALE:fallback?Step.FALLBACK:Step.MISSED);
            cancel();schedule(0);
            boolean local=manual!=null && !manual.isFinishing() && !manual.isDestroyed()
                    && ScreenRoute.target(manual)==1;
            if(local && !ok && manual.coverStartup.fallback==null && !PhoneRemoteInput.coverReady(id)){
                manual.coverStartup.preserved=DisplaySession.connection(app);
                CoverDiagnostics.info("并发来源未就绪，保留本机桌面和可能的系统镜像");
                if(manual.hasWindowFocus())manual.scheduleOutputRefresh();
            }else if(fallback && local && manual.hasWindowFocus()){
                CoverDiagnostics.info("Keeping presentation fallback");
                CoverExtension.launch(manual);
            }else if(fallback && manual!=null && manual.isFinishing()){
                CoverExtension.toast(app,"未能恢复双屏，请从小副屏重新打开悦伴");
            }else if(fallback && manual==null){
                if(home==null && handoffHome!=null){
                    HomeActivity pending=handoffHome.get();
                    if(pending!=null && pending.coverHandoff.pending(SystemClock.elapsedRealtime()))home=pending;
                }
                if(home!=null && home.coverHandoff.owns(id))
                    CoverExtension.openCoverHome(home,ticket);
            }
            return;
        }
        String[] receipt=answer.split(" ");
        token=receipt.length>1?receipt[1]:"";
        sinkDigest=receipt.length>2?receipt[2]:"";
        waitingHome=null;
        // No interval in which a background request can see neither state.
        current=id;starting=waking=false;app.refreshWired();
        try{
            Intent i=new Intent(app,CoverRemoteActivity.class).putExtra(REQUEST,ticket)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                            |Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            app.startActivity(i,ActivityOptions.makeBasic().setLaunchDisplayId(1).toBundle());
            CoverDiagnostics.step(ticket,Step.REQUESTED);
            CoverDiagnostics.info("Requested concurrent remote, output="+id);
            main.postDelayed(()->{
                if(ticket==serial && (panel==null || restoring!=null) && !pauseRestore())cancel();
            },4000);
            schedule(900);
        }catch(RuntimeException denied){
            CoverDiagnostics.step(ticket,Step.DENIED);
            cancel();CoverDiagnostics.warn("Concurrent cover not permitted");
        }
    }
    static boolean attach(CoverRemoteActivity a){
        CoverSession s=instance;
        if(s==null || s.panel!=null || a.getIntent()==null || a.getIntent().getLongExtra(REQUEST,-1)!=s.serial
                || !s.validReopen(s.serial,s.current)
                || !s.interactive() || (s.restoring!=null && SystemClock.elapsedRealtime()>=s.deadline)
                || ScreenRoute.target(a)!=1 || !s.allowed(s.current)
                || !s.on(0) || !s.coverReady() || CoverExtension.locked(a))return false;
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
    // The Activity alone is not proof that its dialog reached display 1.
    static boolean panelReady(CoverRemoteActivity a){
        CoverSession s=instance;
        if(s==null || s.panel!=a || !controls(a,s.current) || !s.interactive())return false;
        if(s.restoring!=null){
            if(s.restoring.ticket!=s.serial || SystemClock.elapsedRealtime()>=s.deadline)return false;
            s.restoring=null;
        }
        DisplaySession.Reopen pass=s.reopening;
        long receipt=pass==null || a.getIntent()==null ? -1:a.getIntent().getLongExtra(REQUEST,-1);
        CoverDiagnostics.step(s.serial,Step.ATTACHED);
        if(pass!=null){
            if(s.reopening!=pass || s.panel!=a || receipt!=s.serial || !pass.live(s.routeGeneration,s.current,receipt)
                    || !pass.commit(s.routeGeneration,s.current,receipt,s.dismissal.stamp)){
                pass.reject();
                return false;
            }
            s.dismissal.clear();
            s.mounting=receipt;
            s.reopening=null;
        }
        return true;
    }
    static void mounted(CoverRemoteActivity owner){
        CoverSession s=instance;
        if(s!=null && s.panel==owner && s.mounting==s.serial)s.mounting=-1;
    }
    static void closed(CoverRemoteActivity a){
        closed(a,false);
    }
    static void closed(CoverRemoteActivity a,boolean userExit){
        closed(a,userExit,null);
    }
    static void closed(CoverRemoteActivity a,boolean userExit,DisplaySession.Exit exit){
        CoverSession s=instance;
        if(s!=null && s.panel==a){
            if(userExit){
                s.wake.clear();
                boolean explicit=exit!=null && exit.generation==s.routeGeneration
                        && exit.output==s.current && !s.dismissal.blocks(s.current);
                s.dismissal.userExit(s.current);
                s.forgetResume();
                long closing=s.serial;
                s.cancel();
                if(explicit && s.serial==closing+1 && s.dismissal.blocks(exit.output))
                    s.dismissal.stamp=exit;
                CoverDiagnostics.info("Cover dismissed by user");
            }else if(s.reopening!=null)s.cancel();
            else if(CoverHost.outputId(a)!=s.current)s.disconnected();
            else if(!s.releaseIfSleeping())s.cancel();
        }
    }
    static void key(Activity owner,int id,int action){
        if(!controls(owner,id)||CoverBridge.command(action)==null)return;
        CoverSession s=instance;
        long ticket=s.serial,keys=s.queuedKeys,until=SystemClock.elapsedRealtime()+1800;
        s.io.execute(()->{
            try{if("OK".equals(s.operation(ticket,id,action,until,false,"",null,keys))){
                if(ticket==s.serial && keys==s.queuedKeys)
                    CoverDiagnostics.observed("并发按键  已收到发送回执，实际响应待核对");
                return;
            }}catch(Exception | LinkageError unavailable){}
            s.main.post(()->{if(ticket==s.serial && keys==s.queuedKeys && s.panel==owner){
                CoverDiagnostics.observed("并发按键  未取得有效发送回执");
                CoverHost.unavailable(owner,id);
            }});
        });
    }
    private boolean live(long ticket,int id,int action,long until){
        return ticket==serial && validReopen(ticket,id) && (routeGeneration==0 || DisplaySession.sameConnection(routeGeneration))
                && SystemClock.elapsedRealtime()<until && allowed(id)
                && interactive() && !CoverExtension.locked(app) && coverReady() && (action==0?!on(0):current==id && panel!=null && on(0));
    }
    // On One UI a launcher task on display 1 can migrate to display 0 when
    // concurrent mode starts, replacing the very task we promised to preserve.
    // Release only our own freshly focused cover root after connecting. Then
    // require the same SubHome and task checks as for an automatic fold.
    private boolean launcherStep(long ticket,int id,long until,boolean requestHome)throws Exception{
        FutureTask<Boolean> release=new FutureTask<>(()->{
            HomeActivity a=manualHome;
            if(requestHome){
                // One UI can deliver even an explicit launch to the singleTop
                // cover instance. The watcher only requests this after it has
                // seen SubHome, concurrent mode and the same Samsung Home task.
                if(ticket!=serial || !validReopen(ticket,id) || !starting || armed!=id || SystemClock.elapsedRealtime()>=until
                        || routeGeneration!=DisplaySession.connection(app)
                        || !allowed(id) || !on(0) || !coverReady() || !interactive()
                        || CoverHost.showing() || CoverExtension.locked(app))return false;
                Intent home=innerHome(app);
                ActivityManager manager=app.getSystemService(ActivityManager.class);
                if(manager==null || !manager.isActivityStartAllowedOnDisplay(app,Display.DEFAULT_DISPLAY,home))return false;
                app.startActivity(home,ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
                CoverDiagnostics.info("Requested independent Yueban activity on mirror source");
                return true;
            }
            if(!live(ticket,id,0,until) || a==null || a.isDestroyed() || a.isFinishing()
                    || !a.hasWindowFocus() || ScreenRoute.target(a)!=1 || !a.isTaskRoot())return false;
            DisplaySession.Reopen pass=reopening;
            if(pass!=null && a.getTaskId()!=pass.task)return false;
            a.coverHandoff.cancel();
            a.finish();
            CoverDiagnostics.info("Returning cover launcher to SubHome before mirror");
            return true;
        });
        // When retrying, the dismissed cover dialog can still have focus for
        // a traversal. Wait within the existing timeout, never finish an
        // unfocused launcher or a launcher whose request has been cancelled.
        main.post(new Runnable(){
            public void run(){
                if(release.isDone())return;
                HomeActivity a=manualHome;
                if(!requestHome && ticket==serial && a!=null && !a.isFinishing() && !a.isDestroyed()
                        && !a.hasWindowFocus() && SystemClock.elapsedRealtime()<until){
                    main.postDelayed(this,80);
                }else release.run();
            }
        });
        try{return release.get(1500,TimeUnit.MILLISECONDS);}
        finally{release.cancel(false);}
    }

    static Intent innerHome(Context c){
        return new Intent(c,HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
    }

    // Verify the manual entry before releasing its temporary cover root.
    // A Samsung task may authorize this one handoff, never keys or reconnect.
    // Resize before wake only on confirmed routes. A product-only route
    // needs the authenticated task match and a live window before sizing.
    // Never dispatch a key, restart the task or relax the final WATCH checks.
    private boolean prepare(long ticket,int id,long until,String match,IDisplayHelper helper,
                         WirelessAdbClient.DisplayCommand sh,boolean[] pending){
        boolean matched=false;
        try{
            if(!live(ticket,id,0,until)){
                CoverDiagnostics.entry(ticket,"重接核对前会话已变化或超时");
                return false;
            }
            matched=helper!=null?helper.checkCoverMirror(id,match):probe(id,match,sh);
            if(!matched){
                Restore r=restoring;
                if(r!=null && r.ticket==ticket && live(ticket,id,0,until))r.rejected=true;
                pending[0]=false;
                CoverDiagnostics.entry(ticket,"重接未通过原任务、电视身份或系统状态核对");
                return false;
            }
            return MirrorSettings.beforeWake(app,id,()->live(ticket,id,0,until),(display,mode)->{
                if(!live(ticket,id,0,until))throw new IOException("副屏会话已变化");
                if(helper!=null){
                    if(!helper.prepareCoverCanvas(id,mode.getModeId()))throw new IOException("画布未确认");
                }else WirelessAdbClient.resumeCanvas(app,display,mode,sh,()->live(ticket,id,0,until));
            },helper==null && sh!=null,reason->CoverDiagnostics.entry(ticket,reason));
        }catch(Exception | LinkageError unavailable){
            CoverDiagnostics.entry(ticket,(matched?"重接画布准备异常":"重接原任务核对异常")
                    +"（"+unavailable.getClass().getSimpleName()+"）");
            return false;
        }
    }
    private boolean claimOpen(long ticket,int id,long until,boolean[] pending){
        Restore r=restoring;
        if(r==null || r.ticket!=ticket || r.rejected || r.issued || !live(ticket,id,0,until)){
            CoverDiagnostics.entry(ticket,"重接请求已失效或已提交，停止唤醒");
            return false;
        }
        r.issued=true;
        pending[0]=false;
        return ticket==serial && restoring==r;
    }
    private String operation(long ticket,int id,int action,long until,boolean manual,String match,boolean[] pending)throws Exception{
        return operation(ticket,id,action,until,manual,match,pending,queuedKeys);
    }
    private String operation(long ticket,int id,int action,long until,boolean manual,String match,boolean[] pending,long keys)throws Exception{
        if(!live(ticket,id,action,until) || (action!=0 && keys!=queuedKeys)){
            if(action==0)CoverDiagnostics.entry(ticket,"连接前会话或屏幕条件已变化");
            return "";
        }
        return MirrorSettings.execute(app,(context,client,port)->{
            String[] answer={""};
            boolean reconnect=action==0 && !manual && match!=null && !match.isEmpty() && !CoverWake.valid(match);
            if(port==null){
                // The legacy helper has no read-only manual entry probe.
                if(manual){
                    CoverDiagnostics.entry(ticket,"当前连接方式不支持小屏入口检查");
                    return "";
                }
                DisplayHelper.call(context,h->{
                    if(reconnect){
                        if(!prepare(ticket,id,until,match,h,null,pending) || !claimOpen(ticket,id,until,pending))return "";
                    }
                    if(live(ticket,id,action,until) && (action==0 || keys==queuedKeys)){
                        if(action==0)openSent=ticket;
                        answer[0]=action==0?h.openCoverMirror(id,false,match):h.coverSession(id,action);
                    }
                    return "";
                });
            }else client.runDisplayOperation(port,sh->{
                if(reconnect){
                    if(!prepare(ticket,id,until,match,null,sh,pending) || !claimOpen(ticket,id,until,pending))return;
                }
                String entry=manual?prepareStable(id,sh,()->launcherStep(ticket,id,until,false),
                        reason->CoverDiagnostics.entry(ticket,reason),delay->{
                            if(until-SystemClock.elapsedRealtime()<=delay || !live(ticket,id,action,until))return false;
                            SystemClock.sleep(delay);
                            return live(ticket,id,action,until);
                        }):"keep";
                if(entry.isEmpty()){CoverDiagnostics.info("Cover entry kept pending a usable mirror source");return;}
                if(!live(ticket,id,action,until) || (action!=0 && keys!=queuedKeys)){
                    if(action==0)CoverDiagnostics.entry(ticket,"连接后会话或屏幕条件已变化");
                    return;
                }
                if(action==0){
                    if(!manual && !reconnect && !available(id,sh)){
                        CoverDiagnostics.entry(ticket,"未确认有线屏、解锁及三星并发状态，保留当前窗口");
                        return;
                    }
                    if(!live(ticket,id,action,until))return;
                    checkedProtocol=routeGeneration;
                }
                if(entry.startsWith("samsung ")){
                    openSent=ticket;
                    answer[0]=openFromSamsung(id,Integer.parseInt(entry.substring(8)),sh,
                            ()->launcherStep(ticket,id,until,true));
                    if("".equals(answer[0]))CoverDiagnostics.entry(ticket,"三星桌面交接未取得启动回执");
                }else{
                    int task=entry.startsWith("home ")?Integer.parseInt(entry.substring(5)):0;
                    if(action==0)openSent=ticket;
                    answer[0]=action==0?open(id,false,match,sh,task):command(id,action,sh);
                }
            });
            return answer[0];
        });
    }
}
