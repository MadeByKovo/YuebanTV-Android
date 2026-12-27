package local.yueban.independent;
import java.util.ArrayList;

import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Exercises the real settings page, not a second model of its navigation. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi",shadows={PosterHubTest.WindowFocusShadow.class,VisiblePosterDesktop.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class PosterHubTest {
 @Implements(Activity.class)
 public static class WindowFocusShadow extends org.robolectric.shadows.ShadowActivity {
  @RealObject private Activity activity;
  @Implementation protected View getCurrentFocus(){return activity.getWindow().getDecorView().findFocus();}
 }
 private ActivityController<HomeActivity> controller;
 private HomeActivity activity;
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 private Object panelField(String name)throws Exception{Field f=SettingsPanel.class.getDeclaredField(name);f.setAccessible(true);return f.get(field("settingsPanel"));}
 private void call(String name,Class<?>[] types,Object...args)throws Exception{Method m=HomeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(activity,args);}
 private void settle()throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ((ExecutorService)field("worker")).submit(()->{}).get(5,TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  View decor=activity.getWindow().getDecorView();int w=activity.getResources().getConfiguration().screenWidthDp,h=activity.getResources().getConfiguration().screenHeightDp;
  decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 private View tag(String tag){return activity.getWindow().getDecorView().findViewWithTag(tag);}
 private void focus(String tag){assertNotNull(tag(tag));assertTrue(tag(tag).requestFocusFromTouch());assertEquals(tag,focused());}
 private String focused(){assertNotNull(activity.getCurrentFocus());return String.valueOf(activity.getCurrentFocus().getTag());}
 private void key(int code)throws Exception{activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));settle();}
 private void category(int i)throws Exception{focus("settings:category:"+i);settle();}
 @Before public void start()throws Exception{
  // Robolectric replaces the Application between methods but leaves the host singleton cached.
  Field instance=PhoneRemoteHost.class.getDeclaredField("instance");
  instance.setAccessible(true);instance.set(null,null);
  AppleTvStyle.select(RuntimeEnvironment.getApplication(),true);
  controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
  activity=controller.get();new HomeStore(activity).reduceMotion(true);settle();
 }
 @After public void close(){controller.pause().stop().destroy();}
 void go(String id)throws Exception{call("go",new Class[]{String.class},id);settle();}
 void shot(String id,int w,int h)throws Exception{
  android.graphics.Bitmap b=AmbientFoundationTest.draw((View)field("root"),w,h);
  try{AmbientFoundationTest.capture(b,id);}finally{b.recycle();}
 }
 @Test public void directEntry()throws Exception{
  String origin=(String)field("page");go("settings");
  assertNull(tag("settings:quick:all"));assertEquals("settings:category:0",focused());
  key(22);key(20);assertEquals("setting:navigation",focused());shot("01-Desktop",1920,1080);
  activity.onBackPressed();settle();assertEquals("settings:category:0",focused());
  activity.onBackPressed();settle();assertEquals(origin,field("page"));
 }
 @Test public void directory()throws Exception{
  go("settings_all");assertEquals("settings",field("page"));assertNotNull(field("settingsHub"));
  int total=0,added=0;
  for(int i=0;i<8;i++){
   category(i);key(22);assertTrue(focused(),focused().startsWith("setting:"));
   if(i==2||i==4||i==7)shot("Group-"+i,1920,1080);
   for(String line:PosterSettingsHub.ROWS[i]){
    String id=line.split("~")[0];
    if(id.equals("feature-management")){assertEquals(6,i);added++;}else total++;
    if(id.equals("mirror")&&DeviceCapabilities.presentationDisplay(activity)==null)continue;
    assertNotNull(id,tag("setting:"+id));
   }
   key(21);assertEquals("settings:category:"+i,focused());
  }
  assertEquals(36,total);assertEquals(1,added);
 }
 @Test public void nestedReturn()throws Exception{
  go("settings");key(22);key(20);key(20);key(20);assertEquals("setting:apps",focused());
  key(23);assertEquals("manage",field("page"));activity.onBackPressed();settle();
  assertEquals("setting:apps",focused());assertNull(tag("settings:quick:all"));
 }
 @Test @Config(qualifiers="w390dp-h800dp-port-mdpi") public void handset()throws Exception{
  go("settings");shot("Phone",390,800);key(20);key(20);key(22);
  assertEquals("setting:scale",focused());assertNull(tag("setting:mirror"));
  shot("PhoneDisplay",390,800);activity.onBackPressed();settle();assertEquals("settings:category:2",focused());
 }

 @Test public void displayDisconnect()throws Exception{
  int id=PhoneBasicSettingsTest.addPresentation(2);
  android.view.Display display=activity.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
  Shadows.shadowOf(display).setFlags(android.view.Display.FLAG_PRESENTATION);
  Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
  assertNotNull("Android presentation fixture",DeviceCapabilities.presentationDisplay(activity));
  settle();
  try {
   go("settings");category(2);key(22);
   assertNotNull(tag("setting:mirror"));focus("setting:mirror");settle();
   shot("DisplayConnected",1920,1080);
  } finally {org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
  activity.onDisplayRemoved(id);Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);settle();
  assertNull(tag("setting:mirror"));assertEquals("setting:direction",focused());shot("DisplayRemoved",1920,1080);
 }
 @Test public void oldRouteHasNoIntermediateLayer()throws Exception{
  String origin=(String)field("page");
  go("settings");go("settings_all");activity.onBackPressed();settle();assertEquals(origin,field("page"));
 }
 @Test public void quickSettingsAndAppearanceRemainSeparate()throws Exception{
  call("showQuickPanel",new Class[]{});settle();
  android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  ArrayList<View> found=new ArrayList<>();
  dialog.getWindow().getDecorView().findViewsWithText(found,"首页外观",View.FIND_VIEWS_WITH_TEXT);
  assertEquals(1,found.size());found.clear();
  dialog.getWindow().getDecorView().findViewsWithText(found,"悦伴设置",View.FIND_VIEWS_WITH_TEXT);
  assertEquals(1,found.size());found.get(0).performClick();settle();
  assertNotNull(field("settingsHub"));assertNull(tag("settings:quick:all"));
 }

 @Test public void globalBarsFromQuickSettings()throws Exception{
  call("showQuickPanel",new Class[]{});settle();
  android.app.Dialog quick=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  ArrayList<View> found=new ArrayList<>();
  quick.getWindow().getDecorView().findViewsWithText(found,"悦伴设置",View.FIND_VIEWS_WITH_TEXT);
  assertEquals(1,found.size());found.get(0).performClick();settle();
  category(2);key(22);
  assertNull(tag("setting:mirror"));
  key(20);key(20);key(20);
  assertEquals("setting:system-bars",focused());
  assertEquals("管理",badge("system-bars"));
  key(23);
  assertEquals("无线调试配对",popup().getButton(-3).getText().toString());
  popup().getButton(-2).performClick();settle();
  assertEquals("setting:system-bars",focused());
  assertTrue(activity.getSharedPreferences("global_system_bars",0).getAll().isEmpty());
  assertTrue(java.util.Arrays.stream(PosterSettingsHub.materialRows()[2]).anyMatch(row->row.startsWith("system-bars~")));
 }
 @Test public void explicitEntryAlwaysStartsAtFirstRow()throws Exception{
  go("settings");
  for(int i=0;i<8;i++){
   category(i);key(22);String first=focused();assertTrue(first.startsWith("setting:"));
   key(20);key(21);key(22);assertEquals(first,focused());
   key(20);key(21);key(23);assertEquals(first,focused());
   key(21);
  }
 }
 @Test public void paletteFollowsSelectionAndKeepsFocus()throws Exception{
  go("settings");category(1);key(22);key(20);
  java.util.Set<Integer> backgrounds=new java.util.HashSet<>();
  for(int i=1;i<=4;i++){
   AmbientStyle.select(activity,i);call("render",new Class[]{});settle();
   PosterSettingsHub h=(PosterSettingsHub)field("settingsHub");
   AmbientTokens.Palette p=AmbientTokens.Palette.values()[i-1];
   assertEquals("setting:frost-strength",focused());
   assertEquals(p.canvas,((android.graphics.drawable.ColorDrawable)h.right.getBackground()).getColor());
   backgrounds.add(((android.graphics.drawable.ColorDrawable)h.left.getBackground()).getColor());
   assertEquals(p.focusRing,((android.graphics.drawable.GradientDrawable)tag("setting:frost-strength").getBackground()).getColor().getDefaultColor());
   assertEquals(p.surfaceRaised,((android.graphics.drawable.GradientDrawable)tag("setting:poster-palette").getBackground()).getColor().getDefaultColor());
   shot(p.name(),1920,1080);
  }
  assertEquals(4,backgrounds.size());
  AmbientStyle.select(activity,0);call("render",new Class[]{});settle();
  assertEquals("自动适配",badge("poster-palette"));
  assertEquals("setting:frost-strength",focused());
  assertEquals(AmbientControlGlass.Adaptive.forWallpaper(activity.controlWallpaper()).canvas,
      ((PosterSettingsHub)field("settingsHub")).PAPER);
  shot("Auto",1920,1080);
 }
 @Test @Config(qualifiers="w390dp-h800dp-port-mdpi") public void handsetReentry()throws Exception{
  go("settings");key(22);key(20);key(21);key(23);assertEquals("setting:interface-style",focused());
 }
 @Test public void popupReturnKeepsOrigin()throws Exception{
  go("settings");category(1);key(22);key(20);key(23);
  org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();settle();
  assertEquals("setting:frost-strength",focused());
  key(21);key(22);assertEquals("setting:poster-palette",focused());
 }
 private void selectRow(int group,String id)throws Exception{
  category(group);key(22);focus("setting:"+id);key(23);
 }
 private android.app.AlertDialog popup(){
  android.app.AlertDialog d=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
  assertNotNull(d);assertTrue(d.isShowing());return d;
 }
 private String badge(String id){
  return ((TextView)((android.view.ViewGroup)tag("setting:"+id)).getChildAt(1)).getText().toString();
 }
 private void item(int index)throws Exception{
  popup().getListView().performItemClick(null,index,index);settle();
 }
 private void row(String name)throws Exception{
  View v=tag("row:"+name);assertNotNull(name,v);assertTrue(v.performClick());settle();
 }
 @Test public void resetConfirmationIsScoped()throws Exception{
  go("settings");
  android.content.SharedPreferences prefs=ScreenPreferences.prefs(activity);
  prefs.edit().putInt("ui_scale",115).putInt("safe_area",8).putInt("other",73).apply();
  selectRow(2,"reset-screen");popup().getButton(-2).performClick();settle();
  assertEquals(115,ScreenPreferences.scale(activity));assertEquals(8,ScreenPreferences.safeArea(activity));
  assertEquals("setting:reset-screen",focused());key(23);popup().getButton(-1).performClick();
  Shadows.shadowOf(Looper.getMainLooper()).idle();activity=controller.get();controller.visible().windowFocusChanged(true);
  assertEquals(100,ScreenPreferences.scale(activity));assertEquals(3,ScreenPreferences.safeArea(activity));
  assertEquals(73,prefs.getInt("other",0));
  settle();
  assertEquals("setting:reset-screen",focused());
  assertEquals("100%",badge("scale"));assertEquals("3%",badge("margin"));
 }
 @Test public void wallpaperRoutesDoNotDuplicateQuickControls()throws Exception{
  activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",false).apply();
  go("settings");category(1);assertEquals("内置背景",badge("wallpaper"));
  selectRow(1,"wallpaper");assertNull(tag("row:系统屏保"));assertNotNull(tag("row:扫码上传壁纸"));
  assertEquals("row:固定图片",focused());shot("Wallpaper",1920,1080);
  row("动态视频");assertEquals(View.GONE,popup().getButton(-1).getVisibility());
  assertEquals("本地导入",popup().getButton(-3).getText().toString());popup().dismiss();settle();
  row("固定图片");assertNotNull(tag("row:添加图片"));row("使用内置背景");
  activity.onBackPressed();settle();activity.onBackPressed();settle();
  assertEquals("setting:wallpaper",focused());assertNotNull(tag("setting:screensaver"));
  go("background");assertNotNull(tag("row:系统屏保"));row("动态视频");
  assertEquals("扫码上传",popup().getButton(-1).getText().toString());
 }
 @Test public void navigationCountTracksActualEdit()throws Exception{
  NavigationPreferences nav=new NavigationPreferences(activity);nav.reset();
  go("settings");selectRow(0,"navigation");assertEquals("1 个栏目",badge("navigation"));
  item(1);item(0);assertEquals(2,nav.pages().size());assertEquals("2 个栏目",badge("navigation"));
  popup().dismiss();settle();assertEquals("setting:navigation",focused());
 }
 @Test public void remoteCheckDoesNotLaunchPairing()throws Exception{
  android.content.Intent welcome=Shadows.shadowOf(activity).getNextStartedActivity();
  if(welcome!=null)assertTrue(welcome.getBooleanExtra("welcome",false));
  go("settings");selectRow(4,"remote-test");assertNull(tag("row:扫码连接手机"));
  android.app.AlertDialog d=popup();
  assertEquals("settings",field("page"));
  View root=d.getWindow().getDecorView();
  TextView status=(TextView)findText(root,"等待按键");
  for(int code:new int[]{19,20,21,22,23}){
   d.dispatchKeyEvent(new KeyEvent(0,code));d.dispatchKeyEvent(new KeyEvent(1,code));
   assertTrue(status.getText().toString().contains(new String[]{"DPAD_UP","DPAD_DOWN","DPAD_LEFT","DPAD_RIGHT","DPAD_CENTER"}[code-19]));
   assertTrue(d.isShowing());
  }
  assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
  d.dispatchKeyEvent(new KeyEvent(0,82));d.dispatchKeyEvent(new KeyEvent(1,82));
  assertEquals(PhonePairActivity.class.getName(),Shadows.shadowOf(activity).getNextStartedActivity().getComponent().getClassName());
  d.dispatchKeyEvent(new KeyEvent(0,4));d.dispatchKeyEvent(new KeyEvent(1,4));settle();
  assertFalse(d.isShowing());assertEquals("setting:remote-test",focused());
 }
 @Test public void updateSheetReturnsAndStopsRefresh()throws Exception{
  go("settings");
  // The host process can retain busy=true from a previous Activity's startup check.
  boolean ready=UpdateCenter.ready,busy=UpdateCenter.busy;
  UpdateCenter.ready=true;UpdateCenter.busy=false;
  try{
   for(int round=0;round<2;round++){
    selectRow(6,"check-update");android.app.AlertDialog d=popup();
    assertEquals("settings",field("page"));
    View root=d.getWindow().getDecorView();
    findText(root,"检查更新");findText(root,"使用悦伴时自动检查");
    assertFalse(UpdateCenter.busy);
    assertTrue(findText(root,"检查更新").hasFocus());
    assertEquals(View.VISIBLE,findText(root,"系统确认安装").getVisibility());
    assertNotNull(field("updateSheet"));
    d.dismiss();settle();
    assertNull(field("updateSheet"));assertNull(field("functionSheet"));
    assertEquals("setting:check-update",focused());
   }
  }finally{UpdateCenter.ready=ready;UpdateCenter.busy=busy;}
 }
 @Test public void systemAndChildDestinations()throws Exception{
  go("settings");
  for(String line:new String[]{"1 screensaver android.settings.DREAM_SETTINGS","2 calibration ScreenCalibrationActivity",
    "3 wifi android.settings.WIFI_SETTINGS","3 bluetooth android.settings.BLUETOOTH_SETTINGS",
    "4 phone-remote PhonePairActivity","4 remote-permission android.settings.ACCESSIBILITY_SETTINGS",
    "4 physical-remote RemoteLearningActivity","6 storage android.settings.INTERNAL_STORAGE_SETTINGS",
    "6 system android.settings.SETTINGS","7 support SupportActivity"}){
   String[] parts=line.split(" ");selectRow(Integer.parseInt(parts[0]),parts[1]);
   android.content.Intent started=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(line,started);
   if(parts[2].startsWith("android."))assertEquals(line,parts[2],started.getAction());
   else assertEquals(line,"local.yueban.independent."+parts[2],started.getComponent().getClassName());

  }
 }
 @Test public void optionSheetsAndToggles()throws Exception{
  go("settings");
  for(String line:new String[]{"0 interface-style 3","0 overview-info 7","0 launcher 0","1 poster-palette 5","1 frost-strength 0",
          "2 scale 4","2 margin 5","2 direction 3","4 wireless-pairing 0","5 pet-frequency 3","5 pet-position 3"}){
   String[] parts=line.split(" ");selectRow(Integer.parseInt(parts[0]),parts[1]);android.app.AlertDialog d=popup();
   if("interface-style".equals(parts[1])){
    String[] styles={"卡片桌面","海报桌面","极简桌面"};
    for(int i=0;i<styles.length;i++)assertEquals(styles[i],d.getListView().getAdapter().getItem(i).toString());
   }
   int count=Integer.parseInt(parts[2]);if(count>0)assertEquals(line,count,d.getListView().getCount());
   d.dismiss();settle();assertEquals("setting:"+parts[1],focused());
  }
  for(String id:new String[]{"motion","pet-enable","pet-sound"}){
   category(id.equals("motion")?1:5);key(22);focus("setting:"+id);String old=badge(id);
   key(23);assertNotEquals(old,badge(id));key(23);assertEquals(old,badge(id));
  }
 }
 private View findText(View root,String value){
  ArrayList<View> views=new ArrayList<>();root.findViewsWithText(views,value,View.FIND_VIEWS_WITH_TEXT);
  assertFalse(value,views.isEmpty());return views.get(0);
 }
 @Test public void supportAndUpdateChoices()throws Exception{
  ActivityController<SupportActivity> support=Robolectric.buildActivity(SupportActivity.class).setup();
  try{
   for(String name:new String[]{"项目主页","分享软件","反馈建议","微信赞赏"})
    findText(support.get().getWindow().getDecorView(),name);
  }finally{support.pause().stop().destroy();}
  boolean ready=UpdateCenter.ready;UpdateCenter.ready=true;
  ActivityController<UpdateActivity> update=Robolectric.buildActivity(UpdateActivity.class).create();
  try{
   View root=update.get().getWindow().getDecorView();
   for(String name:new String[]{"检查更新","下载更新","系统确认安装"})findText(root,name);
   android.widget.Switch auto=(android.widget.Switch)findText(root,"使用悦伴时自动检查");
   boolean old=auto.isChecked();auto.performClick();
   assertEquals(!old,UpdateCenter.prefs(activity).getBoolean("auto",old));
   auto.performClick();assertEquals(old,UpdateCenter.prefs(activity).getBoolean("auto",!old));
  }finally{UpdateCenter.ready=ready;update.destroy();}
 }
 @Test public void pinClassificationAndReturn()throws Exception{
  HomeStore store=new HomeStore(activity);String id="com.phoenix.read/.Test";
  store.pins(java.util.Collections.singletonList(id));go("settings");selectRow(0,"apps");
  assertNotNull(tag("row:添加应用"));go("edit:"+id);assertNotNull(tag("row:红果全屏适配"));
  if(PosterMediaSection.ENABLED){row("加入影音收藏");assertTrue(store.media().contains(id));}
  else {assertNull(tag("row:加入影音收藏"));assertFalse(store.media().contains(id));}
  row("加入游戏库");assertTrue(store.games().contains(id));
  if(PosterMediaSection.ENABLED)row("移出影音收藏");else assertNull(tag("row:移出影音收藏"));
  row("移出游戏库");assertFalse(store.media().contains(id));assertFalse(store.games().contains(id));
  assertTrue(store.pins().contains(id));
 }
 @Test public void chipAndVideoState()throws Exception{
  java.io.File video=new java.io.File(VideoWallpapers.directory(activity),"hub.mp4");
  assertTrue(video.createNewFile());
  try{
   activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",true).putString("uploaded_video",video.getName()).apply();
   go("settings");category(1);assertEquals("视频已暂停",badge("wallpaper"));
   selectRow(1,"motion");assertEquals("动态视频",badge("wallpaper"));
   selectRow(1,"wallpaper");row("动态视频");assertEquals(0,popup().getListView().getCheckedItemPosition());
   assertEquals("删除单个视频…",popup().getListView().getAdapter().getItem(popup().getListView().getCount()-1));
   item(popup().getListView().getCount()-2);
   activity.onBackPressed();settle();assertEquals("内置背景",badge("wallpaper"));assertTrue(video.exists());
  }finally{video.delete();}
 }
 @Test public void remoteProfileAndTasks(){
  RemoteProfiles profiles=new RemoteProfiles(activity);java.util.Map<String,Integer> entries=new java.util.HashMap<>();
  for(int i=0;i<6;i++){int key=RemoteProfiles.TARGETS[i];entries.put(key+":0",key);}
  profiles.save("fixture","test",entries);assertTrue(profiles.enabled("fixture"));
  profiles.enable("fixture",false);assertFalse(profiles.enabled("fixture"));profiles.enable("fixture",true);
  ActivityController<RemoteLearningActivity> child=Robolectric.buildActivity(RemoteLearningActivity.class).setup();
  try{
   View root=child.get().getWindow().getDecorView();
   root.findViewWithTag("map-edit").performClick();
   root.findViewWithTag("map-test").performClick();findText(child.get().getWindow().getDecorView(),"等待按键");
   child.get().onBackPressed();root.findViewWithTag("map-tools").performClick();
   for(String tag:new String[]{"learn","include-extra"})assertNull(tag,root.findViewWithTag(tag));
   for(String tag:new String[]{"bluetooth","toggle:fixture","reset:fixture"})assertNotNull(tag,root.findViewWithTag(tag));
   assertNull(root.findViewWithTag("test"));
  }finally{child.close();}
  profiles.remove("fixture");assertFalse(profiles.saved().contains("fixture"));
 }
 @Test public void soundAndPetInteractions()throws Exception{
  go("settings");selectRow(3,"volume");
  android.app.Dialog volume=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  findText(volume.getWindow().getDecorView(),"播放／暂停");volume.dismiss();settle();
  selectRow(3,"mute");android.media.AudioManager audio=activity.getSystemService(android.media.AudioManager.class);
  assertEquals(audio.isStreamMute(3)?"开启":"关闭",badge("mute"));
  Shadows.shadowOf(activity.getApplication()).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT,android.Manifest.permission.BLUETOOTH_SCAN);
  selectRow(3,"audio-output");android.app.Dialog picker=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  findText(picker.getWindow().getDecorView(),"声音输出");assertEquals("系统声音设置",popup().getButton(-1).getText().toString());
  popup().getButton(-1).performClick();settle();
  assertEquals(android.provider.Settings.ACTION_SOUND_SETTINGS,Shadows.shadowOf(activity).getNextStartedActivity().getAction());
  selectRow(5,"pet-interact");assertEquals("home",field("page"));
 }
 @Test public void infoAndWeatherControls()throws Exception{
  go("settings");selectRow(0,"overview-info");
  android.content.SharedPreferences info=activity.getSharedPreferences("overview_info",0);
  int i=0;
  for(String id:new String[]{"greeting","time","date","lunar","weather","memory","storage"}){
   android.widget.ListView list=popup().getListView();boolean old=list.isItemChecked(i);
   item(i);assertEquals(id,!old,info.getBoolean(id,old));
   item(i);assertEquals(id,old,info.getBoolean(id,!old));i++;
  }
  popup().getButton(-3).performClick();settle();assertEquals("搜索",popup().getButton(-1).getText().toString());
  popup().dismiss();
 }
 @Test public void pairingActionsInIsolatedPreferences()throws Exception{
  android.content.SharedPreferences prefs=activity.getSharedPreferences("phone_remote_pairing",0);
  prefs.edit().putString("controller","fixture").putBoolean("enabled",true).apply();
  ActivityController<PhonePairActivity> pair=Robolectric.buildActivity(PhonePairActivity.class).create();
  try{
   PhonePairActivity screen=pair.get();findText(screen.getWindow().getDecorView(),"扫码连接手机");
   screen.findViewById(R.id.pair_toggle).performClick();assertFalse(PhoneRemoteHost.pairedSessionEnabled(screen));
   assertTrue(prefs.contains("controller"));
   screen.findViewById(R.id.pair_toggle).performClick();assertTrue(PhoneRemoteHost.pairedSessionEnabled(screen));
   screen.findViewById(R.id.pair_forget).performClick();popup().getButton(-2).performClick();settle();
   assertTrue(prefs.contains("controller"));
   screen.findViewById(R.id.pair_forget).performClick();popup().getButton(-1).performClick();settle();
   assertFalse(prefs.contains("controller"));
  }finally{pair.destroy();}
 }
 @Test public void childSelectionChangesState()throws Exception{
  go("settings");selectRow(1,"poster-palette");item(2);assertEquals(2,AmbientStyle.selection(activity));
  selectRow(5,"pet-frequency");item(2);assertEquals("活泼",badge("pet-frequency"));
  selectRow(5,"pet-position");item(1);assertEquals("优先左侧",badge("pet-position"));
  selectRow(4,"wireless-pairing");popup().getButton(-3).performClick();settle();
  assertEquals(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,Shadows.shadowOf(activity).getNextStartedActivity().getAction());
  popup().dismiss();
 }
 private android.app.Dialog quick()throws Exception{
  call("showQuickPanel",new Class[]{});settle();
  android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertTrue(d.isShowing());return d;
 }
 private void checkReturn(String label)throws Exception{
  android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertTrue(d.isShowing());
  View root=d.getWindow().getDecorView();
  assertSame(findText(root,label),root.findFocus());
  d.dismiss();settle();
 }
 @Test public void quickPanelStartsAtAppearanceAndTransfersFocus()throws Exception{
  go("home");android.app.Dialog d=quick();View root=d.getWindow().getDecorView();
  View first=findText(root,"首页外观");
  assertSame(first,root.findFocus());
  for(String label:new String[]{"手机扫码遥控","镜像画面","悦伴界面方向","首页外观"}){
   View tile=findText(root,label);View previous=root.findFocus();
   assertTrue(label,tile.requestFocusFromTouch());settle();assertFalse(previous.isFocused());assertSame(tile,root.findFocus());
  }
  d.dismiss();settle();
 }
 @Test public void quickReturnThroughNestedSettings()throws Exception{
  go("home");
  for(int i=0;i<3;i++){
   android.app.Dialog panel=quick();
   findText(panel.getWindow().getDecorView(),"悦伴设置").performClick();settle();
   selectRow(1,"wallpaper");activity.onBackPressed();settle();
   assertEquals("setting:wallpaper",focused());activity.onBackPressed();settle();
   assertEquals("settings:category:1",focused());
   activity.onBackPressed();settle();assertEquals("home",field("page"));checkReturn("悦伴设置");
  }
  go("settings");activity.onBackPressed();settle();
  assertFalse(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());
 }
 @Test public void quickPairRestoresInvokingButton()throws Exception{
  go("home");
  android.app.Dialog panel=quick();
  findText(panel.getWindow().getDecorView(),"手机扫码遥控").performClick();settle();
  org.robolectric.shadows.ShadowActivity.IntentForResult started=Shadows.shadowOf(activity).getNextStartedActivityForResult();
  assertEquals(PhonePairActivity.class.getName(),started.intent.getComponent().getClassName());
  assertTrue(started.requestCode>0);controller.pause();
  activity.onActivityResult(started.requestCode,Activity.RESULT_CANCELED,null);
  controller.resume().windowFocusChanged(true);settle();checkReturn("手机扫码遥控");
 }
 @Test public void refreshInPlaceAndExternalChanges()throws Exception{
  go("settings");category(4);key(22);
  View row=tag("setting:phone-remote");
  android.content.SharedPreferences prefs=activity.getSharedPreferences("phone_remote_pairing",0);
  prefs.edit().putString("controller","fixture").putBoolean("enabled",false).apply();
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(2100,TimeUnit.MILLISECONDS);settle();
  assertEquals("已暂停",badge("phone-remote"));assertSame(row,activity.getCurrentFocus());
  prefs.edit().putBoolean("enabled",true).apply();
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(2100,TimeUnit.MILLISECONDS);settle();
  assertEquals("已配对",badge("phone-remote"));assertSame(row,activity.getCurrentFocus());
  category(2);key(22);
  int id=PhoneBasicSettingsTest.addPresentation(2);
  try{
   android.view.Display display=activity.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
   Shadows.shadowOf(display).setFlags(android.view.Display.FLAG_PRESENTATION);
   Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
   activity.onDisplayAdded(id);Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);settle();
   assertNotNull(tag("setting:mirror"));focus("setting:mirror");
   PosterSettingsHub hub=(PosterSettingsHub)field("settingsHub");
   hub.displayInfo.setText("old");activity.onDisplayChanged(id);
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);settle();
   assertEquals(badge("mirror"),hub.displayInfo.getText().toString());
   assertEquals("setting:mirror",focused());
  }finally{org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
 }
 @Test @Config(qualifiers="w320dp-h320dp-land-mdpi") public void shortListRapidNavigationAndRestore()throws Exception{
  go("settings");category(2);key(22);
  for(int i=0;i<12;i++)key(20);
  assertEquals("setting:reset-screen",focused());
  PosterSettingsHub h=(PosterSettingsHub)field("settingsHub");
  ScrollView scroll=(ScrollView)h.list.getParent();
  scroll.fullScroll(View.FOCUS_DOWN);settle();scroll.scrollTo(0,h.list.getHeight());
  int y=scroll.getScrollY();assertTrue(y>0);
  call("render",new Class[]{});settle();settle();
  assertEquals("setting:reset-screen",focused());
  h=(PosterSettingsHub)field("settingsHub");scroll=(ScrollView)h.list.getParent();
  assertEquals(y,scroll.getScrollY());
  key(21);key(22);assertEquals("setting:scale",focused());assertEquals(0,scroll.getScrollY());
 }
 @Test public void pairOverlayTracksHostBoundsWithoutChangingPair()throws Exception{
  try(ActivityController<PhonePairActivity> child=Robolectric.buildActivity(PhonePairActivity.class).create()){
   ViewGroup root=(ViewGroup)((ViewGroup)child.get().findViewById(android.R.id.content)).getChildAt(0);
   View panel=root.findViewById(R.id.pair_scroll);
   for(int[] size:new int[][]{{1920,1080},{360,640},{1280,720},{1920,1080}}){
    for(int i=0;i<2;i++){
     root.measure(View.MeasureSpec.makeMeasureSpec(size[0],1073741824),View.MeasureSpec.makeMeasureSpec(size[1],1073741824));
     root.layout(0,0,size[0],size[1]);Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    assertTrue(panel.getWidth()>0 && panel.getHeight()>0);
    assertEquals(size[0],panel.getLeft()+panel.getRight(),1);
    assertEquals(size[1],panel.getTop()+panel.getBottom(),1);
    assertEquals(java.util.Arrays.toString(size)+" actual "+panel.getWidth()+"x"+panel.getHeight(),size[0]>size[1],panel.getWidth()>panel.getHeight());
   }
  }
 }

 @Test public void updatePageFitsMirrorAndRestoresPhoneInsets() throws Exception {
  go("settings");
  android.content.Intent intent=AmbientControlGlass.child(activity,new android.content.Intent(activity,UpdateActivity.class));
  assertTrue(AmbientControlGlass.enabled(intent));
  boolean ready=UpdateCenter.ready;
  UpdateCenter.ready=true;
  int id=PhoneBasicSettingsTest.addPresentation(2);
  try {
   android.view.Display display=activity.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
   Shadows.shadowOf(display).setFlags(android.view.Display.FLAG_PRESENTATION);
   Shadows.shadowOf(display).setState(android.view.Display.STATE_ON);
   try(ActivityController<UpdateActivity> child=Robolectric.buildActivity(UpdateActivity.class,intent).setup()){
    android.view.Window window=child.get().getWindow();
    assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,window.getAttributes().layoutInDisplayCutoutMode);
    assertTrue((window.getDecorView().getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)!=0);
    org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);id=-1;
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);
    assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,window.getAttributes().layoutInDisplayCutoutMode);
    assertEquals(0,window.getDecorView().getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
   }
  } finally {
   if(id>=0)org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);
   UpdateCenter.ready=ready;
  }
 }

 @Test public void dialogContentWinsOverFooter()throws Exception{
  go("settings");
  android.app.AlertDialog selected=SettingsUi.dialog(activity).setTitle("选择")
   .setSingleChoiceItems(new String[]{"A","B","C"},2,null).setNegativeButton("关闭",null).show();
  settle();assertTrue(selected.getListView().hasFocus());assertEquals(2,selected.getListView().getSelectedItemPosition());
  assertEquals(android.view.Gravity.CENTER,selected.getWindow().getAttributes().gravity);
  selected.dismiss();settle();
  android.app.AlertDialog list=SettingsUi.dialog(activity).setItems(new String[]{"A","B"},null)
   .setNegativeButton("取消",null).show();
  settle();assertTrue(list.getListView().hasFocus());assertEquals(0,list.getListView().getSelectedItemPosition());
  list.dismiss();settle();
  android.widget.LinearLayout body=new android.widget.LinearLayout(activity);
  android.widget.Button disabled=new android.widget.Button(activity);disabled.setEnabled(false);body.addView(disabled);
  android.widget.Switch enabled=new android.widget.Switch(activity);body.addView(enabled);
  android.app.AlertDialog form=SettingsUi.dialog(activity).setView(body).setNegativeButton("关闭",null).show();
  settle();assertTrue(enabled.hasFocus());form.dismiss();settle();
  android.app.AlertDialog reset=SettingsUi.dialog(activity).setMessage("恢复？")
   .setPositiveButton("恢复",null).setNegativeButton("取消",null).show();
  settle();assertTrue(reset.getButton(-2).hasFocus());reset.dismiss();
 }

 private static void readable(int ink,int surface){
  double a=android.graphics.Color.luminance(ink)+.05,b=android.graphics.Color.luminance(surface)+.05;
  assertTrue("contrast "+a/b,Math.max(a,b)/Math.min(a,b)>=4.5);
 }
 @Test public void autoPaletteRespondsToLightAndHue(){
  java.util.Set<Integer> colors=new java.util.HashSet<>();
  for(int color:new int[]{0xfffbdcba,0xffbce4ff,0xff163659,0xff54211b,0xff000000,0xffffffff}){
   android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(16,9,android.graphics.Bitmap.Config.ARGB_8888);
   bitmap.eraseColor(color);
   AmbientControlGlass.Wallpaper sample=new AmbientControlGlass.Wallpaper(bitmap);
   AmbientControlGlass.Adaptive a=AmbientControlGlass.Adaptive.forWallpaper(sample);
   AmbientControlGlass.Skin glass=new AmbientControlGlass.Skin(null,sample);
   assertEquals(a.active,glass.ring);assertEquals(a.light,glass.light);
   assertEquals(android.graphics.Color.luminance(color)>=AmbientTokens.AUTO_LIGHT,a.light);
   assertNotEquals(AmbientTokens.Palette.PEARL.canvas,a.canvas);
   colors.add(a.canvas);
   readable(a.ink,a.rail);readable(a.ink,a.selected);readable(a.muted,a.card);
   readable(a.muted,a.canvas);readable(a.value,a.card);readable(a.onActive,a.active);
   bitmap.recycle();
  }
  assertTrue(colors.size()>=5);
 }
 @Test public void wallpaperQualityFromBothSettingsKeepsSource()throws Exception{
  assertEquals(WallpaperMode.ORIGINAL,WallpaperMode.current(activity));
  android.content.SharedPreferences prefs=activity.getSharedPreferences("home_scenes",0);
  prefs.edit().putString("uploaded_video","selected.mp4").putBoolean("aerial",false).apply();
  go("settings");category(1);selectRow(1,"wallpaper");
  row("动态壁纸模式");assertEquals(0,popup().getListView().getCheckedItemPosition());
  assertEquals(3,popup().getListView().getCount());item(1);
  assertEquals(WallpaperMode.BALANCED,WallpaperMode.current(activity));
  row("动态壁纸模式");assertEquals(1,popup().getListView().getCheckedItemPosition());
  popup().dismiss();settle();assertEquals(WallpaperMode.BALANCED,WallpaperMode.current(activity));
  go("background");row("动态壁纸模式");item(2);
  assertEquals(WallpaperMode.STILL,WallpaperMode.current(activity));
  assertFalse(VideoWallpapers.dynamic(activity));
  assertEquals("selected.mp4",prefs.getString("uploaded_video",""));
  row("动态壁纸模式");item(0);assertEquals(WallpaperMode.ORIGINAL,WallpaperMode.current(activity));
 }
 @Test public void balancedPreservesAspectAndDoesNotUpscale(){
  assertEquals(new android.util.Size(1920,1080),WallpaperMode.target(3840,2160));
  assertEquals(new android.util.Size(1080,1920),WallpaperMode.target(2160,3840));
  assertEquals(new android.util.Size(1440,1080),WallpaperMode.target(2048,1536));
  assertEquals(new android.util.Size(1920,800),WallpaperMode.target(3840,1600));
  assertEquals(new android.util.Size(1280,720),WallpaperMode.target(1280,720));
  assertEquals(new android.util.Size(1920,1080),WallpaperMode.target(1920,1080));
 }
 @Test public void invalidWallpaperModeDefaultsToOriginalAndCacheTracksReplacement()throws Exception{
  activity.getSharedPreferences("home_scenes",0).edit().putString("wallpaper_quality","unknown").apply();
  assertEquals(WallpaperMode.ORIGINAL,WallpaperMode.current(activity));
  java.io.File file=java.io.File.createTempFile("test",".mp4",activity.getCacheDir());
  android.net.Uri uri=android.net.Uri.fromFile(file);
  String stamp=WallpaperMode.key(uri);
  try(java.io.FileOutputStream stream=new java.io.FileOutputStream(file)){stream.write(1);}
  assertNotEquals(stamp,WallpaperMode.key(uri));
  assertEquals(WallpaperMode.key(uri),WallpaperMode.key(uri));
 }
 @Test public void stillModeNeverActivatesStaticOrDeletedVideo()throws Exception{
  java.io.File file=new java.io.File(VideoWallpapers.directory(activity),"mode.mp4");
  assertTrue(file.createNewFile());
  WallpaperMode.STILL.select(activity);
  assertEquals(VideoWallpapers.Selection.CHANGED,VideoWallpapers.selectVideo(activity,file));
  go("settings");category(1);assertEquals("静态首帧",badge("wallpaper"));
  assertEquals(VideoWallpapers.Removal.CURRENT,VideoWallpapers.remove(activity,file));
  assertFalse(VideoWallpapers.dynamic(activity));
  assertNull(VideoWallpapers.current(activity));
  assertEquals(WallpaperMode.STILL,WallpaperMode.current(activity));
 }
}
