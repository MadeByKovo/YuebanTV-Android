package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import java.lang.ref.WeakReference;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static local.yueban.independent.DisplayPolicy.*;

/** Process-local owner of the decision to start a second Yueban window.
 * All mutations happen on the main looper. Never persist an ID as authority. */
final class DisplaySession implements DisplayManager.DisplayListener {
    private static final String REQUEST = "local.yueban.android.display.request";
    private static volatile DisplaySession current;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CoverWire wire = new CoverWire();
    private volatile long generation = 1;
    private int target = Display.INVALID_DISPLAY;
    private int interrupted = Display.INVALID_DISPLAY;
    private Pending pending = Pending.NONE;
    private String ticket;
    private boolean exited, existing;
    private WeakReference<HomeActivity> confirmedOwner = new WeakReference<>(null);
    private WeakReference<Activity> touched = new WeakReference<>(null);
    private int touchedDisplay = Display.INVALID_DISPLAY;

    private DisplaySession(Context context) { app = context; }

    static void install(Application app) { session(app); }

    private static DisplaySession session(Context context) {
        if (Looper.myLooper()!=Looper.getMainLooper()) throw new IllegalStateException("主线程选屏");
        Context app = context.getApplicationContext();
        if (current==null || current.app!=app) {
            current = new DisplaySession(app);
            DisplayManager manager = app.getSystemService(DisplayManager.class);
            if (manager!=null) manager.registerDisplayListener(current,current.main);
        }
        return current;
    }

    private void reset(int id) {
        generation++;
        target = id;
        pending = Pending.NONE;
        existing = exited = false;
        exitStamp=null;
        confirmedOwner.clear();
        ticket = null;
        touched.clear();
        wire.clear();
    }

    private DisplayRoute inspect() { return inspect(Display.INVALID_DISPLAY); }

    private DisplayRoute inspect(int added) {
        long previous=generation;
        DisplayRoute route = DisplayRoute.read(app);
        try {
            // A second cable temporarily removes the unique selection. It
            // cannot turn the first cable into a new launch opportunity.
            if (route.ambiguous() && target>=0 && (pending!=Pending.NONE || exited || existing))
                interrupted=target;
            if (route.disconnected()) interrupted=Display.INVALID_DISPLAY;
            if (target!=route.id() || wire.changed(route.cable())) {
                reset(route.id());
                if (target>=0 && target==interrupted) {
                    pending=Pending.OUTCOME_UNKNOWN;
                    interrupted=Display.INVALID_DISPLAY;
                }
                wire.changed(route.cable());
                CoverDiagnostics.observed("连接 "+generation+"  "+route.summary());
            }
        } catch (RuntimeException | LinkageError unavailable) {
            reset(Display.INVALID_DISPLAY);
        }
        // Keep the original display evidence even when routing cannot pick a target.
        // Diagnostic failures must never invalidate a working session.
        if (added>=0 || (generation!=previous && target>=0))
            CoverDiagnostics.connection(app,generation,added,target);
        return route;
    }

    @Override public void onDisplayAdded(int id) { inspect(id); }
    @Override public void onDisplayChanged(int id) { inspect(); }
    @Override public void onDisplayRemoved(int id) {
        if (id==interrupted) interrupted=Display.INVALID_DISPLAY;
        if (id==target) reset(Display.INVALID_DISPLAY);
        if (id==touchedDisplay) touched.clear();
        inspect();
    }

    static long connection(Context app) {
        DisplaySession s = session(app);
        s.inspect();
        return s.generation;
    }

    // Worker-side observation only. Never refresh the inventory off the main looper.
    static long observedConnection() {
        DisplaySession s=current;
        return s==null ? 0 : s.generation;
    }
    static boolean sameConnection(long generation) {
        DisplaySession s = current;
        return s!=null && s.generation==generation;
    }

    static void touch(Activity owner,MotionEvent event) {
        if (event.getActionMasked()!=MotionEvent.ACTION_DOWN || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                || (event.getFlags() & MotionEvent.FLAG_WINDOW_IS_OBSCURED)!=0) return;
        InputDevice device;
        try { device=event.getDevice(); }
        catch (RuntimeException unavailable) { return; }
        if (device==null || device.isVirtual()) return;
        DisplaySession s = session(owner);
        DisplayRoute route = s.inspect();
        int id=ScreenRoute.target(owner);
        if (!route.local(id) || !usable(owner,owner.getWindow().peekDecorView(),id)) return;
        if (s.touched.get()!=owner || s.touchedDisplay!=id) {
            s.touched=new WeakReference<>(owner);
            s.touchedDisplay=id;
            CoverDiagnostics.observed("本机触摸已观察  窗口="+id);
        }
    }

