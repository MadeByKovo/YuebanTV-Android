package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.display.DisplayManager;
import android.content.Context;
import android.os.Build;
import android.view.Display;
import android.view.View;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

final class MirrorSettings {
    private static final AtomicBoolean busy = new AtomicBoolean();

    private static volatile int appliedDisplay = Display.INVALID_DISPLAY;

    // Keep only a short-lived failure for the affected display. A manual selection always runs.
    private static final long RETRY_MS=60_000L;
    private static int failedDisplay=Display.INVALID_DISPLAY;
    private static long nextAttempt, lastNoticeUntil;
    private static String lastNotice;

    static synchronized void connectionChanged(){
        failedDisplay=Display.INVALID_DISPLAY;
        nextAttempt=lastNoticeUntil=0;
        lastNotice=null;
    }
    static synchronized void failed(int id,long now){
        failedDisplay=id;
        nextAttempt=now+RETRY_MS;
    }
    static synchronized boolean coolingDown(int id,long now){
        return id==failedDisplay && now<nextAttempt;
    }

    static synchronized void removed(int id) {
        HdmiDiagnostics.disconnected();
        if(id==failedDisplay)connectionChanged();
        if (id == appliedDisplay) appliedDisplay = Display.INVALID_DISPLAY;
    }

    static String key(Display display) {
        return "mode:"+display.getName()+":"+java.util.Arrays.hashCode(
            java.util.Arrays.stream(display.getSupportedModes()).mapToInt(Display.Mode::getPhysicalWidth).sorted().toArray());
    }

    static void connected(Activity activity) {
        if (busy.get() || Build.VERSION.SDK_INT<30 || (!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(activity))) return;
        Display display=DeviceCapabilities.mirrorDisplay(activity);
        // A verified extension can be installed while the ordinary mirror is in use.
        if(display==null){scheduleUnplug(activity);return;}
        if(CoverExtension.independentOutput(activity,display)){
            Display inner=activity.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if(!CoverSession.controls(activity,display.getDisplayId()) && !innerMirror(ScreenRoute.target(activity),inner!=null && inner.getState()==Display.STATE_ON,
                    CoverExtension.panel(activity)!=null,CoverSession.active()))return;
        }
        if(display.getDisplayId()==appliedDisplay ||
                coolingDown(display.getDisplayId(),android.os.SystemClock.elapsedRealtime())) return;
        String preference=activity.getSharedPreferences("mirror_output",0).getString(key(display),"auto");
        if ("system".equals(preference)) return;
        Display.Mode choice=automatic(display);
        for(Display.Mode mode:display.getSupportedModes())
            if(signature(mode).equals(preference)) choice=mode;
        run(activity,modeOperation(display,choice,preference),display);
    }

    interface CanvasWriter { void apply(Display display,Display.Mode mode)throws Exception; }

    // A successful, verified write can outlive its caller's discovery window.
    // In that case continue the same request without applying a second time.
    // Explicit system sizing has no canvas to acquire or write.
    static boolean beforeWake(Context app,int id,CanvasWriter writer)throws Exception{
        Display display=DeviceCapabilities.mirrorDisplay(app);
        if(id<=1 || display==null || display.getDisplayId()!=id
                || !trackCanvas(Build.MODEL,DeviceCapabilities.wiredMirror(display))
                || busy.get())return false;
        String preference=app.getSharedPreferences("mirror_output",0).getString(key(display),"auto");
        if("system".equals(preference) || id==appliedDisplay)return true;
        return prepareReconnect(app,id,writer);
    }

    // Run inside the existing cover connection. The ordinary picker and the
    // unplug worker still own the same lock. Do not persist a new preference.
    static boolean prepareReconnect(Context app,int id,CanvasWriter writer)throws Exception{
        if(id<=1 || !busy.compareAndSet(false,true))return false;
        try{
            Display display=DeviceCapabilities.mirrorDisplay(app);
            if(display==null || display.getDisplayId()!=id || id==appliedDisplay
                    || !trackCanvas(Build.MODEL,DeviceCapabilities.wiredMirror(display))
                    || coolingDown(id,android.os.SystemClock.elapsedRealtime()))return false;
            String displayKey=key(display);
            android.content.SharedPreferences prefs=app.getSharedPreferences("mirror_output",0);
            String pref=prefs.getString(displayKey,"auto");
            Display.Mode target="auto".equals(pref)?automatic(display):null;
            for(Display.Mode mode:display.getSupportedModes())
                if(signature(mode).equals(pref))target=mode;
            if(target==null || !display.isValid() || !prefs.edit().putBoolean(PENDING,true).commit())return false;
            writer.apply(display,target);
            if(!display.isValid() || !displayKey.equals(key(display))
                    || display.getMode().getModeId()!=target.getModeId())return false;
            connectionChanged();
            appliedDisplay=id;
            return true;
        }finally{busy.set(false);}
    }

