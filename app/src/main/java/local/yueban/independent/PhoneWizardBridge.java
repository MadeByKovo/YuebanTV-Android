package local.yueban.independent;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import org.json.JSONException;
import org.json.JSONObject;

/** A paired phone can invoke only the currently offered action of its foreground setup flow. */
final class PhoneWizardBridge {
    private static final String EXTRA = BuildConfig.APPLICATION_ID + ".WIZARD_SESSION";
    private static PhoneWizardBridge current; // Accessed on the main thread.
    private final String session = UUID.randomUUID().toString();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BooleanSupplier active;
    private Activity owner;
    private boolean focused, closed, started, completed;
    private long revision;
    private String phase = "", step = "", label = "", message = "请在盒子上打开扫码配置。";
    private Runnable action;

    PhoneWizardBridge(BooleanSupplier active) { this.active = active; }

    void activate() { current = this; }

    Intent mark(Intent intent) { return intent.putExtra(EXTRA, session); }

    synchronized void scanner(Activity activity, Runnable openWizard) {
        if (current != this || closed) return;
        boolean changed = owner != activity;
        owner = activity;
        focused = activity.hasWindowFocus();
        if (changed) revision++;
        if (completed) {
            present("done", "本次首次设置已完成。", "", "已完成", null);
        } else {
            present("scanner", "可从手机打开盒子的首次设置。", "open",
                    started ? "继续首次设置" : "开始首次设置", openWizard);
        }
    }

    private static PhoneWizardBridge sessionOf(Activity activity) {
        PhoneWizardBridge bridge = current;
        if (bridge == null || activity.getIntent() == null
                || !bridge.session.equals(activity.getIntent().getStringExtra(EXTRA))) return null;
        return bridge;
    }

    static Intent child(Activity activity, Intent intent) {
        PhoneWizardBridge bridge = sessionOf(activity);
        return bridge == null ? intent : bridge.mark(intent);
    }

    static void attach(Activity activity) {
        PhoneWizardBridge bridge = sessionOf(activity);
        if (bridge != null) bridge.enter(activity);
    }

    private synchronized void enter(Activity activity) {
        if (closed) return;
        owner = activity;
        focused = activity.hasWindowFocus();
        started = true;
        revision++;
        present("reading", "正在读取首次设置进度。", "", "", null);
    }

    static void update(Activity activity, String phase, String message, String actionId,
                       String label, Runnable action) {
        PhoneWizardBridge bridge = sessionOf(activity);
        if (bridge == null) return;
        synchronized (bridge) {
            if (bridge.closed || bridge.owner != activity) return;
            bridge.completed = "done".equals(phase);
            bridge.present(phase, message, actionId, label, action);
        }
    }

    private void present(String newPhase, String newMessage, String actionId, String newLabel, Runnable next) {
        if (!Objects.equals(phase, newPhase) || !Objects.equals(step, actionId)
                || !Objects.equals(label, newLabel) || (action == null) != (next == null)) revision++;
        phase = newPhase;
        message = newMessage == null ? "" : newMessage;
        step = actionId;
        label = newLabel == null ? "" : newLabel;
        action = next;
    }

    static void focus(Activity activity, boolean hasFocus) {
        PhoneWizardBridge bridge = current;
        if (bridge == null) return;
        synchronized (bridge) {
            if (bridge.owner != activity || bridge.focused == hasFocus) return;
            bridge.focused = hasFocus;
            bridge.revision++;
        }
    }

    static void detach(Activity activity) {
        PhoneWizardBridge bridge = current;
        if (bridge == null) return;
        synchronized (bridge) {
            if (bridge.owner != activity) return;
            bridge.owner = null;
            bridge.focused = false;
            bridge.action = null;
            bridge.revision++;
        }
    }

    synchronized JSONObject state() throws JSONException {
        boolean foreground = !closed && active.getAsBoolean() && owner != null && focused;
        String summary = message;
        if (!foreground && !completed) summary += " 请在盒子上完成当前提示，或返回本次扫码设置。";
        return new JSONObject().put("revision", revision).put("label", label).put("message", summary.trim())
                .put("enabled", foreground && action != null);
    }

    JSONObject request(JSONObject data) throws Exception {
        long expected = data.optLong("revision", -1);
        long deadline = SystemClock.elapsedRealtime() + 2500;
        if (Looper.myLooper() == Looper.getMainLooper()) return perform(expected, deadline);
        FutureTask<JSONObject> turn = new FutureTask<>(() -> perform(expected, deadline));
        main.post(turn);
        try {
            return turn.get(2500, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | InterruptedException unavailable) {
            turn.cancel(false);
            main.removeCallbacks(turn);
            if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new PhoneSetupConfig.InputError("盒子暂未响应，请刷新准备进度。");
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof PhoneSetupConfig.InputError)
                throw (PhoneSetupConfig.InputError) failure.getCause();
            throw failure;
        }
    }

    private synchronized JSONObject perform(long expected, long deadline) throws Exception {
        if (closed || current != this || !active.getAsBoolean() || revision != expected
                || owner == null || !focused || !owner.hasWindowFocus() || owner.isFinishing() || owner.isDestroyed()
                || action == null || SystemClock.elapsedRealtime() >= deadline) {
            throw new PhoneSetupConfig.InputError("盒子上的步骤已变化，请刷新后再试。");
        }
        Runnable run = action;
        present("dispatch", "已发送，正在等待盒子更新。", "", "", null);
        run.run();
        return new JSONObject().put("ok", true).put("message", "盒子已收到操作。");
    }

    synchronized void close() {
        closed = true;
        revision++;
        owner = null;
        action = null;
        main.post(() -> { if (current == this) current = null; });
    }
}
