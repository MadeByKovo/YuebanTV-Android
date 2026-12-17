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
        boolean installed=OfflineComponents.hasShizuku(app);
        boolean running=false,ready=false;
        if(installed){
            try{
                running=rikka.shizuku.Shizuku.pingBinder();
                ready=running && DisplayHelper.ready();
            }catch(RuntimeException | LinkageError unavailable){
                // A missing or disconnected bridge cannot authorize the controller.
                ready=false;
            }
        }
        String message=!installed ? OfflineComponents.MANAGER_GUIDANCE
                : !running ? "Shizuku 已安装，请在主机上启动服务"
                : !ready ? "Shizuku 服务已运行，请在主机上授权悦伴"
                : "Shizuku 已就绪";
        return new JSONObject().put("installed",installed).put("running",running)
                .put("ready",ready).put("canInstall",false).put("message",message);
    }

    // Identity is created before the pairing handshake. Its presence alone proves nothing about pairing.
    private static int wirelessEnabled(Context app) {
        try { return android.provider.Settings.Global.getInt(app.getContentResolver(), "adb_wifi_enabled", -1); }
        catch (SecurityException denied) { return -1; }
    }

    static JSONObject wirelessState(Context app, boolean probe) throws Exception {
        int enabled=wirelessEnabled(app);
        android.content.SharedPreferences record=app.getSharedPreferences("wireless_status",0);
        boolean identity=WirelessAdbClient.hasSavedIdentity(app);
        boolean verified=identity && record.getBoolean("verified",false);
        boolean paired=identity && (verified || record.getBoolean("paired",false));
        String state=enabled==0?"off":paired?"paired":identity?"unknown":enabled==1?"unpaired":"unknown";
        if(probe && enabled!=0 && identity){
            WirelessDiscovery discovery=new WirelessDiscovery(app);
            try(WirelessAdbClient client=new WirelessAdbClient(app,true)){
                java.util.concurrent.ArrayBlockingQueue<Integer> ports=new java.util.concurrent.ArrayBlockingQueue<>(1);
                discovery.start(false,ports::offer);
                Integer port=ports.poll(4,java.util.concurrent.TimeUnit.SECONDS);
                if(port!=null){
                    client.verifyLocalPairing(port);
                    record.edit().putBoolean("verified",true).apply();
                    state="connected";
                }else if(verified) state="disconnected";
            }catch(Exception failure){ state=verified?"disconnected":paired?"paired":"unknown"; }
            finally {discovery.close();}
        }
        String label;
        switch(state){
            case "off": label="无线调试未开启";break;
            case "unpaired": label="无线调试已开启，悦伴尚未配对";break;
            case "paired": label=probe?"悦伴已配对，等待连接":"悦伴已保存配对";break;
            case "connected": label="无线调试已连接";break;
            case "disconnected": label="无线调试连接已断开";break;
            default: label="无线调试状态待确认";
        }
        return new JSONObject().put("state",state).put("available","connected".equals(state)).put("message",label);
    }

    static JSONObject read(Context app) throws Exception {
        JSONObject result = new JSONObject();
        PackageManager pm = app.getPackageManager();
        ResolveInfo home = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY);
        result.put("launcher", home != null && home.activityInfo != null && app.getPackageName().equals(home.activityInfo.packageName)
                ? "悦伴是当前默认桌面" : "悦伴当前未设为默认桌面");
        PhoneRemoteAccessibility.Status access = PhoneRemoteAccessibility.status(app);
        result.put("access", access.bound ? "无障碍服务已连接" : access.label());
        boolean external = false;
        DisplayManager manager = app.getSystemService(DisplayManager.class);
        if (manager != null) {
            Display host = manager.getDisplay(Display.DEFAULT_DISPLAY);
            if (host != null && host.isValid()) {
                DisplayMetrics metrics = new DisplayMetrics();
                host.getRealMetrics(metrics);
                if (metrics.densityDpi > 0) result.put("hostDpi", metrics.densityDpi);
            }
            for (Display display : manager.getDisplays()) {
                if (!DeviceCapabilities.isHdmi(display) || !display.isValid()) continue;
                external = true;
                Display.Mode mode = display.getMode();
                int rotation = display.getRotation();
                if (display.isValid()) {
                    result.put("outputResolution", mode.getPhysicalWidth() + " × " + mode.getPhysicalHeight());
                    result.put("outputRotation", rotation * 90);
                }
                break;
            }
            result.put("hdmi", external ? "检测到有线外接显示" : "未检测到有线外接显示");
        }
        result.put("showWireless", Build.VERSION.SDK_INT >= 30);
        result.put("showHongguo", DeviceCapabilities.hasHongguo(app));
        JSONObject passive = wirelessState(app,false);
        result.put("wireless", passive.getString("message"));
        result.put("wirelessStatus", passive);
        result.put("sharedHdmi", SharedHdmiPairing.status(app));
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
        tasks.put("launcher", home == null ? "暂时无法检测" : home.activityInfo != null
                && app.getPackageName().equals(home.activityInfo.packageName) ? "已完成" : "未配置");
        int wifi = wirelessEnabled(app);
        tasks.put("wireless", Build.VERSION.SDK_INT < 30 ? "不适用" : wifi == 1 ? "已完成" : wifi == 0 ? "未配置" : "暂时无法检测");
        tasks.put("pair", Build.VERSION.SDK_INT < 30 ? "不适用" : WirelessAdbClient.hasSavedIdentity(app) ? "暂时无法检测" : "未配置");
        tasks.put("hdmi", manager == null ? "暂时无法检测" : !external ? "未配置" : result.getJSONObject("sharedHdmi").optBoolean("ready") ? "已完成" : "配置中");
        if(NavigationPreferences.CLASSIC_GAMES_ENABLED)tasks.put("classic", pm.getLaunchIntentForPackage(ClassicGamesSection.PLAYER) != null ? "已完成" : "未配置");
        tasks.put("games", directory == null ? "未配置" : granted ? "已完成" : "需要修复");
        result.put("scan", NavigationPreferences.visibleScan(app.getSharedPreferences("auto_library", 0).getString("gameStatus", "尚无扫描记录")));
        result.put("identity", WirelessAdbClient.hasSavedIdentity(app));
        result.put("canInstall", !BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && AdvancedComponentInstaller.canRequestInstall(app));
        result.put("developer", android.provider.Settings.Global.getInt(app.getContentResolver(),
                android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, -1));
        result.put("accessEnabled", access.enabled == null ? JSONObject.NULL : access.enabled);
        result.put("external", external);
        result.put("tasks", tasks);
        result.put("sdk", Build.VERSION.SDK_INT);
        result.put("brand", Build.MANUFACTURER);
        result.put("version", pm.getPackageInfo(app.getPackageName(), 0).versionName);
        return result;
    }
}
