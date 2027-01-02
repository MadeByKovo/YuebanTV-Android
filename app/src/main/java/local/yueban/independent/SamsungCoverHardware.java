package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Display;
import java.io.IOException;
import java.util.HashSet;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import local.yueban.independent.WirelessAdbClient.DisplayCommand;

/** One UI hardware operations. A live mirror session can own the default
 * canvas. A separately launched HDMI task never grants that ownership. */
final class SamsungCoverHardware {
    private SamsungCoverHardware() {}

    // The service can check the topology, not the app process's session.
    // The app additionally checks either the live controller or a validated
    // resume ticket for the same sleeping task, including during ADB discovery.
    static boolean canvasTarget(Context app,int id,boolean waking) {
        return canvasTarget(DisplayRoute.read(app),id,waking);
    }
    private static boolean canvasTarget(DisplayRoute route,int id,boolean waking) {
        if (!SamsungCoverCapabilities.output(route,id) || !route.confirmed()
                || !route.local(CoverExtension.COVER)) return false;
        if (!waking) return route.local(Display.DEFAULT_DISPLAY);
        Display source=route.localDisplay(Display.DEFAULT_DISPLAY);
        return source!=null && source.isValid() && source.getState()==Display.STATE_OFF;
    }

    static boolean canTrack(DisplayRoute route,int id) {
        return canvasTarget(route,id,false) && CoverSession.controlsOutput(id);
    }
    static boolean canTrack(Context app,int id,long lease) {
        return canvasTarget(app,id,false) && CoverSession.controlsOutput(id,lease);
    }

    // Unplugged Home may need to correct a verified lock once. The owner
    // checks its resumed window and HomeRotation requires a matching request.
    static boolean canRecheck(Context app) {
        DisplayRoute route=DisplayRoute.read(app);
        return route.disconnected() && route.local(Display.DEFAULT_DISPLAY)
                && !CoverExtension.locked(app) && SamsungCoverCapabilities.protocol(route);
    }

    private record Applied(int output,long connection,SamsungMirrorFit open) {}
    private static volatile Applied applied;
    static boolean applied(int id,long connection) {
        Applied last=applied;
        return last!=null && last.output()==id && last.connection()==connection
                && DisplaySession.sameConnection(connection);
    }
    static void remember(int id,long connection) { remember(id,connection,null); }
    static void remember(int id,long connection,SamsungMirrorFit fit) {
        // An ordinary size receipt, picker or cover session cannot authorize
        // taking the rotation lock on an open handset.
        boolean open=fit==SamsungMirrorFit.OPEN || fit==SamsungMirrorFit.UNFOLDED;
        applied=new Applied(id,connection,open?fit:null);
    }
    static SamsungMirrorFit openMirror(int id,long connection) {
        Applied last=applied;
        return last!=null && last.output()==id && last.connection()==connection
                && DisplaySession.sameConnection(connection) ? last.open() : null;
    }
    static boolean hasOpenMirror() {
        Applied last=applied;
        return last!=null && last.open()!=null && DisplaySession.sameConnection(last.connection());
    }
    static void removed(int id) {
        Applied last=applied;
        if(last!=null && last.output()==id)applied=null;
    }

    private static final String PENDING="cover_mirror_pending";
    private static SharedPreferences prefs(Context app) { return app.getSharedPreferences("mirror_output",0); }
    static boolean pending(Context app) { return prefs(app).getBoolean(PENDING,false); }
    static void restored(Context app) { prefs(app).edit().remove(PENDING).apply(); }
    static void recordPending(Context app)throws IOException {
        if(!prefs(app).edit().putBoolean(PENDING,true).commit())throw new IOException("无法保存镜像恢复记录");
    }

    // Caller holds the mirror lock shared with the picker and unplug worker.
    // This runs after the original task has been checked, before waking it.
    private static boolean rejected(java.util.function.Consumer<String> reject,String reason){
        reject.accept(reason);
        return false;
    }

    static boolean beforeWake(Context app,int id,BooleanSupplier live,MirrorSettings.CanvasWriter writer,
                              boolean verified,java.util.function.Consumer<String> reject)throws Exception {
        long connection=DisplaySession.observedConnection();
        DisplayRoute route=DisplayRoute.read(app);
        if(connection<=0 || !DisplaySession.sameConnection(connection) || !live.getAsBoolean())
            return rejected(reject,"重接已过期或连接已变化");
        if(!SamsungCoverCapabilities.output(route,id))
            return rejected(reject,"未确认唯一外接屏及双本地屏");
        if(!route.local(1) || route.localDisplay(0).getState()!=Display.STATE_OFF)
            return rejected(reject,"重接时主屏未休眠或小屏未亮");
        if(!route.confirmed()){
            // Only a successful same-task AND physical sink probe may pass.
            // No write, receipt or applied flag until the controller is live.
            if(!verified || !SamsungMirrorFit.product(route,id))
                return rejected(reject,"缺少原任务核验或电视产品连接信息");
            if(!live.getAsBoolean())return rejected(reject,"等待遥控窗口前重接已失效");
            DisplayRoute latest=DisplayRoute.read(app);
            if(!DisplaySession.sameConnection(connection) || !SamsungMirrorFit.product(latest,id)
                    || !latest.local(1) || latest.localDisplay(0).getState()!=Display.STATE_OFF)
                return rejected(reject,"等待遥控窗口前连接已变化");
            CoverDiagnostics.info("已核对原任务和电视，待遥控窗口挂载后适配，输出="+id);
            return true;
        }
        if(!canvasTarget(route,id,true))return rejected(reject,"唤醒前画布目标已变化");
        Display display=route.mirror();
        String displayKey=MirrorSettings.key(display);
        String pref=prefs(app).getString(displayKey,"auto");
        if("system".equals(pref) || applied(id,connection))
            return (live.getAsBoolean() && DisplaySession.sameConnection(connection))
                    || rejected(reject,"沿用尺寸时连接已变化");
        if(MirrorSettings.coolingDown(id,android.os.SystemClock.elapsedRealtime()))
            return rejected(reject,"镜像调整失败冷却中");
        Display.Mode target=MirrorSettings.preferred(display,pref);
        if(target==null || !display.isValid())return rejected(reject,"电视模式已失效");
        recordPending(app);
        if(!live.getAsBoolean() || !DisplaySession.sameConnection(connection) || !canvasTarget(app,id,true))
            return rejected(reject,"写入画布前连接或屏幕条件已变化");
        writer.apply(display,target);
        if(!display.isValid() || !displayKey.equals(MirrorSettings.key(display))
                || display.getMode().getModeId()!=target.getModeId() || !DisplaySession.sameConnection(connection)
                || !canvasTarget(app,id,true))return rejected(reject,"画布写入后电视模式或连接未确认");
        // A confirmed write may outlive a request's discovery deadline. Allow
        // the next verified request for this connection to reuse that result.
        MirrorSettings.connectionChanged();
        remember(id,connection);
        return live.getAsBoolean() || rejected(reject,"画布已确认但重接已过期");
    }

