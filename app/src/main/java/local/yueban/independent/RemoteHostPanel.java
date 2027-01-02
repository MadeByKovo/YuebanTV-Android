package local.yueban.independent;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.MediaRouter2;
import android.media.MediaRoute2Info;
import android.os.Build;
import android.provider.Settings;
import android.view.Display;
import org.json.*;
import java.io.File;

final class RemoteHostPanel {
    private final JSONObject state = new JSONObject();
    private final JSONArray options = new JSONArray();
    private final Context context;
    private final HomeStore home;
    private final String value;
    private boolean matched;

    private RemoteHostPanel(Context context, JSONObject input) throws Exception {
        this.context = context;
        home = new HomeStore(context);
        value = input.has("value") ? input.getString("value") : null;
        state.put("options", options);
    }

    static JSONObject handle(Context context, JSONObject input) throws Exception {
        if (context.getSystemService(KeyguardManager.class).isDeviceLocked())
            throw new PhoneSetupConfig.InputError("请先解锁主机");
        RemoteHostPanel panel = new RemoteHostPanel(context, input);
        switch (input.getString("panel")) {
            case "apk-version":
                android.content.pm.PackageInfo installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
                CnbRelease release = UpdateCenter.offer;
                String details = "已安装 " + installed.versionName + "（" + CnbRelease.code(installed) + "）";
                if (release != null && release.code > CnbRelease.code(installed)) {
                    details += "\n可更新至 " + release.name + "（" + release.code + "）\n" + release.notes;
                }
                panel.state.put("message", details + "\n" + UpdateCenter.status);
                break;
            case "style":
                if (panel.value != null) {
                    int choice=AppleTvStyle.parse(panel.value);
                    if(choice<0)throw new PhoneSetupConfig.InputError("请选择有效的首页风格");
                    if(choice!=AppleTvStyle.selected(context))AppleTvStyle.choose(context,choice);
                    panel.matched=true;
                }
                int style=AppleTvStyle.selected(context);
                String[] names=AppleTvStyle.names();
                for(int row=0;row<names.length;row++){
                    int id=AppleTvStyle.styleAt(row);
                    panel.option(AppleTvStyle.wireId(id),names[row],style==id,true);
                }
                if(panel.matched)panel.refreshHome();
                break;
            case "home-orientation": panel.orientation(); break;
            case "media-volume": panel.volume(); break;
            case "mirror-picture": panel.mirror(input); break;
            case "audio-picker": panel.audio(); break;
            case "wallpaper-panel": panel.wallpaper(); break;
            default: throw new PhoneSetupConfig.InputError("未知设置");
        }
        if (panel.value != null && !panel.matched) throw new PhoneSetupConfig.InputError("选项不可用，请刷新后重试");
        return panel.state;
    }

    private boolean option(String id, String label, boolean selected, boolean enabled) throws Exception {
        options.put(new JSONObject().put("id",id).put("label",label).put("selected",selected).put("enabled",enabled));
        if (!enabled || !id.equals(value)) return false;
        matched = true;
        return true;
    }

    private void refreshHome() { context.getContentResolver().notifyChange(HomeProvider.ROOT,null); }

    private void orientation() throws Exception {
        String[] labels = {"跟随系统","横屏","竖屏"};
        int current = home.homeOrientation();
        for (int i=0;i<labels.length;i++) if (option(""+i,labels[i],current==i,true)) {
            home.homeOrientation(i);
            refreshHome();
        }
    }

    private void volume() throws Exception {
        AudioManager audio=context.getSystemService(AudioManager.class);
        int stream=AudioManager.STREAM_MUSIC, max=audio.getStreamMaxVolume(stream);
        boolean enabled=!audio.isVolumeFixed();
        if (value!=null && value.matches("[0-9]{1,3}") && enabled && Integer.parseInt(value)<=max) {
            audio.setStreamVolume(stream,Integer.parseInt(value),0);
            matched=true;
        }
        if (option("mute",audio.isStreamMute(stream)?"恢复声音":"静音",false,enabled))
            audio.adjustStreamVolume(stream,AudioManager.ADJUST_TOGGLE_MUTE,0);
        state.put("volume",audio.getStreamVolume(stream)).put("max",max).put("fixed",!enabled);
    }