    static boolean ordinaryMirror(int target,boolean innerAwake,boolean panelAwake){
        return target==Display.DEFAULT_DISPLAY && innerAwake && !panelAwake;
    }
    static boolean innerMirror(int target,boolean innerAwake,boolean panelAwake,boolean concurrent){
        return ordinaryMirror(target,innerAwake,panelAwake && !concurrent);
    }
    // The canvas belongs to the wired connection even if V2 is disabled
    // or uninstalled before unplugging. The density watcher restores only DPI.
    static boolean trackCanvas(String model,boolean wired){
        return !BuildConfig.COEXIST_TEST && CoverExtension.supportedDevice(model) && wired;
    }
    private static final String PENDING="cover_mirror_pending";
    private static final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private static int unplugGeneration;
    // Existing helper protocol reserves negative mode IDs. -1 is system default,
    // -2 is legacy release, -3 restores after disconnect, -4 and below track a mode.
    static final int RELEASE_INNER=-2, UNPLUG=-3, TRACK_BASE=-4;
    static int trackedMode(int modeId){return TRACK_BASE-modeId;}
    static void scheduleUnplug(Context context){
        Context app=context.getApplicationContext();
        if(!app.getSharedPreferences("mirror_output",0).getBoolean(PENDING,false))return;
        int generation=++unplugGeneration;
        main.postDelayed(()->unplug(app,generation,0),500);
    }
    private static void unplug(Context app,int generation,int attempt){
        if(generation!=unplugGeneration || DeviceCapabilities.mirrorDisplay(app)!=null
                || !app.getSharedPreferences("mirror_output",0).getBoolean(PENDING,false))return;
        // A resumed inner task can be recreated if we resize during V2 teardown.
        // Once asleep (or after the short bound), use the original unplug path.
        if(CoverSession.draining()){
            main.postDelayed(()->unplug(app,generation,attempt),150);
            return;
        }
        if(!busy.compareAndSet(false,true)){
            if(attempt<8)main.postDelayed(()->unplug(app,generation,attempt+1),1000);
            return;
        }
        new Thread(()->{
            try{
                execute(app,(ctx,client,port)->{
                    if(DeviceCapabilities.mirrorDisplay(ctx)!=null)throw new java.io.IOException("外接屏已重新连接");
                    if(port==null)DisplayHelper.execute(ctx,Display.DEFAULT_DISPLAY,UNPLUG);
                    else client.runDisplayOperation(port,WirelessAdbClient::unplugCanvas);
                    return "";
                });
                app.getSharedPreferences("mirror_output",0).edit().remove(PENDING).apply();
            }catch(Exception | LinkageError failure){
                android.util.Log.w("YuebanCover","Canvas restore pending",failure);
                if(attempt<3)main.postDelayed(()->unplug(app,generation,attempt+1),2000);
            }finally{busy.set(false);}
        },"MirrorUnplug").start();
    }

    static String signature(Display.Mode mode) {
        return mode.getPhysicalWidth()+"x"+mode.getPhysicalHeight()+"@"+mode.getRefreshRate();
    }

    private static Display.Mode automatic(Display display) {
        Display.Mode best=display.getMode();
        for(Display.Mode mode:display.getSupportedModes()){
            long pixels=(long)mode.getPhysicalWidth()*mode.getPhysicalHeight();
            long previous=(long)best.getPhysicalWidth()*best.getPhysicalHeight();
            if(pixels>previous || (pixels==previous && Math.abs(mode.getRefreshRate()-60)<Math.abs(best.getRefreshRate()-60)))
                best=mode;
        }
        return best;
    }

