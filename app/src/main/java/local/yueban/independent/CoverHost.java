package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One UI can accept a display-1 start and then defer the foreign task to display 0.
 * Keep the window in the already allowed task. Only the signed peer supplies the
 * RemoteViews layout. No peer classes or pending intents are loaded here.
 */
final class CoverHost implements DisplayManager.DisplayListener {
    static final String LAYOUT="local.yueban.cover.LAYOUT";
    private static WeakReference<CoverHost> current=new WeakReference<>(null);
    private static WeakReference<Activity> closed=new WeakReference<>(null);
    private static int closedOutput=Display.INVALID_DISPLAY;
    private final Activity owner;
    private final Dialog window;
    private final View root;
    private final DisplayManager displays;
    private final CoverWire outputWire=new CoverWire();
    private final CoverTarget target;
    private boolean checking;
    private long readyUntil;
    private String launchedPackage;
    // A submitted mirror launch may outlive the apps tab. This clue can
    // only request a fresh foreground check, never keys, history or a retry.
    private static final class Selection {
        final String pkg;
        final int output;
        final long lease;
        final long until=SystemClock.elapsedRealtime()+10_000;
        Selection(Activity owner,int output,String pkg){
            this.pkg=pkg;
            this.output=output;
            lease=CoverSession.controlLease(owner,output);
        }
    }
    private Selection selection;
    // Shared only by this panel's pending navigation and delayed focus work.
    private Object hongguoSession;
    private static final class Recovery {
        final long until=SystemClock.elapsedRealtime()+1800;
        final PhoneRemoteAccessibility service;
        final int window;
        int firstKey;
        Recovery(PhoneRemoteAccessibility service,int window){
            this.service=service;
            this.window=window;
        }
    }
    private Recovery recovery;
    private static final String CONNECTING="正在连接";
    private static final String CONTROL_ERROR="控制异常";
    // Only apps confirmed in this window since the last home. A candidate
    // is never a key destination until we observe its foreground again.
    private final Deque<String> recentTargets=new ArrayDeque<>();
    private WeakReference<HomeActivity> origin=new WeakReference<>(null);
    private WeakReference<HomeActivity> pendingReturn=new WeakReference<>(null);
    private final Handler main=new Handler(Looper.getMainLooper());
    private final long installedAt;
    private CoverV2 ui;
    private CoverTv projection;
    private static final ExecutorService rotations=Executors.newSingleThreadExecutor();
    private volatile Object rotationRequest;
    private boolean first=true,attempted=false;
    private int output=Display.INVALID_DISPLAY;
    private static CoverTv presentation(int id){
        CoverHost host=current.get();
        if(host==null||host.stopped||host.output!=id)return null;
        CoverTv p=host.projection;
        return p!=null && p.id==id && p.isShowing() && p.home.projected==p?p:null;
    }
    static HomeActivity tvHome(int id){
        CoverTv tv=presentation(id);
        return tv==null?null:tv.home;
    }
    static View tvRoot(int id){
        CoverTv tv=presentation(id);
        return tv==null?null:tv.getWindow().peekDecorView();
    }
    static boolean homeKey(int id){
        HomeActivity h=tvHome(id);
        if(h==null)return false;
        h.coverHome();
        return true;
    }
    private boolean userClosed;
    private boolean stopped;
    private final Runnable poll=this::refresh;
    private final Runnable verify=this::verifyTv;