    private void mirror(JSONObject input) throws Exception {
        DisplayRoute route=DisplayRoute.read(context);
        if(route.ambiguous()){
            String message=route.multipleCables()?"检测到多个有线输出，请只保留目标连接":"显示信息不完整，请检查连接";
            state.put("message",message);
            if(route.multipleCables())state.put("hdmi",new JSONObject().put("unique",false)
                    .put("route","多屏，目标待核对").put("checking",false).put("hint",message));
            return;
        }
        Display d=route.settings();
        if (d==null) { state.put("message","请先连接外接显示器"); return; }
        boolean ready=Build.VERSION.SDK_INT>=30 && (DisplayHelper.ready() || WirelessAdbClient.hasSavedIdentity(context));
        state.put("display",d.getDisplayId()).put("message",d.getMode().getPhysicalWidth()+" × "+d.getMode().getPhysicalHeight()
                +(ready?"":" · 请先配对无线调试"));
        String mode=context.getSharedPreferences("mirror_output",0).getString(MirrorSettings.key(d),"auto");
        boolean hdmi = HdmiDiagnostics.wired(d);
        if (hdmi && value == null) {
            JSONObject report = HdmiDiagnostics.read(context,d);
            if (report != null) state.put("hdmi",report);
            else state.put("diagnosisUnavailable",true);
        }
        option("auto","自动匹配显示器",mode.equals("auto"),ready);
        for (Display.Mode m : MirrorSettings.choices(d).values())
            option(MirrorSettings.signature(m),hdmi ? HdmiDiagnostics.label(m) : m.getPhysicalWidth()+" × "+m.getPhysicalHeight(),MirrorSettings.signature(m).equals(mode),ready);
        option("system","恢复系统默认尺寸",mode.equals("system"),ready);
        if (DeviceCapabilities.wiredMirror(d)) for (int r : new int[]{0,1,3})
            option("rotation:"+r,"外接屏方向 "+(90*r)+"°",d.getRotation()==r,ready);
        if (matched) {
            if (input.optInt("display",-1)!=d.getDisplayId()) throw new PhoneSetupConfig.InputError("显示器已变更，请刷新");
            MirrorSettings.remote(context,d,value);
        }
    }

    private String routeLabel(MediaRoute2Info route) {
        int mode=DefaultAudioPolicy.priority(route.getType());
        String type=mode==0?"":DefaultAudioPolicy.LABELS[mode];
        String name=String.valueOf(route.getName()).trim();
        if(name.isEmpty() || name.matches("[0-9]+") || name.equals(route.getId()))
            return type.isEmpty()?"未知输出设备":type;
        return type.isEmpty() || name.equals(type)?name:name+" · "+type;
    }

    private void audio() throws Exception {
        if (Build.VERSION.SDK_INT<30) { state.put("message","此系统不支持输出选择"); return; }
        if (Build.VERSION.SDK_INT < 35) {
            String message="请在主机的系统声音设置中切换输出设备";
            if(value!=null)throw new PhoneSetupConfig.InputError(message);
            state.put("message",message);
            return;
        }
        MediaRouter2 router=MediaRouter2.getInstance(context);
        MediaRouter2.RoutingController system=router.getSystemController();
        for(MediaRoute2Info r:system.getSelectedRoutes())
            option(r.getId(),routeLabel(r),true,false);
        for(MediaRoute2Info r:system.getTransferableRoutes())
            if (r.isSystemRoute() && option(r.getId(),routeLabel(r),false,true)) {
                router.transferTo(r);
                for(int attempt=0;attempt<24;attempt++) {
                    if(system.getSelectedRoutes().stream().anyMatch(route->route.getId().equals(r.getId()))) return;
                    Thread.sleep(200);
                }
                throw new PhoneSetupConfig.InputError("系统未确认声音输出切换");
            }
        if(options.length()==0) state.put("message","系统未报告声音输出设备");
        else if(system.getTransferableRoutes().isEmpty()) state.put("message","系统当前没有报告可切换的输出设备");
    }

