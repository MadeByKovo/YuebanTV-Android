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
    enum Blocked {
        TARGET("无可用目标屏"), CONTROL("无线控制条件不足"),
        UNSUPPORTED("不支持电视遥控"), DENIED("应用或显示权限检查异常");
        final String reason;
        Blocked(String reason) { this.reason = reason; }
    }

    static int target(int panel, int attached, int connected, Source source, boolean independent) {
        if (panel < 0 || attached != connected || source == Source.UNAVAILABLE
                || connected == panel || connected == Display.DEFAULT_DISPLAY) return Display.INVALID_DISPLAY;
        if (source == Source.MIRROR)
            return SamsungCoverInput.source(panel, connected);
        if (connected == Display.INVALID_DISPLAY) return panel;
        return connected >= 0 && independent ? connected : Display.INVALID_DISPLAY;
    }

    interface Probe {
        void check(int display, String packageName, CoverTarget.Observation result);
    }

    private final Handler main;
    private final AppLaunchGate gate = new AppLaunchGate();
    private Request pending;
    private Object confirmed;
    private Blocked lastBlocked;

    CoverLaunch(Handler main) { this.main = main; }

    boolean busy() { return pending != null; }
    Object pendingLaunch() { return busy() && pending.tv() ? pending.token : null; }
    Object confirmedLaunch() { return confirmed; }

    void blocked(Blocked reason) {
        if (reason != lastBlocked) CoverDiagnostics.info("副屏启动 " + reason.reason);
        lastBlocked = reason;
    }

    boolean queueBack(Runnable back) {
        if (pendingLaunch() == null) return false;
        if (pending.back == null) pending.back = back;
        return true;
    }

    void cancel() {
        confirmed = null;
        if (busy()) {
            Request request = pending;
            request.finish(true);
            if (request.tv()) CoverDiagnostics.info("副屏启动 停止等待前台，内容屏=" + request.display);
        }
    }

    void start(int display, boolean local, String packageName, BooleanSupplier current, BooleanSupplier submit,
               Probe probe, Runnable success, Runnable failure, Runnable rejected) {
        if (display < 0 || !gate.enter(busy(), SystemClock.elapsedRealtime())) return;
        confirmed = null;
        Request request = new Request(display, local, packageName, current, probe, success, failure);
        pending = request;
        try {
            if (!current.getAsBoolean()) {
                request.finish(false);
                CoverDiagnostics.info("副屏启动 提交前目标已变化，内容屏=" + display);
                failure.run();
                return;
            }
            if (!submit.getAsBoolean() && pending == request) {
                request.finish(false);
                CoverDiagnostics.info("副屏启动 请求未提交，内容屏=" + display);
                rejected.run();
                return;
            }
        } catch (RuntimeException denied) {
            if (pending == request) request.finish(false);
            throw denied;
        }
        if (pending != request) return;
        lastBlocked = null;
        CoverDiagnostics.info("副屏启动 请求已提交，内容屏=" + display);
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
        final boolean local;
        final String packageName;
        final BooleanSupplier current;
        final Probe probe;
        final Runnable success, failure;
        Runnable back;
        boolean checking;
        int attempt;

        Request(int display, boolean local, String packageName, BooleanSupplier current,
                Probe probe, Runnable success, Runnable failure) {
            this.display = display;
            this.local = local;
            this.packageName = packageName;
            this.current = current;
            this.probe = probe;
            this.success = success;
            this.failure = failure;
        }

        boolean tv() { return !local; }

        void finish(boolean submitted) {
            main.removeCallbacks(this);
            pending = null;
            gate.finish(submitted, SystemClock.elapsedRealtime());
        }

        boolean valid() {
            if (pending != this) return false;
            boolean sameTarget = false;
            try {
                sameTarget = current.getAsBoolean();
                if (sameTarget && SystemClock.elapsedRealtime() < deadline) return true;
            } catch (RuntimeException unavailable) {
                // The window, package or display service disappeared during the handoff.
            }
            finish(true);
            CoverDiagnostics.info("副屏启动 " + (sameTarget ? "前台确认超时" : "目标已变化") + "，内容屏=" + display);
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
            CoverDiagnostics.info("副屏启动 目标前台已确认，内容屏=" + display);
            // A key held across the transition may finish on the remote tab. Let only that
            // request's key-up through, and never when a complete Back was already queued.
            if (back == null) confirmed = token;
            success.run();
            if (back != null) back.run();
        }
    }
}
