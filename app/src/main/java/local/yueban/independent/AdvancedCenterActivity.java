package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** Optional, foreground-only configuration hub. Selection never starts or configures a component. */
public final class AdvancedCenterActivity extends Activity {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final List<View> navigation=new ArrayList<>();
 private LinearLayout body;
 private String section="", message="";
 private AdvancedComponentStatus.Snapshot snapshot;
 private boolean busy,visible;
 private int generation;
 private ComponentGuideView guide;private boolean technical;
 private File verified;
 private AdvancedComponentCatalog.Release release;
 @Override public void onCreate(Bundle state){super.onCreate(state);section=state==null?getIntent().getStringExtra("section"):state.getString("section");if(section==null||!Arrays.asList("","control","quark","games").contains(section))section="";render();}
 @Override public void onResume(){super.onResume();visible=true;refresh();}
 @Override public void onPause(){visible=false;super.onPause();}
 @Override public void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("section",section);}
 @Override public void onDestroy(){generation++;worker.shutdownNow();super.onDestroy();}
 @Override public void onBackPressed(){if(technical){technical=false;render();}else if(!section.isEmpty()){if(getIntent().getBooleanExtra("returnToCaller",false)){finish();return;}section="";render();}else super.onBackPressed();}
 private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}

 private TextView text(String value,int size,int color){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(6),0,dp(6));body.addView(v);return v;}
 private Button button(String title,Runnable action){Button v=new Button(this);v.setText(title);SettingsUi.button(v);v.setOnClickListener(w->action.run());v.setId(View.generateViewId());navigation.add(v);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);body.addView(v,lp);return v;}
 private void render(){
  if(section.isEmpty()&&snapshot!=null){
   ComponentGuide.Result summary=ComponentGuide.build(snapshot,null,busy);
   if(guide==null)guide=new ComponentGuideView(this,"高级功能中心",summary,this::openSection,this::refresh,()->launch(new Intent(this,RuntimeStatusActivity.class).putExtra("diagnostics",true)),this::finish);
   boolean switching=guide.getParent()==null;setContentView(guide);guide.update(summary,"");if(switching)guide.focusCard("control");return;
  }
  String oldFocus=getCurrentFocus() instanceof TextView?((TextView)getCurrentFocus()).getText().toString():"";
  navigation.clear();ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(SettingsUi.BACKGROUND);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(28),dp(20),dp(28),dp(28));scroll.addView(body);setContentView(scroll);
  text(section.isEmpty()?"高级功能中心":title(),26,SettingsUi.TEXT).setTypeface(null,Typeface.BOLD);
  text("按提示完成设置，返回后自动检查",14,SettingsUi.MUTED);
  if(!message.isEmpty())text(message,15,0xFFFFD58A);
  if(snapshot==null){text("正在检查本机组件…",17,0xFFD0E2F0);}
  else if(section.isEmpty()){
   text("只选择你需要的能力。选择不会自动安装、启动服务或更改权限。",14,SettingsUi.MUTED);
   card("control",snapshot.control);card("quark",snapshot.quark);card("games",snapshot.emulators);
  }else if(!technical)simpleSection();
  else if(section.equals("control"))control();
  else if(section.equals("quark")){
   item(snapshot.quark);
   text("保留已有夸克 TV 与 Termux / Node 后端。官方播放器与旧后端是不同路径，本中心不迁移账号、不自动搭建后台。",15,SettingsUi.MUTED);
   button("查看夸克 TV 应用信息",()->appSettings("com.quark.yun.tv"));
  }else if(section.equals("games")){
   item(snapshot.emulators);
   for(int n=0;n<snapshot.emulatorDetails.size();n++){
    AdvancedComponentStatus.Item app=snapshot.emulatorDetails.get(n);
    item(app);
    if(GameSection.EDEN.equals(app.packageName)&&app.canOpen)button("打开 Eden",()->openInstalled(app.packageName));
    if(app.installed)button(app.label+" · 应用信息",()->appSettings(app.packageName));
   }

  }
  button(busy?"检查或下载进行中…":"重新检查",this::refresh).setEnabled(!busy);
  button(getIntent().getBooleanExtra("returnToCaller",false)?"返回状态页":section.isEmpty()?"返回设置":"返回功能中心",()->{if(section.isEmpty()||getIntent().getBooleanExtra("returnToCaller",false))finish();else openSection("");});
  for(int n=0;n<navigation.size();n++){View v=navigation.get(n);v.setNextFocusUpId(navigation.get(Math.max(0,n-1)).getId());v.setNextFocusDownId(navigation.get(Math.min(navigation.size()-1,n+1)).getId());}
  boolean restored=false;for(View v:navigation)if(v instanceof TextView&&oldFocus.equals(((TextView)v).getText().toString())&&v.isEnabled()){v.requestFocus();restored=true;break;}if(!restored&&!navigation.isEmpty())navigation.get(0).requestFocus();
 }
 private void simpleSection(){
  ComponentGuide.Card card=null;for(ComponentGuide.Card c:ComponentGuide.build(snapshot,null,busy).cards)if(c.id.equals(section))card=c;
  if(card!=null){text(card.status,22,0xFFDDECF8);text(card.description,16,SettingsUi.MUTED);}
  if(section.equals("control")){
   text("自动检查连接、授权和辅助服务，只处理尚未完成的项目。系统需要你确认时，会显示具体操作；返回后继续检查。",16,SettingsUi.MUTED);
   button("开始设置 / 一键检查",()->launch(new Intent(this,SetupWizardActivity.class)));
  }else if(section.equals("quark")){
   if(snapshot.quark.canOpen)button("打开夸克",()->openInstalled(AdvancedComponentStatus.QUARK));
   else text("请自行获取并安装兼容版本，然后重新检查。",15,SettingsUi.MUTED);
  }else{

   for(int n=0;n<snapshot.emulatorDetails.size();n++){
    AdvancedComponentStatus.Item app=snapshot.emulatorDetails.get(n);
    if(GameSection.EDEN.equals(app.packageName)&&app.canOpen){button("打开 Eden",()->openInstalled(app.packageName));continue;}
    if(app.canOpen)button(app.label+" · 打开",()->openInstalled(app.packageName));
    else text(app.label+" · 未识别到可打开的入口",15,SettingsUi.MUTED);
   }
  }
  button("查看检测详情",()->{technical=true;render();});
 }
 private void openInstalled(String name){try{Intent i=getPackageManager().getLaunchIntentForPackage(name);if(i==null)i=getPackageManager().getLeanbackLaunchIntentForPackage(name);if(i!=null)launch(i);else appSettings(name);}catch(RuntimeException e){message="暂时无法打开，请在系统应用列表中检查。";render();}}
 private String title(){switch(section){case "control":return "副屏与遥控";case "quark":return "夸克网盘";default:return "游戏模拟器";}}
 private void card(String key,AdvancedComponentStatus.Item item){
  CheckBox selected=new CheckBox(this);selected.setText("选用 "+item.label);selected.setTextColor(SettingsUi.TEXT);selected.setTextSize(17);selected.setChecked(getSharedPreferences("advanced_center",0).getBoolean(key,false));selected.setOnCheckedChangeListener((v,on)->getSharedPreferences("advanced_center",0).edit().putBoolean(key,on).apply());selected.setId(View.generateViewId());navigation.add(selected);body.addView(selected);
  button(item.label+" · "+item.state.label,()->openSection(key));
 }
 private void item(AdvancedComponentStatus.Item item){text(item.label+" · "+item.state.label,19,0xFFDDECF8);text(item.detail,15,SettingsUi.MUTED);if(item.installed)text("检测版本："+item.version+"\n包名："+item.packageName,13,0xFF95AEC4);}
 private void openSection(String next){section=next;technical=false;message="";render();}
 private void control(){
  item(snapshot.control);
  text("1  检查安装与兼容性",18,0xFFDDECF8);
  text(snapshot.control.installed?"已检测到现有组件，保持安装与数据。仅当可信清单批准当前版本关系时才提供更新。":BuildConfig.USER_MANAGED_THIRD_PARTY_APPS?"请检查副屏控制的安装状态。":"副屏控制已内置，安装前自动校验，无需联网下载。",14,SettingsUi.MUTED);
  if(snapshot.control.installed&&!snapshot.control.signer.isEmpty())text("签名 SHA-256："+snapshot.control.signer,12,0xFF95AEC4);
  downloadControls();
  text("2  确认系统授权",18,0xFFDDECF8);text("辅助功能、无线调试配对与特殊权限均需你在系统或组件内确认，悦伴不会自动开启。",14,SettingsUi.MUTED);
  if(snapshot.control.trusted){button("打开 Android 辅助功能设置",()->launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));button("查看控制 App 系统信息",()->appSettings("local.coverpanel"));}
  text("3  在现有控制 App 中检查连接",18,0xFFDDECF8);
  button("打开控制配置",this::openControl).setEnabled(snapshot.control.canOpen);
  text("初次设置会自动检查兼容组件的实时状态；无法读取时保留具体原因，不显示配置成功。",14,SettingsUi.MUTED);
 }
 private void downloadControls(){
  button(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS?"安装内置副屏控制（离线）":"安装内置配套组件（离线）",()->launch(new Intent(this,OfflineComponentsActivity.class)));
  try{
   AdvancedComponentCatalog catalog=AdvancedComponentCatalog.load(this);
   PackageInfo installed=null;try{installed=getPackageManager().getPackageInfo(catalog.packageName,PackageManager.GET_SIGNING_CERTIFICATES);}catch(PackageManager.NameNotFoundException absent){}
   if(!AdvancedComponentCatalog.PACKAGE.equals(catalog.packageName))text("隔离安装实验 · 测试组件 "+catalog.packageName+" · 实际版本："+(installed==null?"未安装":(android.os.Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode)),14,0xFFFFD58A);
   release=catalog.availableFor(installed);
   if(release==null){text("已内置配套组件，可离线安装；已有组件通过身份与版本检查后会自动跳过。",14,0xFFFFD58A);return;}
   final AdvancedComponentCatalog.Release selected=release;
   try{AdvancedComponentInstaller.checkInstalled(this,selected);}catch(Exception denied){text("安装被拒绝：现有组件身份或版本关系未通过校验。",14,0xFFFFD58A);return;}
   text("清单允许安装版本 "+selected.version+"。先校验文件，再由 Android 显示安装确认。",14,SettingsUi.MUTED);
   button("下载并校验兼容组件",()->download(selected)).setEnabled(!busy);
   if(verified!=null){
    text("文件已校验。安装前还会重新检查签名、摘要与版本。",14,0xFF8ED7C3);
    if(!declaresInstallPermission())text("此候选未声明安装权限，不能从悦伴请求安装。安装验证仅在独立实验变体中开放。",14,0xFFFFD58A);
    else if(!AdvancedComponentInstaller.canRequestInstall(this))button("由我前往系统允许安装",()->launch(AdvancedComponentInstaller.installationPermissionIntent(this)));
    else button("打开系统安装确认",()->install(selected));
   }
  }catch(Exception invalid){text("可信组件清单不可用；未提供安装操作，其他功能不受影响。",14,0xFFFFD58A);}
 }
 private boolean declaresInstallPermission(){try{String[] permissions=getPackageManager().getPackageInfo(getPackageName(),PackageManager.GET_PERMISSIONS).requestedPermissions;return permissions!=null&&Arrays.asList(permissions).contains("android.permission.REQUEST_INSTALL_PACKAGES");}catch(Exception e){return false;}}
 private void download(AdvancedComponentCatalog.Release selected){if(busy)return;busy=true;message="正在下载并校验；可返回使用原有功能。";render();final int ticket=++generation;Context app=getApplicationContext();
  Runnable downloadPackage = () -> {File result=null;String status;try{result=AdvancedComponentInstaller.download(app,selected);status="下载与校验完成，尚未安装。";}catch(Exception e){status="下载或校验未完成，原有功能与数据不受影响。请重新检查后重试。";}File done=result;String note=status;runOnUiThread(()->{if(isDestroyed()||ticket!=generation)return;busy=false;verified=done;message=note;if(visible)render();});};
  worker.execute(downloadPackage);}
 private void install(AdvancedComponentCatalog.Release selected){
  if(busy||verified==null)return;busy=true;message="正在重新校验安装包…";render();File candidate=verified;Context app=getApplicationContext();final int ticket=++generation;
  Runnable prepareInstall = () -> {Intent intent=null;try{intent=AdvancedComponentInstaller.installIntent(app,selected,candidate);}catch(Exception ignored){}Intent checked=intent;
   runOnUiThread(()->{if(isDestroyed()||ticket!=generation)return;busy=false;if(!visible){message="已离开安装页面，请返回后重新确认安装。";return;}if(checked==null){message="安装请求未通过校验或授权，当前组件未改变。";render();return;}
    try{startActivityForResult(checked,1401);message="已交给 Android 安装确认；完成或取消后将重新检测实际版本。";}catch(ActivityNotFoundException|SecurityException e){message="系统安装入口不可用，当前组件未改变。";render();}
   });
  };
  worker.execute(prepareInstall);
 }
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==1401){verified=null;message="已返回悦伴；以重新检测到的包版本为准，不以安装窗口结果推断成功。";refresh();}}
 private void refresh(){if(busy||isDestroyed())return;busy=true;final int ticket=++generation;Context app=getApplicationContext();
  Runnable inspectStatus = () -> {AdvancedComponentStatus.Snapshot next=null;try{next=AdvancedComponentStatus.inspect(app);}catch(RuntimeException ignored){}AdvancedComponentStatus.Snapshot value=next;runOnUiThread(()->{if(isDestroyed()||ticket!=generation)return;busy=false;snapshot=value;if(value==null)message="状态读取失败，请稍后重新检查。未执行安装或配置。";if(visible)render();});};
  worker.execute(inspectStatus);}
 private void openControl(){AdvancedComponentStatus.Item current=AdvancedComponentStatus.inspect(this).control;if(!current.canOpen){message="控制身份或兼容性检查未通过，未打开组件。";refresh();return;}launch(new Intent().setComponent(new ComponentName("local.coverpanel","local.coverpanel.ControlCenterActivity")));}
 private void appSettings(String pkg){launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));}
 private void launch(Intent intent){try{startActivity(intent);}catch(ActivityNotFoundException|SecurityException e){message="系统未提供此入口，请在系统设置或可信官网手动查看。";render();}}
}