    private boolean wallpaperOption(String id,String label,boolean selected,File file,boolean video) throws Exception {
        boolean apply=option(id,label,selected,true);
        if(value==null) options.getJSONObject(options.length()-1).put("thumbnail",WallpaperThumbnail.read(context,file,video));
        return apply;
    }

    private void wallpaper() throws Exception {
        boolean dynamic=VideoWallpapers.dynamic(context);
        String selectedPicture=null;
        if(wallpaperOption("coast","云海初晴",!dynamic && home.background().isEmpty(),null,false)) {
            selectedPicture="";
        }
        options.getJSONObject(options.length()-1).put("fit",home.pictureFit(""));
        for(String path:home.pictures()) {
            String id=RemoteWallpapers.id(new File(path));
            if(wallpaperOption(id,home.pictureName(path),!dynamic && path.equals(home.background()),new File(path),false)){
                selectedPicture=path;
            }
            options.getJSONObject(options.length()-1).put("removable",true).put("fit",home.pictureFit(path));
        }
        File current=VideoWallpapers.current(context);
        for(File file:VideoWallpapers.list(context)) {
            if (wallpaperOption("video:"+file.getName(),VideoWallpapers.label(file),dynamic && file.equals(current),file,true)
                    && VideoWallpapers.selectVideo(context,file)==VideoWallpapers.Selection.MISSING)
                throw new PhoneSetupConfig.InputError("视频已不存在，请刷新");
            options.getJSONObject(options.length()-1).put("removable",true);
        }
        for(int i=0;i<AerialWallpaper.NAMES.length;i++){
            if (!VideoWallpapers.sceneAvailable(context,i)) continue;
            File file=AerialWallpaper.file(context,i);
            if (wallpaperOption("scene:"+i,AerialWallpaper.NAMES[i],dynamic && current==null && AerialWallpaper.selection(context)==i,file,true)
                    && VideoWallpapers.selectScene(context,i)==VideoWallpapers.Selection.MISSING)
                throw new PhoneSetupConfig.InputError("视频已不存在，请刷新");
        }
        int dream=Settings.Secure.getInt(context.getContentResolver(),"screensaver_enabled",-1);
        boolean paired=WirelessAdbClient.hasSavedIdentity(context);
        state.put("message","系统屏保："+(dream<0?"未知":dream==1?"已开启":"已关闭")
                +(paired?"":"（更改需先配对无线调试）"));
        boolean enable=option("dream-on","开启系统屏保",dream==1,paired);
        boolean disable=option("dream-off","关闭系统屏保",dream==0,paired);
        if (enable || disable) {
            WirelessDiscovery discovery=new WirelessDiscovery(context);
            try (WirelessAdbClient client=new WirelessAdbClient(context,true)) {
                java.util.concurrent.ArrayBlockingQueue<Integer> ports=new java.util.concurrent.ArrayBlockingQueue<>(1);
                discovery.start(false,ports::offer);
                Integer port=ports.poll(8,java.util.concurrent.TimeUnit.SECONDS);
                if(port==null) throw new PhoneSetupConfig.InputError("请开启已配对主机的无线调试，再重试");
                client.runDisplayOperation(port,shell -> {
                    shell.run(enable?"settings --user current put secure screensaver_enabled 1":"settings --user current put secure screensaver_enabled 0");
                    if(Settings.Secure.getInt(context.getContentResolver(),"screensaver_enabled",-1)!=(enable?1:0))
                        throw new PhoneSetupConfig.InputError("系统未确认屏保设置");
                });
            } finally { discovery.close(); }
        }
        if(selectedPicture!=null) {
            if(!home.usePicture(selectedPicture,null))throw new PhoneSetupConfig.InputError("未能保存壁纸，请重试");
        } else if(matched) refreshHome();
    }
}