    static boolean hasLayout(PackageInfo peer){
        return peer!=null && CnbRelease.code(peer)>=2 && peer.applicationInfo!=null
                && peer.applicationInfo.metaData!=null && peer.applicationInfo.metaData.getInt(LAYOUT)!=0;
    }
    static Display television(Context context){
        Display d=DeviceCapabilities.mirrorDisplay(context);
        return d!=null && d.getDisplayId()!=CoverExtension.COVER && DeviceCapabilities.wiredMirror(d)?d:null;
    }
    static int outputId(Context context){
        Display d=television(context);
        return d==null?Display.INVALID_DISPLAY:d.getDisplayId();
    }
    int output(){return output;}
    int playerDisplay(){
        int display=owner instanceof CoverRemoteActivity?Display.DEFAULT_DISPLAY:output;
        return matches(display)?display:Display.INVALID_DISPLAY;
    }
    static int attachedOutput(Activity owner){
        CoverHost h=current.get();
        return h!=null && h.owner==owner && h.valid()?h.output:-2;
    }
    private boolean matches(int display){
        if(output<=1 || outputId(owner)!=output || !valid())return false;
        if(owner instanceof CoverRemoteActivity)
            return display==Display.DEFAULT_DISPLAY && CoverSession.controls(owner,output);
        return display==output && projection==null && !CoverSession.mirroring()
                && ScreenRoute.target(owner)==CoverExtension.COVER && DeviceCapabilities.isPresentation(television(owner));
    }
    private void cancelControls(){
        cancelHongguo();
        target.cancel();
        CoverSession.discardKeys(owner);
        checking=false;
    }
    private void clearTarget(){
        selection=null;
        cancelControls();
        if(ui!=null)ui.cancelInput();
        readyUntil=0;
        launchedPackage=null;
        recentTargets.clear();
        origin.clear();
        pendingReturn.clear();
    }
    static void discardSelection(Activity owner){
        CoverHost h=current.get();
        if(h!=null && h.owner==owner && h.selection!=null){
            h.selection=null;
            h.cancelControls();
        }
    }
    private Selection selected(){
        if(selection!=null && (selection.output!=output || selection.lease<0
                || selection.lease!=CoverSession.controlLease(owner,output)
                || SystemClock.elapsedRealtime()>=selection.until))selection=null;
        return selection;
    }
    void pageChanged(int tab){
        if(selection==null)return;
        cancelControls();
        // Only the newest selection survives a tab change. A confirmed
        // launch has already consumed it, including its own Back handling.
        if(tab==0 && selected()!=null){
            main.removeCallbacks(poll);
            main.post(poll);
        }
    }
    private static boolean desktop(Activity candidate,int display){
        if(candidate==null || candidate.getClass()!=HomeActivity.class || candidate.isFinishing()
                || candidate.isDestroyed() || candidate.isChangingConfigurations()
                || candidate.isInMultiWindowMode() || ((HomeActivity)candidate).projected!=null
                || ScreenRoute.target(candidate)!=display)return false;
        View decor=candidate.getWindow().peekDecorView();
        Display attached=decor==null ? null : decor.getDisplay();
        return attached!=null && attached.getDisplayId()==display && attached.isValid();
    }
    // The first player can also have been opened with the physical remote.
    // Remember its desktop for a subsequent cover selection, without binding
    // that player as a cover key target or consuming the normal HOME intent.
    static void desktopSubmitted(HomeActivity home){
        CoverHost h=current.get();
        if(h!=null && h.owner instanceof CoverRemoteActivity && !h.stopped && h.output>1
                && CoverSession.active() && desktop(home,Display.DEFAULT_DISPLAY))
            h.origin=new WeakReference<>(home);
    }
    static boolean launchOnTv(Activity owner,int display,AppCatalog.Entry entry){
        CoverHost h=current.get();
        if(h==null || h.owner!=owner || !h.matches(display))return false;
        Activity visible=PhoneRemoteInput.televisionActivity(display,false);
        // A second app may cover the desktop. Only reuse this panel's original
        // desktop, never an arbitrary stopped task or the display-1 controller.
        Activity candidate=visible==null?h.origin.get():visible;
        HomeActivity home=desktop(candidate,display)?(HomeActivity)candidate:null;
        // A separate presentation display can be launched from the cover Home
        // even when the OS has not created a second desktop there.
        HomeActivity launcher=home;
        if(launcher==null && display>CoverExtension.COVER && owner instanceof HomeActivity)
            launcher=(HomeActivity)owner;
        if(launcher==null)return false;
        ActivityManager manager=launcher.getSystemService(ActivityManager.class);
        if(manager==null || !manager.isActivityStartAllowedOnDisplay(launcher,display,
                UnifiedAppLaunch.intent(entry.component)))throw new SecurityException();
        if(!launcher.launchApplication(entry,display))return false;
        h.main.removeCallbacks(h.verify);
        h.cancelControls();
        if(owner instanceof CoverRemoteActivity && display==Display.DEFAULT_DISPLAY)
            h.selection=new Selection(owner,h.output,entry.component.getPackageName());
        h.readyUntil=0;
        h.origin=new WeakReference<>(home);
        h.pendingReturn.clear();
        h.state("正在确认电视应用…");
        return true;
    }
    static void foreground(Activity owner,int display,String pkg,CoverTarget.Observation result){
        CoverHost h=current.get();
        if(h==null || h.owner!=owner || !h.matches(display) || !CoverTarget.application(pkg)){
            result.accept(false);
            return;
        }
        Selection choice=h.selected();
        h.target.probe(h.output,display,pkg,(ok,remember)->{
            boolean same=display!=Display.DEFAULT_DISPLAY || (choice!=null && choice==h.selected()
                    && pkg.equals(choice.pkg));
            result.observed(ok && same && current.get()==h && h.matches(display),remember);
        });
    }
    static void launched(Activity owner,int display,String pkg){
        CoverHost h=current.get();
        if(h==null || h.owner!=owner || !h.matches(display) || !CoverTarget.application(pkg))return;
        h.selection=null;
        h.bind(pkg);
    }
    private void bind(String pkg){
        cancelControls();
        if(launchedPackage!=null && !launchedPackage.equals(pkg)){
            recentTargets.remove(launchedPackage);
            recentTargets.addFirst(launchedPackage);
        }
        recentTargets.remove(pkg);
        while(recentTargets.size()>4)recentTargets.removeLast();
        launchedPackage=pkg;
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        readiness(!(owner instanceof CoverRemoteActivity) || !HongguoPhoneFocus.PACKAGE.equals(pkg)
                || service!=null && service.coverHongguoWindow()>=0);
    }
    static HomeActivity replacementOrigin(HomeActivity home){
        CoverHost h=current.get();
        if(h==null || !(h.owner instanceof CoverRemoteActivity)
                || (h.launchedPackage==null && (h.ui==null || !h.ui.launchPending()))
                || ScreenRoute.target(home)!=Display.DEFAULT_DISPLAY || !h.matches(Display.DEFAULT_DISPLAY))return null;
        return h.origin.get();
    }
    // A normal return resumes the existing task. Some launchers deliver a plain
    // HOME intent before onResume. Suppress its page reset only on that same
    // instance, for one cover launch and on the original display. If the
    // TV handled Back before our probe replied, discard its pending result.
    static boolean returning(HomeActivity home){
        CoverHost h=current.get();
        if(h==null)return false;
        boolean pending=h.ui!=null && h.ui.launchPending();
        if(!pending && h.launchedPackage==null && h.selection==null){
            if(h.owner instanceof CoverRemoteActivity && ScreenRoute.target(home)==Display.DEFAULT_DISPLAY)
                h.origin.clear();
            return false;
        }
        int display=ScreenRoute.target(home);
        if(!h.matches(display)){
            if(display==Display.DEFAULT_DISPLAY && h.owner instanceof CoverRemoteActivity && !h.stopped)
                h.pendingReturn=new WeakReference<>(home);
            return false;
        }
        // Replacement tasks can restore a top-level tab at creation. Only
        // the original instance may retain its whole navigation stack.
        boolean same=h.origin.get()==home;
        h.clearTarget();
        if(pending)h.ui.select(0);
        return same;
    }
    // One UI may deliver both HOME and resume while the display is settling.
    // Retry only that return, never a key or a newly launched app.
    static void confirmReturn(){
        CoverHost h=current.get();
        if(h==null || h.stopped)return;
        HomeActivity home=h.pendingReturn.get();
        if(home!=null && home.hasWindowFocus() && PhoneRemoteInput.televisionActivity(0,false)==home)
            returning(home);
    }
    // Merge resume and focus callbacks with any existing foreground query.
    // A delayed Home hint must never interrupt a newer submission or setup.
    static void verifyReturnedHome(CoverRemoteActivity panel){
        CoverHost h=current.get();
        if(h==null || h.owner!=panel || h.stopped || h.launchedPackage!=null || h.checking
                || h.ui==null || h.ui.launchPending() || !h.matches(Display.DEFAULT_DISPLAY)
                || h.setupVisible(Display.DEFAULT_DISPLAY))return;
        h.checkTarget(Display.DEFAULT_DISPLAY);
    }
    static boolean ready(Activity owner,int id){
        CoverHost h=current.get();
        return h!=null && h.owner==owner && id>1 && h.output==id && !h.stopped
                && (!(owner instanceof CoverRemoteActivity) && PhoneRemoteInput.coverReady(id)
                || SystemClock.elapsedRealtime()<h.readyUntil);
    }
    boolean remoteReady(int id){
        return output==id && (PhoneRemoteInput.coverReady(id) || launchedPackage!=null && matches(id));
    }
    private void readiness(boolean ok){
        readyUntil=ok?SystemClock.elapsedRealtime()+4500:0;
        state(ok?"已连接":CONTROL_ERROR);
    }
    void prepareSetup(){
        selection=null;
        cancelControls();
    }
    // A settings window above a player temporarily owns the controls. Keep
    // the player binding so Back can return to it without a relaunch.
    private boolean setupVisible(int display){
        Activity page=PhoneRemoteInput.televisionActivity(display,false);
        return page instanceof PhonePairActivity && ((PhonePairActivity)page).setup!=null;
    }
    // A recreated controller has no launch history. Only recover the dedicated
    // Hongguo path after the OS and accessibility agree on the same window.
    private boolean recoverHongguo(int action){
        if(!(owner instanceof CoverRemoteActivity) || launchedPackage!=null || ui==null
                || !ui.remoteVisible() || ui.launchPending() || selected()!=null || !matches(Display.DEFAULT_DISPLAY)
                || PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false)!=null)return false;
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        int window=service==null?-1:service.coverHongguoWindow();
        if(recovery!=null && (window!=recovery.window || service!=recovery.service
                || SystemClock.elapsedRealtime()>=recovery.until))cancelHongguo();
        if(window<0)return false;
        if(recovery!=null){
            if(action>0 && recovery.firstKey==0)recovery.firstKey=action;
            return true;
        }
        Recovery request=new Recovery(service,window);
        request.firstKey=action;
        recovery=request;
        target.cancel();
        checking=false;
        int id=output;
        readyUntil=0;
        state(CONNECTING);
        target.probe(id,Display.DEFAULT_DISPLAY,HongguoPhoneFocus.PACKAGE,(ok,remember)->{
            if(recovery!=request)return;
            recovery=null;
            if(current.get()!=this || output!=id || launchedPackage!=null || !ui.remoteVisible()
                    || ui.launchPending() || !matches(Display.DEFAULT_DISPLAY))return;
            if(!ok || PhoneRemoteAccessibility.connected!=service || service.coverHongguoWindow()!=window
                    || PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false)!=null){
                readiness(false);
                return;
            }
            remember.run();
            bind(HongguoPhoneFocus.PACKAGE);
            if(request.firstKey>0 && SystemClock.elapsedRealtime()<request.until){
                hongguoSession=new Object();
                if(!service.coverHongguoKey(hongguoSession,window,KeyEvent.KEYCODE_DPAD_UP+request.firstKey-1))
                    ui.feedback("红果当前页面未响应，请重试");
            }
        });
        return true;
    }
    static void accessibilityLost(){
        CoverHost h=current.get();
        if(h==null || h.stopped || !(h.owner instanceof CoverRemoteActivity)
                || (h.recovery==null && !HongguoPhoneFocus.PACKAGE.equals(h.launchedPackage)))return;
        h.cancelHongguo();
        h.readiness(false);
        if(h.ui!=null && !h.ui.launchPending()){
            h.cancelControls();
            h.main.removeCallbacks(h.poll);
            h.main.post(h.poll);
        }
    }
    // One query at a time. A successful package check cannot stand in for
    // the accessibility window required by Hongguo on the mirrored display.
    private void probe(int display,String pkg,CoverTarget.Observation result){
        probe(display,pkg,true,result);
    }
    private void probe(int display,String pkg,boolean requireNavigation,CoverTarget.Observation result){
        boolean red=requireNavigation && display==Display.DEFAULT_DISPLAY && HongguoPhoneFocus.PACKAGE.equals(pkg);
        PhoneRemoteAccessibility service=red?PhoneRemoteAccessibility.connected:null;
        int window=service==null?-1:service.coverHongguoWindow();
        if(red && window<0){
            cancelHongguo();
            if(pkg.equals(launchedPackage))readiness(false);
            result.accept(false);
            return;
        }
        long lease=CoverSession.controlLease(owner,output);
        checking=true;
        target.probe(output,display,pkg,(ok,remember)->{
            checking=false;
            if(current.get()!=this || !matches(display) || setupVisible(display)
                    || (display==Display.DEFAULT_DISPLAY && lease!=CoverSession.controlLease(owner,output))
                    || (ui!=null && ui.launchPending()))return;
            if(red && (service!=PhoneRemoteAccessibility.connected || service.coverHongguoWindow()!=window)){
                cancelHongguo();
                ok=false;
            }
            result.observed(ok,remember);
        });
    }
    private void checkTarget(int display){
        if(setupVisible(display)){
            readiness(PhoneRemoteInput.coverReady(display));
            return;
        }
        if(ui!=null && ui.launchPending())return;
        if(recoverHongguo(0) || recovery!=null)return;
        if(readyUntil!=0 && SystemClock.elapsedRealtime()>=readyUntil)readiness(false);
        if(checking)return;
        Selection next=selected();
        if(next!=null && ui!=null && display==Display.DEFAULT_DISPLAY){
            // As for a timely launch, a verified user selection may receive a
            // new, package-checked Back. bind() still requires accessibility
            // for Hongguo readiness, and directions never use ordinary input.
            probe(display,next.pkg,false,(ok,remember)->{
                if(ok && next==selected()){
                    selection=null;
                    remember.run();
                    // A background observation must not switch tabs or
                    // interrupt local navigation on Apps and More.
                    if(ui.remoteVisible())ui.cancelInput();
                    ui.clearFeedback();
                    bind(next.pkg);
                }else checkBound(display,next.pkg);
            });
        }else checkBound(display,null);
    }
    private void checkBound(int display,String tried){
        if(tried!=null && tried.equals(launchedPackage)){
            checkPrevious(display,tried);
            return;
        }
        if(launchedPackage==null && selected()!=null){
            readiness(false);
            return;
        }
        probe(display,launchedPackage,(ok,remember)->{
            if(ok){remember.run();readiness(true);}
            else checkPrevious(display,tried);
        });
    }
    private void checkPrevious(int display,String tried){
        // Keep the four-item history and check at most one distinct prior
        // target per poll, even when the current player lost its service.
        if(recentTargets.isEmpty()){readiness(false);return;}
        if(recentTargets.getFirst().equals(tried)){
            if(recentTargets.size()==1){readiness(false);return;}
            recentTargets.addLast(recentTargets.removeFirst());
        }
        String prior=recentTargets.removeFirst();
        recentTargets.addLast(prior);
        probe(display,prior,(ok,remember)->{
            if(ok){
                remember.run();
                if(ui!=null)ui.cancelInput();
                bind(prior);
            }else readiness(false);
        });
    }
    static void unavailable(Activity owner,int id){
        CoverHost h=current.get();
        if(h==null || h.owner!=owner || h.output!=id || h.stopped)return;
        h.readiness(false);
        CoverExtension.toast(owner,"电视按键未送达，请检查连接或恢复双屏");
    }
    static boolean showing(){
        CoverHost h=current.get();
        return h!=null&&!h.stopped&&h.window.isShowing();
    }
    static boolean suppressed(Activity owner){
        if(closed.get()!=owner)return false;
        if(outputId(owner)==closedOutput)return true;
        closed.clear();
        return false;
    }
    static void reset(){
        closed.clear();
        CoverHost h=current.get();
        if(h!=null)h.stop();
    }
    static void leaving(Activity a){
        CoverHost h=current.get();
        if(h!=null && h.owner==a)h.stop();
        if(closed.get()==a)closed.clear();
    }
    static String show(Activity a,Display panel,PackageInfo peer){
        if(showing())return null;
        CoverHost h=null;
        try{
            h=new CoverHost(a,panel,peer);
            h.window.show();
            closed.clear();
            current=new WeakReference<>(h);
            // On a physical device the decor can be unattached until the first
            // traversal. Validate its actual display only once the view is attached.
            h.window.getWindow().getDecorView().post(h::attached);
            return null;
        }catch(RuntimeException e){
            if(h!=null)h.stop();
            android.util.Log.w("YuebanCover","Cannot attach cover window",e);
            return "未能显示扩展，请在小副屏打开悦伴并检查组件更新";
        }
    }

    private int attachChecks;
    private void attached(){
        if(stopped||current.get()!=this||!window.isShowing())return;
        if(!onPanel()){
            // Attachment can span multiple traversals during a fold. A timeout is
            // not a user dismissal and must never populate closed/closedOutput.
            if(!userClosed && ++attachChecks<4 && CoverExtension.panel(owner)!=null
                    && !CoverExtension.locked(owner)){
                main.postDelayed(this::attached,100);
                return;
            }
            if(!userClosed && owner instanceof HomeActivity){
                HomeActivity home=(HomeActivity)owner;
                home.coverStartup.failed();
                Display actual=window.getWindow().getDecorView().getDisplay();
                android.util.Log.w("YuebanCover","Attach failed, owner="+ScreenRoute.target(owner)
                        +" decor="+(actual==null?-1:actual.getDisplayId()));
                if(!home.coverStartup.allowed())CoverExtension.toast(owner,"副屏窗口未就绪，请重新打开悦伴");
            }else if(!userClosed)CoverExtension.toast(owner,"副屏窗口未就绪，请从小副屏打开悦伴");
            stop();
            return;
        }
        if(owner instanceof CoverRemoteActivity && !CoverSession.panelReady((CoverRemoteActivity)owner)){
            stop();return;
        }
        if(owner instanceof HomeActivity)((HomeActivity)owner).coverStartup.attached();
        android.util.Log.i("YuebanCover","Attached on cover, output="+outputId(owner));
        displays.registerDisplayListener(this,main);
        refresh();
    }
    private CoverHost(Activity a, Display panel,PackageInfo peer){
        owner=a;
        target=new CoverTarget(a);
        installedAt=peer.lastUpdateTime;
        displays=a.getSystemService(DisplayManager.class);
        int theme=android.R.style.Theme_Material_NoActionBar;
        boolean v2=peer.applicationInfo.metaData.getInt(CoverV2.UI)==2;
        window=v2?CoverV2.window(a,panel,theme):ScreenRoute.target(a)==CoverExtension.COVER
                ?new Dialog(a,theme):new Presentation(a,panel,theme);
        Window w=window.getWindow();
        w.setTitle("YuebanCover");
        w.setStatusBarColor(0xff101a27);
        w.setNavigationBarColor(0xff101a27);
        w.setDecorFitsSystemWindows(false);
        Context layout=v2?CoverV2.layoutContext(window.getContext(),panel):window.getContext();
        FrameLayout frame=new FrameLayout(layout);
        if(v2){
            WindowManager.LayoutParams params=w.getAttributes();
            params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            params.setFitInsetsTypes(0);
            w.setAttributes(params);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.getDecorView().setSystemUiVisibility(5894);
            w.setStatusBarColor(0xff101c2b);
            w.setNavigationBarColor(0xff101c2b);
        }
        frame.setBackgroundColor(0xff101a27);
        if(!v2)frame.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);
            return insets;
        });
        RemoteViews template=new RemoteViews(CoverExtension.PKG,peer.applicationInfo.metaData.getInt(LAYOUT));
        root=template.apply(layout,frame);
        frame.addView(root,new FrameLayout.LayoutParams(-1,-1));
        window.setContentView(frame);
        w.setLayout(-1,-1);
        window.setOnCancelListener(d->userClosed=true);
        window.setOnDismissListener(d->stop());
        if(v2){ui=new CoverV2(this,a,window,root);return;}
        view("close").setOnClickListener(v->close());
        for(int i=1;i<=7;i++){
            int key=i;
            view("key"+i).setOnClickListener(v->send(key));
        }
        view("minus").setOnClickListener(v->volume(-1));
        view("plus").setOnClickListener(v->volume(1));
        View pad=view("pad");
        pad.setOnClickListener(v->send(5));
        pad.setOnTouchListener(new View.OnTouchListener(){
            float x,y;
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();v.setPressed(true);break;
                    case MotionEvent.ACTION_CANCEL:v.setPressed(false);break;
                    case MotionEvent.ACTION_UP:
                        v.setPressed(false);
                        int key=gesture(e.getX()-x,e.getY()-y,12*v.getResources().getDisplayMetrics().density);
                        if(key==5)v.performClick();else send(key);
                }
                return true;
            }
        });
    }
    static int gesture(float dx,float dy,float threshold){
        if(Math.max(Math.abs(dx),Math.abs(dy))<threshold)return 5;
        return Math.abs(dx)>Math.abs(dy)?(dx>0?4:3):(dy>0?2:1);
    }
    private View view(String tag){return Objects.requireNonNull(root.findViewWithTag(tag),tag);}
    private TextView label(String tag){return (TextView)view(tag);}
    private boolean onPanel(){
        Display d=window.getWindow().getDecorView().getDisplay();
        return d!=null && d.getDisplayId()==CoverExtension.COVER && d.isValid();
    }
    boolean valid(){
        if(stopped||owner.isFinishing()||owner.isDestroyed()||!onPanel()||!CoverExtension.enabled(owner)
                ||CoverExtension.locked(owner)||CoverExtension.panel(owner)==null)return false;
        PackageInfo peer=CoverExtension.installed(owner);
        return hasLayout(peer)&&peer.lastUpdateTime==installedAt;
    }
    private void stop(){
        if(stopped)return;
        stopped=true;
        rotationRequest=null;
        clearTarget();
        main.removeCallbacksAndMessages(null);
        displays.unregisterDisplayListener(this);
        if(ui!=null)ui.release();
        detachTv();
        if(current.get()==this){
            current.clear();
            if(userClosed){
                closed=new WeakReference<>(owner);
                closedOutput=output;
            }
        }
        if(window.isShowing())window.dismiss();
        if(owner instanceof CoverRemoteActivity)CoverSession.closed((CoverRemoteActivity)owner,userClosed);
    }
    void close(){userClosed=true;stop();}
    private void detachTv(){
        CoverTv previous=projection;
        projection=null;
        if(previous!=null){
            previous.setOnDismissListener(null);
            if(previous.home.projected==previous)previous.home.project(null);
            if(previous.isShowing())previous.dismiss();
        }
    }
    void orient(int direction){
        if(direction!=0 && direction!=1 && direction!=3)return;
        if(!controlsAvailable()){
            if(ui!=null)ui.feedback("请检查 HDMI 连接或恢复双屏");
            return;
        }
        if(projection!=null){
            projection.configure(direction);
            projection.home.project(projection);
            return;
        }
        // A mirrored app runs on 0. Only rotate its wired output, never the
        // app's display or the cover controller. Samsung can mark this sink OFF.
        int sink=output;
        boolean mirror=owner instanceof CoverRemoteActivity;
        int source=mirror?Display.DEFAULT_DISPLAY:sink;
        Display tv=displays.getDisplay(sink);
        if(!matches(source) || !DeviceCapabilities.wiredMirror(tv)){
            ui.feedback("请检查 HDMI 连接或恢复双屏");
            return;
        }
        if(rotationRequest!=null){
            ui.feedback("外接屏正在调整，请稍后再试");
            return;
        }
        Context app=owner.getApplicationContext();
        Object request=new Object();
        rotationRequest=request;
        rotations.execute(()->{
            String result;
            try{
                result=MirrorSettings.rotateCoverOutput(app,tv,direction,
                        ()->rotationRequest==request && !CoverExtension.locked(app)
                                && CoverExtension.panel(app)!=null
                                && (mirror?CoverSession.controlsOutput(sink)
                                :!CoverSession.mirroring() && outputId(app)==sink
                                && CoverExtension.independentOutput(app,tv) && DeviceCapabilities.isPresentation(tv)));
            }catch(Exception | LinkageError unavailable){
                result=MirrorSettings.problem(unavailable);
            }
            String message=result;
            main.post(()->{
                if(rotationRequest!=request)return;
                rotationRequest=null;
                if(output==sink && matches(source))ui.feedback(message);
            });
        });
    }
    void restore(){
        if(!valid()){stop();return;}
        if(output>1 && output==outputId(owner)){
            if(owner instanceof CoverRemoteActivity || launchedPackage!=null){
                // Refresh control without launching a second home over the user's app.
                cancelControls();
                readyUntil=0;
                if(owner instanceof CoverRemoteActivity){
                    Activity front=PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false);
                    if(desktop(front,Display.DEFAULT_DISPLAY) && front.hasWindowFocus())clearTarget();
                }
                if(ui!=null){
                    ui.cancelInput();
                    ui.clearFeedback();
                    ui.select(0);
                }
                state(CONNECTING);
                refresh();
                return;
            }
            if(owner instanceof HomeActivity && (projection!=null || !PhoneRemoteInput.coverReady(output))
                    && CoverSession.retry((HomeActivity)owner))return;
        }
        detachTv();
        first=true;
        refresh();
    }
    private void present(Display tv){
        if(!(owner instanceof HomeActivity) || projection!=null || !DeviceCapabilities.isPresentation(tv)
                || ScreenRoute.target(owner)!=CoverExtension.COVER || !DeviceCapabilities.wiredMirror(tv))return;
        try{
            HomeActivity home=(HomeActivity)owner;
            CoverTv p=new CoverTv(home,tv);
            rotationRequest=null;
            projection=p;
            p.setOnDismissListener(d->{
                if(projection==p){detachTv();if(!stopped)state(CONTROL_ERROR);}
            });
            p.show();
            home.project(p);
            p.getWindow().getDecorView().post(()->{
                if(!stopped && p==projection && PhoneRemoteInput.coverReady(output))state("已连接");
            });
        }catch(RuntimeException unavailable){
            android.util.Log.w("YuebanCover","HDMI presentation unavailable",unavailable);
            detachTv();
        }
    }
    private void state(String message){
        if(ui!=null)ui.update(message);
        else label("title").setText("已连接".equals(message)?"电视遥控":message);
    }
    private void refresh(){
        main.removeCallbacks(poll);
        if(!valid()){stop();return;}
        Display tv=television(owner);
        int next=tv==null?Display.INVALID_DISPLAY:tv.getDisplayId();
        boolean replaced=outputWire.changed(tv);
        if(output>1 && (next!=output || replaced)){
            if(next==output)CoverSession.replacedOutput(owner,output);
            invalidateOutput();
        }
        if(first || next!=output){
            rotationRequest=null;
            clearTarget();
            first=false;attempted=false;
            main.removeCallbacks(verify);
            detachTv();
            output=next;
            boolean wired=tv!=null;
            if(ui!=null)ui.select(wired?0:1);
            else{
                view("remote").setVisibility(wired?View.VISIBLE:View.GONE);
                view("apps").setVisibility(wired?View.GONE:View.VISIBLE);
                if(!wired)shortcuts();
            }
            state(wired?CONNECTING:ui!=null?"未连接 HDMI":"常用应用");
        }
        if(owner instanceof CoverRemoteActivity){
            if(!CoverSession.controls(owner,output)){stop();return;}
            confirmReturn();
            checkTarget(Display.DEFAULT_DISPLAY);
            main.postDelayed(poll,2000);
            return;
        }
        if(tv!=null){
            if(launchedPackage!=null && !PhoneRemoteInput.coverReady(output)){
                checkTarget(output);
                main.postDelayed(poll,2000);
                return;
            }
            if(!attempted && DeviceCapabilities.isPresentation(tv)){
                attempted=true;
                if(ScreenRoute.target(owner)==CoverExtension.COVER && !PhoneRemoteInput.coverReady(output)
                        && !ScreenRoute.openTelevisionHome(owner,tv))present(tv);
                main.postDelayed(verify,1800);
            }
            if(PhoneRemoteInput.coverReady(output))state("已连接");
            else if(!main.hasCallbacks(verify))state(CONTROL_ERROR);
        }else if(ui!=null)ui.update("未连接 HDMI");
        main.postDelayed(poll,2000);
    }
    private void verifyTv(){
        if(owner instanceof CoverRemoteActivity || launchedPackage!=null)return;
        if(!valid()){stop();return;}
        Display tv=television(owner);
        if(tv==null || output!=tv.getDisplayId())return;
        if(projection==null && !PhoneRemoteInput.coverReady(output))present(tv);
        state(PhoneRemoteInput.coverReady(output)?"已连接":CONTROL_ERROR);
    }
    private boolean controlsAvailable(){
        if(!valid()){stop();return false;}
        return output!=Display.INVALID_DISPLAY && output==outputId(owner);
    }
    void send(int action){
        if(!controlsAvailable())return;
        if(action==7){discardSelection(owner);cancelHongguo();origin.clear();}
        if(action>=1 && action<=6 && owner instanceof CoverRemoteActivity && setupVisible(Display.DEFAULT_DISPLAY)){
            if(!matches(Display.DEFAULT_DISPLAY))return;
            try{PhoneRemoteInput.coverKey(owner,Display.DEFAULT_DISPLAY,action);}
            catch(PhoneSetupConfig.InputError | RuntimeException lost){
                if(ui!=null)ui.feedback("设置页面暂时无法响应，请重试");
            }
            return;
        }
        if(owner instanceof CoverRemoteActivity){
            if(action==6)cancelHongguo();
            if(action>=1 && action<=6 && launchedPackage==null && selected()!=null){
                if(ui!=null)ui.feedback("正在确认电视应用，请稍后重试");
                return;
            }
            if(action>=1 && action<=5 && (recovery!=null || launchedPackage==null)){
                if(recoverHongguo(action) || recovery!=null)return;
            }
            // A queued app key must not land on the newly resumed home.
            if(action>=1 && action<=6 && launchedPackage!=null)appKey(Display.DEFAULT_DISPLAY,action);
            else CoverSession.key(owner,output,action);
            return;
        }
        if(action>=1 && action<=6 && launchedPackage!=null && !PhoneRemoteInput.coverReady(output)){
            if(action==6 && RetroGames.PACKAGE.equals(launchedPackage)
                    && PhoneRemoteAccessibility.connected!=null
                    && RetroSession.phone(PhoneRemoteAccessibility.connected,output))return;
            appKey(output,action);
            return;
        }
        try{PhoneRemoteInput.coverKey(owner,output,action);}
        catch(PhoneSetupConfig.InputError e){CoverExtension.toast(owner,e.getMessage());}
        catch(RuntimeException e){CoverExtension.toast(owner,"请确认电视已连接并重新打开悦伴");}
    }
    void pendingBack(){
        if(controlsAvailable() && launchedPackage!=null)
            appKey(owner instanceof CoverRemoteActivity?Display.DEFAULT_DISPLAY:output,6);
    }
    private void appKey(int display,int action){
        if(!matches(display))return;
        if(action==6)cancelHongguo();
        if(owner instanceof CoverRemoteActivity && display==Display.DEFAULT_DISPLAY
                && HongguoPhoneFocus.PACKAGE.equals(launchedPackage) && action>=1 && action<=5){
            navigateHongguo(action);
            return;
        }
        int id=output;
        target.request(id,display,launchedPackage,action,ok->{
            if(!ok)unavailable(owner,id);
        });
    }
    void cancelHongguo(){
        if(recovery!=null){recovery=null;target.cancel();}
        Object previous=hongguoSession;
        hongguoSession=null;
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(previous!=null && service!=null)service.endCoverNavigation(previous);
    }
    static boolean navigatingHongguo(Object session){
        CoverHost h=current.get();
        return session!=null && h!=null && h.hongguoSession==session
                && h.ui!=null && h.ui.remoteVisible() && !h.ui.launchPending()
                && HongguoPhoneFocus.PACKAGE.equals(h.launchedPackage) && h.matches(Display.DEFAULT_DISPLAY);
    }
    private void navigateHongguo(int action){
        if(ui==null || !ui.remoteVisible() || ui.launchPending())return;
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(service==null){ui.feedback("请先开启悦伴的应用遥控无障碍服务");return;}
        int window=service.coverHongguoWindow();
        if(window<0){ui.feedback("请确认红果在电视前台");return;}
        if(hongguoSession==null)hongguoSession=new Object();
        Object session=hongguoSession;
        int id=output;
        long until=SystemClock.elapsedRealtime()+1800;
        // Run the same fold, HDMI, unlock and foreground guards as for a raw
        // key, but only probe. Never inject a second key after a UI action.
        target.probe(id,Display.DEFAULT_DISPLAY,HongguoPhoneFocus.PACKAGE,(ok,remember)->{
            if(output!=id || !navigatingHongguo(session))return;
            if(!ok || SystemClock.elapsedRealtime()>=until || PhoneRemoteAccessibility.connected!=service
                    || service.coverHongguoWindow()!=window){
                ui.feedback("红果连接已变化，请重试");
                return;
            }
            remember.run();
            if(!service.coverHongguoKey(session,window,KeyEvent.KEYCODE_DPAD_UP+action-1))
                ui.feedback("红果当前页面未响应，请重试");
        });
    }
    void volume(int step){
        if(!controlsAvailable())return;
        try{owner.getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,step,0);}
        catch(RuntimeException e){CoverExtension.toast(owner,"当前无法调整音量");}
    }
    private void shortcuts(){
        int count=0;
        Set<ComponentName> seen=new HashSet<>();
        PackageManager pm=owner.getPackageManager();
        for(String pin:new HomeStore(owner).pins()){
            ComponentName n=ComponentName.unflattenFromString(pin);
            if(n==null||CoverExtension.PKG.equals(n.getPackageName())||owner.getPackageName().equals(n.getPackageName())||!seen.add(n))continue;
            try{
                ActivityInfo info=pm.getActivityInfo(n,0);
                if(!info.exported||!info.enabled)continue;
                TextView item=label("app"+count);
                item.setText(info.loadLabel(pm));
                item.setOnClickListener(v->{
                    if(!valid() || television(owner)!=null || !new HomeStore(owner).pins().contains(pin))return;
                    try{
                        Intent i=Intent.makeMainActivity(n);
                        if(!owner.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(owner,CoverExtension.COVER,i))
                            throw new SecurityException();
                        owner.startActivity(i,ActivityOptions.makeBasic().setLaunchDisplayId(CoverExtension.COVER).toBundle());
                    }catch(RuntimeException denied){CoverExtension.toast(owner,"该应用无法在副屏打开");}
                });
                item.setVisibility(View.VISIBLE);
                if(++count==6)break;
            }catch(PackageManager.NameNotFoundException|SecurityException ignored){}
        }
        view("empty").setVisibility(count==0?View.VISIBLE:View.GONE);
        for(int i=count;i<6;i++)view("app"+i).setVisibility(View.GONE);
    }
    private void changed(){
        if(stopped)return;
        if(output>1){
            Display tv=television(owner);
            if(tv==null || tv.getDisplayId()!=output)invalidateOutput();
            else if(outputWire.changed(tv)){
                CoverSession.replacedOutput(owner,output);
                invalidateOutput();
            }
        }
        main.removeCallbacks(poll);main.postDelayed(poll,120);
    }
    public void onDisplayChanged(int id){changed();}
    public void onDisplayAdded(int id){changed();}
    public void onDisplayRemoved(int id){
        if(id==output){
            outputWire.clear();
            invalidateOutput();
        }
        if(id==CoverExtension.COVER)stop();else changed();
    }
    // A numeric ID can be reused before the delayed refresh. Drop old probes,
    // queued Back, fullscreen, rotation and setup as soon as the loss is visible.
    private void invalidateOutput(){
        rotationRequest=null;
        main.removeCallbacks(verify);
        clearTarget();
        if(ui!=null)ui.disconnected();
        detachTv();
        first=true;
        output=Display.INVALID_DISPLAY;
        state("未连接 HDMI");
    }
}
