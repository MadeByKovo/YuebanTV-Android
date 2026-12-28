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
    private final Dismissal dismissal=new Dismissal();
    static final class Dismissal {
        private int output=Display.INVALID_DISPLAY;
        void ended(int id){output=id;}
        void userExit(int id){ended(id);}
        boolean blocks(int id){return id>1 && output==id;}
        void observe(int id,boolean innerOn,boolean coverOn){
            if(id!=output || (innerOn && !coverOn))clear();
        }
        void clear(){output=Display.INVALID_DISPLAY;}
    }
    private long deadline;
    private CoverRemoteActivity panel;
    private HomeActivity manualHome,waitingHome;
    private volatile long openSent=-1;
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
        Log.i(TAG,submitted?"Fallback after unconfirmed open":"Fallback before open");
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
        if(!s.allowed(id))return false;
        CoverHost.leaving(a);
        a.coverStartup.fallback=null;
        a.coverStartup.retry();
        s.beginManual(a,id);
        return true;
    }
    static boolean manual(HomeActivity a){
        CoverSession s=instance;
        if(s==null || !s.on(1) || ScreenRoute.target(a)!=1)return false;
        s.wake.clear();
        if(s.waking)s.cancel();
        if(s.current>1 || (s.manualHome==a && s.starting))return true;
        if(s.starting && s.armed>1 && s.allowed(s.armed)){
            // Don't open a Presentation on top of a pending automatic handoff.
            if(s.manualHome==null && a.isTaskRoot() && a.hasWindowFocus())a.finish();
            return true;
        }
        if(s.on(0) || s.starting)return false;
        int id=CoverHost.outputId(a);
        if(!s.allowed(id))return false;
        s.beginManual(a,id);
        return true;
    }
    private void beginManual(HomeActivity a,int id){
        wake.clear();
        dismissal.clear();
        forgetResume();
        manualHome=a;
        armed=id;
        deadline=SystemClock.elapsedRealtime()+GRACE;
        begin(id,"");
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
            && draining(s.resumeUntil-SystemClock.elapsedRealtime(),s.on(0),s.on(1));
    }
    private void disconnected(){
        wake.clear();
        String match=awaitingReceipt?(exactHome(homeOwner.get(),homeTask)?pendingHome:""):token;
        if(restoring!=null)returnReceipt(true);
        else if(panel!=null && !panel.isFinishing() && current>1 && !match.isEmpty() && interactive()
                && on(1) && !CoverExtension.locked(app) && CoverExtension.enabled(app)){
            resumeAttempts=0;
            resume=match;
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
        return s!=null && s.panel==owner && id>1 && id==s.current && s.allowed(id)
                && !owner.isFinishing() && !owner.isDestroyed() && ScreenRoute.target(owner)==1
                && s.interactive() && !CoverExtension.locked(owner) && s.on(0) && s.on(1);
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
        return s!=null && id>1 && s.current==id && s.allowed(id) && s.interactive() && s.on(0) && s.on(1);
    }
    private boolean on(int id){
        Display d=displays.getDisplay(id);
        return d!=null && d.isValid() && d.getState()==Display.STATE_ON;
    }
    private boolean concurrentHome(){
        if(!CoverExtension.enabled(app))return false;
        PackageInfo p=CoverExtension.installed(app);
        if(!CoverHost.hasLayout(p) || p.applicationInfo.metaData.getInt(CoverV2.UI)!=2)return false;
        return CoverExtension.defaultHome(app);
    }
    private boolean allowed(int id){return id>1 && CoverHost.outputId(app)==id && concurrentHome();}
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
        if(waking)dismissal.ended(armed);
        restoring=null;
        clearHomeCandidate();
        awaitingReceipt=false;
        serial++;starting=waking=false;manualHome=waitingHome=null;token=sinkDigest="";armed=-1;deadline=0;attempted=false;
        CoverRemoteActivity old=panel;panel=null;
        if(current>1){current=-1;app.refreshWired();Log.i(TAG,"Concurrent mirror released");}
        if(old!=null && !old.isFinishing())old.finishAndRemoveTask();
    }
    static boolean eligible(int armed,int sink,boolean innerOff,boolean coverOn,boolean unlocked,
                            boolean attempted,long remaining){
        return armed>1 && armed==sink && innerOff && coverOn && unlocked && !attempted && remaining>0;
    }
    private void check(){
        if(!CoverExtension.enabled(app)){forgetWire();wake.clear();forgetResume();cancel();dismissal.clear();return;}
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
                Log.i(TAG,"Checking Home after screen on, output="+id);
                begin(id,match);
                return;
            }
        }
        if(!dismissal.blocks(id) || interactive())dismissal.observe(id,on(0),on(1));
        if(dismissal.blocks(id))return;
        if(pauseRestore())return;
        if(current>1 && id!=current)disconnected();
        if(!resume.isEmpty()){
            long left=resumeUntil-SystemClock.elapsedRealtime();
            // During power-off the cover can go dark before the inner panel.
            // Check for a real unfold again when the device becomes interactive.
            boolean awake=interactive();
            Pending next=concurrentHome()?reconnect(resume,left,id,awake && on(0),on(1),
                    awake && !CoverExtension.locked(app)):Pending.DROP;
            if(next==Pending.DROP){Log.i(TAG,"Ended HDMI wait");forgetResume();}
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
                Log.i(TAG,"Checking reconnected output="+id);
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
        // Wait for SCREEN_ON when the panel state leads the power broadcast.
        if(!interactive())return;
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
        forgetWire();
        wire.changed(displays.getDisplay(id));
        boolean manual=manualHome!=null;
        waking=CoverWake.valid(match);
        starting=attempted=true;
        long ticket=++serial;
        restoring=expires>0?new Restore(ticket,match,expires,attempts):null;
        long until=deadline;
        io.execute(()->{
            String answer="";
            boolean[] pending={!manual && !match.isEmpty() && !CoverWake.valid(match)};
            try{answer=operation(ticket,id,0,until,manual,match,pending);}
            catch(Exception | LinkageError e){Log.w(TAG,"Concurrent mirror unavailable: "+e.getClass().getSimpleName());}
            // The local discovery/connection may have timed out. Never retry
            // an open request, even when it lost its response after waking.
            if("".equals(answer) && retryBeforeWake(pending[0],attempts,expires-SystemClock.elapsedRealtime())){
                main.postDelayed(()->{
                    if(ticket!=serial || pauseRestore())return;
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
        if(ticket!=serial || pauseRestore())return;
        boolean ok=answer!=null && answer.matches("OK( [0-9a-f]{64}){0,2}");
        if(ok && (!on(1)||!on(0)) && wait<12){
            main.postDelayed(()->start(ticket,id,answer,wait+1),160);return;
        }
        if(!ok || id!=armed || !allowed(id) || CoverHost.showing() || !on(0)||!on(1)||CoverExtension.locked(app)
                || !interactive() || ((waking || restoring!=null) && SystemClock.elapsedRealtime()>=deadline)){
            HomeActivity manual=manualHome,home=waitingHome;
            boolean fallback=!waking && restoring==null && interactive() && !ok && id==armed && allowed(id) && !CoverHost.showing()
                    && !on(0) && on(1) && !CoverExtension.locked(app);
            cancel();schedule(0);
            if(fallback && manual!=null && !manual.isFinishing() && !manual.isDestroyed()
                    && manual.hasWindowFocus() && ScreenRoute.target(manual)==1){
                Log.i(TAG,"Keeping presentation fallback");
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
            Log.i(TAG,"Requested concurrent remote, output="+id);
            main.postDelayed(()->{
                if(ticket==serial && (panel==null || restoring!=null) && !pauseRestore())cancel();
            },4000);
            schedule(900);
        }catch(RuntimeException denied){cancel();Log.w(TAG,"Concurrent cover not permitted");}
    }
    static boolean attach(CoverRemoteActivity a){
        CoverSession s=instance;
        if(s==null || s.panel!=null || a.getIntent()==null || a.getIntent().getLongExtra(REQUEST,-1)!=s.serial
                || !s.interactive() || (s.restoring!=null && SystemClock.elapsedRealtime()>=s.deadline)
                || ScreenRoute.target(a)!=1 || !s.allowed(s.current)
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
    // The Activity alone is not proof that its dialog reached display 1.
    static boolean panelReady(CoverRemoteActivity a){
        CoverSession s=instance;
        if(s==null || s.panel!=a || !controls(a,s.current) || !s.interactive())return false;
        if(s.restoring!=null){
            if(s.restoring.ticket!=s.serial || SystemClock.elapsedRealtime()>=s.deadline)return false;
            s.restoring=null;
        }
        return true;
    }
    static void closed(CoverRemoteActivity a){
        closed(a,false);
    }
    static void closed(CoverRemoteActivity a,boolean userExit){
        CoverSession s=instance;
        if(s!=null && s.panel==a){
            if(userExit){
                s.wake.clear();
                s.dismissal.userExit(s.current);
                s.forgetResume();
                s.cancel();
                Log.i(TAG,"Cover dismissed by user");
            }else if(CoverHost.outputId(a)!=s.current)s.disconnected();
            else if(!s.releaseIfSleeping())s.cancel();
        }
    }
    static void key(Activity owner,int id,int action){
        if(!controls(owner,id)||CoverBridge.command(action)==null)return;
        CoverSession s=instance;
        long ticket=s.serial,keys=s.queuedKeys,until=SystemClock.elapsedRealtime()+1800;
        s.io.execute(()->{
            try{if("OK".equals(s.operation(ticket,id,action,until,false,"",null,keys)))return;}catch(Exception | LinkageError unavailable){}
            s.main.post(()->{if(ticket==s.serial && keys==s.queuedKeys && s.panel==owner)CoverHost.unavailable(owner,id);});
        });
    }
    private boolean live(long ticket,int id,int action,long until){
        return ticket==serial && SystemClock.elapsedRealtime()<until && allowed(id)
                && interactive() && !CoverExtension.locked(app) && on(1) && (action==0?!on(0):current==id && on(0));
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
                if(ticket!=serial || !starting || armed!=id || SystemClock.elapsedRealtime()>=until
                        || !allowed(id) || !on(0) || !on(1) || !interactive()
                        || CoverHost.showing() || CoverExtension.locked(app))return false;
                Intent home=innerHome(app);
                ActivityManager manager=app.getSystemService(ActivityManager.class);
                if(manager==null || !manager.isActivityStartAllowedOnDisplay(app,Display.DEFAULT_DISPLAY,home))return false;
                app.startActivity(home,ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
                Log.i(TAG,"Requested independent Yueban activity on mirror source");
                return true;
            }
            if(!live(ticket,id,0,until) || a==null || a.isDestroyed() || a.isFinishing()
                    || !a.hasWindowFocus() || ScreenRoute.target(a)!=1 || !a.isTaskRoot())return false;
            a.coverHandoff.cancel();
            a.finish();
            Log.i(TAG,"Returning cover launcher to SubHome before mirror");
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
    interface LauncherStep { boolean run()throws Exception; }
    static String prepareManual(int id,WirelessAdbClient.DisplayCommand sh,LauncherStep release)throws Exception{
        if(id<=1)return "";
        String probe=bind(ENTRY,id,"").trim();
        String row=sh.run(probe).trim();
        if(!"keep".equals(row)){
            if(!row.matches("(home|samsung) [1-9][0-9]{0,9}"))return "";
            if(Long.parseLong(row.substring(row.indexOf(' ')+1))>Integer.MAX_VALUE)return "";
            if(row.startsWith("samsung ") && !row.equals(sh.run(probe).trim()))return "";
        }
        return release.run()?row:"";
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
                Restore r=restoring;
                if(r!=null && r.ticket==ticket && live(ticket,id,0,until))r.rejected=true;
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
    private boolean claimOpen(long ticket,int id,long until,boolean[] pending){
        Restore r=restoring;
        if(r==null || r.ticket!=ticket || r.rejected || r.issued || !live(ticket,id,0,until))return false;
        r.issued=true;
        pending[0]=false;
        return ticket==serial && restoring==r;
    }
    private String operation(long ticket,int id,int action,long until,boolean manual,String match,boolean[] pending)throws Exception{
        return operation(ticket,id,action,until,manual,match,pending,queuedKeys);
    }
    private String operation(long ticket,int id,int action,long until,boolean manual,String match,boolean[] pending,long keys)throws Exception{
        if(!live(ticket,id,action,until) || (action!=0 && keys!=queuedKeys))return "";
        return MirrorSettings.execute(app,(context,client,port)->{
            String[] answer={""};
            boolean reconnect=action==0 && !manual && match!=null && !match.isEmpty() && !CoverWake.valid(match);
            if(port==null){
                // The legacy helper has no read-only manual entry probe.
                if(manual)return "";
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
                String entry=manual?prepareManual(id,sh,()->launcherStep(ticket,id,until,false)):"keep";
                if(entry.isEmpty()){Log.i(TAG,"Cover entry kept pending a usable mirror source");return;}
                if(!live(ticket,id,action,until) || (action!=0 && keys!=queuedKeys))return;
                if(entry.startsWith("samsung ")){
                    answer[0]=openFromSamsung(id,Integer.parseInt(entry.substring(8)),sh,
                            ()->launcherStep(ticket,id,until,true));
                }else{
                    int task=entry.startsWith("home ")?Integer.parseInt(entry.substring(5)):0;
                    if(action==0)openSent=ticket;
                    answer[0]=action==0?open(id,false,match,sh,task):command(id,action,sh);
                }
            });
            return answer[0];
        });
    }

    // Read both displays from one snapshot. A mirrored 731N normally has a
    // null focus window on display 1 even though its focused app is correct.
    static final String WINDOWS="""
        function blocked(pkg){
          return pkg=="" || pkg~/%BLOCKED%/
        }
        /Display: mDisplayId=/{d=$2;sub("mDisplayId=","",d)}
        /mFocusedApp=ActivityRecord/ && $2=="u0"{split($3,a,"/");p[d]=a[1];c[d]=a[2];t[d]=$4}
        d==1 && /mFocusedApp=ActivityRecord|mCurrentFocus=Window/ && $2~/^u[0-9]+$/ && $2!="u0"{foreign=1}
        /mCurrentFocus=/{w[d]=($1=="mCurrentFocus=null"?"":($2=="u0"?$3:"?"))}
        BEGIN {probe=(mode=="before" || mode=="entry" || mode=="cold")}
        d==0 && mode=="source" && $1=="mSleeping=false"{awake=1}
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
          if(mode=="external"){
            exit !(target>1 && !foreign && (p[1] "/" c[1])==launcher && dialog && !blocked(p[target]) && p[target]==expected && index(w[target],p[target] "/")==1)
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
            if(foreign || (p[1] "/" c[1])!=launcher || w[1]!=(launcher "}") || t[1]!~/^t[1-9][0-9]*[}]/ || t[0]==t[1])exit 1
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
            if(!subhome)exit 1
            if(!awake){print "wait";exit 0}
            if(p[0]=="" && w[0]==""){print "wait";exit 0}
            if(!same && (p[0] "/" c[0])!=launcher)exit 1
            if(w[0]==""){print "wait";exit 0}
            if(same && (w[0]==(samsung "}") || w[0]=="com.sec.android.app.launcher/com.sec.android.app.launcher.activities.LauncherActivity}")){
              print "start";exit 0
            }
            if(!same && w[0]==(launcher "}") && t[0]~/^t[1-9][0-9]*[}]$/){
              print "ok",p[0] ":" t[0];exit 0
            }
            exit 1
          }
          if(blocked(p[0]))exit 1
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
          if((p[0]~/^local[.]yueban[.]/ && (p[0] "/" c[0])!=launcher) || t[0]!~/^t[0-9]+[}]/)exit 1
          if(mode=="entry"){
            if(w[0]!="" && (index(w[0],p[0] "/")!=1 || ((p[0] "/" c[0])==launcher && w[0]!=(launcher "}"))))exit 1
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
    static String guard(int id){
        // Drain both producers. An early grep exit can append a broken-pipe
        // diagnostic to the key receipt even when input succeeds.
        return "cmd display get-displays | grep '^Display id "+id+":.*type EXTERNAL,' >/dev/null && "
                +"dumpsys window policy | grep 'inputRestricted=false' >/dev/null"
                +" && dumpsys device_state | awk '/mBaseState=.*identifier=0,/{b=1}"
                +"/mCommittedState=.*identifier=4,/{c=1}/mOverrideState=.*identifier=4,/{o=1}END{exit !(b&&c&&o)}'";
    }
    static String command(int id,int action,WirelessAdbClient.DisplayCommand sh)throws Exception{
        if(id<=1 || action<0 || action>=KEYS.length)throw new IOException("无效的副屏请求");
        if(action!=0){
            return sh.run("("+guard(id)
                    +" && dumpsys window displays | awk -v mode=key"+(action<=5?" -v navigation=1":"")+" '"+WINDOWS+"'"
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
        String guard="cmd display get-displays | grep -q '^Display id "+id+":.*type EXTERNAL,' && "
                +"dumpsys window policy | grep -q 'inputRestricted=false'";
        boolean waking=CoverWake.valid(match);
        String[] wake=waking?match.split(":"):null;
        return script.replace("%CHECK%",guard).replace("%WINDOWS%",WINDOWS)
                .replace("%SINK%",Integer.toString(id)).replace("%TOKEN%",waking?"":match)
                .replace("%HOME_TASK%",waking?wake[2]:"")
                .replace("%AWAKE%",waking?"[ \"$sink\" = \""+wake[1]+"\" ] && "
                        +"dumpsys power | grep '^[[:space:]]*mWakefulness=Awake[[:space:]]*$' >/dev/null || exit 1":"");
    }
    static final String ENTRY="""
        (
          %CHECK% || exit 1
          dumpsys device_state | awk '/mBaseState=.*identifier=0, name=.CLOSED/{b=1}
            /mOverrideState=Optional.empty/{o=1}
            /4=DeviceState[{]identifier=4, name=.CONCURRENT_INNER_DEFAULT/{c=1}
            END{exit !(b&&o&&c)}' || exit 1
          dumpsys window displays | awk -v mode=entry '%WINDOWS%'
        ) 2>/dev/null || echo unavailable
        """;
    static final String PRECHECK="""
        exec 0<>/data/local/tmp/yueban-fold.lock
        phone(){ dumpsys device_state | head -6; }
        closed(){ echo "$1" | grep -q 'mBaseState=.*identifier=0, name=.CLOSED'; }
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
        closed "$state" || exit 1
        echo "$state" | grep -q 'mOverrideState=Optional.empty' || exit 1
        echo "$state" | grep -q '4=DeviceState{identifier=4, name=.CONCURRENT_INNER_DEFAULT' || exit 1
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
          echo "$state" | grep -q 'mOverrideState=.*identifier=4,' || break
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
        """;
    private static final String WATCH_SETUP="""
        dir=$1
        own=0
        cleanup(){
          if [ "$own" = 1 ] && dumpsys device_state | grep -q 'mOverrideState=.*identifier=4,'; then
            cmd device_state state reset
          fi
          rm -f "$dir/ready" "$dir/start"
          rmdir "$dir"
        }
        trap cleanup EXIT
        trap 'exit 1' HUP INT TERM
        """;
    private static final String WAKE="""
        cmd device_state state 4 || exit 1
        own=1
        sleep 1
        state=$(phone)
        closed "$state" && echo "$state" | grep -q 'mCommittedState=.*identifier=4,' || exit 1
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
        for i in $(seq 1 16); do
          state=$(phone)
          closed "$state" && check || exit 1
          echo "$state" | grep -q 'mCommittedState=.*identifier=4,' || exit 1
          echo "$state" | grep -q 'mOverrideState=.*identifier=4,' || exit 1
          row=$(windows source) || exit 1
          case "$row" in
            start)
              if [ ! -f "$dir/start" ]; then
                [ "$(cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1)" = "local.yueban.android/local.yueban.independent.HomeActivity" ] || exit 1
                check && [ "$(windows source)" = start ] || exit 1
                : >"$dir/start" || exit 1
              fi ;;
            wait) ;;
            "ok local.yueban.android:t"*) break ;;
            *) exit 1 ;;
          esac
          [ "$i" != 16 ] || exit 1
          sleep 0.12
        done
        original=${row#* }
        check && closed "$(phone)" && [ "$(windows source)" = "ok $original" ] || exit 1
        token=""
        if [ -n "$physical" ]; then
          token=$(echo "$physical $original" | sha256sum | cut -d ' ' -f1)
        fi
        """+REPORT;
}
