package local.yueban.independent;

import android.app.Activity;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;

/** Explicit apply keeps remote navigation from changing system speed accidentally. */
public final class PointerSpeedActivity extends Activity {
 private PointerSpeedClient client;
 private EdgeProtectionKeeper edge; private EdgeProtectionKeeper.Observer edgeObserver;
 private TextView edgeState;private Button edgeToggle;
 private TextView current, selected, status;
 private SeekBar slider;
 private Button slower, faster, apply, reset, refresh;
 private boolean busy, dirty, applying;
 private int actual;
 @Override public void onCreate(Bundle state) {
  super.onCreate(state); getWindow().getDecorView().setSystemUiVisibility(5894);
  MonitorLayout.fitWindow(this); RemoteInput.install(getWindow());
  actual=Math.max(-7,Math.min(7,Settings.System.getInt(getContentResolver(),"pointer_speed",0)));
  ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);scroll.setBackgroundColor(SettingsUi.BACKGROUND);
  LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(16),dp(20),dp(20));scroll.addView(body);setContentView(scroll);
  button(body,"‹ 返回",()->finish());
  label(body,"飞鼠速度",26);
  label(body,"数值越大，移动越快。先选速度，再点应用。",14);
  current=label(body,"当前速度："+actual,18);
  selected=label(body,"",22);
  slider=new SeekBar(this);slider.setMax(14);slider.setProgress(actual+7);slider.setContentDescription("飞鼠速度，负七最慢，正七最快");body.addView(slider,new LinearLayout.LayoutParams(-1,dp(52)));
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int v,boolean user){dirty=v-7!=actual;update();}
   public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}
  });
  slower=button(body,"− 减慢一档",()->slider.setProgress(slider.getProgress()-1));
  faster=button(body,"＋ 加快一档",()->slider.setProgress(slider.getProgress()+1));
  apply=button(body,"应用速度",()->{applying=true;client.setSpeed(slider.getProgress()-7);});
  reset=button(body,"恢复系统默认（0）",()->{slider.setProgress(7);applying=true;client.setSpeed(0);});
  refresh=button(body,"重新读取当前速度",()->{dirty=false;client.refresh();});
  status=label(body,"",14);
  label(body,"影响飞鼠及其他鼠标，也适用于红果等应用。保存到手机系统，退出悦伴后仍有效。\n首次调整需启动 Shizuku 并授权悦伴。速度与下方的底边保护可分别设置。",14);
  label(body,"底边保护",22);
  label(body,"开启后，飞鼠停在底边内侧，减少误唤出系统栏。关闭后恢复原生移动。",14);
  edgeState=label(body,"正在检查…",14);
  edgeToggle=button(body,"开启底边保护",()->edge.setEnabled(!edge.enabled()));
  button(body,"刷新保护状态",()->edge.refresh());
  label(body,"开关会保存，退出悦伴后继续运行。重启后需恢复 Shizuku 运行和授权，悦伴连接后自动恢复。当前支持已适配的 XING WEI 飞鼠和 HDMI 主画面。",14);
  edge=EdgeProtectionKeeper.get(this);
  edgeObserver=(enabled,working,value)->{edgeToggle.setText(enabled?"关闭底边保护":"开启底边保护");edgeToggle.setEnabled(!working);edgeState.setText((enabled?"开关：已开启 · ":"开关：已关闭 · ")+EdgeProtectionKeeper.describe(value));};
  edge.observe(edgeObserver);edge.refresh();
  client=new PointerSpeedClient(this,new PointerSpeedClient.Listener(){
   public void onState(int value){actual=value;current.setText("当前速度："+value);if(applying||!dirty)slider.setProgress(value+7);dirty=slider.getProgress()-7!=actual;status.setText((applying?"已应用速度：":"已读取系统速度：")+value);applying=false;update();}
   public void onError(String message){applying=false;status.setText(message);update();}
   public void onBusy(boolean value){busy=value;if(value)status.setText("正在读取或应用…");update();}
   public void onPermissionWait(){status.setText("请在 Shizuku 弹窗中允许悦伴。副屏看不到弹窗时，请展开手机确认。");}
  });
  if(state!=null){slider.setProgress(state.getInt("selected",actual)+7);dirty=slider.getProgress()-7!=actual;}
  update();client.refresh();
 }
 private int dp(int v){return SettingsUi.dp(this,v);}
 private TextView label(LinearLayout body,String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(SettingsUi.TEXT);v.setPadding(0,dp(7),0,dp(7));body.addView(v);return v;}
 private Button button(LinearLayout body,String text,Runnable run){Button b=new Button(this);b.setText(text);b.setAllCaps(false);SettingsUi.button(b);b.setGravity(Gravity.CENTER);b.setOnClickListener(v->run.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(50));lp.topMargin=dp(8);body.addView(b,lp);return b;}
 private void update(){if(slider==null||apply==null)return;int v=slider.getProgress()-7;selected.setText("选择速度："+v+ (dirty?" · 尚未应用":""));slider.setEnabled(!busy);slower.setEnabled(!busy&&v>-7);faster.setEnabled(!busy&&v<7);apply.setEnabled(!busy);reset.setEnabled(!busy);refresh.setEnabled(!busy);}
 @Override protected void onSaveInstanceState(Bundle state){state.putInt("selected",slider.getProgress()-7);super.onSaveInstanceState(state);}
 @Override protected void onDestroy(){if(edge!=null&&edgeObserver!=null)edge.remove(edgeObserver);if(client!=null)client.close();super.onDestroy();}
}
