package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import java.util.LinkedHashMap;
import java.util.Map;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Dedicated screen keeps confirmation visible while the output dimensions change. */
public final class ScreenSettingsActivity extends PosterSettingsActivity implements DisplayManager.DisplayListener {
 private DisplayManager displays;
 private final Runnable refreshOutput=this::refreshScreens;
 private Map<Integer,String> renderedScreens;
 private LinearLayout rows;
 private ScrollView scroll;
 private SystemBarsSettings bars;
 private TextView barsValue;
 private String barsLabel="管理 ›";
 private static final String BARS=SystemBarsSettings.BARS;
 static void open(Activity activity){
  activity.startActivity(AmbientControlGlass.child(activity,new Intent(activity,ScreenSettingsActivity.class)));
 }
 private int ink(){return skin==null?SettingsUi.TEXT:skin.ink;}
 private int muted(){return skin==null?SettingsUi.MUTED:skin.muted;}
 private int accent(){return skin==null?SettingsUi.ACCENT:skin.ink;}
 // Read the saved scale through a configuration context. Updating Resources here
 // can overwrite the density of other activities that share the same resources.
 @Override protected void attachBaseContext(Context base){super.attachBaseContext(ScreenPreferences.wrap(base));}
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  displays=getSystemService(DisplayManager.class);
  build(state);
 }
 @Override protected void onStart(){
  super.onStart();
  if(displays!=null){
   displays.registerDisplayListener(this,null);
   refreshScreens();
  }
 }
 @Override protected void onStop(){
  if(displays!=null)displays.unregisterDisplayListener(this);
  getWindow().getDecorView().removeCallbacks(refreshOutput);
  super.onStop();
 }
 @Override public void onDisplayAdded(int id){scheduleRefresh();}
 @Override public void onDisplayChanged(int id){scheduleRefresh();}
 @Override public void onDisplayRemoved(int id){scheduleRefresh();}
 private void scheduleRefresh(){
  // Wait for the flags and modes belonging to the new connection.
  View decor=getWindow().getDecorView();
  decor.removeCallbacks(refreshOutput);
  decor.postDelayed(refreshOutput,120);
 }
 private void refreshScreens(){
  if(isFinishing()||isDestroyed())return;
  Map<Integer,String> current=screens();
  if(current.equals(renderedScreens))return;
  Bundle state=new Bundle();
  remember(state);
  if(current.isEmpty() && "调整镜像比例".equals(state.getString("screen-settings-focus")))
   state.putString("screen-settings-focus","画面边距");
  build(state,current);
 }
 private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
 private void build(Bundle state){build(state,screens());}
 private void build(Bundle state,Map<Integer,String> currentScreens){
  renderedScreens=currentScreens;
  getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN);MonitorLayout.fitWindow(this);
  scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setDefaultFocusHighlightEnabled(false);
  scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);if(skin==null)scroll.setBackgroundColor(SettingsUi.BACKGROUND);
  else scroll.setBackground(skin.panel(0,AmbientControlGlass.Layer.SETTINGS));
  rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);
  ResponsiveLayout window=ResponsiveLayout.from(this);
  int horizontal=dp(Math.max(12,window.horizontalInset));int vertical=dp(window.verticalInset);
  rows.setPadding(horizontal,vertical,horizontal,vertical);scroll.addView(rows,new ScrollView.LayoutParams(-1,-2));setContentView(scroll);
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
  Button back=new Button(this);back.setDefaultFocusHighlightEnabled(false);back.setText("‹ 返回");back.setTextColor(accent());back.setTextSize(15);back.setAllCaps(false);back.setBackgroundTintList(null);back.setBackground(SettingsUi.states(this));if(skin!=null)skin.control(back,AmbientControlGlass.buttonRadius(this));back.setTag("back");back.setMinHeight(dp(48));back.setOnClickListener(v->finish());header.addView(back,new LinearLayout.LayoutParams(-2,-2));
  TextView title=new TextView(this);title.setText("画面大小");title.setTextSize(25);title.setTextColor(ink());title.setPadding(dp(12),0,0,0);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));rows.addView(header);
  String summary=renderedScreens.isEmpty()?"尚未连接外接屏；仍可调整悦伴界面。":String.join("\n",renderedScreens.values());
  TextView description=text(summary,13);description.setTextColor(skin==null?0xFF98A6BB:skin.muted);
  section("悦伴界面");
  button("界面大小",ScreenPreferences.scale(this)+"%", "调整文字与按钮的大小",this::chooseScale);
  button("画面边距",ScreenPreferences.safeArea(this)+"%", "画面边缘被遮住时，可增加留白",this::chooseMargin);
  for(int id:renderedScreens.keySet()){
   Display display=displays.getDisplay(id);
   if(display==null)continue;
   section("外接屏幕镜像");
   button("调整镜像比例",display.getName(),"选择显示器支持的分辨率，同步调整手机镜像画布",()->MirrorSettings.choose(this,displays.getDisplay(id)));
  }
  section("手机系统栏");
  button(BARS,barsLabel,"适用于所有应用，断开外接屏后仍生效",this::inspectBars);
  section("检查与恢复");
  button("检查画面边缘与比例",()->startActivity(AmbientControlGlass.child(this,new Intent(this,ScreenCalibrationActivity.class))));
  button("恢复界面默认值","100% / 3%","恢复悦伴的界面大小与边距",()->{ScreenPreferences.prefs(this).edit().putInt("ui_scale",100).putInt("safe_area",3).commit();recreate();});
  TextView note=text("视频保持原始比例，可能保留黑边。其他应用的画面大小，请在对应应用中调整。",12);note.setTextColor(skin==null?0xFF98A6BB:skin.muted);
  if(state!=null){
   View target=rows.findViewWithTag(state.getString("screen-settings-focus",""));
   if(target!=null&&!scroll.isInTouchMode())target.requestFocus();
   ScrollView current=scroll;
   current.post(()->current.scrollTo(0,state.getInt("screen-settings-y")));
  }
 }
 private Map<Integer,String> screens(){
  Map<Integer,String> result=new LinkedHashMap<>();
  if(displays==null)return result;
  Display display=DisplayRoute.read(this).settings();
  if(display!=null && DeviceCapabilities.mirrorTarget(display)){
   Display.Mode mode=display.getMode();
   result.put(display.getDisplayId(),display.getName()+" · "+mode.getPhysicalWidth()+" × "+mode.getPhysicalHeight());
  }
  return result;
 }
 private TextView text(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextColor(ink());v.setTextSize(size);v.setPadding(0,dp(8),0,dp(8));rows.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;}
 private void section(String title){TextView label=text(title,13);label.setTextColor(muted());label.setPadding(dp(4),dp(18),0,dp(8));}
 private void button(String title,Runnable action){button(title,"›",null,action);}
 private void button(String title,String value,String subtitle,Runnable action){
  LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(16),dp(13),dp(16),dp(13));card.setMinimumHeight(dp(54));card.setFocusable(true);card.setClickable(true);
  card.setDefaultFocusHighlightEnabled(false);card.setBackground(SettingsUi.states(this));
  if(skin!=null)skin.control(card,AmbientControlGlass.buttonRadius(this));
  LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);TextView heading=new TextView(this);heading.setText(title);heading.setTextColor(ink());heading.setTextSize(17);copy.addView(heading);
  if(subtitle!=null){TextView detail=new TextView(this);detail.setText(subtitle);detail.setTextColor(muted());detail.setTextSize(12);detail.setPadding(0,dp(4),dp(8),0);copy.addView(detail);}
  card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));TextView trailing=new TextView(this);trailing.setText(value);trailing.setTextSize(15);trailing.setTextColor(accent());trailing.setPadding(dp(8),0,0,0);card.addView(trailing);
  if(BARS.equals(title))barsValue=trailing;
  card.setTag(title);card.setContentDescription(title+"，"+value+(subtitle==null?"":"，"+subtitle));card.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);rows.addView(card,lp);
 }
 private void choosePreset(String title,String[] labels,int[] values,int current,String key){
  int selected=-1;for(int i=0;i<values.length;i++)if(values[i]==current)selected=i;
  AlertDialog dialog=SettingsUi.quickDialog(this,true).setTitle(title).setSingleChoiceItems(labels,selected,(d,i)->{d.dismiss();if(values[i]!=current){ScreenPreferences.prefs(this).edit().putInt(key,values[i]).commit();recreate();}}).setNegativeButton("取消",null).create();dialog.show();
 }
 private void showBarsValue(String value){
  barsLabel=value;
  barsValue.setText(value);
  View card=rows.findViewWithTag(BARS);
  card.setContentDescription(BARS+"，"+value+"，适用于所有应用，断开外接屏后仍生效");
 }
 private void inspectBars(){
  if(bars==null)bars=new SystemBarsSettings(this,()->barsValue.isShown(),this::showBarsValue);
  bars.inspect();
 }
 @Override protected void onDestroy(){
  if(bars!=null)bars.close();
  super.onDestroy();
 }
 private void chooseScale(){choosePreset("界面大小",new String[]{"85% · 紧凑","100% · 标准","115% · 较大","130% · 大字"},new int[]{85,100,115,130},ScreenPreferences.scale(this),"ui_scale");}
 private void chooseMargin(){choosePreset("画面边距",new String[]{"0% · 不留边距","2% · 少量留白","3% · 标准","5% · 更宽边距","8% · 边缘裁切较多"},new int[]{0,2,3,5,8},ScreenPreferences.safeArea(this),"safe_area");}
 private void remember(Bundle state){
  View focused=getCurrentFocus();
  if(focused!=null && focused.getTag() instanceof String)state.putString("screen-settings-focus",(String)focused.getTag());
  if(scroll!=null)state.putInt("screen-settings-y",scroll.getScrollY());
 }
 @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);remember(state);}
 @Override public void onConfigurationChanged(Configuration c){Bundle state=new Bundle();remember(state);super.onConfigurationChanged(c);build(state);}
}
