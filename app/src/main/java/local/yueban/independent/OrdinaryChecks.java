package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.provider.Settings;
import android.view.Display;
import java.net.Inet4Address;

/** One ordinary-edition observation. A denied or absent observation stays unknown.
 * Run off the UI thread. Only an explicit wireless test may probe the existing pairing. */
final class OrdinaryChecks {
    Boolean lan, paired, remoteEnabled, listening, accessEnabled, bound;
    Boolean home, developer, wirelessOn, wirelessPaired, identity, wired, external, coverInstalled, coverEnabled;
    boolean homeChooser, wirelessSupported, coverSupported, separateScreen;
    String wireless = "unknown", panel = "unknown", resolution = "", model = "";
    // In-process comparisons only. No address, device name, invitation or controller credential.
    String lanId = "";
    long pairGeneration = -1;
    long refreshInMs = 15050L;

    boolean canTestPhone() {
        return Boolean.TRUE.equals(lan) && Boolean.TRUE.equals(paired)
                && Boolean.TRUE.equals(remoteEnabled) && Boolean.TRUE.equals(listening);
    }

    boolean sameRemote(OrdinaryChecks other) {
        return other!=null && canTestPhone() && other.canTestPhone()
                && pairGeneration==other.pairGeneration && lanId.equals(other.lanId);
    }

