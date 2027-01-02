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
 * A platform may accept an external start then defer it to another task.
 * Keep the window in the already allowed task. Only the signed peer supplies the
 * RemoteViews layout. No peer classes or pending intents are loaded here.
 */
final class CoverHost implements DisplayManager.DisplayListener {
    static final String LAYOUT="local.yueban.cover.LAYOUT";
    private static WeakReference<CoverHost> current=new WeakReference<>(null);
    private static WeakReference<Activity> closed=new WeakReference<>(null);
    private static int closedOutput=Display.INVALID_DISPLAY;
    private final Activity owner;
    private final int panelId;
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
            lease=SamsungCoverInput.lease(owner,output);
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
    // Observations only. Polling and repeat keys must not fill the process event history.
    private final Outcomes outcomes=new Outcomes();
    static final class Outcomes {
        enum Key {
            MIRROR("已请求并发输入，未验证响应"),
            DISPATCHED("已收到发送回执，未验证应用响应"),
            NAVIGATION("专用导航已受理，未验证画面变化"),
            WINDOW("窗口调用已返回，未验证画面变化"),
            FAILED("未确认送达"),
            NO_TARGET("控制目标不可用");
            final String text;
            Key(String text){this.text=text;}
        }
        private final EnumSet<Key> seen=EnumSet.noneOf(Key.class);
        private int lastOutput=Display.INVALID_DISPLAY;
        private boolean lastProjected,lastReady;
        void reset(){lastOutput=Display.INVALID_DISPLAY;seen.clear();}
        void window(int id,boolean projected,boolean ready){
            if(id==lastOutput && projected==lastProjected && ready==lastReady)return;
            lastOutput=id;lastProjected=projected;lastReady=ready;
            String status=projected?"备用投屏":"独立输出";
            status+=ready?"窗口就绪":"窗口未确认";
            CoverDiagnostics.info("电视窗口 "+status+"，输出="+id);
        }
        void key(Key result){
            if(seen.add(result))CoverDiagnostics.info("副屏按键 "+result.text);
        }
    }
    private static final ExecutorService rotations=Executors.newSingleThreadExecutor();
    private volatile Object rotationRequest;
    private boolean first=true,attempted=false,yieldToCards;
    private long projectionLease;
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
    private boolean userClosed,explicitExit;
    private boolean stopped;
    private final Runnable poll=this::refresh;
    private final Runnable verify=this::verifyTv;

