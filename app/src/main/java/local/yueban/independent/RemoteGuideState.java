package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Build;
import android.view.Display;
import android.util.DisplayMetrics;
import org.json.JSONObject;

final class RemoteGuideState {
    // Older paired controllers can inspect the host, but cannot initiate installation,
    // service startup, wireless pairing or a permission request through this endpoint.
    static JSONObject managerStatus(Context app) throws Exception {
        return new JSONObject().put("installed",OfflineComponents.hasShizuku(app)).put("running",false)
                .put("ready",false).put("canInstall",false).put("message","当前版本使用无线调试");
    }

    static JSONObject wirelessState(Context app, boolean probe) throws Exception {
        if(probe && SharedHdmiPairing.supported() && SharedHdmiPairing.wirelessEnabled(app)
                && WirelessAdbClient.hasSavedIdentity(app)) {
            long ticket=SharedHdmiPairing.beginVerification();
            boolean connected=false;
            try(WirelessAdbClient client=new WirelessAdbClient(app,true);
                WirelessDiscovery discovery=new WirelessDiscovery(app)) {
                java.util.concurrent.ArrayBlockingQueue<Integer> ports=new java.util.concurrent.ArrayBlockingQueue<>(1);
                discovery.start(false,ports::offer);
                Integer port=ports.poll(4,java.util.concurrent.TimeUnit.SECONDS);
                if(port!=null){
                    client.verifyLocalPairing(port);
                    connected=true;
                }
            } catch(InterruptedException cancelled) {
                Thread.currentThread().interrupt();
            } catch(Exception | LinkageError unavailable) { /* report a failed attempt even on first verification */ }
            SharedHdmiPairing.finishVerification(app,ticket,connected);
        }
        // Identity is created before the pairing handshake. A failed probe of
        // that file alone cannot authorize starting the panel monitor.
        int enabled=SharedHdmiPairing.wirelessSetting(app);
        boolean identity=WirelessAdbClient.hasSavedIdentity(app);
        boolean paired=SharedHdmiPairing.paired(app);
        String recent=SharedHdmiPairing.recentVerification();
        String state=enabled==0?"off":paired?"paired":identity?"unknown":enabled==1?"unpaired":"unknown";
        if(enabled!=0 && identity && recent!=null && (paired || "disconnected".equals(recent))) state=recent;
        String label;
        switch(state){
            case "off": label="无线调试未开启";break;
            case "unpaired": label="无线调试已开启，悦伴尚未配对";break;
            case "paired": label="悦伴已保存配对";break;
            case "connected": label="本次无线连接验证成功";break;
            case "disconnected": label="本次无线连接未连通，请检查无线调试后重试";break;
            default: label="无线调试状态待确认";
        }
        return new JSONObject().put("state",state).put("available","connected".equals(state)).put("message",label)
                .put("enabled",enabled==0 || enabled==1 ? enabled==1 : JSONObject.NULL).put("paired",paired);
    }

