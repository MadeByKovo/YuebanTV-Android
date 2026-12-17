package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Local preparation followed by Android's own consent UI, one missing component at a time. */
public final class OfflineComponentsActivity extends Activity {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private LinearLayout body;
 private boolean visible,busy,stopped;
 private String waiting="",notice="";
 @Override public void onCreate(Bundle state){super.onCreate(state);if(state!=null){waiting=state.getString("waiting","");notice=state.getString("notice","");stopped=state.getBoolean("stopped");}ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(16),dp(16),dp(24));body.setBackgroundColor(0xff101923);scroll.addView(body);setContentView(scroll);getWindow().setNavigationBarColor(0xff101923);render("正在检查本地组件…",false);}
 @Override protected void onResume(){
  super.onResume();visible=true;PhoneWizardBridge.attach(this);
  if(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && (!OfflineComponents.hasShizuku(this)
          || "permission".equals(waiting) || OfflineComponents.MANAGER_PACKAGE.equals(waiting))){
   checkManager();return;
  }
  if(stopped)render(notice,true);else advance();
 }
 @Override protected void onPause(){visible=false;PhoneWizardBridge.detach(this);super.onPause();}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);PhoneWizardBridge.focus(this,focused);}
 @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
 @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("waiting",waiting);state.putString("notice",notice);state.putBoolean("stopped",stopped);}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private void text(String value,int size){TextView view=new TextView(this);view.setText(value);view.setTextColor(0xffe5edf7);view.setTextSize(size);view.setPadding(0,dp(8),0,dp(8));body.addView(view);}
 private void button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(17);b.setAllCaps(false);b.setMinHeight(dp(52));body.addView(b,new LinearLayout.LayoutParams(-1,-2));b.setOnClickListener(v->action.run());}
 private void checkManager(){
  waiting=OfflineComponents.MANAGER_PACKAGE;
  if(OfflineComponents.hasShizuku(this)){setResult(RESULT_OK);finish();return;}
  PhoneWizardBridge.update(this,"install",OfflineComponents.MANAGER_GUIDANCE,"recheck","重新检测",this::checkManager);
  body.removeAllViews();text("准备使用悦伴",22);text(OfflineComponents.MANAGER_GUIDANCE,17);
  button("重新检测",this::checkManager);button("稍后设置",this::finish);licenseLink();
 }
 private void render(String message,boolean retry){Runnable resumeInstall=()->{stopped=false;waiting="";advance();};
  PhoneWizardBridge.update(this,"install",message,retry?"retry_install":null,retry?"继续安装":null,retry?resumeInstall:null);
  body.removeAllViews();text("准备使用悦伴",22);text(message,17);text(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS?"完成后会重新检查本地组件。":"组件已随悦伴内置，无需联网下载。安装完成后自动继续。",15);if(retry)button("继续安装",resumeInstall);button("稍后设置",this::finish);licenseLink();}
 private void licenseLink(){TextView license=new TextView(this);license.setText("组件与开源说明");license.setTextColor(0xffa9c4db);license.setTextSize(13);license.setPadding(0,dp(16),0,dp(8));license.setFocusable(true);body.addView(license);license.setOnClickListener(v->licenses());}
 private void stop(String message){stopped=true;notice=message;if(visible)render(message,true);}
 private void advance(){
  if(!visible||busy||stopped||isFinishing())return;
  if(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && !OfflineComponents.hasShizuku(this)){checkManager();return;}
  final OfflineComponents.Entry entry;
  try{entry=OfflineComponents.next(this);}catch(Exception e){stop("无法确认已有组件的版本或身份，已保留当前安装。请返回检查配套版本。");return;}
  if(entry==null){setResult(RESULT_OK);finish();return;}
  if(OfflineComponents.userManages(entry.release)){checkManager();return;}
  if(waiting.equals(entry.release.packageName)){stop(entry.label+"尚未安装。点继续安装可重新打开系统确认。");return;}
  if(("permission".equals(waiting)||"control-permission".equals(waiting))&&!AdvancedComponentInstaller.canRequestInstall(this)){stop("需要允许悦伴安装内置组件。点继续安装，在系统页面打开“允许来自此来源的应用”，再返回。");return;}
  waiting="";
  if(!AdvancedComponentInstaller.canRequestInstall(this)){
   render(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS?"请在盒子上允许悦伴安装副屏控制，然后返回。":"请在盒子上打开“允许来自此来源的应用”，然后按返回键。接下来盒子会依次提示安装副屏控制和 Shizuku。",false);
   waiting=BuildConfig.USER_MANAGED_THIRD_PARTY_APPS?"control-permission":"permission";open(AdvancedComponentInstaller.installationPermissionIntent(this),501);return;
  }
  busy=true;render("正在从本地准备"+entry.label+"…",false);Context app=getApplicationContext();
  worker.execute(()->{
   Intent intent=null;try{File file=OfflineComponents.prepare(app,entry);intent=AdvancedComponentInstaller.installIntent(app,entry.release,file);}catch(Exception ignored){}
   Intent prepared=intent;runOnUiThread(()->{if(isDestroyed())return;busy=false;if(!visible||isFinishing())return;if(prepared==null){stop("内置组件未通过校验或安装权限已关闭，请重试。");return;}waiting=entry.release.packageName;render("请在盒子的系统提示中点“安装”，安装"+entry.label+"，完成后会自动继续。",false);open(prepared,502);});
  });
 }
 private void open(Intent intent,int request){try{ActivityOptions options=ActivityOptions.makeBasic();options.setLaunchDisplayId(ScreenRoute.display(this)==null?0:ScreenRoute.display(this).getDisplayId());startActivityForResult(intent,request,options.toBundle());}catch(RuntimeException e){waiting="";stop("当前屏幕无法打开系统安装页面，请保持副屏点亮后重试。");}}
 private void licenses(){try{String[] files={"NOTICE.txt","Shizuku-LICENSE.txt"};StringBuilder value=new StringBuilder();for(String file:files)try(InputStream in=getAssets().open("offline-components/"+file);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1)out.write(b,0,n);value.append(out.toString(StandardCharsets.UTF_8.name())).append('\n');}RemoteInput.dialog(this).setTitle("组件与开源说明").setMessage(value.toString()).setPositiveButton("关闭",null).show();}catch(IOException e){if(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && OfflineComponents.MANAGER_PACKAGE.equals(waiting))Toast.makeText(this,"说明暂时无法读取，请重新打开页面。",Toast.LENGTH_LONG).show();else stop("说明暂时无法读取，请重新打开页面。");}}
}