    static boolean hasLayout(PackageInfo peer){
        return peer!=null && CnbRelease.code(peer)>=2 && peer.applicationInfo!=null
                && peer.applicationInfo.metaData!=null && peer.applicationInfo.metaData.getInt(LAYOUT)!=0;
    }
    static Display television(Context context){
        return DisplayRoute.read(context).mirror();
    }
    static int outputId(Context context){
        Display d=television(context);
        return d==null?Display.INVALID_DISPLAY:d.getDisplayId();
    }
    static boolean localController(Activity owner,DisplayRoute route){
        return owner instanceof HomeActivity && !route.ambiguous() && route.local(ScreenRoute.target(owner));
    }
    static boolean independent(DisplayRoute route,int sink){
        return route.confirmed() && route.id()==sink && route.television()!=null && !CoverSession.mirroring();
    }
    int output(){return output;}
    int playerDisplay(){
        int display=owner instanceof CoverRemoteActivity?SamsungCoverInput.SOURCE:output;
        return matches(display)?display:Display.INVALID_DISPLAY;
    }
    // A Presentation can attach to a different local panel than its owner.
    // Local shortcuts must follow the actual mounted panel in that case.
    static int attachedPanel(Activity owner){
        CoverHost h=current.get();
        return h!=null && h.owner==owner && h.valid()?h.panelId:Display.INVALID_DISPLAY;
    }
    static int attachedOutput(Activity owner){
        CoverHost h=current.get();
        return h!=null && h.owner==owner && h.valid()?h.output:-2;
    }
    private boolean matches(int display){
        if(output<0 || output==panelId || outputId(owner)!=output || !valid())return false;
        if(owner instanceof CoverRemoteActivity)
            return display==SamsungCoverInput.SOURCE && SamsungCoverInput.controls(owner,output);
        DisplayRoute route=DisplayRoute.read(owner);
        return display==output && projection==null && ScreenRoute.target(owner)==panelId
                && localController(owner,route) && independent(route,output);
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
                || selection.lease!=SamsungCoverInput.lease(owner,output)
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
        if(h!=null && h.owner instanceof CoverRemoteActivity && !h.stopped && h.output>=0
                && SamsungCoverInput.controls(h.owner,h.output) && desktop(home,SamsungCoverInput.SOURCE))
            h.origin=new WeakReference<>(home);
    }
    static boolean launchOnTv(Activity owner,int display,AppCatalog.Entry entry){
        CoverHost h=current.get();
        if(h==null || h.owner!=owner || !h.matches(display))return false;
        Activity visible=PhoneRemoteInput.televisionActivity(display,false);
        // A second app may cover the desktop. Only reuse this panel's original
        // desktop, never an arbitrary stopped task or the controller.
        Activity candidate=visible==null?h.origin.get():visible;
        HomeActivity home=desktop(candidate,display)?(HomeActivity)candidate:null;
        // A separate presentation display can be launched from the cover Home
        // even when the OS has not created a second desktop there.
        HomeActivity launcher=home;
        if(launcher==null && display==h.output && owner instanceof HomeActivity)
            launcher=(HomeActivity)owner;
        if(launcher==null)return false;
        ActivityManager manager=launcher.getSystemService(ActivityManager.class);
        if(manager==null || !manager.isActivityStartAllowedOnDisplay(launcher,display,
                UnifiedAppLaunch.intent(entry.component)))throw new SecurityException();
        if(!launcher.launchApplication(entry,display))return false;
        h.main.removeCallbacks(h.verify);
        h.cancelControls();
        if(owner instanceof CoverRemoteActivity && display==SamsungCoverInput.SOURCE)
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
            boolean same=display!=SamsungCoverInput.SOURCE || (choice!=null && choice==h.selected()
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
                || ScreenRoute.target(home)!=SamsungCoverInput.SOURCE || !h.matches(SamsungCoverInput.SOURCE))return null;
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
            if(h.owner instanceof CoverRemoteActivity && ScreenRoute.target(home)==SamsungCoverInput.SOURCE)
                h.origin.clear();
            return false;
        }
        int display=ScreenRoute.target(home);
        if(!h.matches(display)){
            if(display==SamsungCoverInput.SOURCE && h.owner instanceof CoverRemoteActivity && !h.stopped)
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
        if(home!=null && home.hasWindowFocus() && PhoneRemoteInput.televisionActivity(SamsungCoverInput.SOURCE,false)==home)
            returning(home);
    }
    // Merge resume and focus callbacks with any existing foreground query.
    // A delayed Home hint must never interrupt a newer submission or setup.
    static void verifyReturnedHome(CoverRemoteActivity panel){
        CoverHost h=current.get();
        if(h==null || h.owner!=panel || h.stopped || h.launchedPackage!=null || h.checking
                || h.ui==null || h.ui.launchPending() || !h.matches(SamsungCoverInput.SOURCE)
                || h.setupVisible(SamsungCoverInput.SOURCE))return;
        h.checkTarget(SamsungCoverInput.SOURCE);
    }
    static boolean ready(Activity owner,int id){
        CoverHost h=current.get();
        return h!=null && h.owner==owner && id>=0 && h.output==id && h.controlsAvailable()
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
                || !ui.remoteVisible() || ui.launchPending() || selected()!=null || !matches(SamsungCoverInput.SOURCE)
                || PhoneRemoteInput.televisionActivity(SamsungCoverInput.SOURCE,false)!=null)return false;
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
        target.probe(id,SamsungCoverInput.SOURCE,HongguoPhoneFocus.PACKAGE,(ok,remember)->{
            if(recovery!=request)return;
            recovery=null;
            if(current.get()!=this || output!=id || launchedPackage!=null || !ui.remoteVisible()
                    || ui.launchPending() || !matches(SamsungCoverInput.SOURCE))return;
            if(!ok || PhoneRemoteAccessibility.connected!=service || service.coverHongguoWindow()!=window
                    || PhoneRemoteInput.televisionActivity(SamsungCoverInput.SOURCE,false)!=null){
                readiness(false);
                return;
            }
            remember.run();
            bind(HongguoPhoneFocus.PACKAGE);
            if(request.firstKey>0 && SystemClock.elapsedRealtime()<request.until){
                hongguoSession=new Object();
                if(!service.coverHongguoKey(hongguoSession,window,KeyEvent.KEYCODE_DPAD_UP+request.firstKey-1)){
                    outcomes.key(Outcomes.Key.FAILED);
                    ui.feedback("红果当前页面未响应，请重试");
                }else outcomes.key(Outcomes.Key.NAVIGATION);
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
        boolean red=requireNavigation && display==SamsungCoverInput.SOURCE && HongguoPhoneFocus.PACKAGE.equals(pkg);
        PhoneRemoteAccessibility service=red?PhoneRemoteAccessibility.connected:null;
        int window=service==null?-1:service.coverHongguoWindow();
        if(red && window<0){
            cancelHongguo();
            if(pkg.equals(launchedPackage))readiness(false);
            result.accept(false);
            return;
        }
        long lease=SamsungCoverInput.lease(owner,output);
        checking=true;
        target.probe(output,display,pkg,(ok,remember)->{
            checking=false;
            if(current.get()!=this || !matches(display) || setupVisible(display)
                    || (display==SamsungCoverInput.SOURCE && lease!=SamsungCoverInput.lease(owner,output))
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
            readiness(SamsungCoverInput.controller(owner)
                    ? SamsungCoverInput.setupWindow(owner,output)!=null : PhoneRemoteInput.coverReady(display));
            return;
        }
        if(ui!=null && ui.launchPending())return;
        if(recoverHongguo(0) || recovery!=null)return;
        if(readyUntil!=0 && SystemClock.elapsedRealtime()>=readyUntil)readiness(false);
        if(checking)return;
        Selection next=selected();
        if(next!=null && ui!=null && display==SamsungCoverInput.SOURCE){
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
        h.outcomes.key(Outcomes.Key.FAILED);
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
        return show(a,panel,peer,false);
    }
    static String show(Activity a,Display panel,PackageInfo peer,boolean automatic){
        if(showing())return null;
        CoverHost h=null;
        try{
            h=new CoverHost(a,panel,peer);
            h.yieldToCards=automatic;
            h.window.show();
            closed.clear();
            current=new WeakReference<>(h);
            // On a physical device the decor can be unattached until the first
            // traversal. Validate its actual display only once the view is attached.
            h.window.getWindow().getDecorView().post(h::attached);
            return null;
        }catch(RuntimeException e){
            if(h!=null)h.stop();
            CoverDiagnostics.warn("副屏窗口 无法挂载",e);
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
                CoverDiagnostics.attachment(owner,window.getWindow());
                if(!home.coverStartup.allowed())CoverExtension.toast(owner,"副屏窗口未就绪，请重新打开悦伴");
            }else if(!userClosed){
                CoverDiagnostics.info("副屏窗口 并发遥控未挂载");
                CoverExtension.toast(owner,"副屏窗口未就绪，请从小副屏打开悦伴");
            }
            stop();
            return;
        }
        if(owner instanceof CoverRemoteActivity && !CoverSession.panelReady((CoverRemoteActivity)owner)){
            CoverDiagnostics.info("副屏窗口 并发会话未就绪，未接管");
            stop();return;
        }
        if(owner instanceof HomeActivity)((HomeActivity)owner).coverStartup.attached();
        CoverDiagnostics.info((owner instanceof CoverRemoteActivity
                ?"副屏窗口 并发遥控已挂载":"副屏窗口 普通面板已挂载")+"，输出="+outputId(owner));
        displays.registerDisplayListener(this,main);
        refresh();
        if(!stopped && owner instanceof CoverRemoteActivity remote)CoverSession.mounted(remote);
    }
    private CoverHost(Activity a, Display panel,PackageInfo peer){
        owner=a;
        panelId=panel.getDisplayId();
        target=new CoverTarget(a);
        installedAt=peer.lastUpdateTime;
        displays=a.getSystemService(DisplayManager.class);
        int theme=android.R.style.Theme_Material_NoActionBar;
        boolean v2=peer.applicationInfo.metaData.getInt(CoverV2.UI)==2;
        window=v2?CoverV2.window(a,panel,theme):ScreenRoute.target(a)==panelId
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
        return d!=null && d.getDisplayId()==panelId && d.isValid();
    }
    boolean valid(){
        if(stopped||owner.isFinishing()||owner.isDestroyed()||!onPanel()||!CoverExtension.enabled(owner)
                ||CoverExtension.locked(owner))return false;
        if(!DisplayRoute.read(owner).local(panelId))return false;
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
        DisplaySession.Exit exit=null;
        if(current.get()==this){
            current.clear();
            if(userClosed){
                exit=DisplaySession.exit(owner,output,explicitExit);
                closed=new WeakReference<>(owner);
                closedOutput=output;
            }
        }
        if(window.isShowing())window.dismiss();
        if(owner instanceof CoverRemoteActivity)CoverSession.closed((CoverRemoteActivity)owner,userClosed,exit);
    }
    void exitControl(){explicitExit=true;close();}
    void close(){userClosed=true;stop();}
    private void detachTv(){
        CoverTv previous=projection;
        projection=null;
        if(previous!=null){
            DisplaySession.presentation(owner,previous.id,projectionLease,false);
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
        int source=mirror?SamsungCoverInput.SOURCE:sink;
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
        long serial=SamsungCoverInput.lease(owner,sink);
        long connection=DisplaySession.connection(app);
        Object request=new Object();
        rotationRequest=request;
        rotations.execute(()->{
            String result;
            try{
                result=MirrorSettings.rotateCoverOutput(app,tv,direction,
                        ()->rotationRequest==request && !CoverExtension.locked(app)
                                && DisplaySession.sameConnection(connection)
                                && (mirror?CoverSession.controlsOutput(sink,serial)
                                :DisplayRoute.read(app).local(panelId) && independent(DisplayRoute.read(app),sink)
                                && CoverExtension.independentOutput(app,tv)));
            }catch(Exception | LinkageError unavailable){
                result=MirrorSettings.problem(unavailable);
            }
            String message=result;
            main.post(()->{
                if(rotationRequest!=request)return;
                rotationRequest=null;
                if(output==sink && matches(source) && DisplaySession.connection(owner)==connection
                        && (!mirror || serial==SamsungCoverInput.lease(owner,sink)))ui.feedback(message);
            });
        });
    }
    void restore(){
        if(!valid()){stop();return;}
        if(output>=0 && output==outputId(owner)){
            if(owner instanceof CoverRemoteActivity || launchedPackage!=null){
                // Refresh control without launching a second home over the user's app.
                CoverDiagnostics.info("恢复双屏 刷新现有控制目标");
                cancelControls();
                readyUntil=0;
                if(owner instanceof CoverRemoteActivity){
                    Activity front=PhoneRemoteInput.televisionActivity(SamsungCoverInput.SOURCE,false);
                    if(desktop(front,SamsungCoverInput.SOURCE) && front.hasWindowFocus())clearTarget();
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
            if(owner instanceof HomeActivity && !DisplaySession.blocked(owner,output)
                    && (projection!=null || !PhoneRemoteInput.coverReady(output))
                    && CoverSession.retry((HomeActivity)owner)){
                CoverDiagnostics.info("恢复双屏 已请求重新建立并发");
                return;
            }
        }
        CoverDiagnostics.info("恢复双屏 仅重新检查输出窗口");
        refresh();
    }
    private boolean present(Display tv){
        if(!(owner instanceof HomeActivity) || projection!=null || !DeviceCapabilities.isPresentation(tv)
                || ScreenRoute.target(owner)!=panelId || !DeviceCapabilities.wiredMirror(tv)
                || !valid() || !window.isShowing() || output!=outputId(owner))return false;
        try{
            HomeActivity home=(HomeActivity)owner;
            CoverTv p=new CoverTv(home,tv);
            projectionLease=DisplaySession.connection(home);
            rotationRequest=null;
            projection=p;
            p.setOnDismissListener(d->{
                if(projection==p){detachTv();if(!stopped)state(CONTROL_ERROR);}
            });
            p.show();
            Display actual=p.getWindow().getDecorView().getDisplay();
            if(!p.isShowing() || actual==null || !actual.isValid() || actual.getDisplayId()!=output
                    || output!=outputId(owner) || projectionLease!=DisplaySession.connection(owner) || !valid()){
                detachTv();
                return false;
            }
            home.project(p);
            CoverDiagnostics.info("电视窗口 已创建备用投屏窗口，输出="+output);
            p.getWindow().getDecorView().post(()->{
                if(!stopped && p==projection && PhoneRemoteInput.coverReady(output))windowState(true);
            });
            return true;
        }catch(RuntimeException unavailable){
            CoverDiagnostics.warn("电视窗口 备用投屏窗口不可用，输出="+output,unavailable);
            detachTv();
            return false;
        }
    }
    private void state(String message){
        if(ui!=null)ui.update(message);
        else label("title").setText("已连接".equals(message)?"电视遥控":message);
    }
    private void windowState(boolean ready){
        if(ready && projection!=null)DisplaySession.presentation(owner,output,projectionLease,true);
        outcomes.window(output,projection!=null,ready);
        state(ready?"已连接":CONTROL_ERROR);
    }
    private void refresh(){
        main.removeCallbacks(poll);
        if(!valid()){stop();return;}
        Display tv=television(owner);
        int next=tv==null?Display.INVALID_DISPLAY:tv.getDisplayId();
        if(!first && output==Display.INVALID_DISPLAY && next>=0 && yieldToCards
                && owner instanceof HomeActivity home && home.coverStartup.fallback==null){
            // A late cable must go through exactly the same preflight as cold start.
            // Drop only the automatic, previously unplugged dialog. The owner stays.
            stop();
            home.scheduleOutputRefresh();
            return;
        }
        boolean replaced=outputWire.changed(tv);
        if(output>=0 && (next!=output || replaced)){
            if(next==output)CoverSession.replacedOutput(owner,output);
            invalidateOutput();
        }
        if(first || next!=output){
            outcomes.reset();
            rotationRequest=null;
            clearTarget();
            first=false;attempted=false;
            main.removeCallbacks(verify);
            detachTv();
            output=next;
            boolean wired=tv!=null;
            if(wired)yieldToCards=true;
            if(ui!=null)ui.select(wired?0:1);
            else{
                view("remote").setVisibility(wired?View.VISIBLE:View.GONE);
                view("apps").setVisibility(wired?View.GONE:View.VISIBLE);
                if(!wired)shortcuts();
            }
            state(wired?CONNECTING:ui!=null?"未连接 HDMI":"常用应用");
        }
        if(owner instanceof CoverRemoteActivity){
            if(!SamsungCoverInput.controls(owner,output)){stop();return;}
            confirmReturn();
            checkTarget(SamsungCoverInput.SOURCE);
            main.postDelayed(poll,2000);
            return;
        }
        // A session may finish after the display callback. Keep checking until the
        // physical cover owns the home again. A manually opened local panel stays open.
        if(tv==null && yieldToCards && owner instanceof HomeActivity && (Flip5Cards.active((HomeActivity)owner)||((HomeActivity)owner).localMinimalShown())){
            stop();
            return;
        }
        if(tv!=null){
            if(launchedPackage!=null && !PhoneRemoteInput.coverReady(output)){
                checkTarget(output);
                main.postDelayed(poll,2000);
                return;
            }
            if(!attempted && DeviceCapabilities.isPresentation(tv) && !PhoneRemoteInput.coverReady(output)){
                View controller=window.getWindow().getDecorView();
                if(ScreenRoute.target(owner)==panelId && controller.hasWindowFocus()){
                    attempted=true;
                    DisplaySession.request(owner,output,controller,()->present(tv));
                }
                main.postDelayed(verify,1800);
            }
            if(PhoneRemoteInput.coverReady(output))windowState(true);
            else if(!main.hasCallbacks(verify))windowState(false);
        }else if(ui!=null)ui.update("未连接 HDMI");
        main.postDelayed(poll,2000);
    }
    private void verifyTv(){
        if(owner instanceof CoverRemoteActivity || launchedPackage!=null)return;
        if(!valid()){stop();return;}
        Display tv=television(owner);
        if(tv==null || output!=tv.getDisplayId())return;
        windowState(PhoneRemoteInput.coverReady(output));
    }
    private boolean controlsAvailable(){
        if(!valid()){stop();return false;}
        if(output<0 || output==panelId || output!=outputId(owner))return false;
        if(SamsungCoverInput.controller(owner))return SamsungCoverInput.controls(owner,output);
        DisplayRoute route=DisplayRoute.read(owner);
        return independent(route,output) && route.local(panelId);
    }
    void send(int action){
        if(!controlsAvailable()){outcomes.key(Outcomes.Key.NO_TARGET);return;}
        if(action==7){discardSelection(owner);cancelHongguo();origin.clear();}
        if(action>=1 && action<=6 && owner instanceof CoverRemoteActivity && setupVisible(SamsungCoverInput.SOURCE)){
            if(!matches(SamsungCoverInput.SOURCE))return;
            try{SamsungCoverInput.setupKey(owner,output,action);outcomes.key(Outcomes.Key.WINDOW);}
            catch(PhoneSetupConfig.InputError | RuntimeException lost){
                outcomes.key(Outcomes.Key.FAILED);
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
            if(action>=1 && action<=6 && launchedPackage!=null)appKey(SamsungCoverInput.SOURCE,action);
            else {
                outcomes.key(SamsungCoverInput.key(owner,output,action)
                        ? Outcomes.Key.MIRROR : Outcomes.Key.NO_TARGET);
            }
            return;
        }
        if(action>=1 && action<=6 && launchedPackage!=null && !PhoneRemoteInput.coverReady(output)){
            if(action==6 && RetroGames.PACKAGE.equals(launchedPackage)
                    && PhoneRemoteAccessibility.connected!=null
                    && RetroSession.phone(PhoneRemoteAccessibility.connected,output))return;
            appKey(output,action);
            return;
        }
        try{PhoneRemoteInput.coverKey(owner,output,action);outcomes.key(Outcomes.Key.WINDOW);}
        catch(PhoneSetupConfig.InputError e){outcomes.key(Outcomes.Key.FAILED);CoverExtension.toast(owner,e.getMessage());}
        catch(RuntimeException e){outcomes.key(Outcomes.Key.FAILED);CoverExtension.toast(owner,"请确认电视已连接并重新打开悦伴");}
    }
    void pendingBack(){
        if(controlsAvailable() && launchedPackage!=null)
            appKey(owner instanceof CoverRemoteActivity?SamsungCoverInput.SOURCE:output,6);
    }
    private void appKey(int display,int action){
        if(!matches(display))return;
        if(action==6)cancelHongguo();
        if(owner instanceof CoverRemoteActivity && display==SamsungCoverInput.SOURCE
                && HongguoPhoneFocus.PACKAGE.equals(launchedPackage) && action>=1 && action<=5){
            navigateHongguo(action);
            return;
        }
        if(owner instanceof CoverRemoteActivity && display==SamsungCoverInput.SOURCE
                && DouyinPhoneRemote.supports(launchedPackage) && action>=1 && action<=5
                && PhoneRemoteAccessibility.connected!=null){
            navigateDouyin(launchedPackage,action,PhoneRemoteAccessibility.connected);
            return;
        }
        int id=output;
        target.request(id,display,launchedPackage,action,ok->{
            if(!ok)unavailable(owner,id);
            else if(!stopped && output==id && current.get()==this)outcomes.key(Outcomes.Key.DISPATCHED);
        });
    }
    private long douyinGeneration;
    private void navigateDouyin(String pkg,int action,PhoneRemoteAccessibility service){
        if(ui==null || !ui.remoteVisible() || ui.launchPending() || service==null)return;
        int window=service.coverDouyinWindow(pkg);
        if(window<0){ui.feedback("请确认抖音在电视前台");return;}
        long generation=douyinGeneration;
        int id=output;
        long until=SystemClock.elapsedRealtime()+1800;
        target.probe(id,SamsungCoverInput.SOURCE,pkg,(ok,remember)->{
            if(current.get()!=this || output!=id || generation!=douyinGeneration || !pkg.equals(launchedPackage)
                    || ui==null || !ui.remoteVisible() || ui.launchPending() || !matches(SamsungCoverInput.SOURCE))return;
            if(!ok || SystemClock.elapsedRealtime()>=until || PhoneRemoteAccessibility.connected!=service
                    || service.coverDouyinWindow(pkg)!=window){
                ui.feedback("抖音连接已变化，请重试");
                return;
            }
            remember.run();
            if(service.coverDouyinKey(pkg,window,KeyEvent.KEYCODE_DPAD_UP+action-1)){
                outcomes.key(Outcomes.Key.NAVIGATION);
            }else{
                outcomes.key(Outcomes.Key.FAILED);
                ui.feedback("此页面请使用触控区");
            }
        });
    }
    void cancelHongguo(){
        douyinGeneration++;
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
                && HongguoPhoneFocus.PACKAGE.equals(h.launchedPackage) && h.matches(SamsungCoverInput.SOURCE);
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
        target.probe(id,SamsungCoverInput.SOURCE,HongguoPhoneFocus.PACKAGE,(ok,remember)->{
            if(output!=id || !navigatingHongguo(session))return;
            if(!ok || SystemClock.elapsedRealtime()>=until || PhoneRemoteAccessibility.connected!=service
                    || service.coverHongguoWindow()!=window){
                ui.feedback("红果连接已变化，请重试");
                return;
            }
            remember.run();
            if(!service.coverHongguoKey(session,window,KeyEvent.KEYCODE_DPAD_UP+action-1)){
                outcomes.key(Outcomes.Key.FAILED);
                ui.feedback("红果当前页面未响应，请重试");
            }else outcomes.key(Outcomes.Key.NAVIGATION);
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
                    if(!valid() || !DisplayRoute.read(owner).noOtherOutput(panelId)
                            || !new HomeStore(owner).pins().contains(pin))return;
                    try{
                        Intent i=Intent.makeMainActivity(n);
                        if(!owner.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(owner,panelId,i))
                            throw new SecurityException();
                        owner.startActivity(i,ActivityOptions.makeBasic().setLaunchDisplayId(panelId).toBundle());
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
        if(output>=0){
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
        if(id==panelId)stop();else changed();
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