    static JSONObject read(Context app) throws Exception {
        JSONObject result = new JSONObject();
        PackageManager pm = app.getPackageManager();
        ResolveInfo home = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY);
        OrdinaryChecks checks = new OrdinaryChecks();
        checks.readHome(app, home);
        result.put("launcher", checks.home == null ? "默认桌面待确认"
                : checks.home ? "悦伴是当前默认桌面" : "悦伴当前未设为默认桌面");
        PhoneRemoteAccessibility.Status access = PhoneRemoteAccessibility.status(app);
        result.put("access", access.bound ? "无障碍服务已连接" : access.label());
        DisplayManager manager = app.getSystemService(DisplayManager.class);
        if (manager != null) {
            Display host = manager.getDisplay(Display.DEFAULT_DISPLAY);
            if (host != null && host.isValid()) {
                DisplayMetrics metrics = new DisplayMetrics();
                host.getRealMetrics(metrics);
                if (metrics.densityDpi > 0) result.put("hostDpi", metrics.densityDpi);
            }
            try {
                Display display = DeviceCapabilities.settingsMirror(app);
                checks.readOutput(display);
                if (Boolean.TRUE.equals(checks.wired)) {
                    if (!checks.resolution.isEmpty()) result.put("outputResolution", checks.resolution);
                    result.put("outputRotation", display.getRotation() * 90);
                }
            } catch (RuntimeException unavailable) { /* a disconnected sink can disappear mid-read */ }
        }
        result.put("hdmi", checks.wired == null ? "有线显示待确认"
                : checks.wired ? "检测到有线外接显示" : "未检测到有线外接显示");
        boolean supported = SharedHdmiPairing.supported();
        result.put("showWireless", supported);
        result.put("showHongguo", DeviceCapabilities.hasHongguo(app));
        JSONObject passive = wirelessState(app,false);
        result.put("wireless", passive.getString("message"));
        result.put("wirelessStatus", passive);
        JSONObject panel = SharedHdmiPairing.observedStatus(app);
        result.put("sharedHdmi", panel);
        Uri directory = GameLocations.tree(new GameLibrary(app).directory());
        boolean granted = false;
        for (UriPermission permission : app.getContentResolver().getPersistedUriPermissions())
            granted |= directory != null && directory.equals(permission.getUri()) && permission.isReadPermission();
        result.put("games", directory == null ? "尚未选择当前游戏目录" : granted ? "当前游戏目录已有持久读取授权" : "当前游戏目录没有持久读取授权");
        JSONObject tasks = new JSONObject();
        tasks.put("start", "已完成");
        tasks.put("shizuku", OfflineComponents.hasShizuku(app) ? "已完成" : "未配置");
        tasks.put("access", access.bound ? "已完成" : access.enabled == null ? "暂时无法检测"
                : access.enabled ? "需要修复" : "未配置");
        tasks.put("launcher", checks.home == null ? "暂时无法检测" : checks.home ? "已完成" : "未配置");
        tasks.put("wireless", !supported ? "不适用" : passive.isNull("enabled") ? "暂时无法检测"
                : passive.getBoolean("enabled") ? "已完成" : "未配置");
        tasks.put("pair", !supported ? "不适用" : passive.getBoolean("available") ? "已完成"
                : "disconnected".equals(passive.getString("state")) ? "需要修复"
                : passive.getBoolean("paired") ? "配置中" : WirelessAdbClient.hasSavedIdentity(app) ? "暂时无法检测" : "未配置");
        tasks.put("hdmi", checks.wired == null ? "暂时无法检测" : checks.wired ? "已完成" : "未配置");
        tasks.put("panel", !supported ? "不适用" : panelTask(panel.getString("state")));
        if(NavigationPreferences.CLASSIC_GAMES_ENABLED)tasks.put("classic", pm.getLaunchIntentForPackage(ClassicGamesSection.PLAYER) != null ? "已完成" : "未配置");
        tasks.put("games", directory == null ? "未配置" : granted ? "已完成" : "需要修复");
        result.put("scan", NavigationPreferences.visibleScan(app.getSharedPreferences("auto_library", 0).getString("gameStatus", "尚无扫描记录")));
        result.put("identity", WirelessAdbClient.hasSavedIdentity(app));
        result.put("canInstall", !BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && AdvancedComponentInstaller.canRequestInstall(app));
        Boolean developer = OrdinaryChecks.setting(app, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED);
        result.put("developer", developer == null ? -1 : developer ? 1 : 0);
        result.put("accessEnabled", access.enabled == null ? JSONObject.NULL : access.enabled);
        result.put("external", checks.wired == null ? JSONObject.NULL : checks.wired);
        result.put("tasks", tasks);
        result.put("sdk", Build.VERSION.SDK_INT);
        result.put("brand", Build.MANUFACTURER);
        result.put("version", pm.getPackageInfo(app.getPackageName(), 0).versionName);
        return result;
    }

    private static String panelTask(String state) {
        switch (state) {
            case "ready": return "已完成";
            case "starting": case "waiting": case "previous-ready": case "previous-busy": return "配置中";
            case "busy": case "no-port": case "failed": case "unconfirmed": return "需要修复";
            case "off": case "disabled": return "未配置";
            default: return "暂时无法检测";
        }
    }
}