    static OrdinaryChecks read(Context context, boolean probe) {
        Context app = context.getApplicationContext();
        OrdinaryChecks out = new OrdinaryChecks();
        out.model = Build.MODEL == null ? "" : Build.MODEL;
        out.wirelessSupported = SharedHdmiPairing.supported();
        out.coverSupported = Build.VERSION.SDK_INT >= 30 && !BuildConfig.COEXIST_TEST
                && CoverExtension.supportedDevice(out.model);
        // A manual local verification can take seconds. Sample everything else afterwards.
        if (out.wirelessSupported) out.readWireless(app, probe);
        try {
            ResolveInfo target = app.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                    PackageManager.MATCH_DEFAULT_ONLY);
            out.readHome(app, target);
        } catch (RuntimeException unavailable) { /* no resolver evidence */ }
        try {
            PhoneRemoteAccessibility.Status access = PhoneRemoteAccessibility.status(app);
            out.bound = access.bound;
            out.accessEnabled = access.enabled;
        } catch (RuntimeException unavailable) { /* an unreadable setting is not a refusal */ }
        if (out.coverSupported) out.readCover(app);
        try {
            if (app.getSystemService(DisplayManager.class) != null)
                out.readOutput(DeviceCapabilities.settingsMirror(app));
        } catch (RuntimeException unavailable) { /* the sink may have been removed */ }
        out.readPhone(app);
        return out;
    }

    void readHome(Context app, ResolveInfo target) {
        if (target == null || target.activityInfo == null || target.activityInfo.packageName == null) return;
        String pkg = target.activityInfo.packageName;
        if (pkg.isEmpty()) return;
        // The platform resolver is the chooser. Missing resolver data is indeterminate.
        homeChooser = "android".equals(pkg);
        if (app.getPackageName().equals(pkg) && target.activityInfo.name == null) return;
        home = WiredHomeRotation.ownsDefaultHome(app, target);
    }

    private void readPhone(Context app) {
        Inet4Address address = null;
        try {
            address = PhoneSetupServer.lan(app);
            lan = address != null;
            if (address != null) lanId = networkId(app, address);
        } catch (RuntimeException unavailable) { /* still show saved pairing and pause state */ }
        PhoneRemoteHost host = PhoneRemoteHost.existing();
        try {
            if (host == null) {
                readPairing(app);
                listening = false;
                return;
            }
            synchronized (host) {
                readPairing(app);
                pairGeneration = host.pairGeneration();
                if (lan == null) return;
                String endpoint = host.listenerOn(address);
                listening = !endpoint.isEmpty();
                if (listening) lanId += "/" + endpoint;
            }
        } catch (RuntimeException unavailable) { /* malformed preferences are not a live session */ }
    }

    private void readPairing(Context app) {
        FeatureRuntime.Mode mode = FeatureRuntime.remoteMode(app);
        paired = mode != FeatureRuntime.Mode.ON_DEMAND;
        remoteEnabled = mode == FeatureRuntime.Mode.BACKGROUND;
    }

    // A network handover may reuse the same local address. Compare a transient
    // Android network handle as well as the lifetime of the bound listener.
    private static String networkId(Context app, Inet4Address address) {
        ConnectivityManager cm = app.getSystemService(ConnectivityManager.class);
        for (Network network : cm.getAllNetworks()) {
            LinkProperties properties = cm.getLinkProperties(network);
            if (properties == null) continue;
            for (LinkAddress link : properties.getLinkAddresses())
                if (address.equals(link.getAddress())) return Long.toHexString(network.getNetworkHandle());
        }
        return "";
    }

    static Boolean setting(Context app, String key) {
        try {
            int value = Settings.Global.getInt(app.getContentResolver(), key, -1);
            if (value == 0 || value == 1) return value == 1;
        } catch (RuntimeException unavailable) { /* restricted by firmware */ }
        return null;
    }

    private void readWireless(Context app, boolean probe) {
        try {
            org.json.JSONObject result = RemoteGuideState.wirelessState(app, probe);
            wireless = result.getString("state");
            wirelessPaired = result.getBoolean("paired");
        } catch (Exception | LinkageError unavailable) { /* no connection evidence */ }
        developer = setting(app, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED);
        wirelessOn = setting(app, SharedHdmiPairing.WIRELESS_SETTING);
        try {
            identity = WirelessAdbClient.hasSavedIdentity(app);
        } catch (RuntimeException unavailable) { /* the private file may be unavailable */ }
        if (Boolean.FALSE.equals(wirelessOn)) wireless = "off";
        else if (!Boolean.TRUE.equals(identity) && !"unpaired".equals(wireless)) wireless = "unknown";
        try {
            panel = SharedHdmiPairing.observedState(app);
            refreshInMs = SharedHdmiPairing.refreshInMs(wireless, panel);
        } catch (Exception | LinkageError unavailable) { /* keep the wireless result */ }
    }

    void readOutput(Display sink) {
        if (sink == null) {
            external = wired = false;
            return;
        }
        boolean isWired = DeviceCapabilities.wiredMirror(sink);
        Display.Mode mode = sink.getMode();
        if (!sink.isValid()) return;
        external = true;
        wired = isWired;
        if (mode != null && mode.getPhysicalWidth() > 0 && mode.getPhysicalHeight() > 0)
            resolution = mode.getPhysicalWidth() + " × " + mode.getPhysicalHeight();
    }

    static String details(Context app) {
        String version="版本信息未知", space="未知", games="暂时无法确认";
        try {
            android.content.pm.PackageInfo p=app.getPackageManager().getPackageInfo(app.getPackageName(),0);
            version="悦伴普通版 "+p.versionName+"（"+CnbRelease.code(p)+"）";
        } catch (Exception unavailable) { /* no package info */ }
        try {
            space=android.text.format.Formatter.formatFileSize(app,new android.os.StatFs(app.getFilesDir().getPath()).getAvailableBytes());
        } catch(RuntimeException unavailable){ /* no storage info */ }
        try {
            android.net.Uri directory=GameLocations.tree(new GameLibrary(app).directory());
            games=directory==null?"未选择":"未获持久读取授权";
            for(android.content.UriPermission grant:app.getContentResolver().getPersistedUriPermissions())
                if(grant.isReadPermission() && grant.getUri().equals(directory))games="已获持久读取授权";
        } catch(RuntimeException unavailable){ games="暂时无法确认"; }
        return version+"\nAndroid "+Build.VERSION.RELEASE+" · "+Build.MODEL
                +"\n可用空间  "+space+"\n游戏目录  "+games
                +(SharedHdmiPairing.supported()?"":"\n本机不支持无线调试共用配对");
    }

    private void readCover(Context app) {
        try {
            coverEnabled = CoverExtension.enabled(app);
            if (CoverExtension.installed(app) != null) {
                coverInstalled = true;
                return;
            }
            // Visible but incompatible, disabled or untrusted is not a verified install.
            app.getPackageManager().getPackageInfo(CoverExtension.PKG, 0);
        } catch (PackageManager.NameNotFoundException absent) {
            coverInstalled = false;
        } catch (RuntimeException unavailable) { /* status unknown */ }
    }
}
