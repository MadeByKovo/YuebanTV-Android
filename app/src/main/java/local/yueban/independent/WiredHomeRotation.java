package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;

/** Keeps the existing landscape choice during a wired mirror session, even outside Home. */
final class WiredHomeRotation implements DisplayManager.DisplayListener {
    private final Context app;
    private final DisplayManager displays;
    private final HomeRotation rotation;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferencesChanged =
            (preferences, key) -> {
                if ("home_orientation".equals(key) || "enabled".equals(key) || "apple_tv".equals(key) || "material".equals(key)) {
                    schedule();
                }
            };
    private boolean holding;
    // A mirror can change posture on one cable. Never use a display number
    // alone to carry a lock through a reconnect or a replacement controller.
    private long mirrorConnection;
    private long coverLease=-1;
    private volatile long focusChange;
    private boolean inventoryDirty;
    private boolean firstCheck = true;

    private WiredHomeRotation(Context app, DisplayManager displays) {
        this.app = app;
        this.displays = displays;
        rotation = new HomeRotation(app, true);
    }

    static WiredHomeRotation install(Context app) {
        DisplayManager displays = app.getSystemService(DisplayManager.class);
        if (displays == null) return null;
        WiredHomeRotation watcher = new WiredHomeRotation(app, displays);
        displays.registerDisplayListener(watcher, watcher.handler);
        app.getSharedPreferences("home", 0).registerOnSharedPreferenceChangeListener(watcher.preferencesChanged);
        app.getSharedPreferences("manual_rotation", 0)
                .registerOnSharedPreferenceChangeListener(watcher.preferencesChanged);
        app.getSharedPreferences("home_appearance", 0)
                .registerOnSharedPreferenceChangeListener(watcher.preferencesChanged);
        CoverExtension.prefs(app).registerOnSharedPreferenceChangeListener(watcher.preferencesChanged);
        CoverDiagnostics.displays(app,"进程启动");
        watcher.schedule();
        MirrorSettings.scheduleUnplug(app);
        return watcher;
    }

    void schedule() {
        handler.removeCallbacks(refresh);
        handler.post(refresh);
    }

