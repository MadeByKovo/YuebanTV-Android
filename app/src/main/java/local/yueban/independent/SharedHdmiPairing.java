package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;
import org.json.JSONObject;

/** Starts the ordinary edition's HDMI panel monitor using its existing loopback identity. */
final class SharedHdmiPairing {
    static final String WIRELESS_SETTING = "adb_wifi_enabled";
    private static final String PREFS = "shared_hdmi_pairing";
    private static final long STATUS_TTL_MS = 15000;
    private static boolean starting;
    private static long wirelessGeneration;
    private static long checkedAt;
    private static String state = "waiting";

    private SharedHdmiPairing() {}

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 30 && !BuildConfig.COEXIST_TEST;
    }

    static void enable(Context context) {
        if (!supported() || !WirelessAdbClient.hasSavedIdentity(context)) return;
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("enabled", true).apply();
        resume(context, true);
    }

    // A ready result is valid only for the wireless session that produced it.
    // Keep the single-flight guard until any running attempt actually exits.
    static synchronized void wirelessChanged() {
        wirelessGeneration++;
        MirrorSettings.connectionChanged();
        checkedAt = 0;
        state = "waiting";
    }

    // The monitor survives a return to Home. Recheck it on a real sink attachment,
    // not on activity resumes or on the remaining boot recovery timers.
    static synchronized void outputAdded() {
        if (!"ready".equals(state)) return;
        state = "waiting";
        checkedAt = 0;
    }

    static synchronized void homeVisible(Context context) {
        if ("ready".equals(state)) return;
        // Jobs still retry failed starts at 25 and 90 seconds. Avoid extra attempts
        // when moving in and out of other apps during that recovery window.
        if (checkedAt != 0 && SystemClock.elapsedRealtime() - checkedAt < 90_000) return;
        resume(context, false);
    }

    static void resume(Context context, boolean force) {
        resume(context, force, null);
    }

    static synchronized boolean resume(Context context, boolean force, Runnable finished) {
        if (starting || !canRecover(context) || !wirelessEnabled(context)) return false;
        if (!force && ("ready".equals(state) ||
                (checkedAt != 0 && SystemClock.elapsedRealtime() - checkedAt < STATUS_TTL_MS))) return false;
        Context app = context.getApplicationContext();
        final long generation = wirelessGeneration;
        starting = true;
        new Thread(() -> {
            String result = "waiting";
            try {
                if (wirelessEnabled(app)) result = connect(app);
            } catch (Exception | LinkageError error) {
                android.util.Log.w("YuebanPanel", "Shared HDMI monitor could not start", error);
            } finally {
                final boolean stale;
                synchronized (SharedHdmiPairing.class) {
                    stale = generation != wirelessGeneration;
                    if (!stale) {
                        state = result;
                        checkedAt = SystemClock.elapsedRealtime();
                    }
                    starting = false;
                }
                // A scheduled check may already have fired while we were busy.
                // Retry through the usual eligibility checks and avoid overlap.
                boolean handedOff = false;
                try {
                    if (stale) handedOff = resume(app, false, finished);
                } finally {
                    if (!handedOff && finished != null) finished.run();
                }
            }
        }, "SharedHdmiPanel").start();
        return true;
    }

    static boolean canRecover(Context app) {
        if (!supported()) return false;
        UserManager users = app.getSystemService(UserManager.class);
        if (users == null || !users.isUserUnlocked() || !WirelessAdbClient.hasSavedIdentity(app)) return false;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo target = app.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return app.getSharedPreferences(PREFS, 0).getBoolean("enabled", false)
                || WiredHomeRotation.ownsDefaultHome(app, target);
    }

    static boolean wirelessEnabled(Context app) {
        return Settings.Global.getInt(app.getContentResolver(), WIRELESS_SETTING, -1) != 0;
    }

    private static String connect(Context app) throws Exception {
        WirelessDiscovery discovery = new WirelessDiscovery(app);
        try (WirelessAdbClient client = new WirelessAdbClient(app, true)) {
            ArrayBlockingQueue<Integer> ports = new ArrayBlockingQueue<>(1);
            discovery.start(false, ports::offer);
            Integer port = ports.poll(8, TimeUnit.SECONDS);
            if (port == null) return "waiting";
            String result = client.startSharedHdmiPanel(port);
            app.getSharedPreferences("wireless_status", 0).edit().putBoolean("verified", true).apply();
            return result;
        } finally {
            discovery.close();
        }
    }

    static synchronized JSONObject status(Context app) throws JSONException {
        boolean enabled = canRecover(app);
        String current = !enabled ? "disabled" : !wirelessEnabled(app) ? "off" : starting ? "starting" : state;
        return new JSONObject().put("state", current).put("ready", "ready".equals(current))
                .put("canEnable", supported() && WirelessAdbClient.hasSavedIdentity(app));
    }

    static String parseReadiness(String output) {
        for (String line : output.split("\\R")) {
            if ("YUEBAN_SHARED_PANEL_READY".equals(line)) return "ready";
            if ("YUEBAN_SHARED_PANEL_BUSY".equals(line)) return "busy";
        }
        return "waiting";
    }
}