    private static boolean usable(Activity owner,View root,int id) {
        if (owner.isDestroyed() || owner.isFinishing() || owner.isInMultiWindowMode()
                || root==null || !root.isAttachedToWindow() || !root.isShown()
                || root.getWindowVisibility()!=View.VISIBLE || !root.hasWindowFocus()) return false;
        Display actual=root.getDisplay();
        PowerManager power=owner.getSystemService(PowerManager.class);
        return actual!=null && actual.isValid() && actual.getDisplayId()==id && ScreenRoute.target(owner)==id
                && power!=null && power.isInteractive() && !CoverExtension.locked(owner);
    }

    // Use only a currently visible local window. A sleeping/missing logical
    // default display neither vetoes the local window nor proves another task.
    static void observe(Activity owner) {
        DisplaySession s=session(owner);
        DisplayRoute route=s.inspect();
        int id=ScreenRoute.target(owner);
        if (id==s.target && s.target>=0) {
            s.confirm();
            return;
        }
        if (s.ticket!=null && s.ticket.equals(owner.getIntent().getStringExtra(REQUEST))) {
            s.pending=Pending.WRONG_WINDOW;
            CoverDiagnostics.observed("独立桌面未落在所选输出，保留本机，不重复启动");
            return;
        }
        if (route.disconnected()) return;
        View view=owner.getWindow().peekDecorView();
        String action=CoverSession.mirroring()?"沿用并发会话":
                s.exited?"已退出，不自动接管":s.confirm()?"沿用已有电视窗口":
                s.pending!=Pending.NONE?"已提交，仅核对窗口":"保留本机和系统镜像";
        CoverDiagnostics.observed("统一选屏  "+route.summary()+"  本机窗口="+id
                +(usable(owner,view,id)?" 已获焦点":" 待核对")+"  "+action);
    }

    private boolean confirm() {
        if (target<0 || exited || pending==Pending.WRONG_WINDOW) return false;
        Activity actual=PhoneRemoteInput.televisionActivity(target,false);
        if (!(actual instanceof HomeActivity)) return false;
        String receipt=actual.getIntent().getStringExtra(REQUEST);
        if (!java.util.Objects.equals(ticket,receipt)) return false;
        View root=actual.getWindow().peekDecorView();
        if (root==null || !root.isAttachedToWindow() || !root.isLaidOut() || root.getDisplay()==null
                || !root.getDisplay().isValid() || root.getDisplay().getDisplayId()!=target) return false;
        if (!existing) CoverDiagnostics.observed("独立桌面  已核对悦伴窗口，输出="+target);
        confirmedOwner=new WeakReference<>((HomeActivity)actual);
        existing=true;
        pending=Pending.NONE;
        return true;
    }

    static void finished(HomeActivity owner) {
        if (!owner.isFinishing() || owner.isChangingConfigurations()) return;
        DisplaySession s=session(owner);
        if (s.confirmedOwner.get()!=owner) return;
        s.inspect();
        if (s.confirmedOwner.get()!=owner || s.target!=ScreenRoute.target(owner) || !s.existing) return;
        s.confirmedOwner.clear();
        s.ticket=null;
        s.pending=Pending.NONE;
        s.existing=false;
        s.exitStamp=null;
        s.exited=true; // Leave reopening to an explicit local action.
    }

    private static Playback playback(Activity owner,int output) {
        try {
            AudioManager audio=owner.getSystemService(AudioManager.class);
            if (audio==null) return Playback.UNKNOWN;
            if (audio.isMusicActive()) return Playback.PLAYING;
            // A stopped TV task could be behind a player. Never bring it to front.
            if (PhoneRemoteInput.televisionActivity(output,true)!=null
                    || PhoneRemoteInput.televisionActivity(output,false)!=null) return Playback.UNKNOWN;
            return Playback.IDLE;
        } catch (RuntimeException unavailable) { return Playback.UNKNOWN; }
    }