    // Read the resumed window on the main thread. A stopped Home behind
    // the player, the cover remote and a separate presentation do not own 0.
    private static HomeActivity focusedHome() {
        android.app.Activity a=PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false);
        return a!=null && a.getClass()==HomeActivity.class && a.hasWindowFocus() ? (HomeActivity)a : null;
    }
    static boolean innerHomeFocused() { return focusedHome()!=null; }

    void windowChanged() {
        focusChange++;
        if (CoverSession.active()) rotation.deferInner(mirrorConnection==0 && !innerHomeFocused());
        else if (mirrorConnection==0 && !SamsungCoverHardware.hasOpenMirror()) return;
        schedule();
    }

    boolean holds(Display source) {
        return source.getDisplayId() == Display.DEFAULT_DISPLAY && shouldHold(source,DisplayRoute.read(app),focusedHome());
    }

    private boolean ownsDefaultHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo target = app.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return ownsDefaultHome(app, target);
    }

    static boolean ownsDefaultHome(Context app, ResolveInfo target) {
        return target != null && target.activityInfo != null
                && app.getPackageName().equals(target.activityInfo.packageName)
                && HomeActivity.class.getName().equals(target.activityInfo.name);
    }

    static boolean landscapeSelected(Context app) {
        return new HomeStore(app).homeOrientation() == 1
                && !app.getSharedPreferences("manual_rotation", 0).getBoolean("enabled", false);
    }

    private boolean openMirrorLive(Display sink,long connection) {
        int id=sink.getDisplayId();
        SamsungMirrorFit proof=SamsungCoverHardware.openMirror(id,connection);
        return proof!=null && sink.isValid() && sink.getState()==Display.STATE_ON
                && !CoverSession.active() && !CoverSession.draining()
                && !"system".equals(app.getSharedPreferences("mirror_output",0)
                        .getString(MirrorSettings.key(sink),"auto")) && proof.live(app,id,-1);
    }

    // One UI may expose only the wired product, even while HDMI is actively
    // mirroring display zero. Use the same authenticated cover as auto-fit.
    private boolean coverMirrorLive(Display sink,long connection,long lease) {
        return lease>=0 && sink.isValid() && DisplaySession.sameConnection(connection)
                && !"system".equals(app.getSharedPreferences("mirror_output",0)
                        .getString(MirrorSettings.key(sink),"auto"))
                && SamsungMirrorFit.COVER.live(app,sink.getDisplayId(),lease);
    }

    private static boolean coverMirror(DisplayRoute route) {
        return CoverSession.active() && SamsungMirrorFit.product(route,route.id());
    }

    private boolean shouldHold(Display source,DisplayRoute route,HomeActivity home) {
        if (!landscapeSelected(app) || !ownsDefaultHome()
                || (!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(app))) return false;
        Display sink=route.mirror();
        if (sink==null || !route.local(Display.DEFAULT_DISPLAY)) return false;
        if (!route.localPeer(Display.DEFAULT_DISPLAY)) {
            int id=route.id();
            long connection=DisplaySession.observedConnection();
            // Acquire only on the focused Home. Other apps may continue the
            // existing lock, never start one or inherit it from another cable.
            if ((mirrorConnection!=connection && home==null)
                    || !openMirrorLive(sink,connection) || CoverHost.showing()
                    || DisplaySession.blocked(app,id) || !DisplaySession.sameConnection(connection)) return false;
        } else if (coverMirror(route)) {
            long connection=DisplaySession.observedConnection();
            long lease=CoverSession.outputLease(route.id());
            if ((home==null && (mirrorConnection!=connection || (coverLease>=0 && coverLease!=lease)))
                    || !coverMirrorLive(sink,connection,lease)) return false;
        } else if (!route.confirmed() || (home==null && !CoverSession.controlsOutput(route.id()))) return false;
        // An installed V2 can still be mirroring the main screen. Only release
        // when the cover has actually taken over that wired session.
        if (CoverExtension.independentOutput(app, sink)
                && !MirrorSettings.innerMirror(source.getDisplayId(), source.getState() == Display.STATE_ON,
                        CoverExtension.panel(app) != null, CoverSession.active())) return false;
        Display.Mode mode = sink.getMode();
        return mode.getPhysicalWidth() > mode.getPhysicalHeight();
    }

    private void refresh() {
        if(inventoryDirty){
            inventoryDirty=false;
            CoverDiagnostics.displays(app,"显示变化");
        }
        Display source = displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (source == null) return;
        HomeActivity home=focusedHome();
        DisplayRoute route=DisplayRoute.read(app);
        if (shouldHold(source,route,home)) {
            boolean peer=route.localPeer(Display.DEFAULT_DISPLAY);
            boolean folded=peer && coverMirror(route);
            long connection=peer && !folded ? 0 : DisplaySession.observedConnection();
            long lease=folded ? CoverSession.outputLease(route.id()) : -1;
            boolean transfer=holding && connection!=0 && connection==mirrorConnection && lease!=coverLease;
            if (connection!=mirrorConnection) {
                if (holding) rotation.release();
                if (connection!=0 && home!=null) home.releaseForWiredRotation();
                mirrorConnection=connection;
            }
            coverLease=lease;
            // Only the generic viewport correction follows Home focus. A
            // previously admitted mirror write rechecks its session instead.
            rotation.deferInner(connection==0 && CoverSession.active() && home==null);
            // The process may have started on the cover. Bind size and rotation
            // queries to the mirrored display instead of the process resources.
            if (CoverSession.active()) {
                Display inner=app.createDisplayContext(source).getSystemService(DisplayManager.class)
                        .getDisplay(Display.DEFAULT_DISPLAY);
                if (inner==null || !inner.isValid()) return;
                source=inner;
            }
            holding = true;
            if (connection!=0) {
                Display sink=route.mirror();
                java.util.function.BooleanSupplier live=()->(folded ? coverMirrorLive(sink,connection,lease)
                        : openMirrorLive(sink,connection)) && landscapeSelected(app) && ownsDefaultHome();
                rotation.updateMirror(source,transfer,live);
                // A size correction is only for the focused launcher. Never
                // chase the viewport of a portrait player or another window.
                if(folded && home!=null && SamsungCoverHardware.canTrack(route,route.id())){
                    long focus=focusChange;
                    rotation.recheckInner(source,1,()->focus==focusChange && live.getAsBoolean());
                }
            } else {
                rotation.update(source, 1);
                if (SamsungCoverHardware.canTrack(route,route.id())) rotation.recheckInner(source, 1);
            }
        } else if (holding) {
            holding = false;
            mirrorConnection=0;
            coverLease=-1;
            rotation.release();
        } else if (firstCheck && ownsDefaultHome()) {
            rotation.restoreAfterRestart(source);
        }
        firstCheck = false;
    }

    @Override public void onDisplayAdded(int id) { schedule(); CoverDiagnostics.displays(app,"新增屏 "+id); }
    @Override public void onDisplayChanged(int id) { inventoryDirty=true; schedule(); }
    @Override public void onDisplayRemoved(int id) { MirrorSettings.scheduleUnplug(app); schedule(); CoverDiagnostics.displays(app,"移除屏 "+id); }
}