    static LinkedHashMap<String,Display.Mode> choices(Display display) {
        LinkedHashMap<String,Display.Mode> choices = new LinkedHashMap<>();
        for (Display.Mode mode : display.getSupportedModes()) {
            String size = mode.getPhysicalWidth()+" × "+mode.getPhysicalHeight();
            Display.Mode previous = choices.get(size);
            if (previous == null || Math.abs(mode.getRefreshRate()-60)<Math.abs(previous.getRefreshRate()-60))
                choices.put(size, mode);
        }
        return choices;
    }

    static void choose(Activity activity, Display display) {
        DisplayManager manager = activity.getSystemService(DisplayManager.class);
        if (manager == null || !DeviceCapabilities.mirrorTarget(display)) {
            Toast.makeText(activity, "外接屏已断开", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean hdmi = HdmiDiagnostics.wired(display);
        if (Build.VERSION.SDK_INT < 30 || (!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(activity))) {
            if (hdmi) { diagnose(activity,display,false); return; }
            Toast.makeText(activity,"请先在 Android 11 或更新系统的悦伴主机设置中完成无线调试配对",Toast.LENGTH_LONG).show();
            return;
        }
        LinkedHashMap<String,Display.Mode> choices = choices(display);
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Display.Mode> modes = new ArrayList<>(choices.values());
        String preference=activity.getSharedPreferences("mirror_output",0).getString(key(display),"auto");
        int selected = -1;
        for (Display.Mode mode : modes) {
            int w=mode.getPhysicalWidth(), h=mode.getPhysicalHeight();
            int a=w, b=h;
            while (b!=0) { int remainder=a%b; a=b; b=remainder; }
            if (hdmi ? signature(mode).equals(preference)
                    : display.getMode().getPhysicalWidth()==w && display.getMode().getPhysicalHeight()==h)
                selected=labels.size();
            labels.add((w/a)+":"+(h/a)+"　"+(hdmi ? HdmiDiagnostics.label(mode) : w+" × "+h));
        }
        labels.add(0,"自动匹配显示器（最高分辨率）");
        selected="auto".equals(preference)?0:"system".equals(preference)?labels.size():hdmi && selected<0?-1:selected+1;
        labels.add("恢复系统默认尺寸");
        AlertDialog.Builder picker = SettingsUi.quickDialog(activity,true).setTitle("外接屏幕镜像比例")
            .setSingleChoiceItems(labels.toArray(new String[0]),selected,(dialog,index)->{
                dialog.dismiss();
                Display.Mode choice=index==0?automatic(display):index<=modes.size()?modes.get(index-1):null;
                apply(activity,display,choice,index==0?"auto":choice==null?"system":signature(choice));
            }).setNegativeButton("取消",null);
        if (hdmi) {
            // Touching the picker can clear the settings row before the next dialog opens.
            View origin = activity.getCurrentFocus();
            picker.setPositiveButton("输出诊断",(dialog,which)->diagnose(activity,display,true,origin));
        }
        if (DeviceCapabilities.wiredMirror(display))
            picker.setNeutralButton("外接屏方向", (dialog, which) -> chooseRotation(activity, display));
        showForDisplay(activity, display, picker);
    }

    private static void chooseRotation(Activity activity, Display display) {
        if (!DeviceCapabilities.wiredMirror(display)) return;
        int[] rotations = {0, 1, 3};
        int selected = -1;
        for (int i = 0; i < rotations.length; i++)
            if (rotations[i] == display.getRotation()) selected = i;
        AlertDialog.Builder picker = SettingsUi.quickDialog(activity,true).setTitle("外接屏方向")
            .setSingleChoiceItems(new String[]{"横屏（0°）","向左旋转（90°）","向右旋转（270°）"}, selected, (dialog, index) -> {
                dialog.dismiss();
                run(activity, rotationOperation(display, rotations[index], () -> true));
            }).setNegativeButton("取消",null);
        showForDisplay(activity, display, picker);
    }

    private static void diagnose(Activity activity, Display display, boolean ready) {
        diagnose(activity,display,ready,activity.getCurrentFocus());
    }

    private static void diagnose(Activity activity, Display display, boolean ready, View origin) {
        if (activity.isFinishing() || activity.isDestroyed() || !HdmiDiagnostics.wired(display)) return;
        // Refresh hands the original focus to the replacement dialog. Only the last one restores it.
        AtomicReference<View> returnTo = new AtomicReference<>(origin);
        org.json.JSONObject first = HdmiDiagnostics.read(activity,display);
        AlertDialog dialog = SettingsUi.quickDialog(activity,true).setTitle("HDMI 输出诊断")
                .setMessage(HdmiDiagnostics.text(first,ready,false))
                .setNegativeButton("关闭",null)
                .setPositiveButton("刷新",(ignored,which)->diagnose(activity,display,ready,returnTo.getAndSet(null))).create();
        // The TV popup reparents the system message into a non-focusable scroll view.
        // Scroll only the report. Keep horizontal button navigation and Back untouched.
        dialog.setOnKeyListener((ignored,code,event)->{
            if (event.getAction()!=android.view.KeyEvent.ACTION_DOWN ||
                    (code!=android.view.KeyEvent.KEYCODE_DPAD_UP && code!=android.view.KeyEvent.KEYCODE_DPAD_DOWN))
                return false;
            android.view.View message=dialog.findViewById(android.R.id.message);
            if (message==null) return false;
            for (android.view.ViewParent p=message.getParent(); p!=null; p=p.getParent()) {
                if (p instanceof android.widget.ScrollView) {
                    android.widget.ScrollView area=(android.widget.ScrollView)p;
                    int direction=code==android.view.KeyEvent.KEYCODE_DPAD_UP?-1:1;
                    if (!area.canScrollVertically(direction)) return false;
                    area.smoothScrollBy(0,direction*Math.max(1,area.getHeight()/3));
                    return true;
                }
            }
            return false;
        });
        showForDisplay(activity,display,dialog,returnTo);
        dialog.getWindow().getDecorView().postDelayed(()->{
            if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
            if (!HdmiDiagnostics.wired(display)) { dialog.dismiss(); return; }
            dialog.setMessage(HdmiDiagnostics.text(HdmiDiagnostics.read(activity,display),ready,true));
        },350);
    }

    private static void showForDisplay(Activity activity, Display display, AlertDialog.Builder picker) {
        showForDisplay(activity,display,picker.create());
    }

    private static void showForDisplay(Activity activity, Display display, AlertDialog dialog) {
        showForDisplay(activity,display,dialog,null);
    }

    private static void showForDisplay(Activity activity, Display display, AlertDialog dialog,
                                       AtomicReference<View> returnTo) {
        DisplayManager manager = activity.getSystemService(DisplayManager.class);
        int displayId = display.getDisplayId();
        // Invalidate the old choices if the sink renegotiates its supported modes.
        // A wired sink reporting logical OFF alone is still available for mirroring.
        Display.Mode[] modes = display.getSupportedModes();
        boolean wired = DeviceCapabilities.wiredMirror(display);
        DisplayManager.DisplayListener listener = new DisplayManager.DisplayListener() {
            @Override public void onDisplayRemoved(int id) {
                if (id == displayId) dialog.dismiss();
            }
            @Override public void onDisplayChanged(int id) {
                if (id != displayId) return;
                Display current = manager.getDisplay(id);
                if (!DeviceCapabilities.mirrorTarget(current)
                        || wired != DeviceCapabilities.wiredMirror(current)
                        || !java.util.Arrays.equals(modes, current.getSupportedModes())) dialog.dismiss();
            }
            @Override public void onDisplayAdded(int id) {}
        };
        dialog.setOnDismissListener(ignored -> {
            manager.unregisterDisplayListener(listener);
            View target = returnTo == null ? null : returnTo.getAndSet(null);
            if (target == null || !target.isAttachedToWindow()) return;
            View decor = activity.getWindow().getDecorView();
            decor.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !display.isValid()
                        || !HdmiDiagnostics.wired(display) || !java.util.Arrays.equals(modes,display.getSupportedModes())
                        || target.getRootView() != decor || !target.isAttachedToWindow()
                        || target.getWindowVisibility() != View.VISIBLE || !target.isShown()
                        || !target.isEnabled() || !target.isFocusable()) return;
                target.requestFocusFromTouch();
            });
        });
        dialog.show();
        manager.registerDisplayListener(listener, null);
        listener.onDisplayChanged(displayId);
    }

    private static void apply(Activity activity, Display display, Display.Mode mode, String preference) {
        run(activity, modeOperation(display, mode, preference));
    }

    private static Operation modeOperation(Display display, Display.Mode mode, String preference) {
        return (context, client, port) -> {
            if (!display.isValid()) throw new java.io.IOException("外接屏已断开");
            String displayKey=key(display);
            boolean track=mode!=null && trackCanvas(Build.MODEL,DeviceCapabilities.wiredMirror(display));
            if(track && !context.getSharedPreferences("mirror_output",0).edit().putBoolean(PENDING,true).commit())
                throw new java.io.IOException("无法保存镜像恢复记录");
            if (port == null) DisplayHelper.execute(context, display.getDisplayId(),
                    mode==null ? -1 : track ? trackedMode(mode.getModeId()) : mode.getModeId());
            else client.runDisplayOperation(port, shell -> WirelessAdbClient.applyMirror(display, mode, shell,track));
            if (!display.isValid() || !displayKey.equals(key(display))
                    || (mode!=null && display.getMode().getModeId()!=mode.getModeId()))
                throw new java.io.IOException("外接屏已变化，请刷新");
            context.getSharedPreferences("mirror_output",0).edit().putString(displayKey,preference).apply();
            connectionChanged();
            appliedDisplay=display.getDisplayId();
            return mode==null?"已恢复系统默认尺寸":"已调整镜像比例";
        };
    }

    // The cover may have closed or switched outputs during wireless discovery.
    // Revalidate the original request inside the transport, before the write.
    private static Operation rotationOperation(Display display, int rotation, BooleanSupplier live) {
        return (ctx, client, port) -> {
            if (!DeviceCapabilities.wiredMirror(display)) throw new java.io.IOException("HDMI 已断开");
            if (port == null) DisplayHelper.call(ctx, helper -> {
                if (!live.getAsBoolean()) throw new java.io.IOException("双屏连接已变化，请重试");
                return helper.rotateHdmi(display.getDisplayId(), rotation);
            });
            else client.runDisplayOperation(port, shell -> {
                if (!live.getAsBoolean()) throw new java.io.IOException("双屏连接已变化，请重试");
                WirelessAdbClient.rotateHdmi(display, rotation, shell);
            });
            return "已调整外接屏方向";
        };
    }

    static String rotateCoverOutput(Context app, Display display, int rotation, BooleanSupplier live) throws Exception {
        if (!DeviceCapabilities.wiredMirror(display) || display.getDisplayId() <= CoverExtension.COVER
                || (rotation != 0 && rotation != 1 && rotation != 3) || !live.getAsBoolean())
            throw new java.io.IOException("双屏连接已变化，请重试");
        return exclusive(app, rotationOperation(display, rotation, live));
    }

    static void remote(Context context, Display display, String value) throws Exception {
        Operation operation;
        if (value.matches("rotation:[013]") && DeviceCapabilities.wiredMirror(display)) {
            operation = rotationOperation(display, value.charAt(9) - '0', () -> true);
        } else {
            Display.Mode mode = null;
            if ("auto".equals(value)) mode = automatic(display);
            else if (!"system".equals(value)) {
                for (Display.Mode candidate : choices(display).values())
                    if (signature(candidate).equals(value)) mode = candidate;
                if (mode == null) throw new PhoneSetupConfig.InputError("显示器选项已变化，请刷新");
            }
            operation=remoteMode(display,modeOperation(display,mode,value));
        }
        exclusive(context, operation);
    }

    private static String exclusive(Context context, Operation operation) throws Exception {
        if (!busy.compareAndSet(false,true)) throw new PhoneSetupConfig.InputError("外接屏正在调整，请稍后再试");
        try { return execute(context, operation); } finally { busy.set(false); }
    }

    // Share mirror ownership until the script has handed the original canvas back.
    static void repairHongguo(Context context) throws Exception {
        if (!busy.compareAndSet(false,true)) throw new PhoneSetupConfig.InputError("外接屏正在调整，请稍后再试");
        try {
            executeOnce(context, (ctx, client, port) -> {
                if (port == null) DisplayHelper.execute(ctx, -1, -1);
                else client.adaptHongguo(port);
                return "";
            });
        } finally {
            busy.set(false);
            main.post(() -> {
                if (DeviceCapabilities.mirrorDisplay(context) == null) scheduleUnplug(context);
            });
        }
    }

    // Reapplying a saved mode here would reacquire the density lease after a conflicting write.
    static Operation remoteMode(Display display, Operation apply) {
        return (ctx,client,port)->{
            try { return apply.run(ctx,client,port); }
            catch(Exception failure) {
                throw new PhoneSetupConfig.InputError(display.isValid()
                        ? "切换未完成，请检查 HDMI 连接后刷新" : "显示器已断开，请重新连接");
            }
        };
    }

    interface Operation {
        String run(Context context, WirelessAdbClient client, Integer port) throws Exception;
    }

    // Rotation, concurrent cover and automatic mirror setup can arrive in one fold.
    static String execute(Context context, Operation operation) throws Exception {
        String[] result=new String[1];
        String failure=ControlConnection.use(context,8,()->true,
                (client,port)->result[0]=operation.run(context,client,port));
        if(failure!=null)throw new java.io.IOException("no-pairing".equals(failure)
                ? "请检查悦伴的配对状态" : "请检查无线调试是否开启");
        return result[0];
    }

    // Only the long-running video repair has a separate 150-second deadline.
    private static String executeOnce(Context context, Operation operation) throws Exception {
            WirelessDiscovery discovery=new WirelessDiscovery(context);
            try (WirelessAdbClient client=new WirelessAdbClient(context,true)) {
                ArrayBlockingQueue<Integer> ports=new ArrayBlockingQueue<>(1);
                discovery.start(false,ports::offer);
                Integer port=ports.poll(8,TimeUnit.SECONDS);
                if(port==null) throw new java.io.IOException("请检查无线调试是否开启");
                return operation.run(context,client,port);
            } finally { discovery.close(); }
    }

    // ADB wraps socket failures in a message-less IOException. Do not expose raw addresses,
    // show a null Toast or ask users to re-pair unless authentication actually failed.
    static String problem(Throwable error){
        Throwable cause=error;
        for(int depth=0;cause!=null && depth<8;depth++,cause=cause.getCause()){
            if(cause instanceof java.net.SocketTimeoutException || cause instanceof java.util.concurrent.TimeoutException)
                return "无线调试连接超时，请关闭再开启无线调试";
            if(cause instanceof java.net.ConnectException || cause instanceof java.net.NoRouteToHostException)
                return "无线调试暂时连不上，请检查无线调试是否开启";
            if(cause instanceof io.github.muntashirakon.adb.AdbPairingRequiredException ||
               cause instanceof io.github.muntashirakon.adb.AdbAuthenticationFailedException)
                return "无线调试授权被拒绝，请检查悦伴的配对状态";
        }
        String detail=error==null?null:error.getMessage();
        if(detail!=null && detail.length()<=80 && detail.trim().matches("[一-鿿].*"))return detail.trim();
        return "暂时无法控制屏幕，请稍后重试";
    }
    static synchronized boolean allowNotice(String reason,long now){
        if(reason.equals(lastNotice) && now<lastNoticeUntil)return false;
        lastNotice=reason;
        lastNoticeUntil=now+RETRY_MS;
        return true;
    }
    static void reportFailure(Context context,String action,Throwable failure,boolean automatic){
        String reason=problem(failure);
        if(automatic && !allowNotice(reason,android.os.SystemClock.elapsedRealtime()))return;
        android.util.Log.w("YuebanDisplay",action+" · "+failure.getClass().getSimpleName()+" · "+reason);
        Toast.makeText(context.getApplicationContext(),action+"："+reason,Toast.LENGTH_LONG).show();
    }

    private static void run(Activity activity, Operation operation) {
        run(activity,operation,null);
    }
    private static void run(Activity activity, Operation operation, Display automatic) {
        Context context=activity.getApplicationContext();
        if (!busy.compareAndSet(false,true)) {
            if(automatic==null)Toast.makeText(activity,"正在调整外接屏，请稍后再试",Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(()->{
            String result;
            try { result = execute(context,operation);
            } catch(Exception | LinkageError failure) {
                if(automatic!=null && automatic.isValid())
                    failed(automatic.getDisplayId(),android.os.SystemClock.elapsedRealtime());
                activity.runOnUiThread(()->{
                    if(automatic==null || automatic.isValid())
                        reportFailure(context,"镜像调整未完成",failure,automatic!=null);
                });
                return;
            } finally {
                busy.set(false);
            }
            String message=result;
            activity.runOnUiThread(()->{
                Toast.makeText(context,message,Toast.LENGTH_LONG).show();
                // One UI may reset rotation when applying the mirrored canvas.
                // Re-evaluate the wired owner even if the resize finished late.
                if(automatic!=null && automatic.isValid() && CoverSession.active()
                        && context instanceof RemoteInput)((RemoteInput)context).refreshWired();
            });
        },"MirrorSettings").start();
    }
}

