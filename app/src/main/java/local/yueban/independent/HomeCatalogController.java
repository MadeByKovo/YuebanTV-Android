package local.yueban.independent;

import android.content.Context;
import android.content.pm.LauncherApps;
import android.os.Handler;
import android.os.UserHandle;
import android.util.Log;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** Per-home catalog. The activity owns the shared executor and handler. */
final class HomeCatalogController extends LauncherApps.Callback {
    private static final long PACKAGE_CHANGE_DELAY_MS = 300;
    private final Context context;
    private final HomeStore store;
    private final Handler main;
    private final Executor worker;
    private final BooleanSupplier inForeground;
    private final Runnable render;
    private final LauncherApps launcher;
    private final Runnable reloadChangedApps = this::reloadIfVisible;

    // Only the main thread changes state. The worker reads generation before a scan.
    private volatile int generation;
    private boolean closed;
    private boolean catalogLoading = true;
    private boolean catalogLoaded;
    private boolean iconsDirty;
    private long packageRevision;
    private android.content.res.Configuration artworkConfig;
    private String catalogError = "";
    private List<AppCatalog.Entry> apps = Collections.emptyList();

    HomeCatalogController(Context context, HomeStore store, Handler main, Executor worker,
                          BooleanSupplier inForeground, Runnable render) {
        this.context = context;
        this.store = store;
        this.main = main;
        this.worker = worker;
        this.inForeground = inForeground;
        this.render = render;
        launcher = context.getSystemService(LauncherApps.class);
    }

    void start() {
        launcher.registerCallback(this, main);
    }

    void pause() {
        main.removeCallbacks(reloadChangedApps);
    }

    void close() {
        if (closed) return;
        closed = true;
        generation++;
        pause();
        apps = Collections.emptyList();
        artworkConfig = null;
        launcher.unregisterCallback(this);
    }

    List<AppCatalog.Entry> entries() { return apps; }
    boolean loading() { return catalogLoading; }
    boolean loaded() { return catalogLoaded; }
    String error() { return catalogError; }

    private void scheduleReload() {
        if (closed) return;
        // Remember updates even if a backgrounded home cannot redraw until resume.
        packageRevision++;
        iconsDirty = true;
        if (!inForeground.getAsBoolean()) return;
        main.removeCallbacks(reloadChangedApps);
        main.postDelayed(reloadChangedApps, PACKAGE_CHANGE_DELAY_MS);
    }

    private void reloadIfVisible() {
        if (!closed && inForeground.getAsBoolean()) loadApps(true);
    }

    @Override public void onPackageAdded(String pkg, UserHandle user) { scheduleReload(); }
    @Override public void onPackageRemoved(String pkg, UserHandle user) { scheduleReload(); }
    @Override public void onPackageChanged(String pkg, UserHandle user) { scheduleReload(); }
    @Override public void onPackagesAvailable(String[] pkgs, UserHandle user, boolean replacing) { scheduleReload(); }
    @Override public void onPackagesUnavailable(String[] pkgs, UserHandle user, boolean replacing) { scheduleReload(); }
    @Override public void onPackagesSuspended(String[] pkgs, UserHandle user) { scheduleReload(); }
    @Override public void onPackagesUnsuspended(String[] pkgs, UserHandle user) { scheduleReload(); }

    boolean retryIfFailed() {
        if (closed || catalogLoading || catalogError.isEmpty()) return false;
        loadApps(false);
        return true;
    }

    void loadApps(boolean refreshIcons) {
        if (closed) return;
        // A newer, ordinary reload may supersede an icon refresh. Carry that
        // request forward until a successful result actually replaces the list.
        android.content.res.Configuration config = new android.content.res.Configuration(
                context.getResources().getConfiguration());
        iconsDirty |= refreshIcons || (artworkConfig != null && !artworkConfig.equals(config));
        List<AppCatalog.Entry> reuse = iconsDirty ? Collections.emptyList() : apps;
        long revision = packageRevision;
        int token = ++generation;
        catalogLoading = true;
        worker.execute(() -> {
            // A newer request may already be queued behind this one.
            if (generation != token) return;
            List<AppCatalog.Entry> result;
            try {
                result = AppCatalog.scan(context, true, reuse);
            } catch (RuntimeException failure) {
                Log.w("YuebanCatalog", "App catalog refresh failed", failure);
                main.post(() -> failed(token));
                return;
            }
            main.post(() -> publish(token, result, config, revision));
        });
    }

    private void failed(int token) {
        if (token != generation) return;
        catalogLoading = false;
        catalogError = "暂时无法读取应用列表";
        if (inForeground.getAsBoolean()) render.run();
    }

    private void publish(int token, List<AppCatalog.Entry> result, android.content.res.Configuration config, long revision) {
        if (token != generation) return;
        boolean redraw = !catalogLoaded || !catalogError.isEmpty() || iconsDirty || contentsChanged(result);
        artworkConfig = config;
        iconsDirty = revision != packageRevision;
        catalogLoading = false;
        catalogLoaded = true;
        catalogError = "";
        apps = Collections.unmodifiableList(result);
        // A successful first save already requests a render through the settings observer.
        if (!apps.isEmpty() && !store.initialized() && store.initializePinsIfAbsent(initialPins())) return;
        if (redraw && inForeground.getAsBoolean()) render.run();
    }

    private boolean contentsChanged(List<AppCatalog.Entry> result) {
        if (apps.size() != result.size()) return true;
        for (int i = 0; i < apps.size(); i++) {
            AppCatalog.Entry before = apps.get(i), after = result.get(i);
            if (before != after && (!before.id().equals(after.id()) || !before.title.equals(after.title)
                    || before.category != after.category)) return true;
        }
        return false;
    }

    private List<String> initialPins() {
        List<String> initial = new ArrayList<>();
        for (String term : new String[]{"悦伴电视","红果","抖音","安健","随身听"}) {
            for (AppCatalog.Entry app : apps) {
                if (app.title.contains(term) && !initial.contains(app.id())) {
                    initial.add(app.id());
                    break;
                }
            }
        }
        if (initial.isEmpty()) {
            for (int i = 0; i < Math.min(4, apps.size()); i++) initial.add(apps.get(i).id());
        }
        return initial;
    }
}
