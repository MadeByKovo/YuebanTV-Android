package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Display;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Exercise the same host routes and reader used by the two guides without opening a socket. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, shadows={PublicClassicCompanionTest.SocketlessServer.class,
        WirelessFeedback271Test.Discovery.class, WirelessFeedback271Test.Client.class,
        WirelessFeedback271Test.Control.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class WirelessFeedback271Test {
    private final Context app = RuntimeEnvironment.getApplication();
    private final SharedPreferences record = app.getSharedPreferences("wireless_status", 0);
    private final SharedPreferences monitor = app.getSharedPreferences("shared_hdmi_pairing", 0);
    private PhoneRemoteHost host;
    private PhoneSetupServer server;
    private String auth;

    @Implements(value=WirelessDiscovery.class, isInAndroidSdk=false)
    public static class Discovery {
        static int probes;
        @Implementation protected void __constructor__(Context app) {}
        @Implementation protected void start(boolean pairing, WirelessDiscovery.Result result) {
            assertFalse(pairing);
            probes++;
            result.found(47000);
        }
        @Implementation protected void close() {}
    }

    @Implements(value=WirelessAdbClient.class, isInAndroidSdk=false)
    public static class Client {
        static boolean connected;
        static boolean pairingRequested;
        static int pairingClients;
        private Context app;
        @Implementation protected void __constructor__(Context context) { app = context; }
        @Implementation protected void __constructor__(Context context, boolean existingOnly) {
            // The pairing constructor delegates to this(context, false) before
            // Robolectric invokes its single-argument shadow.
            if (!existingOnly) {
                assertTrue("Only the explicit pairing action can create an identity", pairingRequested);
                pairingClients++;
            }
            app = context;
        }
        @Implementation protected boolean pair(int port, String code) {
            app.getSharedPreferences("wireless_status", 0).edit().putBoolean("paired", true)
                    .remove("verified").apply();
            return true;
        }
        @Implementation protected void verifyLocalPairing(int port) throws IOException {
            if (!connected) throw new IOException("offline fixture");
        }
        @Implementation protected String startSharedHdmiPanel(int port) { return Control.outcome; }
        @Implementation protected void close() {}
    }

    @Implements(value=ControlConnection.class, isInAndroidSdk=false)
    public static class Control {
        static String outcome;
        static int calls;
        @Implementation protected static String use(Context app, int seconds, BooleanSupplier live,
                                                    ControlConnection.Action action) throws Exception {
            calls++;
            if ("no-local-port".equals(outcome)) return outcome;
            if ("failed".equals(outcome)) throw new IOException("offline fixture");
            action.run(new WirelessAdbClient(app, true), 47000);
            return null;
        }
    }

    @Before public void setUp() throws Exception {
        Discovery.probes = Control.calls = 0;
        Client.connected = false;
        Client.pairingRequested = false;
        Client.pairingClients = 0;
        Control.outcome = "ready";
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 1);
        SharedHdmiPairing.wirelessChanged();
        host = new PhoneRemoteHost(app);
        server = new PhoneSetupServer(app, null, false, host);
        ReflectionHelpers.setField(host, "server", server);
        ReflectionHelpers.setField(host, "visiblePairingScreens", 1);
        String invite = android.net.Uri.parse(host.invitation()).getFragment();
        auth = "Bearer " + host.handle(server, "pair", "Bearer " + invite, new JSONObject()).getString("token");
    }

    @After public void tearDown() {
        SharedHdmiPairing.wirelessChanged();
    }

    private JSONObject request(String action) throws Exception {
        return host.handle(server, action, auth, new JSONObject());
    }

    private void identity() throws IOException {
        File dir = new File(app.getNoBackupFilesDir(), "wireless-control");
        assertTrue(dir.isDirectory() || dir.mkdir());
        assertTrue(new File(dir, "identity-v1.enc").createNewFile());
    }

    private void paired() throws IOException {
        identity();
        record.edit().putBoolean("paired", true).apply();
    }

    private JSONObject verify(Object probe) throws Exception {
        return host.handle(server, "verifyWireless", auth, new JSONObject().put("probe", probe));
    }

    @Test public void missingOrUnconfirmedIdentityCannotStartOrImplyPairing() throws Exception {
        assertEquals("unpaired", verify(true).getString("state"));
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        identity();
        assertEquals("unknown", request("verifyWireless").getString("state"));
        assertFalse(verify("true").getBoolean("available"));
        assertEquals(0, Discovery.probes);
        JSONObject failure = verify(true);
        assertEquals(1, Discovery.probes);
        assertEquals("disconnected", failure.getString("state"));
        assertFalse(failure.getBoolean("paired"));
        OrdinaryChecks local = OrdinaryChecks.read(app, false);
        assertEquals("disconnected", local.wireless);
        assertEquals(Boolean.FALSE, local.wirelessPaired);
        assertFalse(request("enableSharedHdmi").getBoolean("canEnable"));
        assertTrue(monitor.getAll().isEmpty());
        assertTrue(record.getAll().isEmpty());
        assertEquals(0, Control.calls);
    }

    @Test public void firstFailureRetryAndExpiryRemainConsistentAcrossReaders() throws Exception {
        paired();
        assertEquals("paired", request("verifyWireless").getString("state"));
        assertEquals("配置中", request("guideState").getJSONObject("tasks").getString("pair"));
        assertEquals(0, Discovery.probes);
        JSONObject failure = verify(true);
        assertTrue(failure.getBoolean("paired"));
        assertFalse(failure.getBoolean("available"));
        assertEquals("disconnected", failure.getString("state"));
        assertEquals("需要修复", request("guideState").getJSONObject("tasks").getString("pair"));
        assertTrue(request("sharedHdmiState").getBoolean("canEnable"));
        Client.connected = true;
        assertEquals("connected", OrdinaryChecks.read(app, true).wireless);
        assertTrue(request("verifyWireless").getBoolean("available"));
        assertEquals("已完成", request("guideState").getJSONObject("tasks").getString("pair"));
        assertTrue(record.getBoolean("verified", false));
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "verifiedAt", SystemClock.elapsedRealtime()-14000L);
        assertTrue(OrdinaryChecks.read(app, false).refreshInMs <= 1050L);
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "verifiedAt", SystemClock.elapsedRealtime()-15000L);
        assertFalse(request("verifyWireless").getBoolean("available"));
        assertEquals("paired", OrdinaryChecks.read(app, false).wireless);
        assertEquals(2, Discovery.probes);
        assertEquals(0, Control.calls);
    }

    @Test public void lateVerificationDoesNotOverwriteNewerFailureOrAnotherWirelessSession() throws Exception {
        paired();
        long old = SharedHdmiPairing.beginVerification();
        long retry = SharedHdmiPairing.beginVerification();
        SharedHdmiPairing.finishVerification(app, retry, false);
        SharedHdmiPairing.finishVerification(app, old, true);
        assertEquals("disconnected", request("verifyWireless").getString("state"));
        long pending = SharedHdmiPairing.beginVerification();
        SharedHdmiPairing.wirelessChanged();
        SharedHdmiPairing.finishVerification(app, pending, true);
        assertEquals("paired", request("verifyWireless").getString("state"));
        assertFalse(record.contains("verified"));
    }

    @Test public void sharedMonitorRetryPublishesEachResultWithoutClaimingExplicitVerification() throws Exception {
        paired();
        AtomicInteger changes = new AtomicInteger();
        Runnable observer = changes::incrementAndGet;
        SharedHdmiPairing.watch(observer);
        SharedHdmiPairing.watch(observer);
        try {
            String[][] cases = {{"no-local-port","no-port"}, {"failed","failed"},
                    {"waiting","unconfirmed"}, {"busy","busy"}, {"ready","ready"}};
            for (String[] test : cases) {
                Control.outcome = test[0];
                CountDownLatch done = new CountDownLatch(1);
                SharedHdmiPairing.enable(app, done::countDown);
                assertTrue(done.await(5, TimeUnit.SECONDS));
                JSONObject observed = request("sharedHdmiState");
                assertEquals(test[1], observed.getString("state"));
                assertEquals(test[1], OrdinaryChecks.read(app, false).panel);
                assertEquals("ready".equals(test[1]), observed.getBoolean("ready"));
                assertEquals(!"ready".equals(test[1]) && !"busy".equals(test[1]), observed.getBoolean("canEnable"));
                assertEquals("paired", request("verifyWireless").getString("state"));
                assertEquals("ready".equals(test[1]) ? "已完成" : "需要修复",
                        request("guideState").getJSONObject("tasks").getString("panel"));
            }
            assertEquals(cases.length, Control.calls);
            assertEquals(2 * cases.length, changes.get());
        } finally { SharedHdmiPairing.unwatch(observer); }
        SharedHdmiPairing.outputAdded();
        assertEquals(10, changes.get());
        assertEquals(0, Discovery.probes);
    }

    @Test public void webFirstPairStillEnablesMonitorAndShowsIndependentResults() throws Exception {
        identity();
        pairAndWait();
        assertTrue(monitor.getBoolean("enabled", false));
        assertTrue(request("sharedHdmiState").getBoolean("ready"));
        JSONObject tasks = request("guideState").getJSONObject("tasks");
        assertEquals("已完成", tasks.getString("panel"));
        assertEquals("配置中", tasks.getString("pair"));
        assertEquals("未配置", tasks.getString("hdmi"));
        assertEquals(1, Control.calls);
        assertEquals(0, Discovery.probes);
    }

    private void pairAndWait() throws Exception {
        CountDownLatch done = new CountDownLatch(2);
        Runnable observer = done::countDown;
        SharedHdmiPairing.watch(observer);
        try {
            Client.pairingRequested = true;
            JSONObject reply = host.handle(server, "wirelessPair", auth,
                    new JSONObject().put("code", "123456").put("port", 47001));
            Client.pairingRequested = false;
            assertEquals(1, Client.pairingClients);
            assertTrue(reply.getBoolean("ok"));
            assertTrue(reply.getBoolean("paired"));
            assertTrue(done.await(5, TimeUnit.SECONDS));
        } finally { SharedHdmiPairing.unwatch(observer); }
    }

    @Test public void rePairInvalidatesPreviousFailureButMonitorRetryDoesNot() throws Exception {
        paired();
        assertEquals("disconnected", verify(true).getString("state"));
        CountDownLatch done = new CountDownLatch(2);
        Runnable observer = done::countDown;
        SharedHdmiPairing.watch(observer);
        try {
            request("enableSharedHdmi");
            assertTrue(done.await(5, TimeUnit.SECONDS));
        } finally { SharedHdmiPairing.unwatch(observer); }
        assertEquals("disconnected", request("verifyWireless").getString("state"));
        pairAndWait();
        assertEquals("paired", request("verifyWireless").getString("state"));
        assertEquals("paired", OrdinaryChecks.read(app, false).wireless);
        assertEquals(1, Discovery.probes);
        assertEquals(2, Control.calls);
    }

    @Test public void hiddenSwitchAndDisabledDeveloperSettingsDoNotOfferStart() throws Exception {
        paired();
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, -1);
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        assertFalse(request("sharedHdmiState").getBoolean("canEnable"));
        assertFalse(request("enableSharedHdmi").getBoolean("canEnable"));
        assertTrue(monitor.getAll().isEmpty());
        assertEquals(0, Control.calls);
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 1);
        assertTrue(request("sharedHdmiState").getBoolean("canEnable"));
    }

    @Test public void staleMonitorAndHiddenSwitchNeverReportReadyOnWeb() throws Exception {
        paired();
        monitor.edit().putBoolean("enabled", true).apply();
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "checkedAt", SystemClock.elapsedRealtime()-15000L);
        for (String state : new String[]{"ready", "busy"}) {
            ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "state", state);
            JSONObject panel = request("guideState").getJSONObject("sharedHdmi");
            assertEquals("previous-"+state, panel.getString("state"));
            assertFalse(panel.getBoolean("ready"));
            assertTrue(panel.getBoolean("canEnable"));
            assertEquals(state, SharedHdmiPairing.status(app).getString("state"));
        }
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, -1);
        assertEquals("unknown", request("sharedHdmiState").getString("state"));
        assertTrue(request("verifyWireless").isNull("enabled"));
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 0);
        assertEquals("off", verify(true).getString("state"));
        assertFalse(request("enableSharedHdmi").getBoolean("canEnable"));
        assertEquals(0, Discovery.probes);
        assertEquals(0, Control.calls);
    }

    @Test public void mirroredWiredSinkWithLogicalPowerOffDoesNotRequireAMonitor() throws Exception {
        int id = PhoneBasicSettingsTest.addPresentation(2);
        try {
            Display display = app.getSystemService(DisplayManager.class).getDisplay(id);
            Shadows.shadowOf(display).setName("HDMI");
            Shadows.shadowOf(display).setState(Display.STATE_OFF);
            JSONObject guide = request("guideState");
            assertTrue(guide.getBoolean("external"));
            assertEquals("已完成", guide.getJSONObject("tasks").getString("hdmi"));
            assertEquals("未配置", guide.getJSONObject("tasks").getString("panel"));
            assertEquals(OrdinaryChecks.read(app, false).resolution, guide.getString("outputResolution"));
        } finally { ShadowDisplayManager.removeDisplay(id); }
        assertFalse(request("guideState").getBoolean("external"));
    }

    @Test public void declinedMonitorAttemptStillCompletesItsCallerExactlyOnce() {
        AtomicInteger completions = new AtomicInteger();
        SharedHdmiPairing.enable(app, completions::incrementAndGet);
        assertEquals(1, completions.get());
        assertFalse(SharedHdmiPairing.resume(app, true, completions::incrementAndGet));
        assertEquals(1, completions.get());
        assertTrue(monitor.getAll().isEmpty());
    }
}
