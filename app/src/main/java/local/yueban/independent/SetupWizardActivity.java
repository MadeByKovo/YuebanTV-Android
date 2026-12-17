package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.provider.Settings;
import android.view.Display;
import android.widget.*;
import java.util.*;

/** Foreground setup guidance. System consent remains with the user. */
public final class SetupWizardActivity extends Activity {
 static final String[] SERVICES={"local.yueban.independent/local.yueban.independent.HomeRescueService","local.yueban.independent/local.yueban.independent.SplitControlService","local.coverpanel/local.coverpanel.CoverAccessibility","local.coverpanel/local.coverpanel.RecoveryAccessibility","local.coverpanel/local.coverpanel.WirelessRecoveryAccessibility"};
 static final String[] LABELS={"悦伴返回救援","悦伴分屏控制","副屏控制","悦伴应用遥控","开机自动恢复"};
 private final Handler main=new Handler(Looper.getMainLooper());
 private PermissionPromptMonitor permissionMonitor;private String permissionMoveError="";
 private boolean componentsChecked,componentsNeeded;private String componentError="";
 private static final int VERIFY_PAIRING=238;
 private boolean pairingVerified;
 private String phonePhase="",phoneActionId,phoneActionLabel;
 private Runnable phoneAction;

 private boolean started;private final Set<String> attempts=new HashSet<>();private String pollStep="",nextStep="",lastError="";
 private LinearLayout body;private TextView status;private boolean visible,checking;private int generation,displayId,authorizationChecks;private long pollingUntil;private RuntimeSnapshot snapshot;
 @Override public void onCreate(Bundle state){super.onCreate(state);if(state!=null){pairingVerified=state.getBoolean("pairingVerified");started=state.getBoolean("started");ArrayList<String> saved=state.getStringArrayList("attempts");if(saved!=null)attempts.addAll(saved);pollingUntil=state.getLong("pollingUntil");pollStep=state.getString("pollStep","");}else {started=getIntent().getBooleanExtra("start_setup",false);getIntent().removeExtra("start_setup");}displayId=ScreenRoute.display(this)==null?-1:ScreenRoute.display(this).getDisplayId();ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(SettingsUi.BACKGROUND);if(ScreenRoute.cover(this)){scroll.setFillViewport(true);getWindow().setNavigationBarColor(SettingsUi.BACKGROUND);getWindow().getDecorView().setSystemUiVisibility(getWindow().getDecorView().getSystemUiVisibility()&~android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(16),dp(16),dp(24));body.setBackgroundColor(SettingsUi.BACKGROUND);scroll.addView(body);setContentView(scroll);}
 @Override protected void onResume(){super.onResume();visible=true;PhoneWizardBridge.attach(this);consentRetry=null;if(permissionMonitor!=null){permissionMonitor.close();permissionMonitor=null;}if(started)refresh();else render(null);}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);PhoneWizardBridge.focus(this,focused);if(focused)advance();}
 @Override protected void onPause(){super.onPause();visible=false;PhoneWizardBridge.detach(this);generation++;checking=false;main.removeCallbacksAndMessages(null);}
 @Override protected void onDestroy(){pollingUntil=0;if(permissionMonitor!=null)permissionMonitor.close();main.removeCallbacksAndMessages(null);super.onDestroy();}
 private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
 private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(SettingsUi.TEXT);t.setPadding(0,dp(8),0,dp(8));body.addView(t);return t;}
 private void button(String value,Runnable action){Button b=new Button(this);b.setText(value);SettingsUi.button(b);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);body.addView(b,lp);b.setOnClickListener(v->action.run());}
 private void message(String value){if(status!=null){status.setText(value);publishWizard();}}
 private void publishWizard(){
  if(visible&&status!=null)PhoneWizardBridge.update(this,phonePhase,status.getText().toString(),phoneActionId,phoneActionLabel,phoneAction);
 }
 private void wizardAction(String actionId,String label,Runnable action){
  phoneActionId=actionId;phoneActionLabel=label;phoneAction=action;
  button(label,action);publishWizard();
 }
 private void resetPhoneAction(){
  phoneActionId=null;phoneActionLabel=null;phoneAction=null;
 }
 @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putBoolean("pairingVerified",pairingVerified);out.putBoolean("started",started);out.putStringArrayList("attempts",new ArrayList<>(attempts));out.putLong("pollingUntil",pollingUntil);out.putString("pollStep",pollStep);}
 private void begin(){started=true;refresh();}
 private void refresh(){if(!started||!visible||checking)return;componentsChecked=true;componentError="";try{componentsNeeded=OfflineComponents.next(this)!=null;if(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && !OfflineComponents.hasShizuku(this))componentError=OfflineComponents.MANAGER_GUIDANCE;}catch(Exception e){componentsNeeded=true;componentError="无法确认已有组件的版本或身份，请检查配套版本。";}if(componentsNeeded){pollingUntil=0;pollStep="";render(null);advance();return;}checking=true;int token=++generation;render(null);RuntimeStatusClient.request(this,(value,error)->{if(!visible||token!=generation)return;checking=false;snapshot=value;lastError=error==null?"":error;
   boolean reached=value!=null&&("bootstrap".equals(pollStep)?value.reachable:value.ready);
   if(pollingUntil!=0&&!reached&&SystemClock.elapsedRealtime()<pollingUntil){render(null);message("正在准备，请稍候…");main.postDelayed(this::refresh,1500);return;}
   pollingUntil=0;pollStep="";
   if(value!=null&&value.reachable&&!value.known){
    authorizationChecks++;
    if(authorizationChecks<5){render(null);main.postDelayed(this::refresh,1000);return;}
   }else authorizationChecks=0;
   render(error);advance();
  });}
 private int missing(){try{return firstMissing(enabled(),Settings.Secure.getInt(getContentResolver(),Settings.Secure.ACCESSIBILITY_ENABLED,0)==1);}catch(RuntimeException ignored){return -2;}}
 private String step(){if(componentsChecked&&componentsNeeded)return "components";if(snapshot==null)return "unknown";if(!snapshot.reachable)return attempts.contains("bootstrap")?"connect":"bootstrap";if(!snapshot.known)return authorizationChecks>=5?"authorize_unknown":"checking_authorization";if(!snapshot.authorized){if(displayId==1&&!pairingVerified)return "pair";return "authorize";}int missing=missing();if(missing==-2)return "unknown";if(missing>=0||!snapshot.automatic)return "accessibility";if(snapshot.ready&&snapshot.bound==SERVICES.length)return "done";return "initialize";}
 private void advance(){if(!started||!visible||checking||pollingUntil!=0)return;String current=step();if(current.equals("unknown")||current.equals("done")||current.equals("authorize_unknown")||current.equals("checking_authorization")||attempts.contains(current))return;int token=generation;main.post(()->{if(visible&&!checking&&generation==token&&hasWindowFocus()&&!attempts.contains(current)&&current.equals(step())){perform(current);}});}
 private void perform(String current){if(!visible||checking)return;attempts.add(current);resetPhoneAction();publishWizard();switch(current){case "components":open(PhoneWizardBridge.child(this,new Intent(this,OfflineComponentsActivity.class)));break;case "bootstrap":case "recover":case "after_initialize":pollStep=current.equals("bootstrap")?"bootstrap":"recover";recover();break;case "pair":open(PhoneWizardBridge.child(this,new Intent(this,WirelessConnectActivity.class)).putExtra("verify_pairing",true).putExtra("setup_flow",true).putExtra("connect_now",true));break;case "connect":open(PhoneWizardBridge.child(this,new Intent(this,WirelessConnectActivity.class)).putExtra("connect_now",true).putExtra("setup_flow",true));break;case "authorize":case "authorize_unknown":authorize();break;case "accessibility":control("local.coverpanel.SetupAccessibilityActivity",null);break;case "initialize":control("local.coverpanel.SetupRuntimeActivity",null);break;default:authorizationChecks=0;refresh();}}
 static int firstMissing(Set<String> enabled,boolean global){for(int i=0;i<SERVICES.length;i++)if(!global||!enabled.contains(SERVICES[i]))return i;return -1;}
 private Set<String> enabled(){String raw=Settings.Secure.getString(getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);Set<String> result=new HashSet<>();if(raw!=null)for(String part:raw.split(":")){ComponentName c=ComponentName.unflattenFromString(part);if(c!=null)result.add(c.flattenToString());}return result;}
 private void render(String error){
  body.removeAllViews();resetPhoneAction();
  nextStep=step();
  phonePhase=!started?"start":checking||pollingUntil!=0?"checking":nextStep;
  boolean completed=phonePhase.equals("done");
  text(completed?"设置已完成":"开始使用悦伴",ScreenRoute.cover(this)?22:25);status=text("",15);
  if(!started){message("自动准备返回、分屏、遥控和开机恢复功能。仅在系统需要确认时提示你允许。");wizardAction("start","开始设置",this::begin);return;}
  if(checking||pollingUntil!=0){message("正在准备，请稍候…");return;}
  if(completed){message("返回、分屏、遥控和开机恢复已准备好。");wizardAction("finish","完成",this::finish);return;}
  if(nextStep.equals("checking_authorization")){message("控制服务已连接，正在检查授权状态…");return;}
  if(nextStep.equals("authorize_unknown")){
   message("控制服务已连接，但仍未能确认授权状态。可以打开本机授权页检查，并在系统提示中决定是否允许。");
   wizardAction("authorize","打开本机授权页",()->perform("authorize_unknown"));
   button("重新检查",this::retryStatus);
   return;
  }
  String prompt;
  switch(nextStep){case "components":prompt=componentError.isEmpty()?"正在准备内置组件，请在系统提示中确认安装。无需联网下载。":componentError;break;case "authorize":prompt="请在盒子的 Shizuku 授权提示中选择“始终允许”，完成后会自动继续。";break;case "accessibility":prompt="请看盒子的辅助功能页面，按提示开启对应的悦伴服务并确认；返回悦伴后会自动检查并继续。";break;case "pair":prompt="请先在副屏完成本机无线配对，配好后会自动打开授权提示。";break;case "connect":prompt="首次使用需要连接一次。请按下一页提示完成，之后就能自动连接。";break;case "initialize":prompt="正在准备运行所需内容，完成后会自动继续。";break;case "unknown":prompt="暂时没能确认设置状态。请稍后点继续重试。";break;default:prompt="正在准备最后一步。如果没有继续，请点下方按钮重试。";}
  message(prompt);
  final String current=nextStep;
  if(current.equals("unknown"))wizardAction("retry","重新检查",this::retryStatus);
  else if(attempts.contains(current))wizardAction("continue","继续设置",()->perform(current));
  else return;
  TextView help=text("遇到问题？",13);SettingsUi.button(help);help.setFocusable(true);help.setOnClickListener(v->SettingsUi.dialog(this).setTitle("设置帮助").setMessage(lastError.isEmpty()?"可以重新检查，或打开详细状态排查。取消系统确认后，可返回点击继续设置。":lastError).setPositiveButton("重新检查",(d,w)->retryStatus()).setNeutralButton("详细状态",(d,w)->RuntimeStatusActivity.open(this)).setNegativeButton("关闭",null).show());
 }
 private void retryStatus(){authorizationChecks=0;refresh();}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==VERIFY_PAIRING)pairingVerified=result==RESULT_OK;
 }
 private ResultReceiver consentRetry;
 private void watchConsent(ResultReceiver feedback){
  permissionMoveError="";
  if(permissionMonitor!=null)permissionMonitor.close();
  permissionMonitor=new PermissionPromptMonitor(this);
  permissionMonitor.start(displayId,error->{
   permissionMoveError=error;
   if(feedback!=null)feedback.send(error.isEmpty()?RESULT_OK:RESULT_CANCELED,null);
   if(visible&&!error.isEmpty())message(error);
  });
 }
 private void authorize(){
  if(displayId==1){
   consentRetry=new ResultReceiver(main){
    @Override protected void onReceiveResult(int code,Bundle data){
     if(this!=consentRetry||isFinishing()||isDestroyed()||code!=1)return;
     watchConsent(data==null?null:data.getParcelable("feedback"));
    }
   };
   watchConsent(null);
  }
  if(!control("local.coverpanel.SetupPermissionActivity",null)&&permissionMonitor!=null){permissionMonitor.close();permissionMonitor=null;}
 }
 private void showStepFailure(String message){
  lastError=message;
  render(null);
  message(message);
 }
 private boolean control(String name,String extra){try{RuntimeStatusClient.verify(this);}catch(RuntimeException e){showStepFailure("副屏控制身份或接口未通过验证，请安装配套版本后重试。");return false;}Intent i=new Intent().setComponent(new ComponentName("local.coverpanel",name));if(extra!=null)i.putExtra(extra,true);if(name.equals("local.coverpanel.SetupPermissionActivity")&&consentRetry!=null)i.putExtra("retry_cover_consent",consentRetry);i.putExtra("page","recover");if(started)i.putExtra("setup_flow",true);if(i.resolveActivity(getPackageManager())==null){showStepFailure("当前控制组件缺少此设置入口，请先更新配套的副屏控制，再继续。");return false;}return open(i);}
 private boolean open(Intent intent){try{DisplayManager manager=getSystemService(DisplayManager.class);Display display=manager==null?null:manager.getDisplay(displayId);if(display==null||display.getState()==Display.STATE_OFF)throw new IllegalStateException();ActivityOptions options=ActivityOptions.makeBasic();options.setLaunchDisplayId(displayId);if(intent.getBooleanExtra("verify_pairing",false))startActivityForResult(intent,VERIFY_PAIRING,options.toBundle());else if(intent.getComponent()!=null&&(OfflineComponentsActivity.class.getName().equals(intent.getComponent().getClassName())||"local.coverpanel.SetupPermissionActivity".equals(intent.getComponent().getClassName())||"local.coverpanel.SetupAccessibilityActivity".equals(intent.getComponent().getClassName())||"local.coverpanel.SetupRuntimeActivity".equals(intent.getComponent().getClassName())))startActivityForResult(intent,237,options.toBundle());else {intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(intent,options.toBundle());}return true;}catch(RuntimeException e){showStepFailure("无法在当前屏幕打开此页面，请保持副屏亮起后重试。未切换到主屏。");return false;}}
 private void recover(){if(checking)return;checking=true;int token=++generation;render(null);RuntimeStatusClient.recover(this,(bootstrap,error)->{if(!visible||token!=generation)return;checking=false;if(error!=null&&!error.isEmpty()){lastError=error;pollingUntil=0;render(null);advance();return;}pollingUntil=SystemClock.elapsedRealtime()+("bootstrap".equals(pollStep)?5000:20000);
   if(bootstrap!=null){try{ActivityOptions options=ActivityOptions.makeBasic();options.setLaunchDisplayId(displayId);if(!hasWindowFocus())throw new IllegalStateException();if(Build.VERSION.SDK_INT>=34)options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);bootstrap.send(this,0,null,null,null,null,options.toBundle());}catch(Exception e){lastError="当前屏幕未能打开准备页面。请保持副屏亮起后继续。";pollingUntil=0;render(null);advance();return;}}
   main.postDelayed(this::refresh,1000);
  });}
}