    private static Capability permission(Activity a,Display tv) {
        try {
            if (!a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS))
                return Capability.NO;
            if (Build.VERSION.SDK_INT<29) return Capability.YES;
            ActivityManager manager = a.getSystemService(ActivityManager.class);
            if (manager==null) return Capability.UNKNOWN;
            return manager.isActivityStartAllowedOnDisplay(a,tv.getDisplayId(),new Intent(a,HomeActivity.class))
                    ? Capability.YES : Capability.NO;
        } catch (RuntimeException unavailable) { return Capability.UNKNOWN; }
    }

    /** A user action from Display settings, or the already mounted, signed cover
     * controller. An ordinary cable event alone never requests a second task. */
    static boolean request(Activity owner,int output,View controller,BooleanSupplier present) {
        DisplaySession s=session(owner);
        DisplayRoute route=s.inspect();
        int local=ScreenRoute.target(owner);
        if (output<0 || output!=s.target || output==local || CoverSession.mirroring()
                || route.television()==null || !route.confirmed() || !route.local(local)) return false;
        if (present==null) {s.exited=false;s.exitStamp=null;} // explicit local request
        boolean focused=usable(owner,controller,local);
        boolean verified=present==null || (s.touched.get()==owner && s.touchedDisplay==local)
                || (CoverHost.attachedOutput(owner)==output && CoverHost.showing());
        boolean ready=s.confirm();
        Window window=ready ? new Window(s.generation,output,output,true,true,true,true) : null;
        Pending state=s.existing && !ready ? Pending.OUTCOME_UNKNOWN : s.pending;
        Capability capability=permission(owner,route.television());
        Snapshot snapshot=new Snapshot(s.generation,route.screens(capability,
                present==null?Capability.NO:Capability.YES),new Control(local,verified,focused),window,
                new Session(s.generation,output,state,false),focused,s.exited,true,playback(owner,output));
        Decision decision=decide(snapshot);
        CoverDiagnostics.observed("选屏  本机="+local+" 输出="+output+"  "+decision.reason());
        if (decision.action()==Action.KEEP_SEPARATE) return true;
        if (decision.action()!=Action.TRY_ACTIVITY && decision.action()!=Action.TRY_PRESENTATION) return false;
        if (!s.stillValid(snapshot.generation(),owner,controller,local,output)) return false;
        if (decision.action()==Action.TRY_ACTIVITY) {
            s.ticket=UUID.randomUUID().toString();
            s.pending=Pending.SUBMITTED;
            Intent intent=new Intent(owner,HomeActivity.class).putExtra(REQUEST,s.ticket)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            try {
                owner.startActivity(intent,ActivityOptions.makeBasic().setLaunchDisplayId(output).toBundle());
            } catch (SecurityException | android.content.ActivityNotFoundException denied) {
                s.ticket=null;
                s.pending=Pending.ACTIVITY_REFUSED;
                CoverDiagnostics.observed("独立桌面  系统明确拒绝，输出="+output);
            } catch (RuntimeException uncertain) {
                s.pending=Pending.OUTCOME_UNKNOWN;
                CoverDiagnostics.observed("独立桌面  提交结果不明，保留本机");
                return false;
            }
            if (s.pending!=Pending.ACTIVITY_REFUSED) {
                CoverDiagnostics.observed("独立桌面  已提交到 "+output+"，待核对窗口");
                if (s.ticket!=null) s.verify(snapshot.generation(),s.ticket,0);
                return true;
            }
        }
        if (present==null || !s.stillValid(snapshot.generation(),owner,controller,local,output)) return false;
        s.pending=Pending.SUBMITTED;
        boolean shown=present.getAsBoolean();
        if (s.generation==snapshot.generation()) s.pending=shown?Pending.SUBMITTED:Pending.PRESENTATION_REFUSED;
        return shown;
    }

    private boolean stillValid(long lease,Activity owner,View controller,int local,int output) {
        DisplayRoute route=inspect();
        return generation==lease && target==output && route.confirmed() && route.television()!=null
                && !exited && !CoverSession.mirroring() && route.local(local)
                && usable(owner,controller,local) && playback(owner,output)==Playback.IDLE;
    }

    private void verify(long lease,String submitted,int attempt) {
        inspect();
        if (lease!=generation || !submitted.equals(ticket) || exited || pending!=Pending.SUBMITTED || confirm()) return;
        if (attempt<12) main.postDelayed(()->verify(lease,submitted,attempt+1),150);
        else {
            pending=Pending.OUTCOME_UNKNOWN;
            CoverDiagnostics.observed("独立桌面  暂未确认窗口，只观察，不叠加展示");
        }
    }

    static void presentation(Activity owner,int output,long lease,boolean visible) {
        DisplaySession s=session(owner);
        if (s.generation!=lease || s.target!=output || s.ticket!=null) return;
        if (visible && s.pending==Pending.SUBMITTED) {
            s.pending=Pending.NONE;
            s.existing=true;
        } else if (!visible && s.existing) {
            s.existing=false;
            s.pending=Pending.PRESENTATION_REFUSED;
        }
    }

    static void exit(Activity owner,int id) {
        exit(owner,id,false);
    }

    // Object identity separates two exits even on the same physical connection.
    static final class Exit {
        final long generation;
        final int output;
        private Exit(long generation,int output){this.generation=generation;this.output=output;}
    }
    private volatile Exit exitStamp;
    static Exit exit(Activity owner,int id,boolean explicit) {
        DisplaySession s=session(owner);
        if(id<0 || s.target!=id)return null;
        s.exitStamp=explicit && !s.exited && owner instanceof CoverRemoteActivity
                && CoverSession.controlLease(owner,id)>=0 ? new Exit(s.generation,id):null;
        s.exited=true;
        return s.exitStamp;
    }

    // Only the launcher callback can claim this object. No automatic path
    // receives it. On the worker only immutable/volatile identity is read.
    static final class Reopen {
        final Exit exit;
        final long until;
        final int task;
        private enum Phase { NEW, CLAIMED, CHECKED, BOUND, SPENT }
        private volatile Phase phase=Phase.NEW;
        private long request;
        private Reopen(Exit exit,long until,int task){
            this.exit=exit;this.until=until;this.task=task;
        }
        boolean claim(){
            if(phase!=Phase.NEW)return false;
            phase=Phase.CLAIMED;
            return true;
        }
        void reject(){phase=Phase.SPENT;}
        void finishRoute(){if(phase!=Phase.BOUND || request==0)reject();}
        private boolean matches(DisplaySession s,int id){
            return s!=null && s.exitStamp==exit && s.generation==exit.generation
                    && s.target==id && exit.output==id && s.exited && !s.existing
                    && s.pending==Pending.NONE && s.ticket==null
                    && android.os.SystemClock.elapsedRealtime()<until;
        }
        boolean check(Context app,int id,boolean atBegin){
            if(phase!=(atBegin?Phase.CHECKED:Phase.CLAIMED))return false;
            phase=Phase.SPENT;
            DisplaySession s=session(app);
            s.inspect();
            if(!matches(s,id))return false;
            phase=atBegin?Phase.BOUND:Phase.CHECKED;
            return true;
        }
        boolean matchesRequest(long generation,int id){
            if(phase==Phase.BOUND && request==0 && generation==exit.generation && matches(current,id))return true;
            reject();return false;
        }
        boolean bind(long generation,int id,long ticket){
            if(ticket<=0 || !matchesRequest(generation,id)){reject();return false;}
            request=ticket;
            return true;
        }
        boolean live(long generation,int id,long ticket){
            DisplaySession s=current;
            return phase==Phase.BOUND && ticket>0 && request==ticket && generation==exit.generation
                    && id==exit.output && s!=null && s.exitStamp==exit && s.generation==generation
                    && android.os.SystemClock.elapsedRealtime()<until;
        }
        boolean commit(long generation,int id,long ticket,Exit dismissal){
            DisplaySession s=current;
            boolean ok=live(generation,id,ticket) && dismissal==exit && matches(s,id);
            reject(); // including a failed commit, never retry it
            if(!ok)return false;
            s.exitStamp=null;
            s.exited=false;
            return true;
        }
    }
    static boolean explicitExit(int id){
        DisplaySession s=current;
        return s!=null && s.exitStamp!=null && s.exitStamp.output==id;
    }
    static Reopen icon(int task,long until){
        DisplaySession s=current;
        return s==null || s.exitStamp==null || task<0 ? null:new Reopen(s.exitStamp,until,task);
    }

    static boolean blocked(Context app,int id) {
        DisplaySession s=session(app);
        s.inspect();
        return id>=0 && id==s.target && (s.exited || s.pending!=Pending.NONE || s.existing);
    }

    static void uncertain(Context app,int id) {
        DisplaySession s=session(app);
        s.inspect();
        if (id>=0 && s.target==id) s.pending=Pending.OUTCOME_UNKNOWN;
    }
}
