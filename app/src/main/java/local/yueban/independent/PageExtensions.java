package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import static local.yueban.independent.FeatureRuntime.Mode;
import static local.yueban.independent.FeatureRuntime.State;

/** Compiled-in page resources only. No class lookup, external code, service or startup work. */
final class PageExtensions {
    // Add reviewed definitions here. A definition holds metadata and a stateless
    // factory only. Do not register unfinished integrations or SDK instances.
    static PageExtensions catalog(Context app) {
        return new PageExtensions(app);
    }

    interface Start<T> {
        T open(Context application, Scope scope) throws Exception;
    }

    static final class Definition<T> {
        final String id, title, hint;
        private final Start<T> factory;

        Definition(String id, String title, String hint, Start<T> factory) {
            if (!id.matches("[a-z][a-z0-9_]{0,31}(\\.[a-z][a-z0-9_]{0,31}){0,3}")
                    || title.trim().isEmpty() || hint.trim().isEmpty())
                throw new IllegalArgumentException("Invalid extension metadata");
            this.id = id;
            this.title = title;
            this.hint = hint;
            this.factory = Objects.requireNonNull(factory);
        }

        String key() { return "extension." + id; }
    }

    /** Register each cleanup immediately after acquiring its resource.
     * Worker threads may call active() or post(). All other operations are main-thread only. */
    static final class Scope {
        private final Handler main = new Handler(Looper.getMainLooper());
        private final ArrayDeque<Runnable> cleanups = new ArrayDeque<>();
        private volatile boolean active = true;

        private Scope() {}
        boolean active() { return active; }

        void onClose(Runnable cleanup) {
            FeatureRuntime.mainThread();
            Objects.requireNonNull(cleanup);
            if (active) cleanups.push(cleanup);
            else safely(cleanup);
        }

        synchronized boolean post(Runnable delivery) {
            Objects.requireNonNull(delivery);
            return active && main.post(() -> {
                if (active) safely(delivery);
            });
        }

        private void stop() {
            synchronized (this) {
                if (!active) return;
                active = false;
                main.removeCallbacksAndMessages(null);
            }
            while (!cleanups.isEmpty()) safely(cleanups.pop());
        }

        private static void safely(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | LinkageError error) {
                // No URLs, tokens, exception messages or user data in these logs.
                Log.w("PageExtensions", "Extension callback failed");
            }
        }
    }

    private static final class Session<T> {
        final Scope scope = new Scope();
        T value;
        int owners;
    }

    final class Lease<T> implements AutoCloseable {
        private final Definition<T> definition;
        private Session<T> session;

        private Lease(Definition<T> definition, Session<T> session) {
            this.definition = definition;
            this.session = session;
            session.owners++;
        }

        T value() {
            FeatureRuntime.mainThread();
            return session != null && session.scope.active() ? session.value : null;
        }

        @Override public void close() {
            FeatureRuntime.mainThread();
            Session<T> current = session;
            session = null;
            if (current != null && --current.owners == 0 && sessions.get(definition) == current)
                retire(definition, current);
        }
    }

    private final Context app;
    private final SharedPreferences preferences;
    private final List<Definition<?>> definitions;
    private final IdentityHashMap<Definition<?>,Session<?>> sessions = new IdentityHashMap<>();

    PageExtensions(Context context, Definition<?>... entries) {
        FeatureRuntime.mainThread();
        app = context.getApplicationContext();
        preferences = app.getSharedPreferences("feature_modes_v1", Context.MODE_PRIVATE);
        HashSet<String> keys = new HashSet<>();
        for (FeatureRuntime.Feature f : FeatureRuntime.Feature.values()) keys.add(f.key);
        ArrayList<Definition<?>> list = new ArrayList<>();
        for (Definition<?> item : entries) {
            if (!keys.add(item.id) || !keys.add(item.key()))
                throw new IllegalArgumentException("Duplicate or reserved extension id");
            list.add(item);
        }
        definitions = Collections.unmodifiableList(list);
    }

    List<Definition<?>> definitions() { return definitions; }

    private void check(Definition<?> item) {
        FeatureRuntime.mainThread();
        if (!definitions.contains(item)) throw new IllegalArgumentException("Unknown extension");
    }

    Mode mode(Definition<?> item) {
        check(item);
        try {
            if (Mode.ON_DEMAND.name().equals(preferences.getString(item.key(), null)))
                return Mode.ON_DEMAND;
        } catch (ClassCastException invalid) {
            // Missing, unknown, invalid and BACKGROUND values all stay off.
        }
        return Mode.OFF;
    }

    State state(Definition<?> item) {
        if (mode(item) == Mode.OFF) return State.DISABLED;
        Session<?> current = sessions.get(item);
        return current != null && current.value != null ? State.IN_USE : State.IDLE;
    }

    void setMode(Definition<?> item, Mode next) {
        check(item);
        if (next != Mode.OFF && next != Mode.ON_DEMAND)
            throw new IllegalArgumentException("Page extensions cannot run in the background");
        preferences.edit().putString(item.key(), next.name()).apply();
        if (next == Mode.OFF) {
            Session<?> current = sessions.get(item);
            if (current != null) retire(item, current);
        }
    }

    // An identity-keyed session is created only with the matching definition's T.
    @SuppressWarnings("unchecked")
    <T> Lease<T> acquire(Definition<T> item) {
        if (mode(item) != Mode.ON_DEMAND) return null;
        Session<T> current = (Session<T>) sessions.get(item);
        if (current != null) {
            // No recursive startup or reacquisition from cleanup.
            if (current.value == null || !current.scope.active()) return null;
            return new Lease<>(item, current);
        }
        Session<T> created = new Session<>();
        sessions.put(item, created);
        try {
            T value = Objects.requireNonNull(item.factory.open(app, created.scope));
            if (!created.scope.active() || mode(item) != Mode.ON_DEMAND) return null;
            created.value = value;
            return new Lease<>(item, created);
        } catch (Exception | LinkageError error) {
            Log.w("PageExtensions", "Extension startup failed: " + item.id);
            return null;
        } finally {
            if (created.owners == 0) retire(item, created);
        }
    }

    private void retire(Definition<?> item, Session<?> session) {
        if (sessions.get(item) != session || !session.scope.active()) return;
        session.value = null;
        try { session.scope.stop(); }
        finally { sessions.remove(item); }
    }
}
