package local.yueban.independent;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.hardware.display.DisplayManager;
import android.util.SparseBooleanArray;
import android.view.Display;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/** Restores the ordinary monitor after lifecycle events without opening the pairing flow. */
public final class SharedHdmiRecovery extends JobService {
    private static final int JOB_ID = 0x59424800;
    // Give wireless debugging and local discovery time to become available after boot.
    private static final long[] RECOVERY_DELAYS = {1_000, 25_000, 90_000};

    private final Handler main = new Handler(Looper.getMainLooper());
    private JobParameters active;

    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
                schedule(context);
            }
        }
    }

    static void observe(Context app) {
        if (!SharedHdmiPairing.supported()) return;
        Handler handler = new Handler(Looper.getMainLooper());
        DisplayManager displays = app.getSystemService(DisplayManager.class);
        if (displays != null) {
            Outputs outputs = new Outputs(app, displays);
            displays.registerDisplayListener(outputs, handler);
            for (Display display : displays.getDisplays()) outputs.onDisplayAdded(display.getDisplayId());
        }
        app.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(SharedHdmiPairing.WIRELESS_SETTING), false,
                new ContentObserver(handler) {
                    @Override public void onChange(boolean selfChange) {
                        SharedHdmiPairing.wirelessChanged();
                        if (SharedHdmiPairing.wirelessEnabled(app)) schedule(app);
                    }
                });
    }

    // Register once in the main process. A sink can acquire its presentation
    // flags after ADDED. Power and mode changes must not restart recovery.
    private static final class Outputs implements DisplayManager.DisplayListener {
        private final Context app;
        private final DisplayManager displays;
        private final SparseBooleanArray seen = new SparseBooleanArray();

        Outputs(Context app, DisplayManager displays) {
            this.app = app;
            this.displays = displays;
        }

        @Override public void onDisplayAdded(int id) { onDisplayChanged(id); }
        @Override public void onDisplayRemoved(int id) {
            if (!seen.get(id)) return;
            seen.delete(id);
            ControlConnection.hdmi(seen.size() > 0);
        }
        @Override public void onDisplayChanged(int id) {
            if (id == Display.DEFAULT_DISPLAY || seen.get(id)) return;
            if (!DeviceCapabilities.panelCheckCandidate(displays.getDisplay(id))) return;
            seen.put(id, true);
            ControlConnection.hdmi(true);
            SharedHdmiPairing.outputAdded();
            if (SharedHdmiPairing.wirelessEnabled(app)) schedule(app);
        }
    }

    private static void schedule(Context context) {
        if (!SharedHdmiPairing.canRecover(context)) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        ComponentName service = new ComponentName(context, SharedHdmiRecovery.class);
        for (int index = 0; index < RECOVERY_DELAYS.length; index++) {
            int id = JOB_ID + index;
            if (scheduler.getPendingJob(id) != null) continue;
            scheduler.schedule(new JobInfo.Builder(id, service)
                    .setMinimumLatency(RECOVERY_DELAYS[index])
                    .build());
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (active != null) return false;
        active = params;
        boolean started = SharedHdmiPairing.resume(this, false, () -> main.post(() -> finish(params)));
        if (!started) active = null;
        return started;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (active == params) active = null;
        return false;
    }

    private void finish(JobParameters params) {
        if (active != params) return;
        active = null;
        jobFinished(params, false);
    }
}
