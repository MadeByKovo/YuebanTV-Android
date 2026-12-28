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
    static boolean innerHomeFocused() {
        android.app.Activity a=PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false);
        return a!=null && a.getClass()==HomeActivity.class && a.hasWindowFocus();
    }

    void windowChanged() {
        if (!CoverSession.active()) return;
        rotation.deferInner(!innerHomeFocused());
        schedule();
    }

    boolean holds(Display source) {
        return source.getDisplayId() == Display.DEFAULT_DISPLAY && shouldHold(source);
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

    private boolean shouldHold(Display source) {
        if (!landscapeSelected(app) || !ownsDefaultHome()
                || (!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(app))) return false;
        Display sink = DeviceCapabilities.mirrorDisplay(app);
        if (!DeviceCapabilities.wiredMirror(sink)) return false;
        // An installed V2 can still be mirroring the main screen. Only release
        // when the cover has actually taken over that wired session.
        if (CoverExtension.independentOutput(app, sink)
                && !MirrorSettings.innerMirror(source.getDisplayId(), source.getState() == Display.STATE_ON,
                        CoverExtension.panel(app) != null, CoverSession.active())) return false;
        Display.Mode mode = sink.getMode();
        return mode.getPhysicalWidth() > mode.getPhysicalHeight();
    }

    private void refresh() {
        Display source = displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (source == null) return;
        rotation.deferInner(CoverSession.active() && !innerHomeFocused());
        if (shouldHold(source)) {
            // The process may have started on the cover. Bind size and rotation
            // queries to the mirrored display instead of the process resources.
            if (CoverSession.active()) {
                Display inner=app.createDisplayContext(source).getSystemService(DisplayManager.class)
                        .getDisplay(Display.DEFAULT_DISPLAY);
                if (inner==null || !inner.isValid()) return;
                source=inner;
            }
            holding = true;
            rotation.update(source, 1);
            if (CoverExtension.supportedDevice(android.os.Build.MODEL) && !CoverExtension.locked(app))
                rotation.recheckInner(source, 1);
        } else if (holding) {
            holding = false;
            rotation.release();
        } else if (firstCheck && ownsDefaultHome()) {
            rotation.restoreAfterRestart(source);
        }
        firstCheck = false;
    }

    @Override public void onDisplayAdded(int id) { schedule(); }
    @Override public void onDisplayChanged(int id) { schedule(); }
    @Override public void onDisplayRemoved(int id) { MirrorSettings.scheduleUnplug(app); schedule(); }
}
