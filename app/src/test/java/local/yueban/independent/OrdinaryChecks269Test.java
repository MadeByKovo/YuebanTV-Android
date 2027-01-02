package local.yueban.independent;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.net.*;
import android.provider.Settings;
import android.view.Display;
import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.Collections;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@LooperMode(LooperMode.Mode.PAUSED)
public class OrdinaryChecks269Test {
    private final Context app = RuntimeEnvironment.getApplication();
    private final SharedPreferences remote = app.getSharedPreferences("phone_remote_pairing", 0);
    private final SharedPreferences wireless = app.getSharedPreferences("wireless_status", 0);

    @Before public void before() {
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class, "instance", null);
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "state", "waiting");
        PhoneRemoteAccessibility.connected = null;
    }

    @After public void after() {
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class, "instance", null);
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "state", "waiting");
        PhoneRemoteAccessibility.connected = null;
    }

    private OrdinaryChecks read() { return OrdinaryChecks.read(app, false); }

    @Test public void noEvidenceByDefault() {
        OrdinaryChecks c = new OrdinaryChecks();
        assertFalse(c.canTestPhone());
        assertNull(c.home);
        assertNull(c.bound);
        assertNull(c.lan);
        assertNull(c.wired);
        assertEquals("unknown", c.wireless);
        assertEquals("unknown", c.panel);
    }

    @Test public void cleanReadDoesNotStartTheHostOrChangeSettings() {
        OrdinaryChecks c = read();
        assertFalse(c.canTestPhone());
        assertEquals(Boolean.FALSE, c.paired);
        assertEquals(Boolean.FALSE, c.listening);
        assertEquals(-1L, c.pairGeneration);
        assertNull(PhoneRemoteHost.existing());
        assertFalse(PhoneRemoteHost.networkRequested());
        assertTrue(remote.getAll().isEmpty());
        assertTrue(wireless.getAll().isEmpty());
        assertTrue(app.getSharedPreferences("shared_hdmi_pairing", 0).getAll().isEmpty());
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
    }

    @Test public void savedAndPausedRemoteIsNotAnActiveConnection() {
        assertTrue(remote.edit().putString("controller", "fixture").putBoolean("enabled", false).commit());
        OrdinaryChecks c = read();
        assertEquals(Boolean.TRUE, c.paired);
        assertEquals(Boolean.FALSE, c.remoteEnabled);
        assertFalse(c.canTestPhone());
        assertTrue(remote.edit().putBoolean("enabled", true).commit());
        c = read();
        assertEquals(Boolean.TRUE, c.remoteEnabled);
        assertEquals(Boolean.FALSE, c.listening);
        assertFalse(c.canTestPhone());
        assertNull(PhoneRemoteHost.existing());
        assertEquals("fixture", remote.getString("controller", ""));
    }

    @Implements(PhoneSetupServer.class)
    public static class FakeListener {
        boolean running = true;
        @Implementation protected void __constructor__(Context context, Inet4Address address,
                                                       boolean wallpaper, PhoneRemoteHost host) {}
        @Implementation protected boolean active() { return running; }
    }

    void addWifi(int id, Inet4Address address) {
        ShadowConnectivityManager cm = Shadows.shadowOf(app.getSystemService(ConnectivityManager.class));
        cm.clearAllNetworks();
        Network network = ShadowNetwork.newInstance(id);
        cm.addNetwork(network, ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_WIFI, 0, true, NetworkInfo.State.CONNECTED));
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        cm.setNetworkCapabilities(network, caps);
        LinkProperties link = new LinkProperties();
        LinkAddress ip = ReflectionHelpers.callConstructor(LinkAddress.class,
                from(InetAddress.class, address), from(int.class, 24));
        link.setLinkAddresses(Collections.singletonList(ip));
        cm.setLinkProperties(network, link);
    }

    @Test @Config(shadows=FakeListener.class)
    public void phoneTestNeedsAnActiveListenerBoundToThisLan() throws Exception {
        Inet4Address address = (Inet4Address) InetAddress.getByName("192.0.2.10");
        addWifi(101, address);
        assertTrue(remote.edit().putString("controller", "fixture").commit());
        PhoneRemoteHost host = PhoneRemoteHost.get(app);
        ReflectionHelpers.setField(host, "generation", 3L);
        PhoneSetupServer listener = new PhoneSetupServer(app, address, false, host);
        ReflectionHelpers.setField(host, "server", listener);
        ReflectionHelpers.setField(host, "address", address);
        OrdinaryChecks active = read();
        assertTrue(active.canTestPhone());
        assertEquals(3L, active.pairGeneration);
        assertFalse(active.lanId.isEmpty());
        assertFalse(active.lanId.contains(address.getHostAddress()));
        assertEquals(active.lanId, read().lanId);
        addWifi(102, address);
        assertNotEquals(active.lanId, read().lanId);
        ReflectionHelpers.setField(host, "address", InetAddress.getByName("192.0.2.11"));
        assertFalse(read().canTestPhone());
        ReflectionHelpers.setField(host, "address", address);
        org.robolectric.shadow.api.Shadow.<FakeListener>extract(listener).running = false;
        assertFalse(read().canTestPhone());
    }

    @Test public void approvedServiceCanStillBeUnbound() {
        String access = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES;
        Settings.Secure.putString(app.getContentResolver(), access, "unrelated/.Service");
        assertEquals(Boolean.FALSE, read().accessEnabled);
        Settings.Secure.putString(app.getContentResolver(), access,
                new ComponentName(app, PhoneRemoteAccessibility.class).flattenToString());
        OrdinaryChecks c = read();
        assertEquals(Boolean.TRUE, c.accessEnabled);
        assertEquals(Boolean.FALSE, c.bound);
        PhoneRemoteAccessibility.connected = new PhoneRemoteAccessibility();
        assertEquals(Boolean.TRUE, read().bound);
    }

    private OrdinaryChecks home(String pkg, String name) {
        ResolveInfo resolver = new ResolveInfo();
        resolver.activityInfo = new ActivityInfo();
        resolver.activityInfo.packageName = pkg;
        resolver.activityInfo.name = name;
        OrdinaryChecks c = new OrdinaryChecks();
        c.readHome(app, resolver);
        return c;
    }

    @Test public void launcherSeparatesChooserUnknownOtherAndExactHome() {
        OrdinaryChecks c = new OrdinaryChecks();
        c.readHome(app, null);
        assertNull(c.home);
        c = home("android", "com.android.internal.app.ResolverActivity");
        assertTrue(c.homeChooser);
        assertEquals(Boolean.FALSE, c.home);
        c = home("other", "other.Launcher");
        assertFalse(c.homeChooser);
        assertEquals(Boolean.FALSE, c.home);
        assertEquals(Boolean.FALSE, home(app.getPackageName(), SplitHomeActivity.class.getName()).home);
        assertEquals(Boolean.TRUE, home(app.getPackageName(), HomeActivity.class.getName()).home);
    }

    @Test @Config(sdk=28) public void olderAndroidNeverAttemptsWirelessPairingOrCover() {
        ShadowBuild.setModel("SM-F731N");
        OrdinaryChecks c = OrdinaryChecks.read(app, true);
        assertFalse(c.wirelessSupported);
        assertFalse(c.coverSupported);
        assertNull(c.identity);
        assertNull(c.wirelessOn);
        assertEquals("unknown", c.wireless);
        assertEquals("unknown", c.panel);
    }

    @Test public void disabledAndUnreadableSwitchesStayDistinct() {
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, -1);
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, -1);
        OrdinaryChecks c = read();
        assertTrue(c.wirelessSupported);
        assertNull(c.wirelessOn);
        assertNull(c.developer);
        assertEquals("unknown", c.wireless);
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 0);
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
        c = read();
        assertEquals(Boolean.TRUE, c.developer);
        assertEquals(Boolean.FALSE, c.wirelessOn);
        assertEquals("off", c.wireless);
    }

    @Test public void explicitProbeCannotCreateMissingPairing() {
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 1);
        assertTrue(wireless.edit().putBoolean("verified", true).commit());
        OrdinaryChecks c = OrdinaryChecks.read(app, true);
        assertEquals("unpaired", c.wireless);
        assertEquals(Boolean.FALSE, c.identity);
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        assertFalse(wireless.contains("paired"));
    }

    private void savedFile() throws Exception {
        File dir = new File(app.getNoBackupFilesDir(), "wireless-control");
        assertTrue(dir.isDirectory() || dir.mkdir());
        assertTrue(new File(dir, "identity-v1.enc").createNewFile());
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 1);
    }

    @Test public void privateFileAloneIsNotAPairingOrLiveVerification() throws Exception {
        savedFile();
        OrdinaryChecks c = read();
        assertEquals(Boolean.TRUE, c.identity);
        assertEquals("unknown", c.wireless);
        assertTrue(wireless.edit().putBoolean("paired", true).commit());
        assertEquals("paired", read().wireless);
        assertTrue(wireless.edit().putBoolean("verified", true).commit());
        assertEquals("paired", read().wireless);
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, 0);
        assertEquals("off", read().wireless);
    }

    @Test public void monitorReadinessDoesNotImplyPhysicalOutput() throws Exception {
        savedFile();
        app.getSharedPreferences("shared_hdmi_pairing", 0).edit().putBoolean("enabled", true).commit();
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "state", "ready");
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class, "checkedAt", android.os.SystemClock.elapsedRealtime());
        OrdinaryChecks c = read();
        assertEquals("ready", c.panel);
        assertEquals(Boolean.FALSE, c.wired);
        assertEquals(Boolean.FALSE, c.external);
        assertEquals("", c.resolution);
        Settings.Global.putInt(app.getContentResolver(), SharedHdmiPairing.WIRELESS_SETTING, -1);
        assertEquals("unknown", read().panel);
    }

    @Test public void oldMonitorResultsAreHistoricalAndNeverRestartOnRead() throws Exception {
        savedFile();
        app.getSharedPreferences("shared_hdmi_pairing",0).edit().putBoolean("enabled",true).commit();
        wireless.edit().putBoolean("paired",true).commit();
        ReflectionHelpers.setStaticField(SharedHdmiPairing.class,"checkedAt",android.os.SystemClock.elapsedRealtime()-15000L);
        for(String state:new String[]{"ready","busy"}){
            ReflectionHelpers.setStaticField(SharedHdmiPairing.class,"state",state);
            OrdinaryChecks c=read();
            assertEquals("previous-"+state,c.panel);
            TvDiagnostics d=new TvDiagnostics();
            d.update(c,false,null);
            TvDiagnostics.Item panel=d.find(TvDiagnostics.Id.PANEL);
            assertEquals(TvDiagnostics.Tone.WAIT,panel.tone);
            assertEquals(TvDiagnostics.Action.START,panel.primary);
            assertEquals(state,SharedHdmiPairing.status(app).getString("state"));
        }
    }

    @Test public void mirroredHdmiCanBeLogicallyOffAndUnplugged() {
        int id = PhoneBasicSettingsTest.addPresentation(2);
        try {
            Display d = app.getSystemService(DisplayManager.class).getDisplay(id);
            Shadows.shadowOf(d).setName("HDMI");
            Shadows.shadowOf(d).setState(Display.STATE_OFF);
            OrdinaryChecks c = read();
            assertEquals(Boolean.TRUE, c.external);
            assertEquals(Boolean.TRUE, c.wired);
            assertFalse(c.resolution.isEmpty());
        } finally { ShadowDisplayManager.removeDisplay(id); }
        assertEquals(Boolean.FALSE, read().wired);
    }

    @Test @Config(shadows=PanelInventory298.class)
    public void extensionRequiresTheRightDeviceAndTrustedComponent() {
        ShadowBuild.setModel("SM-S918B");
        assertFalse(read().coverSupported);
        ShadowBuild.setModel("SM-F731B");
        CoverExtension.prefs(app).edit().putBoolean("enabled", true).commit();
        assertFalse(read().coverSupported);
        int panel=ShadowDisplayManager.addDisplay("w712dp-h660dp-land-mdpi",1);
        ShadowBuild.setModel("unlisted");
        OrdinaryChecks c = read();
        assertTrue(c.coverSupported);
        assertEquals(Boolean.TRUE, c.coverEnabled);
        assertEquals(Boolean.FALSE, c.coverInstalled);
        PackageInfo peer = new PackageInfo();
        peer.packageName = CoverExtension.PKG;
        Shadows.shadowOf(app.getPackageManager()).installPackage(peer);
        assertNull(read().coverInstalled);
        ShadowDisplayManager.removeDisplay(panel);
        assertFalse(read().coverSupported);
    }
}
