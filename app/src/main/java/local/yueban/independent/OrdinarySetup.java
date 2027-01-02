package local.yueban.independent;

import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.KeyEvent;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static android.view.KeyEvent.*;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.Action;
import static local.yueban.independent.TvDiagnostics.Id;

/** The existing private pairing route has two full-screen modes. Only the explicit QR
 * child enters the invitation lifecycle. No automatic pairing or permission requests. */
final class OrdinarySetup {
    static final String MODE="ordinary.setup.mode";
    private final PhonePairActivity host;
    private final Context app;
    final OrdinarySetupFlow flow;
    final FrameLayout frame;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> task;
    private int generation, retries;
    private boolean active, reading, probing, backDown, away, watching, dirty, passiveRead, movedWhileReading;
    private Action pending;
    private boolean incompleteBeforeLeaving;
    private boolean panelRequested;
    private Bitmap coast;
    private TvWizardView wide;
    private CompactSetupView compact;
    private final boolean firstRun;

    OrdinarySetup(PhonePairActivity owner,Bundle saved){
        host=owner;
        app=host.getApplicationContext();
        firstRun=host.getIntent().getBooleanExtra("welcome",false);
        flow=new OrdinarySetupFlow("system-check".equals(host.getIntent().getStringExtra(MODE)));
        flow.restore(saved);
        incompleteBeforeLeaving=SetupReturn.incomplete(saved);
        host.setFinishOnTouchOutside(false);
        host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        frame=new FrameLayout(host){
            @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                super.onSizeChanged(w,h,oldW,oldH);
                if(w>0 && h>0)layoutFor(w,h);
            }
        };
        host.setContentView(frame);
        host.getWindow().setLayout(-1,-1);
        android.content.res.Configuration c=host.getResources().getConfiguration();
        layoutFor(c.screenWidthDp,c.screenHeightDp);
    }

    void fit(){
        if(frame.getWidth()>0 && frame.getHeight()>0)layoutFor(frame.getWidth(),frame.getHeight());
        frame.requestLayout();
    }

    private void layoutFor(int w,int h){
        boolean landscape=w>1.3f*h;
        if(landscape?wide!=null:compact!=null)return;
        rememberFocus();
        frame.removeAllViews();
        if(landscape){
            compact=null;
            wide=new TvWizardView(host,this::click,this::back);
            wide.firstRun=firstRun;
            frame.addView(wide);
        }else{
            wide=null;
            compact=new CompactSetupView(host,this::click,this::back);
            compact.firstRun=firstRun;
            frame.addView(compact);
        }
        render();
    }

    private void rememberFocus(){
        if(flow.state!=null && flow.screen!=CHECKS && !probing && (wide!=null || compact!=null))
            flow.focus=selected();
    }
    private int selected(){return wide!=null?wide.selected():compact.selected();}
    private void render(){
        boolean report=flow.state!=null && !probing && flow.screen==CHECKS;
        TvWizardPage p=report?null:flow.state==null || probing?OrdinarySetupFlow.waiting(probing):flow.page();
        if(wide!=null){
            wide.targeted(flow.targeted);
            if(report)wide.report(flow.report,this::refresh,this::more);
            else wide.show(p,coast,flow.focus);
        }else{
            compact.targeted(flow.targeted);
            if(report)compact.report(flow.report,this::refresh,this::more);
            else compact.show(p,coast,flow.focus);
        }
    }

    private final ConnectivityManager.NetworkCallback network=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){displayChanged();}
        @Override public void onLost(Network n){displayChanged();}
        @Override public void onLinkPropertiesChanged(Network n,android.net.LinkProperties p){displayChanged();}
    };
    private final Runnable changed=()->{
        if(!live())return;
        if(reading || pending!=null){dirty=true;return;}
        rememberFocus();
        scan(null,false);
    };
    private final Runnable monitorChanged=()->main.post(this::displayChanged);
    private final Runnable probeTimeout=()->{
        if(!live() || !probing)return;
        cancelRead();
        render();
        message("验证超时，请检查无线调试后重试");
    };
    void displayChanged(){
        if(!live())return;
        main.removeCallbacks(changed);
        main.postDelayed(changed,450);
    }
    void resume(){
        active=true;
        retries=3;
        SharedHdmiPairing.watch(monitorChanged);
        try{
            NetworkRequest lan=new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build();
            app.getSystemService(ConnectivityManager.class).registerNetworkCallback(lan,network,main);
            watching=true;
        }catch(RuntimeException unavailable){ /* manual refresh remains available */ }
        if(pending==Action.CODE || pending==Action.DISPLAY || pending==Action.MANAGE_COVER){
            // A child dialog can itself launch Settings. Wait for the host window.
            away=true;
            if(!host.hasWindowFocus())return;
        }
        returned();
    }
    void windowFocus(boolean focused){
        if(!focused){away=true;backDown=false;return;}
        if(live() && away && pending!=null)returned();
        away=false;
    }
    private void returned(){
        releasePanel();
        Action action=pending;
        pending=null;
        away=false;
        scan(action,false);
    }
    private boolean live(){return active && !host.isFinishing() && !host.isDestroyed();}
    private void cancelRead(){
        ++generation;
        if(task!=null)task.cancel(true);
        task=null;
        boolean interrupted=passiveRead||dirty||probing;
        reading=probing=dirty=passiveRead=movedWhileReading=false;
        main.removeCallbacks(probeTimeout);
        // Navigating back must not cancel expiry of a connection result.
        // If the expiry read itself was interrupted, queue a passive reread.
        if(interrupted)displayChanged();
    }
    void pause(){
        rememberFocus();
        if(active){
            incompleteBeforeLeaving=SetupReturn.incomplete(flow);
            SetupReturn.paused(host,flow,pending);
        }
        active=false;backDown=false;
        SharedHdmiPairing.unwatch(monitorChanged);
        cancelRead();
        if(watching){
            watching=false;
            try{app.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);}
            catch(RuntimeException unavailable){ /* already gone */ }
        }
        main.removeCallbacksAndMessages(null);
    }
    void close(){
        releasePanel();
        pause();
        worker.shutdownNow();
        coast=null;
    }
    void save(Bundle saved){rememberFocus();SetupReturn.save(flow,pending,saved);}

    private Bitmap loadCoast(){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inScaled=false;options.inSampleSize=2;
        try{return BitmapFactory.decodeResource(app.getResources(),R.drawable.coast_dawn,options);}
        catch(RuntimeException | OutOfMemoryError unavailable){return null;}
    }

    private void scan(Action action,boolean handset){
        if(!live())return;
        cancelRead();
        main.removeCallbacks(changed);
        final int ticket=generation;
        final boolean first=flow.state==null;
        final OrdinaryChecks sender=handset?flow.state:null;
        reading=true;
        passiveRead=!first && action==null && !handset;
        probing=action==Action.PROBE;
        if(probing)main.postDelayed(probeTimeout,15000);
        if(probing || first)render();
        task=worker.submit(()->{
            OrdinaryChecks observed;
            try{observed=OrdinaryChecks.read(app,action==Action.PROBE);}
            catch(RuntimeException | LinkageError unavailable){observed=new OrdinaryChecks();}
            OrdinaryChecks next=observed;
            Bitmap art=first?loadCoast():null;
            main.post(()->{
                if(!live() || ticket!=generation)return;
                main.removeCallbacks(probeTimeout);
                reading=probing=passiveRead=false;
                if(first)coast=art;
                next.separateScreen=ScreenRoute.target(host)!=Display.DEFAULT_DISPLAY;
                OrdinarySetupFlow.Screen original=flow.screen;
                int chosen=flow.focus;
                flow.update(next);
                if(incompleteBeforeLeaving && flow.screen==STEP && !SetupReturn.incomplete(flow))flow.focus=0;
                incompleteBeforeLeaving=false;
                if(handset){
                    if(next.sameRemote(sender))flow.receiveDirection(true);
                    else message("遥控连接已变化，请重新试按方向键");
                }
                if(action!=null)flow.afterAction(action);
                if(movedWhileReading && original==flow.screen && flow.screen!=CHECKS)flow.focus=chosen;
                if(action==Action.RESCAN && flow.screen==STEP){
                    TvDiagnostics.Item result=flow.report.find(flow.current);
                    message("复查完成 · "+result.title+"："+result.value);
                }
                if(action==Action.PROBE && ("paired".equals(next.wireless)||"unknown".equals(next.wireless)))
                    message("本次未能确认连接，请检查无线调试和配对状态");
                render();
                boolean settling=Boolean.TRUE.equals(next.accessEnabled)&&Boolean.FALSE.equals(next.bound)
                        || Boolean.TRUE.equals(next.remoteEnabled)&&Boolean.TRUE.equals(next.lan)&&Boolean.FALSE.equals(next.listening);
                if(dirty || ((settling || "starting".equals(next.panel)) && action!=Action.PROBE && retries>0)){
                    if(retries>0)retries--;
                    dirty=false;
                    main.removeCallbacks(changed);
                    main.postDelayed(changed,1200);
                }else if("ready".equals(next.panel) || "busy".equals(next.panel)
                        || "connected".equals(next.wireless) || "disconnected".equals(next.wireless)){
                    // Expire short-lived observations without initiating another probe.
                    main.removeCallbacks(changed);
                    main.postDelayed(changed,next.refreshInMs);
                }
            });
        });
    }
    private void refresh(){
        if(!ready())return;
        flow.report.begin(flow.report.selected);
        retries=3;
        scan(Action.RESCAN,false);
    }
    private boolean ready(){return live() && (!reading || passiveRead) && pending==null && flow.state!=null;}

    private void click(int choice){
        if(!ready())return;
        if(passiveRead)cancelRead();
        switch(flow.screen){
            case WELCOME:
                if(choice!=0){host.finish();return;}
                flow.advance();break;
            case STEP:
                Action action=flow.action(choice);
                if(action!=null){dispatch(action);return;}
                if(flow.targeted)flow.back();
                else flow.advance();
                break;
            case RESULTS:
                if(choice==0){host.finish();return;}
                flow.checks();
                render();
                scan(null,false);
                return;
            case CONFIRM:flow.answer(choice==1);break;
            case CHECKS:flow.inspect(choice);break;
        }
        render();
    }

    boolean key(KeyEvent event){
        int code=RemoteKeys.normalize(event.getKeyCode(),false);
        boolean arrow=code==KEYCODE_DPAD_LEFT || code==KEYCODE_DPAD_RIGHT || code==KEYCODE_DPAD_UP || code==KEYCODE_DPAD_DOWN;
        if(code==KEYCODE_BACK){
            if(event.getAction()==ACTION_DOWN && event.getRepeatCount()==0)backDown=true;
            if(event.getAction()==ACTION_UP && backDown){
                backDown=false;
                if(!event.isCanceled())back();
            }
            return true;
        }
        if(!arrow && code!=KEYCODE_DPAD_CENTER && !(code==KEYCODE_MENU && flow.screen==CHECKS))return false;
        if(event.getAction()!=ACTION_DOWN || event.getRepeatCount()!=0)return true;
        if(!live() || probing || pending!=null || flow.state==null || (!arrow && !ready()))return true;
        if(arrow && reading)movedWhileReading=true;
        if(flow.screen==CHECKS){
            if(code==KEYCODE_MENU)more();
            else if(wide!=null){if(arrow)wide.navigateReport(code);else wide.pressReport();}
            else {if(arrow)compact.navigateReport(code);else compact.pressReport();}
            return true;
        }
        if(arrow){
            if(PhoneRemoteInput.fromHandset() && flow.screen==STEP && flow.current==Id.PHONE && !flow.direction
                    && flow.state.canTestPhone() && ready()){
                scan(null,true);
            }else{
                int index=selected()+(code==KEYCODE_DPAD_UP || code==KEYCODE_DPAD_LEFT?-1:1);
                if(wide!=null)wide.select(index);else compact.select(index);
                flow.focus=selected();
            }
        }else click(selected());
        return true;
    }

    void back(){
        if(!live())return;
        boolean cancelProbe=probing;
        cancelRead();
        pending=null;
        releasePanel();
        if(cancelProbe){render();return;}
        if(flow.state==null || !flow.back()){host.finish();return;}
        render();
    }

    private void message(String value){Toast.makeText(host,value,Toast.LENGTH_LONG).show();}
    private void open(String action){host.startActivity(new Intent(action));}
    private void releasePanel(){
        if(!panelRequested)return;
        panelRequested=false;
        PhoneRemoteHost.authorizationPanel(app,false);
    }
    private void accessibility(){
        Intent detail=new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME,new android.content.ComponentName(app,PhoneRemoteAccessibility.class));
        try{
            if(detail.resolveActivity(app.getPackageManager())!=null){
                host.startActivity(detail);
                return;
            }
        }catch(android.content.ActivityNotFoundException | SecurityException unavailable){
            // Some One UI versions expose the component only to privileged callers.
        }
        open(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }
    private void home(){
        if(Build.VERSION.SDK_INT>=29){
            try{
                RoleManager roles=host.getSystemService(RoleManager.class);
                if(roles!=null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)){
                    host.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME),0);
                    return;
                }
            }catch(RuntimeException unavailable){ /* fall through to the ordinary chooser */ }
        }
        open(Settings.ACTION_HOME_SETTINGS);
    }
    private void dispatch(Action action){
        rememberFocus();
        retries=3;
        if(flow.openChild(action)){render();return;}
        if(action==Action.PROBE || action==Action.RESCAN){scan(action,false);return;}
        pending=action;
        away=false;
        try{
            if(action==Action.PERMISSION || action==Action.DETAILS || action==Action.CODE || action==Action.DEBUG
                    || action==Action.ABOUT || action==Action.DEVELOPER){
                // The HDMI watcher normally blanks the built-in panel. The first
                // grant and local code entry need physical touch on the handset.
                panelRequested=true;
                PhoneRemoteHost.authorizationPanel(app,true);
            }
            switch(action){
                case QR:case MANAGE:
                    Intent qr=AmbientControlGlass.child(host,new Intent(host,PhonePairActivity.class));
                    qr.putExtra(PhonePairActivity.FROM_SETTINGS,true);
                    qr.putExtra(PhonePairActivity.GUIDE_PAIR,true);
                    qr.putExtra(PhonePairActivity.MIRRORED,host.getIntent().getBooleanExtra(PhonePairActivity.MIRRORED,false));
                    host.startActivity(qr);
                    break;
                case WIFI:open(Settings.ACTION_WIFI_SETTINGS);break;
                case PERMISSION:accessibility();break;
                case DETAILS:host.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package",host.getPackageName(),null)));break;
                case CROSS:open(Settings.ACTION_SETTINGS);break;
                case HOME_SETTINGS:home();break;
                case ABOUT:open(Settings.ACTION_DEVICE_INFO_SETTINGS);break;
                case DEVELOPER:open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);break;
                case DEBUG:
                    try{open("android.settings.WIRELESS_DEBUGGING_SETTINGS");}
                    catch(RuntimeException unavailable){open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);}
                    break;
                case CODE:
                    if(!LocalPairPad.open(host))HongguoDisplay.showWirelessPairing(host,this::displayChanged);
                    break;
                case START:
                    SharedHdmiPairing.enable(app,()->main.post(this::displayChanged));
                    returned();return;
                case DISPLAY:
                    Display sink=DeviceCapabilities.settingsMirror(host);
                    if(sink!=null)MirrorSettings.choose(host,sink);
                    else {message("外接屏已断开");returned();return;}
                    break;
                case SYSTEM_DISPLAY:open(Settings.ACTION_DISPLAY_SETTINGS);break;
                case MANAGE_COVER:
                    CoverExtension.manage(host,host.getCurrentFocus()==null?frame:host.getCurrentFocus());
                    break;
                case UPDATE:host.startActivity(AmbientControlGlass.child(host,new Intent(host,UpdateActivity.class)));break;
                default:returned();return;
            }
            // Some system pages return immediately or only display a toast.
            main.postDelayed(()->{
                if(live() && !away && host.hasWindowFocus() && pending==action){
                    releasePanel();
                    pending=null;
                    scan(null,false);
                }
            },1600);
        }catch(RuntimeException unavailable){
            pending=null;
            releasePanel();
            message("此设备无法打开「"+action.label+"」，请在系统设置中手动检查");
        }
    }
    private void previewCover(){
        if(!live())return;
        worker.execute(()->{
            String text=CoverDiagnostics.report(app);
            main.post(()->{
                if(!live())return;
                SettingsUi.dialog(host).setTitle("副屏诊断 · 只读").setMessage(text)
                        .setPositiveButton("保存 TXT",(d,w)->host.saveCoverReport(text))
                        .setNeutralButton("复制文本",(d,w)->{
                            try{
                                app.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(
                                        android.content.ClipData.newPlainText("悦伴副屏诊断",text));
                                message("已复制副屏诊断");
                            }catch(RuntimeException denied){message("无法复制，请尝试保存 TXT");}
                        })
                        .setNegativeButton("取消",null).show();
            });
        });
    }
    private void more(){
        if(!ready())return;
        if(passiveRead)cancelRead();
        reading=true;
        int ticket=++generation;
        task=worker.submit(()->{
            String details;
            try{details=OrdinaryChecks.details(app);}
            catch(RuntimeException | LinkageError unavailable){details="暂时无法读取设备信息，请稍后重试。";}
            String info=details;
            main.post(()->{
                if(ticket!=generation || !live())return;
                reading=false;
                if(dirty)displayChanged();
                android.app.AlertDialog.Builder builder=SettingsUi.dialog(host).setTitle("更多检测").setMessage(info);
                android.app.AlertDialog more=builder.setView(MirrorHelp.section(builder.getContext()))
                        .setNegativeButton("导出副屏诊断",(d,w)->previewCover())
                        .setPositiveButton("返回",null)
                        .setNeutralButton("存储设置",(d,w)->{
                            try{open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);}
                            catch(RuntimeException unavailable){message("请在系统设置中查看存储空间");}
                        }).create();
                // Keep the original message-only focus even on content-first templates.
                more.setOnShowListener(d->SettingsUi.focusContent(more,false));
                more.show();
            });
        });
    }
}
