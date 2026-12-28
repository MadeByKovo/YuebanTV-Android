package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONObject;
import java.net.Inet4Address;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** The paired controller survives activity changes and app restarts. A QR invitation does not. */
final class PhoneRemoteHost {
    static final int PORT = BuildConfig.REMOTE_PORT;
    private static final long INVITATION_LIFETIME = TimeUnit.MINUTES.toMillis(3);
    private static PhoneRemoteHost instance;

    static synchronized PhoneRemoteHost get(Context context) {
        if (instance == null) instance = new PhoneRemoteHost(context);
        return instance;
    }

    private final Context app;
    private final SharedPreferences prefs;
    private final SecureRandom random = new SecureRandom();
    private ScheduledExecutorService network;
    private ScheduledFuture<?> nextCheck;
    private long timerGeneration;
    private boolean checkQueued;
    private int retrySeconds;
    private int addressProbe;
    private ConnectivityManager.NetworkCallback callback;
    private int visiblePairingScreens;
    private boolean serviceActive;
    private PhoneSetupServer server;
    private Inet4Address address;
    private String invite;
    private long expires;
    private long generation;

    PhoneRemoteHost(Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences("phone_remote_pairing", Context.MODE_PRIVATE);
    }

    static boolean pairedSessionEnabled(Context context) {
        return FeatureRuntime.remoteMode(context) == FeatureRuntime.Mode.BACKGROUND;
    }

    // Read-only status must not create a host, open a socket or change pairing.
    static boolean networkRequested() {
        PhoneRemoteHost host;
        synchronized (PhoneRemoteHost.class) { host = instance; }
        if (host == null) return false;
        synchronized (host) { return host.network != null; }
    }

    // Diagnostics must never create a host or issue a new invitation. A running
    // worker alone is insufficient while the listener is binding or changing LAN.
    static synchronized PhoneRemoteHost existing() { return instance; }

    synchronized String listenerOn(Inet4Address current) {
        return current != null && current.equals(address) && server != null && server.active()
                ? Integer.toHexString(System.identityHashCode(server)) : "";
    }

    synchronized void openPairingScreen() {
        visiblePairingScreens++;
        if (visiblePairingScreens == 1 && network != null && server == null) {
            linkChanged(network);
        }
        refreshNetwork();
    }

    synchronized void closePairingScreen() {
        if (visiblePairingScreens > 0) visiblePairingScreens--;
        if (visiblePairingScreens == 0) invite = null;
        refreshNetwork();
    }

    synchronized void serviceActive(boolean active) {
        serviceActive = active;
        refreshNetwork();
    }

    synchronized void setEnabled(boolean enabled) {
        prefs.edit().putBoolean("enabled", enabled).apply();
        if (!enabled) {
            invite = null;
            expires = 0;
            serviceActive = false;
            PhoneRemoteService.stopSession(app);
        }
        refreshNetwork();
    }

