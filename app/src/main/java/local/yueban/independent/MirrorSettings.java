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
        SamsungCoverHardware.removed(id);
    }

    static String key(Display display) {
        return "mode:"+display.getName()+":"+java.util.Arrays.hashCode(
            java.util.Arrays.stream(display.getSupportedModes()).mapToInt(Display.Mode::getPhysicalWidth).sorted().toArray());
    }

    private static final String MANUAL_HINT="已保留系统镜像，可在「镜像画面」手动调整";

    private static final class Attempt implements Operation {
        final long connection;
        final String entry;
        Operation action;
        boolean started,writing;
        HomeActivity unfoldedHome;
        int window;
        boolean retrying;
        Attempt(long connection,String entry){this.connection=connection;this.entry=entry;}
        void record(String result,String reason){CoverDiagnostics.mirror(connection,entry,result,reason);}
        void skip(String reason){record("主动跳过",reason);}
        void hint(Context app,Display screen){
            if(retrying)return;
            main.post(()->{
                if(screen.isValid() && DisplaySession.sameConnection(connection)
                        && !SamsungCoverHardware.applied(screen.getDisplayId(),connection)
                        && !CoverExtension.locked(app) && allowNotice(MANUAL_HINT,android.os.SystemClock.elapsedRealtime()))
                    Toast.makeText(app,MANUAL_HINT,Toast.LENGTH_LONG).show();
            });
        }
        public String run(Context context,WirelessAdbClient client,Integer port)throws Exception{
            started=true;
            try{return action.run(context,client,port);}
            catch(Exception | LinkageError error){
                record(writing?"写入失败":"检查失败",writing?"设置或回读未完成":"写入前读取未完成");
                throw error;
            }
        }
    }

    static void connected(Activity activity) {
        connected(activity,activity instanceof CoverRemoteActivity?"遥控挂载":"桌面恢复");
    }

    static void connected(Activity activity,String entry) {
        Attempt attempt=new Attempt(DisplaySession.connection(activity),entry);
        if(busy.get()){attempt.skip("已有画面调整正在进行");return;}
        if(Build.VERSION.SDK_INT<30){attempt.record("未进入","系统低于 Android 11");return;}
        if(!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(activity)){
            attempt.record("未进入","没有可用的配对凭据");return;
        }
        DisplayRoute route=DisplayRoute.read(activity);
        Display display=route.mirror();
        if(display==null){
            if(route.disconnected())scheduleUnplug(activity);
            attempt.record("未进入",route.ambiguous()?"显示列表不完整或外屏不唯一":"未找到可识别的外接镜像屏");
            return;
        }
        int id=display.getDisplayId();
        long connection=attempt.connection;
        String preference=activity.getSharedPreferences("mirror_output",0).getString(key(display),"auto");
        if("system".equals(preference)){attempt.skip("用户选择系统尺寸");return;}
        if(SamsungCoverHardware.applied(id,connection)){attempt.skip("本次连接已调整");return;}
        if(coolingDown(id,android.os.SystemClock.elapsedRealtime())){attempt.skip("上次失败后等待重试");return;}
        SamsungMirrorFit fit=null;
        if(!SamsungCoverHardware.canTrack(route,id)){
            fit=SamsungMirrorFit.select(activity,route,id);
            if(fit==null){
                if(CoverExtension.locked(activity))attempt.skip("手机已锁定");
                else if(activity instanceof HomeActivity && route.local(0) && !CoverSession.mirroring()
                        && activity.hasWindowFocus() && ScreenRoute.target(activity)==0){
                    if(DisplaySession.blocked(activity,id))attempt.skip("外屏任务已退出或未确认");
                    else {
                        attempt.skip(SamsungMirrorFit.flip5() && route.localDisplay(1)==null
                                ?"默认列表缺本机屏 1，未确认展开镜像，保留手动调整":"未确认自动适配权限、屏幕状态或电视身份");
                        attempt.hint(activity.getApplicationContext(),display);
                    }
                }else attempt.skip("当前桌面或遥控窗口不具备控制权");
                return;
            }
        }
        if(fit==SamsungMirrorFit.UNFOLDED && route.television()==null){
            attempt.skip("等待外接屏就绪");return;
        }
        if(fit==SamsungMirrorFit.UNFOLDED){
            attempt.unfoldedHome=(HomeActivity)activity;
            attempt.window=attempt.unfoldedHome.mirrorWindow();
        }
        if(CoverExtension.independentOutput(activity,display)){
            Display inner=activity.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if(!CoverSession.controls(activity,id) && !innerMirror(ScreenRoute.target(activity),inner!=null && inner.getState()==Display.STATE_ON,
                    CoverExtension.panel(activity)!=null,CoverSession.active())){
                attempt.skip("独立窗口正在使用外屏");return;
            }
        }
        Display.Mode choice=preferred(display,preference);
        if(choice==null)choice=automatic(display);
        if(choice==null){attempt.skip("没有合法的电视模式");attempt.hint(activity.getApplicationContext(),display);return;}
        run(activity,modeOperation(display,choice,preference,connection,fit,attempt),display);
    }

    interface CanvasWriter { void apply(Display display,Display.Mode mode)throws Exception; }

    static boolean beforeWake(Context app,int id,BooleanSupplier live,CanvasWriter writer)throws Exception{
        return beforeWake(app,id,live,writer,false,reason->{});
    }
    static boolean beforeWake(Context app,int id,BooleanSupplier live,CanvasWriter writer,
                              boolean verified,java.util.function.Consumer<String> reject)throws Exception{
        Attempt attempt=new Attempt(DisplaySession.observedConnection(),"唤醒前");
        if(!busy.compareAndSet(false,true)){
            attempt.skip("镜像画布正由其他操作调整");
            reject.accept("镜像画布正由其他操作调整");
            return false;
        }
        try{
            boolean accepted=SamsungCoverHardware.beforeWake(app,id,live,(display,mode)->{
                attempt.writing=true;
                writer.apply(display,mode);
            },verified,reason->{
                attempt.record(attempt.writing?"写入失败":"主动跳过",reason);
                reject.accept(reason);
            });
            if(accepted){
                if(attempt.writing)attempt.record("已成功","已核对尺寸");
                else attempt.skip("沿用原尺寸或等待遥控挂载");
            }
            return accepted;
        }catch(Exception | LinkageError failure){
            attempt.record(attempt.writing?"写入失败":"检查失败","唤醒前未完成核验");
            throw failure;
        }finally{busy.set(false);}
    }

    static boolean validMode(Display.Mode mode){
        return mode!=null && mode.getModeId()>=0 && mode.getPhysicalWidth()>=100 && mode.getPhysicalWidth()<100000
                && mode.getPhysicalHeight()>=100 && mode.getPhysicalHeight()<100000
                && mode.getRefreshRate()>0 && mode.getRefreshRate()<10000;
    }
    private static Display.Mode[] advertised(Display display){
        Display.Mode[] modes=display.getSupportedModes();
        if(modes.length>0)return modes;
        // Some systems expose the active TV timing but no app-selectable alternatives.
        Display.Mode active=display.getMode();
        return validMode(active)?new Display.Mode[]{active}:modes;
    }
    private static boolean available(Display display,Display.Mode mode){
        if(!validMode(mode))return false;
        for(Display.Mode current:advertised(display))
            if(validMode(current) && current.getModeId()==mode.getModeId() && signature(current).equals(signature(mode)))return true;
        return false;
    }

    static Display.Mode preferred(Display display,String preference) {
        if("auto".equals(preference))return automatic(display);
        for(Display.Mode mode:advertised(display))
            if(validMode(mode) && signature(mode).equals(preference))return mode;
        return null;
    }

    static boolean ordinaryMirror(int target,boolean innerAwake,boolean panelAwake){
        return target==Display.DEFAULT_DISPLAY && innerAwake && !panelAwake;
    }
    static boolean innerMirror(int target,boolean innerAwake,boolean panelAwake,boolean concurrent){
        return ordinaryMirror(target,innerAwake,panelAwake && !concurrent);
    }
    private static final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private static volatile int unplugGeneration;
    // Existing helper protocol reserves negative mode IDs. -1 is system default,
    // -2 is legacy release, -3 restores after disconnect, -4 and below track a mode.
    static final int RELEASE_INNER=-2, UNPLUG=-3, TRACK_BASE=-4;
    static int trackedMode(int modeId){return TRACK_BASE-modeId;}
    static void scheduleUnplug(Context context){
        Context app=context.getApplicationContext();
        if(!SamsungCoverHardware.pending(app))return;
        int generation=++unplugGeneration;
        main.postDelayed(()->unplug(app,generation,0),500);
    }
    private static void unplug(Context app,int generation,int attempt){
        if(generation!=unplugGeneration || !DisplayRoute.read(app).disconnected()
                || !SamsungCoverHardware.pending(app))return;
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
                    BooleanSupplier live=()->generation==unplugGeneration && SamsungCoverHardware.pending(ctx)
                            && DisplayRoute.read(ctx).disconnected() && !CoverSession.draining();
                    if(!live.getAsBoolean())throw new java.io.IOException("外接屏已重新连接或状态不明");
                    if(port==null)DisplayHelper.execute(ctx,Display.DEFAULT_DISPLAY,UNPLUG);
                    else client.runDisplayOperation(port,shell->SamsungCoverHardware.unplugCanvas(shell,live));
                    return "";
                });
                SamsungCoverHardware.restored(app);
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
        if(!available(display,best))best=null;
        for(Display.Mode mode:advertised(display)){
            if(!validMode(mode))continue;
            if(best==null){best=mode;continue;}
            long pixels=(long)mode.getPhysicalWidth()*mode.getPhysicalHeight();
            long previous=(long)best.getPhysicalWidth()*best.getPhysicalHeight();
            if(pixels>previous || (pixels==previous && Math.abs(mode.getRefreshRate()-60)<Math.abs(best.getRefreshRate()-60)))
                best=mode;
        }
        return best;
    }

    static LinkedHashMap<String,Display.Mode> choices(Display display) {
        LinkedHashMap<String,Display.Mode> choices = new LinkedHashMap<>();
        for (Display.Mode mode : advertised(display)) {
            if(!validMode(mode))continue;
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
        long selectedConnection=DisplaySession.connection(activity);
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
                if(!display.isValid() || selectedConnection!=DisplaySession.connection(activity)){
                    CoverDiagnostics.mirror(selectedConnection,"手动调整","主动跳过","选择期间连接变化");
                    CoverExtension.toast(activity,"外接屏已变化，请重新选择");return;
                }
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
        AlertDialog dialog = picker.create();
        MirrorHelp.ratio(activity,dialog);
        showForDisplay(activity, display, dialog);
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
        Display.Mode[] modes = advertised(display);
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
                        || !java.util.Arrays.equals(modes, advertised(current))) dialog.dismiss();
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
                        || !HdmiDiagnostics.wired(display) || !java.util.Arrays.equals(modes,advertised(display))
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
        Attempt attempt=new Attempt(DisplaySession.connection(activity),"手动调整");
        DisplayRoute route=DisplayRoute.read(activity);
        int id=display.getDisplayId();
        if(mode==null?!"system".equals(preference):!available(display,mode)){
            attempt.skip("模式无效或已变化");CoverExtension.toast(activity,"电视模式已变化，请重新选择");return;
        }
        SamsungMirrorFit fit=null;
        if(!route.canResize(id) && (mode!=null || DeviceCapabilities.wiredMirror(display))){
            if(!SamsungMirrorFit.manual(activity,route,id)){
                attempt.skip("未确认唯一镜像、解锁状态或本机窗口");
                CoverExtension.toast(activity,"未确认当前电视和控制窗口，保留系统镜像");return;
            }
            fit=SamsungMirrorFit.PICKER;
        }
        run(activity,modeOperation(display,mode,preference,0,fit,attempt));
    }

    private static final String KEEP_MIRROR="未确认独立控制屏，保留系统镜像尺寸";
    private static Operation modeOperation(Display display, Display.Mode mode, String preference) {
        return modeOperation(display,mode,preference,0,null,new Attempt(DisplaySession.observedConnection(),null));
    }
    private static Operation modeOperation(Display display,Display.Mode mode,String preference,
                                           long connection,SamsungMirrorFit fit,Attempt attempt) {
        // Keep the manual density policy independent of the connection generation.
        long observed=attempt.connection;
        int id=display.getDisplayId();
        boolean track=mode!=null && DeviceCapabilities.wiredMirror(display);
        boolean canvas=fit==SamsungMirrorFit.CANVAS || fit==SamsungMirrorFit.PICKER || fit==SamsungMirrorFit.UNFOLDED;
        CoverWire wire=new CoverWire();
        if(canvas)wire.changed(display);
        long lease=track ? CoverSession.outputLease(id) : -1;
        long started=android.os.SystemClock.elapsedRealtime();
        attempt.action=(context, client, port) -> {
            // CoverWire adopts the new identity on change. Never let recovery use it.
            boolean[] withdrawn={false};
            BooleanSupplier live=()->{
                if(withdrawn[0])return false;
                if(!display.isValid() || (observed>0 && !DisplaySession.sameConnection(observed))
                        || (!attempt.writing && attempt.unfoldedHome!=null && attempt.window!=attempt.unfoldedHome.mirrorWindow())
                        || (canvas && (wire.changed(display) || (mode!=null && !available(display,mode))))){
                    withdrawn[0]=true;
                    return false;
                }
                if(fit!=null)return (track || fit==SamsungMirrorFit.PICKER) && observed>0 && fit.live(context,id,lease);
                if(track)return observed>0 && SamsungCoverHardware.canTrack(context,id,lease);
                DisplayRoute route=DisplayRoute.read(context);
                Display selected=route.settings();
                return connection==0 && selected!=null && selected.getDisplayId()==id
                        && (mode==null || (route.mirror()==null && route.canResize(id)));
            };
            if(fit!=null){
                if(!live.getAsBoolean() || port==null){attempt.skip("连接、控制窗口或调试通道不可用");return null;}
            }else if(!live.getAsBoolean())throw new java.io.IOException("外接屏或控制窗口已变化，请刷新");
            String displayKey=key(display);
            if (port == null) {
                if(track)SamsungCoverHardware.recordPending(context);
                if(!live.getAsBoolean())throw new java.io.IOException("外接屏或控制窗口已变化，请刷新");
                attempt.writing=true;
                DisplayHelper.execute(context,id,mode==null ? -1 : track ? trackedMode(mode.getModeId()) : mode.getModeId());
            } else {
                // A negative probe must leave the paired transport and the
                // second attach check usable. No pending write or cooldown.
                boolean[] waiting={false};
                client.runDisplayOperation(port, shell -> {
                    String token=fit==null?"":fit.verify(id,shell,live,started,observed,attempt::skip);
                    if(token==null){waiting[0]=true;return;}
                    waiting[0]=!WirelessAdbClient.checkedMirror(display,mode,shell,
                            WirelessAdbClient.MirrorWrite.request(track,connection),live,()->{
                        // Discovery and the three original-value reads may have outlived the sink.
                        if(canvas){
                            String latest=fit.verify(id,shell,live,started,observed,attempt::skip);
                            if(latest==null)return false;
                            if(!latest.equals(token)){
                                CoverDiagnostics.probe(observed,"recheck","changed");
                                attempt.skip("写入前电视、端口或主屏已变化");return false;
                            }
                        }
                        if(track)SamsungCoverHardware.recordPending(context);
                        attempt.writing=true;
                        return true;
                    });
                });
                if(waiting[0]){
                    // A slow initial probe can outlive the scheduled attach check.
                    // Only catch up once, on the same open Home and connection.
                    if(attempt.unfoldedHome!=null && !attempt.writing && !withdrawn[0]
                            && ("接入外屏".equals(attempt.entry) || "桌面恢复".equals(attempt.entry))
                            && android.os.SystemClock.elapsedRealtime()-started>=1700){
                        attempt.retrying=true;
                        main.postDelayed(()->attempt.unfoldedHome.recheckUnfolded(observed,id,attempt.window),350);
                    }
                    return null;
                }
            }
            if (!live.getAsBoolean() || !displayKey.equals(key(display))
                    || (mode!=null && display.getMode().getModeId()!=mode.getModeId()))
                throw new java.io.IOException("外接屏已变化，请刷新");
            context.getSharedPreferences("mirror_output",0).edit().putString(displayKey,preference).apply();
            connectionChanged();
            if(track)SamsungCoverHardware.remember(id,observed,
                    fit==SamsungMirrorFit.PICKER ? SamsungCoverHardware.openMirror(id,observed) : fit);
            if(fit!=null && mode!=null)CoverDiagnostics.info("镜像尺寸已核对，输出="+id+" "+signature(mode));
            attempt.record("已成功",mode==null?"已恢复系统默认尺寸":"已核对模式、尺寸和密度");
            return mode==null?"已恢复系统默认尺寸":"已调整镜像比例";
        };
        return attempt;
    }

    // The cover may have closed or switched outputs during wireless discovery.
    // Revalidate the original request inside the transport, before the write.
    private static Operation rotationOperation(Display display, int rotation, BooleanSupplier request) {
        long connection=DisplaySession.observedConnection();
        return (ctx, client, port) -> {
            BooleanSupplier live=()->{
                DisplayRoute route=DisplayRoute.read(ctx);
                return (connection<=0 || DisplaySession.sameConnection(connection)) && request.getAsBoolean()
                        && DeviceCapabilities.wiredMirror(display) && route.mirror()!=null && route.id()==display.getDisplayId();
            };
            if (!live.getAsBoolean()) throw new java.io.IOException("HDMI 已断开");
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
        BooleanSupplier controlled=()->live.getAsBoolean() && DeviceCapabilities.wiredMirror(display)
                && DisplayRoute.read(app).confirmed();
        if ((rotation != 0 && rotation != 1 && rotation != 3) || !controlled.getAsBoolean())
            throw new java.io.IOException("双屏连接已变化，请重试");
        return exclusive(app, rotationOperation(display,rotation,controlled));
    }

    static void remote(Context context, Display display, String value) throws Exception {
        Operation operation;
        if (value.matches("rotation:[013]") && DeviceCapabilities.wiredMirror(display)) {
            operation = rotationOperation(display, value.charAt(9) - '0', () -> true);
        } else {
            Display.Mode mode = null;
            if ("auto".equals(value)) {
                mode=automatic(display);
                if(mode==null)throw new PhoneSetupConfig.InputError("显示器选项已变化，请刷新");
            }
            else if (!"system".equals(value)) {
                for (Display.Mode candidate : choices(display).values())
                    if (signature(candidate).equals(value)) mode = candidate;
                if (mode == null) throw new PhoneSetupConfig.InputError("显示器选项已变化，请刷新");
            }
            if(mode!=null && !DisplayRoute.read(context).canResize(display.getDisplayId()))
                throw new PhoneSetupConfig.InputError(KEEP_MIRROR);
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
        Attempt attempt=operation instanceof Attempt?(Attempt)operation:null;
        if (!busy.compareAndSet(false,true)) {
            if(attempt!=null)attempt.skip("已有画面调整正在进行");
            if(automatic==null)Toast.makeText(activity,"正在调整外接屏，请稍后再试",Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(()->{
            String result;
            try {
                result=execute(context,operation);
                if(result==null){
                    if(automatic!=null && attempt!=null)attempt.hint(context,automatic);
                    else activity.runOnUiThread(()->CoverExtension.toast(context,"未能复核电视和前台窗口，已保留系统镜像"));
                    return;
                }
            } catch(Exception | LinkageError failure) {
                if(attempt!=null && !attempt.started)attempt.record("检查失败","调试连接未完成");
                if(automatic!=null)CoverDiagnostics.warn("自动适配未完成，输出="+automatic.getDisplayId()
                        +"（"+failure.getClass().getSimpleName()+"）");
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
                if((automatic==null || automatic.isValid()) && (attempt==null || attempt.connection<=0
                        || DisplaySession.sameConnection(attempt.connection)))
                    Toast.makeText(context,message,Toast.LENGTH_LONG).show();
                // One UI may reset rotation when applying the mirrored canvas.
                // Re-evaluate the wired owner even if the resize finished late.
                if(context instanceof RemoteInput input && (SamsungCoverHardware.hasOpenMirror()
                        || (automatic!=null && automatic.isValid() && CoverSession.active())))
                    input.refreshWired();
            });
        },"MirrorSettings").start();
    }
}