    // Keep the original size through repeated mode changes. Recovery remains
    // available after an extension is disabled or removed; the exact prior and
    // current values, not the vendor, authorize a write.
    static final String SIZE_KEY="secure yueban_cover_canvas_v1";
    static final String GET_SIZE="settings --user current get "+SIZE_KEY;
    private static final String PIXELS="[1-9][0-9]{2,4}x[1-9][0-9]{2,4}";
    static String canvasRecord(String previous,String nativeSize,String before,String canvas){
        if(!nativeSize.matches(PIXELS) || !before.matches("reset|"+PIXELS) || !canvas.matches(PIXELS))
            throw new IllegalArgumentException("无效画布");
        String[] old=previous.split(":",-1);
        if(old.length==3 && nativeSize.equals(old[0]) && old[1].matches("reset|"+PIXELS)
                && before.equals(old[2]))before=old[1];
        return nativeSize+":"+before+":"+canvas;
    }
    static String unplugTarget(String receipt,String size){
        String[] fields=receipt.split(":",-1);
        if(fields.length!=3 || !fields[0].matches(PIXELS) || !fields[1].matches("reset|"+PIXELS)
                || !fields[2].matches(PIXELS) || !size.equals("Physical size: "+fields[0]+"\nOverride size: "+fields[2]))return null;
        return fields[1];
    }

    private static final Pattern ROW=Pattern.compile("Display id (0|[1-9][0-9]*): +(.+)");
    private static final Pattern TYPE=Pattern.compile("(?:^|, )type ([A-Z_]+)(?=,|\\}|$)");
    static boolean detached(String inventory){
        HashSet<String> seen=new HashSet<>();
        for(String line:inventory.split("\n")){
            line=line.trim();
            if(!line.startsWith("Display id"))continue;
            Matcher row=ROW.matcher(line);
            if(!row.matches() || !seen.add(row.group(1)))return false;
            // Do not let the display's quoted name supply a type field.
            Matcher field=TYPE.matcher(row.group(2).replaceAll("\"[^\"]*\"",""));
            if(!field.find())return false;
            String type=field.group(1);
            if(field.find())return false;
            if("INTERNAL".equals(type) || "BUILT_IN".equals(type))continue;
            if("0".equals(row.group(1)) || !("VIRTUAL".equals(type) || "OVERLAY".equals(type)))return false;
        }
        return seen.contains("0");
    }

    static void unplugCanvas(DisplayCommand shell,BooleanSupplier live)throws Exception {
        String receipt=shell.run(GET_SIZE).trim();
        if("null".equals(receipt))return;
        String size=shell.run("wm size").trim().replace("\r\n","\n");
        String target=unplugTarget(receipt,size);
        if(!detached(shell.run("cmd display get-displays")) || !receipt.equals(shell.run(GET_SIZE).trim())
                || !size.equals(shell.run("wm size").trim().replace("\r\n","\n"))
                || !detached(shell.run("cmd display get-displays")) || !live.getAsBoolean())
            throw new IOException("外接屏或画布已变化");
        if(target!=null){
            shell.run("wm size "+target);
            String expected=size.split("\n")[0]+("reset".equals(target)?"":"\nOverride size: "+target);
            if(!expected.equals(shell.run("wm size").trim().replace("\r\n","\n")))
                throw new IOException("拔线尺寸恢复未获确认");
            android.util.Log.i("YuebanCover","Restored owned canvas on HDMI disconnect");
        }
        if(!receipt.equals(shell.run(GET_SIZE).trim()) || !live.getAsBoolean())
            throw new IOException("画布恢复记录已变化");
        shell.run("settings --user current delete "+SIZE_KEY);
    }

    // Pairing can arm this watcher before a cable is present. The script
    // validates the current user, local controller and output before acting.
    static String panelCommand(DisplayCommand shell,String arguments)throws Exception{
        String command="apk=$(pm path " + BuildConfig.APPLICATION_ID + " | head -n 1); "
                + "watch=$(unzip -p \"${apk#package:}\" assets/hdmi_panel.sh) && test -n \"$watch\" "
                + "&& sh -c \"$watch\" hdmi-panel "+arguments;
        // Only the read-only probe can report a normal transition as WAIT.
        return shell.run("shared".equals(arguments)?command:"("+command+") || echo WAIT");
    }
    static String startPanel(DisplayCommand shell)throws Exception{
        return SharedHdmiPairing.parseReadiness(panelCommand(shell,"shared"));
    }
}
