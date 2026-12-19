package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;

/**
 * Per-process control plane. A mode grants permission to run, it does not
 * construct an Activity, start discovery, or schedule a periodic task.
 * Only integrated resources belong here. A hidden tab is not an off switch.
 */
final class FeatureRuntime {
    enum Feature {
        STREAM_DISCOVERY("stream.discovery"),
        PHONE_REMOTE("phone.remote"),
        WEATHER("weather"),
        PET("pet"),
        GAME_ART_CACHE("game.art.cache");
        final String key;
        Feature(String key) { this.key = key; }
    }

    enum Mode { OFF, ON_DEMAND, BACKGROUND }
    enum State { DISABLED, IDLE, IN_USE }

    private final Context app;
    private final SharedPreferences preferences;
    private final EnumMap<Feature, List<Use>> users = new EnumMap<>(Feature.class);

    static FeatureRuntime get(Context context) {
        mainThread();
        return ((RemoteInput) context.getApplicationContext()).features();
    }

    FeatureRuntime(Context context) {
        app = context.getApplicationContext();
        preferences = app.getSharedPreferences("feature_modes_v1", Context.MODE_PRIVATE);
    }

    private PageExtensions extensions;

    PageExtensions extensions() {
        mainThread();
        if (extensions == null) extensions = PageExtensions.catalog(app);
        return extensions;
    }

    static void mainThread() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("Feature lifecycle requires the main thread");
    }

    Mode mode(Feature feature) {
        mainThread();
        if (feature == Feature.PHONE_REMOTE) return remoteMode(app);
        if (feature == Feature.PET)
            return new PetSettingsRepository(app).enabled() ? Mode.ON_DEMAND : Mode.OFF;
        if (feature == Feature.WEATHER)
            return HomeOverview.enabled(app.getSharedPreferences("overview_info", 0), "weather")
                    ? Mode.ON_DEMAND : Mode.OFF;
        try {
            String value = preferences.getString(feature.key, null);
            if (value == null || Mode.ON_DEMAND.name().equals(value)) return Mode.ON_DEMAND;
        } catch (ClassCastException malformed) {
            // A damaged or unknown policy must not silently enable a resource.
        }
        return Mode.OFF;
    }

    // The existing pairing store is authoritative, including after an upgrade.
    // An unpaired device can show an invitation but cannot start a background session.
    static Mode remoteMode(Context context) {
        SharedPreferences p = context.getSharedPreferences("phone_remote_pairing", Context.MODE_PRIVATE);
        if (!p.contains("controller")) return Mode.ON_DEMAND;
        return p.getBoolean("enabled", true) ? Mode.BACKGROUND : Mode.OFF;
    }

    State state(Feature feature) {
        mainThread();
        if (mode(feature) == Mode.OFF) return State.DISABLED;
        boolean active = feature == Feature.PHONE_REMOTE
                ? PhoneRemoteHost.networkRequested()
                : feature == Feature.GAME_ART_CACHE ? GameImageLoader.hasCache()
                : users.containsKey(feature);
        return active ? State.IN_USE : State.IDLE;
    }

    /** Called only for a deliberate settings change, never from a status query. */
    void setMode(Feature feature, Mode value) {
        mainThread();
        Objects.requireNonNull(value);
        if (feature == Feature.PHONE_REMOTE) {
            if (remoteMode(app) == Mode.ON_DEMAND || value == Mode.ON_DEMAND)
                throw new IllegalStateException("A paired controller is required for this switch");
            PhoneRemoteHost.get(app).setEnabled(value == Mode.BACKGROUND);
            if (value == Mode.BACKGROUND) PhoneRemoteService.resumePairedSession(app);
            return;
        }
        if (value == Mode.BACKGROUND)
            throw new IllegalArgumentException("Background mode requires a paired remote");
        // Invalidate in-flight decodes on both edges. An off-period decode must
        // never populate a new session, even if the user reopens it immediately.
        boolean cacheChanged = feature == Feature.GAME_ART_CACHE && mode(feature) != value;
        if (feature == Feature.PET) {
            new PetSettingsRepository(app).enabled(value != Mode.OFF);
        } else if (feature == Feature.WEATHER) {
            app.getSharedPreferences("overview_info", 0).edit()
                    .putBoolean("weather", value != Mode.OFF).apply();
        } else {
            preferences.edit().putString(feature.key, value.name()).apply();
        }
        if (cacheChanged)
            GameImageLoader.clearCache();
        if (value == Mode.OFF) releaseAll(feature);
    }

    /**
     * Obtain a new lifetime before binding a page resource. The page closes it
     * when hidden or detached. Invalidating it precedes cancellation so callbacks
     * already in the main queue cannot affect a replacement.
     */
    Use acquire(Feature feature, Runnable release) {
        mainThread();
        if (feature == Feature.PHONE_REMOTE || feature == Feature.GAME_ART_CACHE)
            throw new IllegalArgumentException("Resource does not have a page owner");
        if (mode(feature) == Mode.OFF) return null;
        Use use = new Use(feature, Objects.requireNonNull(release));
        users.computeIfAbsent(feature, ignored -> new ArrayList<>()).add(use);
        return use;
    }

    private void releaseAll(Feature feature) {
        List<Use> active = users.remove(feature);
        if (active == null) return;
        // Invalidate every owner first, then run all cleanups even if one fails.
        List<Runnable> cleanups = new ArrayList<>();
        for (Use use : active) cleanups.add(use.take());
        RuntimeException failure = null;
        for (Runnable cleanup : cleanups) {
            try { cleanup.run(); }
            catch (RuntimeException e) {
                if (failure == null) failure = e;
                else if (failure != e) failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }

    final class Use implements AutoCloseable {
        private final Feature feature;
        private volatile Runnable release;

        private Use(Feature feature, Runnable release) {
            this.feature = feature;
            this.release = release;
        }

        boolean active() { return release != null; }

        private Runnable take() {
            Runnable action = release;
            release = null;
            return action;
        }

        @Override public void close() {
            mainThread();
            if (!active()) return;
            List<Use> current = users.get(feature);
            current.remove(this);
            if (current.isEmpty()) users.remove(feature);
            take().run();
        }
    }
}
