package local.yueban.independent;

import android.os.Handler;
import android.os.SystemClock;
import android.view.Display;
import java.util.function.BooleanSupplier;

/** Main thread only. Android accepting startActivity is not proof of which display got the app. */
final class CoverLaunch {
    static final long LIMIT_MS = 4800;
    private static final long POLL_MS = 250;

    enum Source { HOME, MIRROR, UNAVAILABLE }

    static int target(int attached, int connected, Source source, boolean independent) {
        if (attached != connected || source == Source.UNAVAILABLE) return Display.INVALID_DISPLAY;
        // The mirror sink can be logically OFF. The actual task belongs on display 0.
        if (source == Source.MIRROR)
            return connected > CoverExtension.COVER ? Display.DEFAULT_DISPLAY : Display.INVALID_DISPLAY;
        if (connected == Display.INVALID_DISPLAY) return CoverExtension.COVER;
        return connected > CoverExtension.COVER && independent ? connected : Display.INVALID_DISPLAY;
    }

    interface Probe {
        void check(int display, String packageName, CoverTarget.Observation result);
    }

    private final Handler main;
    private final AppLaunchGate gate = new AppLaunchGate();
    private Request pending;
    private Object confirmed;

    CoverLaunch(Handler main) { this.main = main; }

    boolean busy() { return pending != null; }
    Object pendingLaunch() { return busy() && pending.tv() ? pending.token : null; }
    Object confirmedLaunch() { return confirmed; }

    boolean queueBack(Runnable back) {
        if (pendingLaunch() == null) return false;
        if (pending.back == null) pending.back = back;
        return true;
    }

    void cancel() {
        confirmed = null;
        if (busy()) pending.finish(true);
    }

    void start(int display, String packageName, BooleanSupplier current, BooleanSupplier submit,
               Probe probe, Runnable success, Runnable failure, Runnable rejected) {
        if (display < 0 || !gate.enter(busy(), SystemClock.elapsedRealtime())) return;
        confirmed = null;
        Request request = new Request(display, packageName, current, probe, success, failure);
        pending = request;
        try {
            if (!current.getAsBoolean()) {
                request.finish(false);
                failure.run();
                return;
            }
            if (!submit.getAsBoolean() && pending == request) {
                request.finish(false);
                rejected.run();
                return;
            }
        } catch (RuntimeException denied) {
            if (pending == request) request.finish(false);
            throw denied;
        }
        if (pending != request) return;
        if (request.tv()) main.post(request);
        else {
            // A local app covers this same window and releases its host onStop.
            // Preserve the local launch history on successful submission.
            request.finish(true);
            success.run();
        }
    }

    private final class Request implements Runnable {
        final Object token = new Object();
        final long deadline = SystemClock.elapsedRealtime() + LIMIT_MS;
        final int display;
        final String packageName;
        final BooleanSupplier current;
        final Probe probe;
        final Runnable success, failure;
        Runnable back;
        boolean checking;
        int attempt;

        Request(int display, String packageName, BooleanSupplier current,
                Probe probe, Runnable success, Runnable failure) {
            this.display = display;
            this.packageName = packageName;
            this.current = current;
            this.probe = probe;
            this.success = success;
            this.failure = failure;
        }

        boolean tv() { return display != CoverExtension.COVER; }

        void finish(boolean submitted) {
            main.removeCallbacks(this);
            pending = null;
            gate.finish(submitted, SystemClock.elapsedRealtime());
        }

        boolean valid() {
            if (pending != this) return false;
            try {
                if (current.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) return true;
            } catch (RuntimeException unavailable) {
                // The window, package or display service disappeared during the handoff.
            }
            finish(true);
            failure.run();
            return false;
        }

        @Override public void run() {
            if (!valid()) return;
            // Keep the deadline and disconnect checks alive even if a probe never replies.
            main.postDelayed(this, Math.min(POLL_MS, deadline - SystemClock.elapsedRealtime()));
            if (checking) return;
            checking = true;
            int number = ++attempt;
            try {
                probe.check(display, packageName, (ok, remember) -> reply(number, ok, remember));
            } catch (RuntimeException unavailable) {
                checking = false;
            }
        }

        void reply(int number, boolean matched, Runnable remember) {
            if (pending != this || number != attempt || !checking) return;
            checking = false;
            if (!matched || !valid()) return;
            remember.run();
            finish(true);
            // A key held across the transition may finish on the remote tab. Let only that
            // request's key-up through, and never when a complete Back was already queued.
            if (back == null) confirmed = token;
            success.run();
            if (back != null) back.run();
        }
    }
}
