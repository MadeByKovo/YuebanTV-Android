package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import java.util.concurrent.CopyOnWriteArraySet;
import org.json.JSONException;
import org.json.JSONObject;

/** Starts the ordinary edition's HDMI panel monitor using its existing loopback identity. */
final class SharedHdmiPairing {
    static final String WIRELESS_SETTING = "adb_wifi_enabled";
    private static final String PREFS = "shared_hdmi_pairing";
    private static final long STATUS_TTL_MS = 15000;
    private static boolean starting;
    private static volatile long wirelessGeneration;
    private static long verificationTicket, verifiedAt;
    private static String verification;
    private static long checkedAt;
    private static String state = "waiting";
    private static final CopyOnWriteArraySet<Runnable> observers = new CopyOnWriteArraySet<>();

    private SharedHdmiPairing() {}

    // The callback only schedules a passive refresh on the owner's UI thread.
    static void watch(Runnable callback) { observers.add(callback); }
    static void unwatch(Runnable callback) { observers.remove(callback); }

    private static void changed() {
        for (Runnable observer : observers) {
            try { observer.run(); }
            catch (RuntimeException unavailable) { /* a detached window must not stop recovery */ }
        }
    }

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 30 && !BuildConfig.COEXIST_TEST;
    }

    // Called after a successful pairing handshake, including local and split-screen
    // pairing. An earlier verification cannot describe the new pairing.
    static synchronized void enable(Context context) {
        verificationTicket++;
        verification = null;
        enable(context,null);
    }

    // A manual retry of the monitor keeps the existing verification independent.
    static void enable(Context context,Runnable finished) {
        if (supported() && WirelessAdbClient.hasSavedIdentity(context)) {
            context.getSharedPreferences(PREFS, 0).edit().putBoolean("enabled", true).apply();
            if (resume(context, true, finished)) return;
        }
        // No new worker owns the callback if a concurrent start or a switch change won.
        if (finished != null) finished.run();
    }

    // A ready result is valid only for the wireless session that produced it.
    // Keep the single-flight guard until any running attempt actually exits.
    static synchronized void wirelessChanged() {
        wirelessGeneration++;
        verificationTicket++;
        verification = null;
        ControlConnection.disconnect();
        MirrorSettings.connectionChanged();
        checkedAt = 0;
        state = "waiting";
        changed();
    }

    // The monitor survives a return to Home. Recheck it on a real sink attachment,
    // not on activity resumes or on the remaining boot recovery timers.
    static synchronized void outputAdded() {
        if (!"ready".equals(state)) return;
        state = "waiting";
        checkedAt = 0;
        changed();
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
            changed();
            String result = "failed";
            try {
                if (wirelessEnabled(app)) result = connect(app,generation);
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
                    if (!handedOff) {
                        changed();
                        if (finished != null) finished.run();
                    }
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
        return wirelessSetting(app) != 0;
    }

    static int wirelessSetting(Context app) {
        try { return Settings.Global.getInt(app.getContentResolver(), WIRELESS_SETTING, -1); }
        catch (RuntimeException unavailable) { return -1; }
    }

    static boolean paired(Context app) {
        if (!WirelessAdbClient.hasSavedIdentity(app)) return false;
        android.content.SharedPreferences record = app.getSharedPreferences("wireless_status", 0);
        return record.getBoolean("paired", false) || record.getBoolean("verified", false);
    }

    // Only an explicit verification can supply this short-lived result. Background
    // monitor recovery may confirm saved pairing, but is never a user verification.
    static synchronized long beginVerification() {
        verification = null;
        return ++verificationTicket;
    }

    static synchronized void finishVerification(Context app, long ticket, boolean connected) {
        if (ticket != verificationTicket || !wirelessEnabled(app) || !WirelessAdbClient.hasSavedIdentity(app)) return;
        if (connected)
            app.getSharedPreferences("wireless_status", 0).edit().putBoolean("verified", true).apply();
        verifiedAt = SystemClock.elapsedRealtime();
        verification = connected ? "connected" : "disconnected";
        changed();
    }

    static synchronized String recentVerification() {
        return SystemClock.elapsedRealtime() - verifiedAt < STATUS_TTL_MS ? verification : null;
    }

    // A page opened late in a receipt's lifetime must not extend that lifetime.
    static synchronized long refreshInMs(String wireless, String panel) {
        long now = SystemClock.elapsedRealtime(), remaining = STATUS_TTL_MS;
        if ("connected".equals(wireless) || "disconnected".equals(wireless))
            remaining = Math.min(remaining, STATUS_TTL_MS - (now - verifiedAt));
        if ("ready".equals(panel) || "busy".equals(panel))
            remaining = Math.min(remaining, STATUS_TTL_MS - (now - checkedAt));
        return Math.max(0, remaining) + 50;
    }

    private static String connect(Context app,long generation) throws Exception {
        String[] result={"waiting"};
        String failure=ControlConnection.use(app,8,()->generation==wirelessGeneration,
                (client,port)->result[0]=client.startSharedHdmiPanel(port));
        synchronized(SharedHdmiPairing.class){
            if(generation!=wirelessGeneration)return "waiting";
            if(failure!=null)return "no-local-port".equals(failure) ? "no-port" : "failed";
            app.getSharedPreferences("wireless_status", 0).edit().putBoolean("verified", true).apply();
            return "waiting".equals(result[0]) ? "unconfirmed" : result[0];
        }
    }

    static synchronized JSONObject status(Context app) throws JSONException {
        boolean enabled = canRecover(app);
        String current = !enabled ? "disabled" : !wirelessEnabled(app) ? "off" : starting ? "starting" : state;
        return new JSONObject().put("state", current).put("ready", "ready".equals(current))
                .put("canEnable", supported() && WirelessAdbClient.hasSavedIdentity(app));
    }

    // The guide reads the existing monitor. It never starts a check implicitly.
    // A cached outcome controls recovery but cannot prove current readiness.
    static synchronized String observedState(Context app) throws JSONException {
        String result=status(app).getString("state");
        int enabled = wirelessSetting(app);
        if (enabled == 0) return "off";
        if (enabled != 1 && ("ready".equals(result) || "busy".equals(result))) return "unknown";
        if(("ready".equals(result) || "busy".equals(result))
                && (checkedAt==0 || SystemClock.elapsedRealtime()-checkedAt>=STATUS_TTL_MS))
            return "previous-"+result;
        return result;
    }

    static synchronized JSONObject observedStatus(Context app) throws JSONException {
        String current = observedState(app);
        boolean paired = paired(app);
        boolean developerOff = wirelessSetting(app) != 1 && Boolean.FALSE.equals(
                OrdinaryChecks.setting(app, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED));
        boolean canEnable = supported() && paired && !"off".equals(current) && !"starting".equals(current)
                && !developerOff && !"ready".equals(current) && !"busy".equals(current);
        return new JSONObject().put("state", current).put("ready", "ready".equals(current))
                .put("paired", paired).put("canEnable", canEnable);
    }

    static String parseReadiness(String output) {
        for (String line : output.split("\\R")) {
            if ("YUEBAN_SHARED_PANEL_READY".equals(line)) return "ready";
            if ("YUEBAN_SHARED_PANEL_BUSY".equals(line)) return "busy";
        }
        return "waiting";
    }
}
