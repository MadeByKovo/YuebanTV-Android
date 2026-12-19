package local.yueban.independent;

import android.app.Activity;
import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.provider.Settings;
import android.view.View;
import android.widget.*;

/** One in-app entry; observation never starts external apps or changes permissions. */
public final class RuntimeStatusActivity extends Activity {
 interface Requester {void request(android.content.Context c,RuntimeStatusClient.Reply reply);}
 Requester requester=RuntimeStatusClient::request;
 private final Handler main=new Handler(Looper.getMainLooper());
 private int recoveryGeneration;
 private boolean visible,inFlight;private int generation;private long freshUntil;
 private TextView control,wireless,checked,recovery,swipe,audioResult;
 private long lastMediaAction=-1000;
 private long recoveryUntil,recoveryStarted;private boolean recoveryRequest,recoverySucceeded;
 interface Recoverer {void recover(Context c,RuntimeStatusClient.RecoveryReply reply);}
 Recoverer recoverer=RuntimeStatusClient::recover;
 private final Runnable poll=()->{if(visible)refresh();};
 static void open(Activity a){a.startActivity(new Intent(a,RuntimeStatusActivity.class));}
 @Override public void onCreate(Bundle state){super.onCreate(state);build();}
 @Override public void onResume(){super.onResume();visible=true;readInventory();refresh();if("overview".equals(page)&&getCurrentFocus()==null)guide.focusCard(featureId);}
 @Override public void onPause(){visible=false;generation++;recoveryGeneration++;if(recoveryRequest)recovery.setText("页面已离开，请重新检查连接状态");recoveryRequest=false;inFlight=false;main.removeCallbacksAndMessages(null);super.onPause();}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private LinearLayout body;
 private View advancedRoot,overviewRoot,detailRoot;
 private ComponentGuideView guide;private AdvancedComponentStatus.Snapshot inventory;private String featureId="control";
 private String page="overview",detailId="",detailParent="overview";
 private TextView overviewSummary,overviewTime,detailTitle,detailState,detailEvidence;
 private Button detailAction;
 private final java.util.Map<String,Button> rows=new java.util.LinkedHashMap<>();
 private RuntimeSnapshot lastSnapshot;private String lastError="";private boolean checking=true,installed212,controlSelected,controlWasRequired;
 private long lastCheckedWall;
 private RuntimeDiagnosis.Result diagnosis;
 private final java.util.List<View> navigation=new java.util.ArrayList<>();
 private TextView label(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextColor(color);v.setTextSize(size);v.setPadding(0,dp(8),0,dp(8));body.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;}
 private void button(String title,Runnable action){Button b=new Button(this);b.setText(title);SettingsUi.button(b);b.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);body.addView(b,lp);}

 private void buildAdvanced(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(SettingsUi.BACKGROUND);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(24),dp(20),dp(24),dp(32));scroll.addView(body);advancedRoot=scroll;
  label("高级诊断与原有恢复操作",26,SettingsUi.TEXT).setTypeface(null,Typeface.BOLD);
  label("技术性连接证据不代表实际功能通过。以下保留原有检查、恢复和媒体按键操作。",14,SettingsUi.MUTED);button("返回状态总览",this::showOverview);body.getChildAt(body.getChildCount()-1).setTag("status:advanced-back");
  label("本机与 U 盘影片",18,SettingsUi.TEXT);label("本地播放不依赖 Shizuku 或夸克后台。文件是否可读，仍取决于文件夹授权和存储设备连接。",15,SettingsUi.MUTED);
  label("音量与播放按键",18,SettingsUi.TEXT);label("直接使用系统媒体服务，不依赖 Shizuku 或后台脚本。播放／暂停发送给当前媒体会话，并非只控制悦伴。",15,SettingsUi.MUTED);
  audioResult=label("可在这里调节媒体音量；没有媒体会话时，播放／暂停可能无响应。",14,SettingsUi.MUTED);
  mediaButtons();
  label("推荐流原生翻条",18,SettingsUi.TEXT);swipe=label("正在读取应用遥控状态…",15,SettingsUi.MUTED);
  label("显示控制 · 仍需授权连接",18,SettingsUi.TEXT);control=label("正在读取控制状态…",16,0xFFD1E6F8);wireless=label("",14,SettingsUi.MUTED);checked=label("",12,SettingsUi.MUTED);
  recovery=label("连接中断时，可在这里重新连接，无需重装。",14,SettingsUi.MUTED);
  button("重新检查",this::refresh);button("恢复控制",this::recover);button("高级控制与授权",()->RecoveryEntry.open(this));
  button("检查翻条辅助功能",()->launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  button("副屏控制应用信息",()->RecoveryEntry.openAppSettings(this));button("返回悦伴",this::finish);
  label("详细检查结果",20,SettingsUi.TEXT);
  for(RuntimeDiagnosis.Item i:RuntimeDiagnosis.build(null,SystemClock.elapsedRealtime(),true,true,false,false,"").items){final String id=i.id;button(i.title,()->showDetail(id));Button b=(Button)body.getChildAt(body.getChildCount()-1);b.setTag("status:item:"+id);rows.put(id,b);}

 }
 private void launch(Intent i){try{startActivity(i);}catch(ActivityNotFoundException|SecurityException unavailable){Toast.makeText(this,"请在手机系统设置中打开辅助功能",Toast.LENGTH_LONG).show();}}
 private void mediaButtons(){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);body.addView(row,new LinearLayout.LayoutParams(-1,-2));
  String[] names={"音量减","播放／暂停","音量加"}, commands={"DOWN","PLAY","UP"};
  for(int i=0;i<names.length;i++){Button b=new Button(this);b.setText(names[i]);SettingsUi.button(b);b.setTextSize(14);b.setPadding(dp(8),dp(12),dp(8),dp(12));final String command=commands[i];b.setOnClickListener(v->mediaAction(command));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),dp(4),dp(2),dp(4));row.addView(b,lp);}
 }
 void mediaAction(String command){if(!visible)return;long now=SystemClock.elapsedRealtime();if(now-lastMediaAction<350)return;lastMediaAction=now;audioResult.setText(LocalMediaButtons.execute((android.media.AudioManager)getSystemService(AUDIO_SERVICE),command));}
 void recover(){
  if(recoveryRequest||SystemClock.elapsedRealtime()<recoveryUntil)return;
  final int recoveryTicket=recoveryGeneration;recoverySucceeded=false;recoveryRequest=true;recovery.setText("正在提交恢复请求…");
  java.lang.ref.WeakReference<RuntimeStatusActivity> owner=new java.lang.ref.WeakReference<>(this);
  recoverer.recover(getApplicationContext(),(bootstrap,error)->{
   RuntimeStatusActivity a=owner.get();if(a==null||a.isFinishing()||a.isDestroyed()||recoveryTicket!=a.recoveryGeneration)return;
   a.recoveryRequest=false;
   if(!a.visible){a.recovery.setText("页面已离开，请重新检查连接状态");return;}
   if(error!=null&&!error.isEmpty()){a.recovery.setText(error);return;}
   a.recoveryStarted=SystemClock.elapsedRealtime();a.recoveryUntil=a.recoveryStarted+30000;
   a.recovery.setText("正在重新连接，最长等待 30 秒…");
   if(bootstrap!=null)try{android.app.ActivityOptions options=android.app.ActivityOptions.makeBasic();if(Build.VERSION.SDK_INT>=34)options.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);a.startIntentSender(bootstrap.getIntentSender(),null,0,0,0,options.toBundle());}catch(IntentSender.SendIntentException|RuntimeException failed){a.recoveryUntil=0;a.recovery.setText("连接登记未能启动，请打开高级控制检查");}
   a.refresh();
  });
 }
 void refresh(){
  if(!visible||inFlight)return;main.removeCallbacks(poll);inFlight=true;final int ticket=++generation;
  // Never retain a stale green/healthy observation while a new request can hang.
  checking=true;renderDiagnosis();freshUntil=0;swipe.setText("正在读取应用遥控状态…");control.setText("正在读取控制状态…");wireless.setText("");checked.setText("检查中；恢复入口始终可用");
  java.lang.ref.WeakReference<RuntimeStatusActivity> owner=new java.lang.ref.WeakReference<>(this);
  requester.request(getApplicationContext(),(snapshot,error)->{RuntimeStatusActivity a=owner.get();if(a!=null)a.accept(ticket,snapshot,error);});
 }
 void accept(int ticket,RuntimeSnapshot snapshot,String error){
  if(!visible||ticket!=generation||isFinishing()||isDestroyed())return;inFlight=false;if(snapshot!=null&&snapshot.sampled<=SystemClock.elapsedRealtime()&&SystemClock.elapsedRealtime()-snapshot.sampled<=5000)controlWasRequired=snapshot.configured>0;lastSnapshot=snapshot;lastError=error;checking=false;lastCheckedWall=System.currentTimeMillis();renderDiagnosis();
  if(recoverySucceeded&&(snapshot==null||!snapshot.ready||!snapshot.alive||SystemClock.elapsedRealtime()-snapshot.sampled>5000)){recoverySucceeded=false;recovery.setText("连接状态已变化，请按当前检查结果处理；需要时可重新恢复。");}
  if(recoveryUntil>0){
   if(snapshot!=null&&snapshot.ready&&snapshot.alive&&snapshot.sampled>=recoveryStarted&&SystemClock.elapsedRealtime()-snapshot.sampled<=5000){recoveryUntil=0;recoverySucceeded=true;recovery.setText("控制连接已恢复，可以继续使用。实际操作仍以设备响应为准。");}
   else if(SystemClock.elapsedRealtime()>=recoveryUntil){recoveryUntil=0;recovery.setText("尚未恢复。若 Shizuku 未运行，请在高级控制中启动或授权后再试；无需重装悦伴。");}
  }
  if(snapshot!=null&&SystemClock.elapsedRealtime()>=snapshot.sampled&&SystemClock.elapsedRealtime()-snapshot.sampled<=5000){swipe.setText(snapshot.capabilities.swipeText());control.setText(snapshot.controlText());wireless.setText(snapshot.wirelessText());checked.setText("刚刚检查 · 页面可见时自动更新");freshUntil=snapshot.sampled+5000;
   main.postDelayed(()->{if(visible&&ticket==generation&&SystemClock.elapsedRealtime()>=freshUntil){swipe.setText("原生翻条状态需要重新确认");control.setText("状态需要重新确认");wireless.setText("");checked.setText("上一次检查已过期；恢复入口仍可用");renderDiagnosis();}},Math.max(1,freshUntil-SystemClock.elapsedRealtime()));
  }else{swipe.setText("原生翻条状态尚未确认；本页音量与播放按键仍可使用。");control.setText(error==null||error.isEmpty()?"控制状态暂不可用，请重新检查或恢复控制。":error);wireless.setText("");checked.setText("未确认连接状态；本地播放不受此检查影响");}
  main.postDelayed(poll,2000);
 }
 private void readInventory(){
  controlSelected=getSharedPreferences("advanced_center",0).getBoolean("control",false);
  inventory=AdvancedComponentStatus.inspect(this);
  AdvancedComponentStatus.ObservedPackage p=AdvancedComponentStatus.observe(this,AdvancedComponentStatus.CONTROL);
  installed212=p.known&&p.installed&&p.version==212;
 }
 private void build(){buildAdvanced();buildOverview();showOverview();if(getIntent().getBooleanExtra("diagnostics",false))showAdvanced();}
 private ScrollView canvas(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(SettingsUi.BACKGROUND);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(28),dp(18),dp(28),dp(32));scroll.addView(body);return scroll;}
 private Button nav(String text,String tag,Runnable action){
  Button b=new Button(this);b.setId(View.generateViewId());b.setTag(tag);b.setText(text);SettingsUi.button(b);
  b.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);body.addView(b,lp);navigation.add(b);return b;
 }
 private void linkNavigation(){for(int i=0;i<navigation.size();i++){View v=navigation.get(i);v.setNextFocusUpId(navigation.get(Math.max(0,i-1)).getId());v.setNextFocusDownId(navigation.get(Math.min(navigation.size()-1,i+1)).getId());}}
 private void buildOverview(){
  guide=new ComponentGuideView(this,"运行状态",ComponentGuide.build(inventory,null,true),id->{featureId=id;startActivity(new Intent(this,AdvancedCenterActivity.class).putExtra("section",id).putExtra("returnToCaller",true));},()->{readInventory();refresh();},this::showAdvanced,this::finish);
  overviewRoot=guide;overviewSummary=(TextView)guide.findViewWithTag("status:summary");overviewTime=(TextView)guide.findViewWithTag("status:time");
 }
 private void recoverFromOverview(){showAdvanced();recover();}
 private void showOverview(){page="overview";setContentView(overviewRoot);renderDiagnosis();guide.focusCard(featureId);}
 private void showAdvanced(){page="advanced";setContentView(advancedRoot);advancedRoot.findViewWithTag("status:advanced-back").requestFocus();}
 private RuntimeDiagnosis.Item item(String id){if(diagnosis!=null)for(RuntimeDiagnosis.Item i:diagnosis.items)if(i.id.equals(id))return i;return null;}
 private String stateLabel(RuntimeDiagnosis.State s){switch(s){case NORMAL:return "正常";case ERROR:return "异常";case AUTH_REQUIRED:return "待授权";case DISABLED:return "未启用";case CHECKING:return "检测中";default:return "未确认";}}
 private int stateColor(RuntimeDiagnosis.State s){switch(s){case NORMAL:return 0xFF93D9BB;case ERROR:return 0xFFFFA49A;case AUTH_REQUIRED:return 0xFFFFCF82;case DISABLED:return 0xFFB1BDCA;default:return 0xFFB4CEE7;}}
 private String time(){return lastCheckedWall==0?"尚未完成":new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(new java.util.Date(lastCheckedWall));}
 private String evidenceTime(RuntimeDiagnosis.Item i){long age=SystemClock.elapsedRealtime()-i.sampled;if(i.sampled<0||age<0)return "尚无有效取证时间";String t=new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(new java.util.Date(System.currentTimeMillis()-age));return t+(age>5000?"（已过期）":"");}
 private void renderDiagnosis(){
  if(overviewSummary==null)return;diagnosis=RuntimeDiagnosis.build(lastSnapshot,SystemClock.elapsedRealtime(),checking,true,controlSelected||controlWasRequired,installed212,lastError);
  ComponentGuide.Result summary = ComponentGuide.build(inventory,diagnosis,checking);
  String lastCheck = lastCheckedWall==0 ? "" : "上次检查 "+time();
  guide.update(summary,lastCheck);
  for(RuntimeDiagnosis.Item i:diagnosis.items){Button b=rows.get(i.id);if(b!=null){b.setText(getString(R.string.diagnosis_row,i.title,stateLabel(i.state),i.summary,i.source,evidenceTime(i)));b.setTextColor(stateColor(i.state));}}
  renderDetail();
 }
 private void showDetail(String id){
  detailId=id;detailParent=page;page="detail";navigation.clear();detailRoot=canvas();detailTitle=label("服务详情",25,SettingsUi.TEXT);detailTitle.setTypeface(null,Typeface.BOLD);detailState=label("",18,0xFFE3EEF9);detailState.setTag("status:detail-state");detailEvidence=label("",15,0xFFC5D7E7);detailEvidence.setTag("status:evidence");
  detailAction=nav("查看配置入口","status:repair",this::performDetailAction);nav("重新检查","status:detail-refresh",this::refresh);nav("高级诊断与原有操作","status:detail-advanced",this::showAdvanced);nav("返回检测详情","status:detail-back",this::returnDetail);linkNavigation();setContentView(detailRoot);renderDetail();detailRoot.findViewWithTag("status:detail-refresh").requestFocus();
 }
 private String actionLabel(String action){switch(action){case "accessibility":return "打开 Android 辅助功能设置";case "control":return "打开高级控制与授权";case "recovery":return "使用原有恢复控制";case "advanced":return "查看高级诊断";default:return "重新检查";}}
 private void renderDetail(){if(!"detail".equals(page)||detailTitle==null)return;RuntimeDiagnosis.Item i=item(detailId);if(i==null)return;detailTitle.setText(i.title);detailState.setText(getString(R.string.diagnosis_state,stateLabel(i.state),i.summary));detailState.setTextColor(stateColor(i.state));detailEvidence.setText(getString(R.string.diagnosis_evidence,i.passed,i.remaining,i.impact,i.source,evidenceTime(i)));detailAction.setText(actionLabel(i.action));}
 private void performDetailAction(){RuntimeDiagnosis.Item i=item(detailId);if(i==null)return;switch(i.action){case "accessibility":launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));break;case "control":RecoveryEntry.open(this);break;case "recovery":showAdvanced();recover();break;case "advanced":showAdvanced();break;default:refresh();}}
 private void returnDetail(){if("advanced".equals(detailParent)){showAdvanced();View row=rows.get(detailId);if(row!=null)row.requestFocus();}else showOverview();}
 @Override public void onBackPressed(){if("detail".equals(page)){returnDetail();return;}if(!"overview".equals(page)){showOverview();return;}super.onBackPressed();}

}
