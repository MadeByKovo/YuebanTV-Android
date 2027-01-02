package local.yueban.independent;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class DisplayUserService extends IDisplayHelper.Stub {
    private final Context context;
    public DisplayUserService(Context context) { this.context = context; }
    public void destroy() { System.exit(0); }

    private static String shell(String command) throws Exception {
        Process process = new ProcessBuilder("/system/bin/sh", "-c", command).redirectErrorStream(true).start();
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line).append('\n');
            if (process.waitFor() != 0) throw new IOException("系统未能执行显示设置");
            return result.toString();
        } finally { process.destroy(); }
    }

    public String finishIdleEden(long launched,long returned) {
        try { return EdenExit.check(launched,returned,DisplayUserService::shell,()->true); }
        catch(Exception unavailable) { return "unavailable"; }
    }

    public String prepareEdenSwitch(long launched,long returned) {
        try { return EdenExit.prepareSwitch(launched,returned,returned,DisplayUserService::shell,()->true); }
        catch(Exception unavailable) { return "unavailable"; }
    }

    @Override public String prepareEdenVisit(long launch,long back,long resumed,IEdenVisit visit) {
        return checkVisit(launch,back,resumed,visit,DisplayUserService::shell);
    }

    static String checkVisit(long launch,long back,long resumed,IEdenVisit visit,
                             WirelessAdbClient.DisplayCommand command) {
        if(visit==null)return "cancelled";
        try {
            return EdenExit.prepareSwitch(launch,back,resumed,command,()->{
                try { return visit.isCurrent(); }
                catch(android.os.RemoteException | RuntimeException gone) { return false; }
            });
        } catch(Exception unavailable) { return "shizuku-unavailable"; }
    }

    public String hongguo() { return runAsset("hongguo_display.sh"); }

    public String watchPanel() { return runAsset("hdmi_panel.sh"); }

    private String runAsset(String asset) {
        try (InputStream input = context.getAssets().open(asset);
             BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder script = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) script.append(line).append('\n');
            shell(script.toString());
            return "";
        } catch (Exception e) { return e.toString(); }
    }

    public boolean checkCoverMirror(int id,String resumeToken) {
        try { return SamsungCoverCapabilities.output(context,id) && SamsungDisplayProtocol.probe(id,resumeToken,DisplayUserService::shell); }
        catch(Exception unavailable) { return false; }
    }
    public boolean prepareCoverCanvas(int id,int modeId) {
        // This legacy request has neither a task receipt nor a live app lease.
        // The current transport checks both again when applying the canvas.
        return false;
    }

    public String openCoverMirror(int id,boolean manual,String resumeToken) {
        try {
            if(!SamsungCoverCapabilities.output(context,id))return "";
            return SamsungDisplayProtocol.open(id,manual,resumeToken,DisplayUserService::shell); }
        catch(Exception unavailable) { return ""; }
    }

    public String coverSession(int id,int action) {
        try {
            if(!SamsungCoverCapabilities.output(context,id))return "";
            return SamsungDisplayProtocol.command(id,action,DisplayUserService::shell); }
        catch(Exception unavailable) { return ""; }
    }

    public String userRotation(int id,int action) {
        try {
            return HomeRotation.command(context.getSystemService(DisplayManager.class).getDisplay(id),action,DisplayUserService::shell);
        } catch(Exception failure){return failure.toString();}
    }

    public String rotateHdmi(int displayId, int rotation) {
        try {
            Display display = context.getSystemService(DisplayManager.class).getDisplay(displayId);
            DisplayRoute route=DisplayRoute.read(context);
            if(!route.confirmed() || route.id()!=displayId || route.mirror()==null)return "未确认唯一有线输出";
            WirelessAdbClient.rotateHdmi(display, rotation, DisplayUserService::shell);
            return "";
        } catch (Exception e) { return e.toString(); }
    }

    public String mirror(int displayId, int modeId) {
        try {
            if(displayId==Display.DEFAULT_DISPLAY && modeId==MirrorSettings.UNPLUG){
                WirelessAdbClient.unplugCanvas(DisplayUserService::shell);
                return "";
            }
            // Retain unplug recovery above. This process cannot prove ownership
            // of a connected wired canvas, even for a reset or a tracked mode.
            if(modeId < -1 || !wirelessTarget(displayId))return "旧接口无法确认画布控制权";
            Display display = context.getSystemService(DisplayManager.class).getDisplay(displayId);
            if (!DeviceCapabilities.isPresentation(display)) return "外接屏已断开";
            Display.Mode choice = null;
            for (Display.Mode mode : display.getSupportedModes())
                if (mode.getModeId() == modeId) choice = mode;
            if (modeId != -1 && choice == null) return "显示模式已改变";
            WirelessAdbClient.applyMirror(display,choice,DisplayUserService::shell,
                    WirelessAdbClient.MirrorWrite.MANUAL,()->display.isValid() && wirelessTarget(displayId));
            return "";
        } catch (Exception e) { return e.toString(); }
    }

    private boolean wirelessTarget(int id) {
        DisplayRoute route=DisplayRoute.read(context);
        return route.mirror()==null && route.canResize(id);
    }
}
