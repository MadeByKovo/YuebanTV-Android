package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Explicit foreground opt-in only. No boot receiver, automatic permissions or saved pairing codes. */
public final class WirelessConnectActivity extends Activity {
 static final AtomicBoolean WORKING=new AtomicBoolean();
 private final Handler main=new Handler(Looper.getMainLooper());
 private int recoveryAttempts;private long nextRecoveryAt;private boolean recoveryPending;
 private boolean simple,awaitPairPermission,awaitWirelessSettings;
 private Button next;
 private Runnable phoneNext;
 private String phoneLabel="";
 private void publishPhone(){
  boolean offer=phoneNext!=null&&!busy&&next!=null&&next.getVisibility()==View.VISIBLE;
  PhoneWizardBridge.update(this,"wireless",status.getText().toString(),offer?phoneLabel:null,offer?phoneLabel:null,offer?phoneNext:null);
 }
 @Override protected void onResume(){
  super.onResume();PhoneWizardBridge.attach(this);publishPhone();
  if(awaitWirelessSettings){awaitWirelessSettings=false;if(Settings.Global.getInt(getContentResolver(),"adb_wifi_enabled",0)==1)main.post(this::connect);}
  if(awaitPairPermission&&WirelessPairingService.isConnected()){awaitPairPermission=false;main.post(this::preparePair);}
 }
 @Override protected void onPause(){PhoneWizardBridge.detach(this);super.onPause();}
 @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);PhoneWizardBridge.focus(this,focus);}
 private TextView status,overlayStatus;private EditText code,port;
 private LinearLayout body,overlay;
 private WirelessDiscovery discovery;private volatile WirelessAdbClient client;
 private volatile int generation;private boolean busy;private volatile boolean destroyed;private long verifyUntil;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 @Override public void onCreate(Bundle b){super.onCreate(b);simple=getIntent().getBooleanExtra("setup_flow",false);
  ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(SettingsUi.BACKGROUND);if(ScreenRoute.cover(this)){scroll.setFillViewport(true);getWindow().setNavigationBarColor(SettingsUi.BACKGROUND);getWindow().getDecorView().setSystemUiVisibility(getWindow().getDecorView().getSystemUiVisibility()&~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);int inset=ScreenRoute.cover(this)?16:24;body.setPadding(dp(inset),dp(inset),dp(inset),dp(ScreenRoute.cover(this)?24:32));body.setBackgroundColor(SettingsUi.BACKGROUND);scroll.addView(body);setContentView(scroll);
  label(body,simple?"准备连接":"连接控制服务",25);status=label(body,simple?"正在自动连接，请稍候。":"首次输入配对码，以后可直接连接。",16);
  if(simple){next=new Button(this);SettingsUi.button(next);LinearLayout.LayoutParams nextLayout=new LinearLayout.LayoutParams(-1,-2);nextLayout.bottomMargin=dp(8);body.addView(next,nextLayout);next("继续连接",this::connect);button(body,"连接帮助",()->SettingsUi.dialog(this).setTitle("连接帮助").setItems(new String[]{"首次连接 / 重新配对","打开无线调试","取消并返回"},(d,w)->{if(w==0)preparePair();else if(w==1)wirelessSettings();else {cancel();finish();}}).setNegativeButton("关闭",null).show());}
  else {button(body,"一键连接",this::connect);button(body,"首次配对 / 重新配对",this::preparePair);button(body,"无线调试设置",this::wirelessSettings);button(body,"检查控制授权",()->startActivity(new Intent(this,SetupWizardActivity.class)));button(body,"查看功能状态",()->RuntimeStatusActivity.open(this));button(body,"取消当前操作",this::cancel);button(body,"返回",this::finish);}
  if(getIntent().getBooleanExtra("pair_success",false)||getIntent().getBooleanExtra("connect_now",false)){getIntent().removeExtra("pair_success");getIntent().removeExtra("connect_now");main.post(this::connect);}
 }
 private void next(String label,Runnable action){phoneNext=action;phoneLabel=label;if(next!=null){next.setVisibility(View.VISIBLE);next.setText(label);next.setOnClickListener(v->action.run());publishPhone();}}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private TextView label(LinearLayout parent,String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextColor(SettingsUi.TEXT);t.setTextSize(size);t.setPadding(dp(8),dp(8),dp(8),dp(8));parent.addView(t);return t;}
 private void button(LinearLayout parent,String text,Runnable action){Button b=new Button(this);b.setText(text);SettingsUi.button(b);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);parent.addView(b,lp);b.setOnClickListener(v->action.run());}
 private void message(String s){status.setText(s);publishPhone();}
 private boolean openOnDisplay(Intent intent){
  try{if(ScreenRoute.display(this)==null)throw new IllegalStateException();ActivityOptions options=ActivityOptions.makeBasic();options.setLaunchDisplayId(ScreenRoute.display(this).getDisplayId());startActivity(intent,options.toBundle());return true;}
  catch(RuntimeException e){message("无法在当前屏幕打开设置，请保持副屏亮起后重试。");return false;}
 }
 private void wirelessSettings(){if(simple){awaitWirelessSettings=!WirelessPairingService.isConnected();next("继续连接",this::connect);}Intent intent=new Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS");if(intent.resolveActivity(getPackageManager())==null)intent=new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);openOnDisplay(intent);}
 private void pairingSettings(){Intent intent=new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME,new ComponentName(this,WirelessPairingService.class));if(!openOnDisplay(intent)){message("进入辅助功能 → 已安装的应用程序 → 悦伴副屏配对输入，开启并确认，然后返回。");openOnDisplay(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}}
 private void preparePair(){
  if(busy)return;if(simple)next("继续配对",this::preparePair);
  if(Build.VERSION.SDK_INT<30){message("此功能需要 Android 11 或更新版本。");return;}
  if(ScreenRoute.display(this)!=null&&ScreenRoute.display(this).getDisplayId()!=0){coverPair();return;}
  removeOverlay();stopDiscovery();generation++;
  overlay=new LinearLayout(this);overlay.setOrientation(LinearLayout.VERTICAL);overlay.setPadding(dp(8),dp(4),dp(8),dp(4));overlay.setBackgroundColor(SettingsUi.BACKGROUND);
  overlayStatus=label(overlay,"请将悦伴与系统设置分屏显示。在无线调试中点“输入配对码配对设备”，在这里输入六位码。",14);
  code=new EditText(this);code.setHint("六位配对码");code.setTextColor(SettingsUi.TEXT);code.setHintTextColor(SettingsUi.MUTED);code.setInputType(InputType.TYPE_CLASS_NUMBER);code.setSaveEnabled(false);code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});overlay.addView(code);
  port=new EditText(this);port.setHint("自动查找端口；必要时手动填端口");port.setTextColor(SettingsUi.TEXT);port.setHintTextColor(SettingsUi.MUTED);port.setTextSize(13);port.setInputType(InputType.TYPE_CLASS_NUMBER);port.setSaveEnabled(false);overlay.addView(port);
  button(overlay,"打开系统设置（分屏配对）",()->{
   Intent intent=new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
   try{startActivity(intent);}catch(RuntimeException e){message("请从最近任务将悦伴与系统设置分屏显示。");}
  });
  button(overlay,"配对并连接",this::pair);button(overlay,"取消配对",this::cancel);
  body.addView(overlay,2);
  message("首次配对：让系统配对码窗口保持打开。若系统未自动分屏，请在最近任务中将悦伴与设置分屏显示；以后无需此步骤。");
  startPairDiscovery();
 }
 private void coverPair(){
  if(!WirelessPairingService.isConnected()){
   if(simple){
    message("请在盒子的辅助功能页面开启“悦伴副屏配对输入”并确认，然后返回悦伴。");
    next("打开盒子辅助功能设置",()->{awaitPairPermission=true;pairingSettings();});
    return;
   }
   SettingsUi.dialog(this).setTitle("开启副屏配对输入")
    .setMessage("首次配对需要在系统页面旁显示数字键盘。请在辅助功能 → 已安装的应用程序中开启“悦伴副屏配对输入”，返回后再点首次配对。它不读取屏幕或配对码，配对完成后自动关闭；以后的一键连接无需此服务。")
    .setNegativeButton("取消",null).setPositiveButton("前往系统设置",(d,w)->pairingSettings()).show();return;
  }
  int display=ScreenRoute.display(this).getDisplayId();
  startService(new Intent(this,WirelessPairingService.class).setAction(WirelessPairingService.START).putExtra("display_id",display));
  message("请在盒子上开启无线调试，确认当前网络，选择“使用配对码配对设备”，再点“输入配对码”小按钮。请在三分钟内完成。");
  wirelessSettings();
 }
 @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);if(getIntent().getBooleanExtra("verify_pairing",false))intent.putExtra("verify_pairing",true);if(simple){intent.putExtra("setup_flow",true);PhoneWizardBridge.child(this,intent);}setIntent(intent);if(intent.getBooleanExtra("pair_success",false)||intent.getBooleanExtra("connect_now",false)){intent.removeExtra("pair_success");intent.removeExtra("connect_now");connect();}}
 private void startPairDiscovery(){
  final int ticket=generation;
  try{discovery=new WirelessDiscovery(this);discovery.start(true,p->main.post(()->{if(!destroyed&&ticket==generation&&port!=null&&!busy){port.setText(String.valueOf(p));message("已找到本机配对端口，请输入系统显示的六位配对码。");}}));}
  catch(RuntimeException e){message("请手动输入配对码窗口中冒号后的端口数字。");}
  main.postDelayed(()->{if(!destroyed&&ticket==generation&&!busy){stopDiscovery();message("请保持系统配对码窗口打开。若端口未自动填写，请输入该窗口中冒号后的端口数字。");}},120000);
 }
 static boolean validCode(String s){return s!=null&&s.matches("[0-9]{6}");}
 static int parsePort(String s){try{int p=Integer.parseInt(s);return p>0&&p<=65535?p:0;}catch(Exception e){return 0;}}
 private void pair(){
  if(busy||code==null)return;String secret=code.getText().toString();int p=parsePort(port.getText().toString());
  if(!validCode(secret)||p==0){message("请输入六位配对码和有效端口。配对码窗口需要保持打开。");return;}
  code.setText("");stopDiscovery();run(true,p,secret);
 }
 private void connect(){
  if(busy)return;if(next!=null)next.setVisibility(View.GONE);removeOverlay();stopDiscovery();final int ticket=++generation;busy=true;message("正在查找本机无线调试连接…");
  try{discovery=new WirelessDiscovery(this);discovery.start(false,p->main.post(()->{if(!destroyed&&ticket==generation&&busy){generation++;busy=false;stopDiscovery();run(false,p,null);}}));}
  catch(RuntimeException e){busy=false;message("请先打开无线调试，再回来继续。");next("打开连接设置",this::wirelessSettings);}
  main.postDelayed(()->{if(!destroyed&&ticket==generation&&busy){busy=false;stopDiscovery();message("请在盒子的开发者选项中打开“无线调试”。如果出现网络确认，请点允许，然后返回悦伴，连接会自动继续。");next("打开连接设置",this::wirelessSettings);}},12000);
 }
 private void run(boolean pairing,int p,String secret){
  if(!WORKING.compareAndSet(false,true)){message("上一项操作正在结束，请稍后重试。");next("重试连接",this::connect);return;}
  final boolean verifyPairing=getIntent().getBooleanExtra("verify_pairing",false);
  final int ticket=++generation;busy=true;message(pairing?"正在配对，请保持配对码窗口打开…":verifyPairing?"正在核对副屏无线配对…":"正在连接并启动控制服务…");
  worker.execute(()->{
   String error=null;
   try(WirelessAdbClient c=new WirelessAdbClient(getApplicationContext())){client=c;
    if(destroyed||ticket!=generation)throw new InterruptedException();
    if(pairing){if(!c.pair(p,secret))throw new java.io.IOException("Pair failed");}else if(verifyPairing)c.verifyLocalPairing(p);else c.connectAndStart(p);
   }catch(io.github.muntashirakon.adb.AdbPairingRequiredException e){
    if(verifyPairing&&!pairing){main.post(()->{if(!destroyed&&ticket==generation){busy=false;preparePair();}});return;}
    error="请先完成无线配对。";
   }catch(LinkageError e){error="此设备暂不支持配对组件，请返回使用 Shizuku 官方启动方式。";}catch(Exception e){error=pairing?"配对未完成：请重新打开系统配对码窗口，核对端口与新配对码。":"未能启动服务：请检查无线调试和 Shizuku 是否已安装；配对被系统移除时请重新配对。";}
   finally{client=null;WORKING.set(false);}
   final String failure=error;main.post(()->{if(destroyed||ticket!=generation)return;busy=false;
    if(failure!=null){message(simple?"连接没有完成。首次使用请完成一次配对，之后会自动连接。":failure);next("开始配对",this::preparePair);if(pairing&&port!=null){port.setText("");startPairDiscovery();}return;}
    if(pairing){removeOverlay();returnHere();message("配对成功，正在连接…");connect();}
    else if(verifyPairing){setResult(RESULT_OK);finish();}
    else{message("启动请求已完成，正在核对控制状态…");verifyUntil=SystemClock.elapsedRealtime()+20000;recoveryAttempts=0;nextRecoveryAt=0;recoveryPending=false;main.postDelayed(()->{if(!destroyed&&ticket==generation)recover();},1500);}
   });
  });
  main.postDelayed(()->{if(!destroyed&&ticket==generation&&busy){cancel();message("连接超时，请重试。");next("重试连接",this::connect);}},25000);
 }
 private void recover(){
  final int ticket=generation;long now=SystemClock.elapsedRealtime();
  if(destroyed||recoveryPending)return;
  if(now>=verifyUntil||recoveryAttempts>=3){verify(ticket);return;}
  if(now<nextRecoveryAt){main.postDelayed(()->{if(!destroyed&&ticket==generation)recover();},nextRecoveryAt-now);return;}
  recoveryPending=true;recoveryAttempts++;nextRecoveryAt=now+3000;
  RuntimeStatusClient.recover(this,(bootstrap,error)->{
   if(destroyed||ticket!=generation)return;recoveryPending=false;
   if(error!=null&&!error.isEmpty()){
    message("控制连接正在确认，稍后自动再检查…");
    main.postDelayed(()->verify(ticket),1200);return;
   }
   if(bootstrap!=null)try{if(ScreenRoute.display(this)==null)throw new IllegalStateException();ActivityOptions options=ActivityOptions.makeBasic().setLaunchDisplayId(ScreenRoute.display(this).getDisplayId());if(!hasWindowFocus())throw new IllegalStateException();if(Build.VERSION.SDK_INT>=34)options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);bootstrap.send(this,0,null,null,null,null,options.toBundle());}catch(Exception e){message("启动请求已完成，等待副屏恢复后再次检查控制组件…");}
   main.postDelayed(()->verify(ticket),1500);
  });
 }
 private void verify(int ticket){if(destroyed||ticket!=generation)return;
  RuntimeStatusClient.request(this,(snapshot,error)->{if(destroyed||ticket!=generation)return;
   if(snapshot!=null&&snapshot.reachable&&getIntent().getBooleanExtra("setup_flow",false)){finish();return;}
   if(snapshot!=null&&snapshot.reachable&&snapshot.authorized&&snapshot.ready&&snapshot.alive){message("控制服务已连接。副屏、遥控等实际操作可继续测试。");return;}
   if(SystemClock.elapsedRealtime()<verifyUntil){
    if((snapshot==null||!snapshot.reachable)&&recoveryAttempts<3){long delay=Math.max(0,nextRecoveryAt-SystemClock.elapsedRealtime());main.postDelayed(()->{if(!destroyed&&ticket==generation)recover();},delay);}
    else main.postDelayed(()->verify(ticket),1800);return;
   }
   if(simple){message("连接状态暂时未能确认，请重试。也可以返回设置首页重新检查。");next("重试连接",this::connect);return;}
   message(snapshot!=null&&snapshot.reachable?"Shizuku 已运行。控制授权或辅助功能尚未就绪，请点“检查控制授权”完成系统确认。":"尚未确认控制服务可用，请点“检查控制授权”查看 Shizuku 与组件状态。");
  });
 }
 private void returnHere(){startActivity(new Intent(this,WirelessConnectActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));}
 private void stopDiscovery(){if(discovery!=null){discovery.close();discovery=null;}}
 private void removeOverlay(){if(code!=null)code.setText("");if(overlay!=null&&overlay.getParent()==body)body.removeView(overlay);overlay=null;overlayStatus=null;code=null;port=null;}
 private void cancel(){WirelessPairingService.cancelActive();generation++;busy=false;stopDiscovery();removeOverlay();WirelessAdbClient active=client;if(active!=null)new Thread(()->{try{active.close();}catch(Exception ignored){}},"wireless-cancel").start();message("操作已取消；已保存的配对仍保留。");}
 @Override protected void onDestroy(){destroyed=true;cancel();main.removeCallbacksAndMessages(null);worker.shutdownNow();super.onDestroy();}
}