    private void refreshNetwork() {
        boolean pairingVisible = visiblePairingScreens > 0 && (!paired() || pairedSessionEnabled(app));
        if (!pairingVisible && !(serviceActive && pairedSessionEnabled(app))) {
            stopNetwork();
            return;
        }
        if (network != null) return;
        ScheduledThreadPoolExecutor session = new ScheduledThreadPoolExecutor(1, r ->
                new Thread(r, "yueban-remote-network"));
        session.setRemoveOnCancelPolicy(true);
        network = session;
        retrySeconds = 1;
        ConnectivityManager manager = app.getSystemService(ConnectivityManager.class);
        ConnectivityManager.NetworkCallback observer = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network value) { linkChanged(session); }
            @Override public void onLost(Network value) { requestCheck(session); }
            @Override public void onLinkPropertiesChanged(Network value, LinkProperties properties) {
                linkChanged(session);
            }
        };
        try {
            NetworkRequest lan = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build();
            manager.registerNetworkCallback(lan, observer);
            callback = observer;
        } catch (RuntimeException unavailable) {
            // Poll more frequently if the system cannot register a network callback.
        }
        linkChanged(session);
    }

    // Android can announce a LAN before the DHCP address becomes readable.
    private synchronized void linkChanged(ScheduledExecutorService session) {
        if (network != session) return;
        addressProbe = 0;
        requestCheck(session);
    }

    // A burst of link changes needs just one follow-up read of the latest LAN address.
    private synchronized void requestCheck(ScheduledExecutorService session) {
        if (session == null || network != session || checkQueued) return;
        if (nextCheck != null) {
            nextCheck.cancel(false);
            nextCheck = null;
        }
        checkQueued = true;
        session.execute(() -> checkNetwork(session));
    }

    private void checkNetwork(ScheduledExecutorService session) {
        synchronized (this) {
            if (network != session) return;
            checkQueued = false;
        }
        PhoneSetupServer pending = null;
        boolean failed = false;
        try {
            Inet4Address current = PhoneSetupServer.lan(app);
            synchronized (this) {
                if (network != session || checkQueued) return;
                if (server != null && server.active() && address.equals(current)) {
                    retrySeconds = 1;
                    return;
                }
                closeServer();
                if (current == null) return;
            }

            // Loading the page, assembling guide images and binding can outlast the pairing screen.
            pending = new PhoneSetupServer(app, current, false, this);
            synchronized (this) {
                if (network != session || checkQueued) return;
                pending.start();
                server = pending;
                address = current;
                pending = null;
            }
        } catch (Exception unavailable) {
            // Do not keep the previous LAN endpoint if address discovery failed.
            synchronized (this) {
                if (network == session) closeServer();
            }
            failed = true;
        } finally {
            if (pending != null) pending.close();
            scheduleNext(session, failed);
        }
    }

    synchronized void listenerStopped(PhoneSetupServer stopped) {
        // Deliberate shutdowns and stale listeners no longer own this endpoint.
        if (stopped != server || network == null) return;
        closeServer();
        if (nextCheck != null) {
            nextCheck.cancel(false);
            nextCheck = null;
        }
        scheduleNext(network, true);
    }

    private synchronized void scheduleNext(ScheduledExecutorService session, boolean failed) {
        // A listener can exit between publication and the check's finally block.
        if (network != session || checkQueued || nextCheck != null) return;
        int interval = callback == null ? 5 : 60;
        int delay = failed ? retrySeconds : interval;
        // A successful bind alone does not prove the accept loop stayed alive.
        if (failed) retrySeconds = Math.min(interval, retrySeconds * 2);
        else if (server == null) retrySeconds = 1;
        // Only three short probes per link event. Offline hosts then idle normally.
        if (!failed && server == null && addressProbe < 3) {
            delay = 1 << addressProbe++;
        }
        long ticket = ++timerGeneration;
        nextCheck = session.schedule(() -> timerFired(session, ticket), delay, TimeUnit.SECONDS);
    }

    private synchronized void timerFired(ScheduledExecutorService session, long ticket) {
        // A cancelled timer may already be waiting for this lock. Never cancel its successor.
        if (network != session || ticket != timerGeneration || nextCheck == null) return;
        nextCheck = null;
        requestCheck(session);
    }

    private void stopNetwork() {
        if (network == null) return;
        ScheduledExecutorService closing = network;
        network = null;
        checkQueued = false;
        nextCheck = null;
        if (callback != null) {
            try { app.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(callback); }
            catch (RuntimeException unavailable) { /* Network service already removed this observer. */ }
            callback = null;
        }
        closing.shutdownNow();
        closeServer();
    }

    private void closeServer() {
        if (server != null) server.close();
        server = null;
        address = null;
        invite = null;
    }

    static void authorizationPanel(Context context, boolean show) {
        java.io.File dir = context.getExternalFilesDir(null);
        if (dir == null) return;
        java.io.File lease = new java.io.File(dir, "access-walk-panel");
        if (show) {
            try (java.io.FileOutputStream ignored = new java.io.FileOutputStream(lease)) {
                // The panel watcher checks the modification time and expires abandoned sessions.
            } catch (java.io.IOException e) {
                android.util.Log.w("YuebanPanel", "Could not request the authorization screen", e);
            }
        } else if (lease.exists() && !lease.delete()) {
            android.util.Log.w("YuebanPanel", "Could not release the authorization screen");
        }
    }

    synchronized String origin() {
        return server != null && server.active() ? server.origin : null;
    }
    synchronized boolean paired() { return prefs.contains("controller"); }
    synchronized long pairGeneration() { return generation; }

    synchronized String invitation() {
        if (visiblePairingScreens == 0 || server == null || (paired() && !pairedSessionEnabled(app))) return null;
        if (!server.active()) {
            requestCheck(network);
            return null;
        }
        if (invite == null || SystemClock.elapsedRealtime() >= expires) {
            invite = token();
            expires = SystemClock.elapsedRealtime() + INVITATION_LIFETIME;
        }
        return server.origin + "/#" + invite;
    }


    synchronized void revoke() {
        invite = null;
        expires = 0;
        prefs.edit().remove("controller").remove("enabled").apply();
        serviceActive = false;
        stopNetwork();
        PhoneRemoteService.stopSession(app);
    }

    private String token() {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        return Base64.encodeToString(secret, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private static String digest(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
            return Base64.encodeToString(hash, Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static boolean matches(String expected, String actual) {
        return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII));
    }

    synchronized boolean authorized(PhoneSetupServer source, String path, String auth) {
        if (source == null || source != server || !source.active() || auth == null || auth.length() != 50 || !auth.startsWith("Bearer ")) return false;
        String value = auth.substring(7);
        if ("/api/pair".equals(path)) {
            return visiblePairingScreens > 0 && (!paired() || pairedSessionEnabled(app))
                    && SystemClock.elapsedRealtime() < expires && matches(invite, value);
        }
        // A stale request must not outlive a disabled session, even during listener shutdown.
        return prefs.getBoolean("enabled", true) && matches(prefs.getString("controller", null), digest(value));
    }

    JSONObject handle(PhoneSetupServer source, String action, String auth, JSONObject input) throws Exception {
        final long acceptedGeneration;
        synchronized (this) {
            if (!authorized(source, "/api/" + action, auth)) throw new SecurityException();
            acceptedGeneration = generation;
            // Keep the heartbeat and retired-operation messages usable on a locked host.
            // New operations, including private state queries, require an unlocked host by default.
            if (!"status".equals(action) && !"installShizuku".equals(action)
                    && !"activateDisplayHelper".equals(action)) PhoneSetupConfig.requireUnlocked(app);
            if ("pair".equals(action)) {
                String controller = input.has("controller") ? input.optString("controller", "") : token();
                if (!controller.matches("[A-Za-z0-9_-]{43}") || matches(invite, controller))
                    throw new PhoneSetupConfig.InputError("配对信息无效，请重新扫码");
                if (!prefs.edit().putString("controller", digest(controller)).putBoolean("enabled", true).commit())
                    throw new PhoneSetupConfig.InputError("无法保存配对，请检查主机存储空间");
                invite = null;
                generation++;
                return new JSONObject().put("token", controller);
            }
        }
        switch (action) {
            case "status":
                return new JSONObject().put("ok", true);
            case "control":
                PhoneRemoteInput.execute(app, input, () -> {
                    synchronized (this) {
                        return generation == acceptedGeneration && authorized(source, "/api/control", auth);
                    }
                });
                return new JSONObject().put("ok", true);
            case "state":
                return source.config.remoteState();
            case "appStyle": return source.config.appStyle(input);
            case "wallpaperManage": return RemoteWallpapers.manage(app,input);
            case "hostPanel": return RemoteHostPanel.handle(app, input);
            case "shizukuState":
                return RemoteGuideState.managerStatus(app);
            case "installShizuku":
                throw new PhoneSetupConfig.InputError(OfflineComponents.MANAGER_GUIDANCE);
            case "activateDisplayHelper":
                throw new PhoneSetupConfig.InputError("请在主机上启动 Shizuku 服务并授权悦伴");
            case "guideState":
                return RemoteGuideState.read(app);
            case "accessibilityState":
                PhoneRemoteAccessibility.Status access = PhoneRemoteAccessibility.status(app);
                return new JSONObject().put("connected", access.bound)
                        .put("enabled", access.enabled == null ? JSONObject.NULL : access.enabled)
                        .put("gameCoverSession",access.bound?GameCoverCapture.remoteToken():"")
                        .put("hongguoAvailable", access.bound && DeviceCapabilities.hasHongguo(app));
            case "verifyWireless":
                // Older clients also poll this endpoint without a body.
                return RemoteGuideState.wirelessState(app, Boolean.TRUE.equals(input.opt("probe")));
            case "guidePanel":
                authorizationPanel(app, true);
                return new JSONObject().put("ok", true);
            case "guideOpen":
                android.content.Intent target;
                switch (input.optString("target")) {
                    case "setup-wizard":
                    case "system-check":
                        RemoteSetup.open(app, input.getString("target"), () -> {
                            synchronized (this) {
                                return generation == acceptedGeneration && authorized(source, "/api/guideOpen", auth);
                            }
                        });
                        return new JSONObject().put("ok", true);
                    case "launcher": target = new android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS); break;
                    case "bluetooth": target = new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS); break;
                    default: throw new PhoneSetupConfig.InputError("未知配置入口");
                }
                authorizationPanel(app, true);
                app.startActivity(target.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                return new JSONObject().put("ok", true);
            case "wirelessSettings":
                if (android.os.Build.VERSION.SDK_INT < 30)
                    throw new PhoneSetupConfig.InputError("无线调试配对需要 Android 11 或更新版本");
                android.content.Intent settings = new android.content.Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                authorizationPanel(app, true);
                try { app.startActivity(settings); }
                catch (android.content.ActivityNotFoundException unavailable) {
                    settings.setAction(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
                    app.startActivity(settings);
                }
                return new JSONObject().put("ok", true);
            case "wirelessPair":
                HongguoDisplay.pairFromRemote(app, input.optInt("port",0), input.optString("code",""));
                SharedHdmiPairing.enable(app);
                return SharedHdmiPairing.observedStatus(app).put("ok", true);
            case "enableSharedHdmi":
                if (SharedHdmiPairing.observedStatus(app).getBoolean("canEnable"))
                    SharedHdmiPairing.enable(app, null);
                return SharedHdmiPairing.observedStatus(app);
            case "sharedHdmiState":
                return SharedHdmiPairing.observedStatus(app);
            case "endAccessWalk":
                authorizationPanel(app, false);
                return new JSONObject().put("ok", true);
            case "appDetails":
                authorizationPanel(app, true);
                app.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", app.getPackageName(), null))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                return new JSONObject().put("ok", true);
            case "accessibilitySettings":
                authorizationPanel(app, true);
                android.content.Intent accessibility = new android.content.Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                    .putExtra(android.content.Intent.EXTRA_COMPONENT_NAME,
                        new android.content.ComponentName(app, PhoneRemoteAccessibility.class))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (accessibility.resolveActivity(app.getPackageManager()) == null)
                    accessibility.setAction(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                try { app.startActivity(accessibility); }
                catch (SecurityException | android.content.ActivityNotFoundException unavailable) {
                    app.startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                return new JSONObject().put("ok", true);
            case "apps": return source.config.saveApps(input,true);
            case "cities":
            case "home":
            case "appIcons":
            case "weather":
                // Publish at the write site, shared with direct setup requests.
                return source.config.handle(action, input);
            default:
                throw new PhoneSetupConfig.InputError("未知操作");
        }
    }
}
