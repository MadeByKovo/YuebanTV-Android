package local.yueban.independent;
import android.app.Dialog;
import android.app.AlertDialog;
import static local.yueban.independent.TvDesktop.Action.*;
import android.content.*;
import android.graphics.*;
import android.os.SystemClock;
import java.io.*;
import java.util.*;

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
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TvPoster227Test {
 @Implements(Activity.class)
 public static class WindowFocusShadow extends org.robolectric.shadows.ShadowActivity {
  @RealObject private Activity activity;
  @Implementation protected View getCurrentFocus(){return activity.getWindow().getDecorView().findFocus();}
 }
 private ActivityController<HomeActivity> controller;
 private HomeActivity activity;
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 private void call(String name,Class<?>[] types,Object...args)throws Exception{Method m=HomeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(activity,args);}
 private void settle()throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ((ExecutorService)field("worker")).submit(()->{}).get(5,TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  View decor=activity.getWindow().getDecorView();int w=width,h=height;
  decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 private View tag(String tag){return activity.getWindow().getDecorView().findViewWithTag(tag);}
 private void focus(String tag){assertNotNull(tag(tag));assertTrue(tag(tag).requestFocusFromTouch());assertEquals(tag,focused());}
 private String focused(){assertNotNull(activity.getCurrentFocus());return String.valueOf(activity.getCurrentFocus().getTag());}
    private void seed(Context ctx){
        for(int i=0;i<fixtures;i++){
            android.content.pm.ResolveInfo r=new android.content.pm.ResolveInfo();
            r.nonLocalizedLabel="示例 "+(i+1);
            android.content.pm.ActivityInfo a=r.activityInfo=new android.content.pm.ActivityInfo();
            a.packageName="fixture.tv.sample"+i;
            a.name=a.packageName+".Main";
            a.exported=a.enabled=true;
            a.applicationInfo=new android.content.pm.ApplicationInfo();
            a.applicationInfo.packageName=a.packageName;
            a.applicationInfo.enabled=true;
            Shadows.shadowOf(ctx.getPackageManager()).addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),r);
        }
    }

 private int width,height,fixtures;
 private void start(int w,int h,int count)throws Exception{
  start(w,h,count,true);
 }
 private void start(int w,int h,int count,boolean chooseStyle)throws Exception{
  width=w;height=h;fixtures=count;
  Field instance=PhoneRemoteHost.class.getDeclaredField("instance");
  instance.setAccessible(true);instance.set(null,null);
  Context ctx=RuntimeEnvironment.getApplication();
  seed(ctx);
  if(chooseStyle)AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  new HomeStore(ctx).reduceMotion(true);
  Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(ctx,HomeActivity.class);
  controller=Robolectric.buildActivity(HomeActivity.class,home).setup().visible().windowFocusChanged(true);
  activity=controller.get();waitForLayout();
 }
 private void waitForLayout()throws Exception{for(int i=0;i<3;i++)settle();}
 @After public void close(){if(controller!=null)controller.pause().stop().destroy();}
 private void call(String name)throws Exception{call(name,new Class[]{});waitForLayout();}
 private void route(String name,String id)throws Exception{call(name,new Class[]{String.class},id);waitForLayout();}
 private void key(int code)throws Exception{
  long t=SystemClock.uptimeMillis();
  activity.dispatchKeyEvent(new KeyEvent(t,t,0,code,0));activity.dispatchKeyEvent(new KeyEvent(t,t+1,1,code,0));
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);waitForLayout();
 }
 private void shot(String name,View root)throws Exception{
  String path=System.getenv("YUEBAN_C4_CAPTURES");
  if(path==null)return;
  Bitmap b=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
  root.draw(new Canvas(b));
  try(FileOutputStream f=new FileOutputStream(new File(path,width+"-"+name+".png"))){
   assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,f));
  }finally{b.recycle();}
 }
 private void shot(String name)throws Exception{shot(name,(View)field("root"));}
 private void drawer()throws Exception{
  String origin=focused();assertTrue(origin,origin.startsWith("apps:pin:"));
  assertEquals(6,((ViewGroup)((ViewGroup)tag("home:shortcuts")).getChildAt(0)).getChildCount());
  shot("home");
  key(22);String second=focused();assertNotEquals(origin,second);
  key(20);assertNotNull(tag("drawer:sheet"));assertTrue(focused(),focused().startsWith("apps:all:"));
  shot("drawer");
  key(4);assertNull(tag("drawer:sheet"));assertEquals(second,focused());
  key(82);Dialog dialog=(Dialog)field("trafficQuick");assertNotNull(dialog);assertTrue(dialog.isShowing());
  shot("quick",dialog.getWindow().getDecorView());
  dialog.dismiss();waitForLayout();assertEquals(second,focused());
  key(19);assertEquals("nav:home",focused());key(20);assertEquals(second,focused());
 }
 @Test public void freshInstallOpensMinimalAndSecondRowRestoresIt()throws Exception{
  start(1920,1080,24,false);
  assertEquals(AppleTvStyle.TELEVISION,field("renderedStyle"));
  assertEquals("home",field("page"));assertNotNull(tag("home:shortcuts"));
  assertEquals("极简桌面",AppleTvStyle.label(activity));
  assertTrue(focused().startsWith("apps:pin:"));
  AppleTvStyle.choose(activity,AppleTvStyle.CLASSIC);call("render");
  assertNotNull(tag("material:container"));
  call("chooseStyle");
  android.widget.ListView list=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView();
  assertEquals(2,list.getCount());assertEquals(0,list.getCheckedItemPosition());
  assertTrue(list.performItemClick(list.getChildAt(1),1,1));waitForLayout();
  assertEquals(AppleTvStyle.TELEVISION,field("renderedStyle"));
  assertEquals("tv_poster",new PhoneSetupConfig(activity).remoteState().getString("style"));
  assertTrue(activity.getSharedPreferences("home_appearance",0).getBoolean("tv_poster",false));
  assertNotNull(tag("home:shortcuts"));
 }
 @Test public void full()throws Exception{start(1920,1080,24);drawer();}
 @Test @Config(qualifiers="zh-rCN-w960dp-h540dp-land-213dpi-notouch-dpad")
 public void compact()throws Exception{start(1280,720,24);drawer();}
 @Test public void noApps()throws Exception{
  start(1920,1080,0);focus("apps:open");key(20);assertEquals("apps:customize",focused());
  key(4);assertEquals("apps:open",focused());
 }
 @Test public void longPressMoveCancelAndConfirm()throws Exception{
  start(1920,1080,24);
  String first=focused();String id=first.substring("apps:pin:".length());
  TvDesktop prefs=new TvDesktop(activity);
  List<String> before=new HomeStore(activity).pins();
  for(boolean save:new boolean[]{false,true}){
   long t=SystemClock.uptimeMillis();
   assertTrue(activity.getCurrentFocus().dispatchKeyEvent(new KeyEvent(t,t+600,0,23,1,0,-1,0,KeyEvent.FLAG_LONG_PRESS)));
   waitForLayout();assertEquals("edit:"+id,field("page"));shot("edit");
   assertTrue(tag("row:调整首页位置").performClick());waitForLayout();assertNotNull(tag("home:move"));
   key(22);shot("move");key(save?23:4);
   assertEquals(save,prefs.locked());assertEquals(first,focused());
  }
  assertEquals(id,prefs.slots().get(1));
  assertEquals(before,new HomeStore(activity).pins());
 }
 @Test public void settingsAndEditors()throws Exception{
  start(1920,1080,24);route("go","settings");
  assertTrue(field("settingsHub") instanceof TvPosterSettings);shot("settings");
  key(22);assertEquals("setting:interface-style",focused());
  key(20);assertEquals("setting:apps",focused());
  key(20);assertEquals("setting:dock",focused());
  tag("setting:dock").performClick();waitForLayout();
  Dialog sheet=(Dialog)field("shortPanel");assertTrue(sheet.isShowing());
  assertNotNull(sheet.getWindow().getDecorView().findViewWithTag("sheet:首页图标数量"));
  sheet.dismiss();waitForLayout();
  for(String item:new String[]{"navigation","apps","controls","wallpaper"}){
   route("hubAction",item);shot(item);assertNotEquals("settings",field("page"));
   activity.onBackPressed();waitForLayout();assertEquals("settings",field("page"));
  }
 }
 @Config(shadows={WindowFocusShadow.class,VisiblePosterDesktop.class})
 @Test public void isolationAndWireIds()throws Exception{
  start(1920,1080,24);String first=focused();String id=first.substring("apps:pin:".length());
  TvDesktop prefs=new TvDesktop(activity);prefs.hide(id,true);prefs.shape(2);prefs.count(4);
  call("render");assertNull(tag(first));
  for(int style:new int[]{1,0,2,1}){
   assertEquals(style,AppleTvStyle.parse(AppleTvStyle.wireId(style)));
   AppleTvStyle.choose(activity,style);call("render");
   assertEquals(style,field("renderedStyle"));
   if(style==1){assertNotNull(tag(first));focus(first);key(20);assertNull(tag("drawer:sheet"));shot("poster226");}
   if(style==0)shot("classic226");
   if(style==2){assertNull(tag(first));assertEquals(2,prefs.shape());assertEquals(4,prefs.count());shot("custom");}
  }
 }
 @Test @Config(qualifiers="zh-rCN-w400dp-h860dp-port-xhdpi")
 public void phoneWindow()throws Exception{
  start(800,1720,24);shot("phone");assertNotNull(tag("home:shortcuts"));
  route("go","settings");assertNotNull(field("settingsHub"));shot("phone-settings");
 }

 @Test public void templateChooserAndRemoteSettings()throws Exception{
  start(1920,1080,24);
  focus("nav:settings");assertTrue(activity.getCurrentFocus().performClick());waitForLayout();
  Dialog quick=(Dialog)field("trafficQuick");assertTrue(quick.isShowing());
  View tile=quick.getWindow().getDecorView().findViewWithTag("tv:quick:悦伴设置");
  assertNotNull(tile);assertTrue(tile.performClick());waitForLayout();assertEquals("settings",field("page"));
  key(22);assertTrue(tag("setting:interface-style").performClick());waitForLayout();
  android.app.AlertDialog chooser=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
  assertTrue(chooser.isShowing());shot("chooser",chooser.getWindow().getDecorView());
  android.widget.ListView list=chooser.getListView();
  assertEquals(2,list.getCount());assertEquals(1,list.getCheckedItemPosition());
  assertEquals("卡片桌面",list.getItemAtPosition(0).toString());
  assertEquals("极简桌面",list.getItemAtPosition(1).toString());
  list.performItemClick(list.getChildAt(0),0,0);waitForLayout();
  assertEquals(AppleTvStyle.CLASSIC,AppleTvStyle.selected(activity));assertEquals("home",field("page"));
  PhoneSetupConfig config=new PhoneSetupConfig(activity);
  org.json.JSONObject state=config.remoteState();
  assertEquals("material",state.getString("style"));
  config.handle("home",state.put("style","tv_poster"));waitForLayout();
  assertEquals("tv_poster",config.remoteState().getString("style"));assertEquals(2,field("renderedStyle"));
  assertEquals(state.getJSONArray("pages").toString(),config.remoteState().getJSONArray("pages").toString());
 }
 @Config(shadows={WindowFocusShadow.class,VisiblePosterDesktop.class})
 @Test public void remoteArtworkIsPrivateToTemplate()throws Exception{
  start(1920,1080,24);
  PhoneSetupConfig config=new PhoneSetupConfig(activity);
  org.json.JSONObject app=config.remoteState().getJSONArray("apps").getJSONObject(0);
  String id=app.getString("id");TvDesktop desk=new TvDesktop(activity);
  ByteArrayOutputStream data=new ByteArrayOutputStream();
  Bitmap icon=Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888);icon.eraseColor(Color.GREEN);
  icon.compress(Bitmap.CompressFormat.PNG,100,data);icon.recycle();
  org.json.JSONObject edit=new org.json.JSONObject().put("id",id).put("name","电视图标")
   .put("icon",android.util.Base64.encodeToString(data.toByteArray(),android.util.Base64.NO_WRAP));
  config.appStyle(edit);waitForLayout();assertTrue(desk.customIcon(id));
  assertEquals("电视图标",desk.alias(id));assertEquals("电视图标",tag("apps:pin:"+id).getContentDescription());
  AppleTvStyle.choose(activity,1);call("render");assertEquals(app.getString("original"),config.remoteState().getJSONArray("apps").getJSONObject(0).getString("name"));
  try{config.appStyle(edit);fail();}catch(PhoneSetupConfig.InputError expected){}
  AppleTvStyle.choose(activity,2);call("render");config.appStyle(edit.put("icon","").put("name",""));
  assertFalse(desk.customIcon(id));assertEquals("",desk.alias(id));
 }
 @Test public void wideHdmiAndOneTab()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  c.getSharedPreferences("home_navigation",0).edit().putString("pages","home").commit();
  int hdmi=PhoneBasicSettingsTest.addPresentation(2);
  Shadows.shadowOf(c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(hdmi)).setName("HDMI");
  start(1920,1080,24);
  assertFalse(activity.phoneSettingsMode());
  assertNull(tag("nav:home"));String first=focused();key(19);assertEquals("nav:settings",focused());
  key(20);assertEquals(first,focused());
  route("go","settings");focus("settings:category:8");key(22);assertNotNull(tag("setting:mirror"));
 }

 @Test public void quickDefaultsKeepCustomOrderUntilReset(){
  Context ctx=RuntimeEnvironment.getApplication();
  TvDesktop prefs=new TvDesktop(ctx);
  List<TvDesktop.Action> defaults=Arrays.asList(WIFI,BT,SOUND,WALL,MIRROR,PAIR,HOME,SETTINGS,SYSTEM,ABOUT);
  assertEquals(defaults,prefs.controls());
  SharedPreferences stored=ctx.getSharedPreferences("poster_tv_desktop",0);
  assertFalse(stored.contains("quick"));
  prefs.controls(Arrays.asList(MIRROR,WIFI,MIRROR,HOME));
  String custom=stored.getString("quick",null);
  assertEquals(Arrays.asList(MIRROR,WIFI,HOME,SETTINGS),new TvDesktop(ctx).controls());
  assertEquals(custom,stored.getString("quick",null));
  List<TvDesktop.Action> saved=Arrays.asList(WIFI,BT,SOUND,WALL,PAIR,HOME,SETTINGS,SYSTEM);
  prefs.controls(saved);
  assertEquals(saved,new TvDesktop(ctx).controls());
  prefs.resetControls();
  assertEquals(defaults,prefs.controls());
  stored.edit().putString("quick","[\"REMOVED\"]").commit();
  assertEquals(defaults,prefs.controls());
 }
 private View quickLastRow()throws Exception{
  key(KeyEvent.KEYCODE_MENU);
  Dialog panel=(Dialog)field("trafficQuick");
  assertTrue(panel.isShowing());
  View decor=panel.getWindow().getDecorView();
  assertEquals("tv:quick:网络",decor.findFocus().getTag());
  assertTrue(PhoneRemoteInput.press(decor,KeyEvent.KEYCODE_DPAD_DOWN));
  assertEquals("tv:quick:手机扫码遥控",decor.findFocus().getTag());
  for(String next:new String[]{"默认桌面","悦伴设置","系统设置","关于悦伴"}){
   assertTrue(PhoneRemoteInput.press(decor,KeyEvent.KEYCODE_DPAD_RIGHT));
   assertEquals("tv:quick:"+next,decor.findFocus().getTag());
  }
  assertEquals(1200,decor.getWidth());
  assertEquals(400,decor.getHeight());
  ScrollView scroll=decor.findViewWithTag("tv:popup");
  assertTrue(scroll.getChildAt(0).getHeight()<=scroll.getHeight());
  assertEquals(0,scroll.getScrollY());
  return decor;
 }
 private AlertDialog quickAbout()throws Exception{
  View decor=quickLastRow();
  assertTrue(PhoneRemoteInput.press(decor,KeyEvent.KEYCODE_DPAD_CENTER));waitForLayout();
  assertNull(field("trafficQuick"));assertEquals("home",field("page"));
  AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
  assertNotNull(dialog);assertTrue(dialog.isShowing());
  assertEquals("检查更新",dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());
  assertSame(dialog.getButton(AlertDialog.BUTTON_NEGATIVE),dialog.getCurrentFocus());
  assertEquals("支持悦伴",dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
  assertEquals("关闭",dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
  return dialog;
 }
 @Test public void quickAboutOpensUpdatesOnHomeAndRestoresFocus()throws Exception{
  UpdateCenter.prefs(RuntimeEnvironment.getApplication()).edit().putBoolean("auto",false).commit();
  start(1920,1080,24,false);key(KeyEvent.KEYCODE_DPAD_RIGHT);
  String origin=focused();
  boolean ready=UpdateCenter.ready,busy=UpdateCenter.busy;
  try{
   UpdateCenter.ready=true;UpdateCenter.busy=false;
   AlertDialog about=quickAbout();
   assertTrue(about.getCurrentFocus().performClick());waitForLayout();
   assertFalse(about.isShowing());assertEquals("home",field("page"));
   AlertDialog updates=(AlertDialog)field("functionSheet");
   assertNotNull(field("updateSheet"));assertTrue(updates.isShowing());
   assertEquals("检查更新",((TextView)updates.getCurrentFocus()).getText().toString());
   updates.onBackPressed();waitForLayout();
   assertNull(field("updateSheet"));assertNull(field("functionSheet"));assertEquals(origin,focused());
  }finally{UpdateCenter.ready=ready;UpdateCenter.busy=busy;}
 }
 @Test public void quickAboutCloseAndSupportKeepHome()throws Exception{
  start(1920,1080,24,false);String origin=focused();
  AlertDialog about=quickAbout();
  assertTrue(about.getButton(AlertDialog.BUTTON_POSITIVE).performClick());waitForLayout();
  assertFalse(about.isShowing());assertEquals(origin,focused());
  about=quickAbout();
  View panel=about.getWindow().getDecorView();
  assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_RIGHT));
  assertSame(about.getButton(AlertDialog.BUTTON_NEUTRAL),panel.findFocus());
  assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_CENTER));waitForLayout();
  assertFalse(about.isShowing());assertEquals("home",field("page"));
  Intent support=Shadows.shadowOf(activity).getNextStartedActivity();
  assertNotNull(support);assertEquals(SupportActivity.class.getName(),support.getComponent().getClassName());
 }
 private void quickMirror()throws Exception{
  View panel=quickLastRow();
  assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_UP));
  assertEquals("tv:quick:镜像画面",panel.findFocus().getTag());
  assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_CENTER));waitForLayout();
  assertNull(field("trafficQuick"));assertEquals("home",field("page"));
 }
 @Test public void quickMirrorNoDisplayExplainsConnection()throws Exception{
  start(1920,1080,24,false);String origin=focused();
  assertNull(DeviceCapabilities.settingsMirror(activity));
  quickMirror();
  assertEquals("请先连接外接显示器",org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
  assertEquals(origin,focused());
 }
 @Test public void quickMirrorUnpairedHdmiOpensReportAndClosesOnUnplug()throws Exception{
  int id=PhoneBasicSettingsTest.addPresentation(2);
  Context ctx=RuntimeEnvironment.getApplication();
  Shadows.shadowOf(ctx.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id)).setName("HDMI");
  start(1920,1080,24,false);
  assertFalse(WirelessAdbClient.hasSavedIdentity(activity));
  quickMirror();
  AlertDialog report=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
  assertNotNull(report);assertTrue(report.isShowing());
  assertEquals("刷新",report.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
  org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);waitForLayout();
  assertFalse(report.isShowing());
 }
 private void switchToTouch(View decor){
  Object root=org.robolectric.util.ReflectionHelpers.callInstanceMethod(decor,"getViewRootImpl");
  org.robolectric.util.ReflectionHelpers.callInstanceMethod(root,"ensureTouchModeLocally",
          org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class,true));
  assertTrue(decor.isInTouchMode());
 }
 @Test public void quickTouchThenRemoteKeepsPositionAndTapOpensOnce()throws Exception{
  start(1920,1080,24,false);key(KeyEvent.KEYCODE_MENU);
  Dialog menu=(Dialog)field("trafficQuick");
  View panel=menu.getWindow().getDecorView();
  switchToTouch(panel);
  for(String label:new String[]{"蓝牙","声音输出","壁纸","镜像画面"}){
   assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_RIGHT));
   assertEquals("tv:quick:"+label,panel.findFocus().getTag());
  }
  switchToTouch(panel);
  assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_DOWN));
  assertSame(panel.findViewWithTag("tv:quick:关于悦伴"),panel.findFocus());
  assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_LEFT));
  assertSame(panel.findViewWithTag("tv:quick:系统设置"),panel.findFocus());
  switchToTouch(panel);
  View about=panel.findViewWithTag("tv:quick:关于悦伴");
  int[] xy=new int[2];about.getLocationInWindow(xy);
  int x=xy[0]+about.getWidth()/2,y=xy[1]+about.getHeight()/2;
  assertTrue(PhoneRemoteInput.touch(panel,false,x,y,x,y));waitForLayout();
  assertFalse(menu.isShowing());
  AlertDialog details=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
  assertTrue(details.isShowing());
  assertEquals("检查更新",details.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());
  details.dismiss();
 }
 @Test public void quickEditorFollowsBothRowsOfFive()throws Exception{
  start(1920,1080,24,false);key(KeyEvent.KEYCODE_MENU);
  Dialog menu=(Dialog)field("trafficQuick");
  View tile=menu.getWindow().getDecorView().findViewWithTag("tv:quick:关于悦伴");
  assertTrue(tile.performLongClick());waitForLayout();assertEquals("controls",field("page"));
  assertEquals("row:网络",focused());
  for(String name:new String[]{"蓝牙","声音输出","壁纸","镜像画面"}){
   key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("row:"+name,focused());
  }
  key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals("row:关于悦伴",focused());
  key(KeyEvent.KEYCODE_BACK);assertEquals("home",field("page"));
 }
 @Test public void quickLongClickAndRecovery()throws Exception{
  start(1920,1080,24);key(82);
  Dialog dialog=(Dialog)field("trafficQuick");
  View v=dialog.getWindow().getDecorView().findViewWithTag("tv:quick:网络");
  assertTrue(v.performLongClick());waitForLayout();assertEquals("controls",field("page"));
  assertEquals("row:网络",focused());key(22);assertEquals("row:蓝牙",focused());
  key(4);assertEquals("home",field("page"));
  TvDesktop desktop=new TvDesktop(activity);desktop.controls(Arrays.asList(TvDesktop.Action.DIRECTION,TvDesktop.Action.MIRROR,TvDesktop.Action.VOLUME));
  key(82);dialog=(Dialog)field("trafficQuick");
  for(String name:new String[]{"悦伴界面方向","镜像画面","媒体音量","默认桌面","悦伴设置"})
   assertNotNull(name,dialog.getWindow().getDecorView().findViewWithTag("tv:quick:"+name));
  dialog.dismiss();waitForLayout();
 }
 @Test public void lockedSlotsRecoverAfterHide()throws Exception{
  start(1920,1080,24);
  TvDesktop desktop=new TvDesktop(activity);
  String first=focused().substring(9);key(22);String second=focused().substring(9);
  desktop.lock(Arrays.asList(first,second));desktop.hide(first,true);call("render");
  assertEquals("apps:pin:"+second,focused());desktop.hide(second,true);call("render");
  assertEquals("apps:open",focused());key(20);assertNotNull(tag("drawer:sheet"));key(4);assertEquals("apps:open",focused());
 }

 @Test public void pickerAndGallery()throws Exception{
  start(1920,1080,24);route("go","manage:pins");assertTrue(tag("row:添加应用").performClick());waitForLayout();
  assertTrue(focused(),focused().startsWith("picker:app:"));shot("picker");
  String first=focused();key(22);assertNotEquals(first,focused());key(4);
  route("go","gallery");assertEquals("row:使用内置背景",focused());shot("gallery");
  key(22);assertEquals("row:添加图片",focused());
 }

 @Config(shadows={WindowFocusShadow.class,VisiblePosterDesktop.class})
 @Test public void mirrorInsetsRespectVisibleBarsAndStyle()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  start(1920,1080,24);
  android.view.WindowInsets insets=new android.view.WindowInsets.Builder()
   .setInsets(android.view.WindowInsets.Type.systemGestures(),Insets.of(0,60,96,0))
   .setInsets(android.view.WindowInsets.Type.navigationBars(),Insets.of(0,0,0,38))
   .setVisible(android.view.WindowInsets.Type.navigationBars(),true).build();
  Rect handset=new Rect(0,60,96,38), tv=new Rect(0,0,0,38);
  assertEquals(handset,ResponsiveLayout.obscuredEdges(activity,insets));
  int id=PhoneBasicSettingsTest.addPresentation(2);
  Shadows.shadowOf(c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id)).setName("HDMI");
  assertEquals(tv,ResponsiveLayout.obscuredEdges(activity,insets));
  AppleTvStyle.choose(c,AppleTvStyle.POSTER);
  assertEquals(handset,ResponsiveLayout.obscuredEdges(activity,insets));
  AppleTvStyle.choose(c,AppleTvStyle.TELEVISION);
  org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);
  assertEquals(handset,ResponsiveLayout.obscuredEdges(activity,insets));
 }
 @Test public void allTelevisionSettingsAndFocusReturn()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  int id=PhoneBasicSettingsTest.addPresentation(2);
  Shadows.shadowOf(c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id)).setName("HDMI");
  start(1920,1080,24);route("go","settings");
  TvPosterSettings hub=(TvPosterSettings)field("settingsHub");
  assertEquals(7,hub.tabs.size());
  assertEquals(850,tag("tv:preview").getWidth());
  Set<String> ids=new HashSet<>();
  for(int i=0;i<7;i++){
   if(i!=0)key(20);
   assertSame(hub.tabs.get(i),activity.getCurrentFocus());
   key(22);shot("g"+i);
   assertFalse(hub.items.isEmpty());
   for(int k=0;k<hub.items.size();k++){
    if(k>0)key(20);
    View item=hub.items.get(k);
    assertEquals(String.valueOf(item.getTag()),focused());
    assertTrue(ids.add(focused()));
    assertEquals(103,item.getHeight());
    assertEquals(792,item.getWidth());
    if(i==2)assertEquals("setting:"+new String[]{"phone-remote","physical-remote","remote-test","remote-permission","wireless-pairing"}[k],focused());
   }
   key(21);assertSame(hub.tabs.get(i),activity.getCurrentFocus());
  }
  for(String required:new String[]{"interface-style","navigation","apps","screensaver","mirror","direction","system-bars","volume","audio-output","feature-management","support","calibration"})
   assertTrue(required,ids.contains("setting:"+required));
 }
 @Test public void televisionPopupFocusAndVolume()throws Exception{
  start(1920,1080,24);route("go","settings");
  android.media.AudioManager audio=activity.getSystemService(android.media.AudioManager.class);
  int before=audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
  for(String action:new String[]{"volume","remote-test","feature-management","poster-palette","scale","margin"}){
   route("hubAction",action);
   Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
   assertTrue(action,d.isShowing());
   View root=d.getWindow().getDecorView();
   assertNotNull(action,root.findViewWithTag("tv:popup"));
   assertNotNull(action,root.findFocus());
   if(action.equals("volume"))assertTrue(root.findFocus() instanceof android.widget.SeekBar);
   d.dismiss();waitForLayout();assertEquals("settings",field("page"));
  }
  assertEquals(before,audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC));
 }
 private void openSettingsTile()throws Exception{
  Dialog quick=(Dialog)field("trafficQuick");assertNotNull(quick);assertTrue(quick.isShowing());
  View tile=quick.getWindow().getDecorView().findViewWithTag("tv:quick:悦伴设置");
  assertNotNull(tile);assertTrue(tile.performClick());waitForLayout();assertEquals("settings",field("page"));
 }
 @Test public void homeQuickReentryStartsAtFirstCategory()throws Exception{
  start(1920,1080,24);
  focus("nav:settings");assertTrue(activity.getCurrentFocus().performClick());waitForLayout();
  openSettingsTile();assertEquals("settings:category:0",focused());
  for(int i=0;i<6;i++)key(20);
  assertEquals("settings:category:6",focused());
  activity.onBackPressed();waitForLayout();assertEquals("home",field("page"));
  openSettingsTile();assertEquals("settings:category:0",focused());
 }
 @Test public void editorBackRestoresRowAndCategoryUntilExit()throws Exception{
  start(1920,1080,24);route("go","settings");key(20);key(22);
  assertEquals("setting:wallpaper",focused());
  assertTrue(activity.getCurrentFocus().performClick());waitForLayout();assertNotEquals("settings",field("page"));
  activity.onBackPressed();waitForLayout();assertEquals("setting:wallpaper",focused());
  key(4);assertEquals("settings:category:1",focused());
  key(4);assertEquals("home",field("page"));
  route("go","settings");assertEquals("settings:category:0",focused());
 }
 @Test public void freshVisitIgnoresStaleItemButRerenderPreservesFocus()throws Exception{
  start(1920,1080,24);
  Bundle state=(Bundle)field("settingsState");
  state.putInt("hub.group",6);state.putBoolean("hub.content",true);
  state.putString("hub.item.0","launcher");state.putInt("hub.item.0.offset",400);
  state.putString("hub.item.6","support");
  route("go","settings");assertEquals("settings:category:0",focused());
  assertFalse(state.containsKey("hub.item.0.offset"));assertEquals("support",state.getString("hub.item.6"));
  key(22);key(20);key(20);assertEquals("setting:dock",focused());
  call("render");assertEquals("setting:dock",focused());
 }

 private ActivityController<PhonePairActivity> pairingPanel()throws Exception{
  Context context=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(context,AppleTvStyle.TELEVISION);
  Intent intent=new Intent(context,PhonePairActivity.class).putExtra(PhonePairActivity.FROM_SETTINGS,true);
  ActivityController<PhonePairActivity> pair=Robolectric.buildActivity(PhonePairActivity.class,intent).create().start().visible();
  PhonePairActivity a=pair.get();
  ViewGroup controls=(ViewGroup)a.findViewById(R.id.pair_close).getParent();
  ((TextView)controls.getChildAt(1)).setText("已有手机配对。用新手机扫码后，原手机的遥控权限将移交给新手机。");
  a.findViewById(R.id.pair_wifi).setVisibility(View.GONE);
  measurePair(a,1920,1080);
  a.onWindowFocusChanged(true);
  return pair;
 }
 private void measurePair(PhonePairActivity a,int w,int h){
  ViewGroup root=(ViewGroup)a.findViewById(R.id.pair_scroll).getParent();
  for(int i=0;i<2;i++){
   root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
   root.layout(0,0,w,h);
  }
 }
 private void pairKey(PhonePairActivity a,int key,int expected){
  a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
  a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
  assertSame(a.findViewById(expected),a.getCurrentFocus());
 }
 @Test public void pairedTvPanelFitsAllActionsWithoutClipping()throws Exception{
  try(ActivityController<PhonePairActivity> pair=pairingPanel()){
   PhonePairActivity a=pair.get();ScrollView panel=a.findViewById(R.id.pair_scroll);
   assertEquals("tv:popup",panel.getTag());
   for(int wifi:new int[]{View.GONE,View.VISIBLE,View.GONE}){
    a.findViewById(R.id.pair_wifi).setVisibility(wifi);measurePair(a,1920,1080);
    assertTrue(panel.getHeight()<=1080 && panel.getHeight()>0);
    assertTrue(panel.getChildAt(0).getHeight()<=panel.getHeight());
    Rect rect=new Rect();View last=a.findViewById(R.id.pair_forget);
    last.getDrawingRect(rect);panel.offsetDescendantRectToMyCoords(last,rect);
    assertTrue(rect.toString(),rect.bottom<panel.getHeight());
   }
  }
 }
 @Test public void tvPairDpadFocusDoesNotScrollOrResetOnWindowReturn()throws Exception{
  try(ActivityController<PhonePairActivity> pair=pairingPanel()){
   PhonePairActivity a=pair.get();
   assertSame(a.findViewById(R.id.pair_close),a.getCurrentFocus());
   pairKey(a,19,R.id.pair_close);pairKey(a,20,R.id.pair_toggle);
   a.onWindowFocusChanged(false);a.onWindowFocusChanged(true);
   assertSame(a.findViewById(R.id.pair_toggle),a.getCurrentFocus());
   pairKey(a,20,R.id.pair_forget);pairKey(a,20,R.id.pair_forget);
   pairKey(a,19,R.id.pair_toggle);pairKey(a,19,R.id.pair_close);
   assertEquals(0,a.findViewById(R.id.pair_scroll).getScrollY());
  }
 }
 @Test public void tvPairSkipsHiddenButtonsAndKeepsShortViewportBounded()throws Exception{
  try(ActivityController<PhonePairActivity> pair=pairingPanel()){
   PhonePairActivity a=pair.get();
   a.findViewById(R.id.pair_toggle).setVisibility(View.GONE);
   a.findViewById(R.id.pair_forget).setVisibility(View.GONE);
   a.findViewById(R.id.pair_wifi).setVisibility(View.VISIBLE);measurePair(a,1920,1080);
   pairKey(a,20,R.id.pair_close);pairKey(a,19,R.id.pair_wifi);
   a.findViewById(R.id.pair_wifi).setVisibility(View.GONE);
   a.onWindowFocusChanged(true);pairKey(a,20,R.id.pair_close);
   measurePair(a,540,320);ScrollView panel=a.findViewById(R.id.pair_scroll);
   assertTrue(panel.getWidth()<=540 && panel.getHeight()<=320);
   assertTrue(panel.getChildAt(0).getHeight()>panel.getHeight());
   measurePair(a,1920,1080);assertTrue(panel.getChildAt(0).getHeight()<=panel.getHeight());
  }
 }

 @Test public void televisionFormFocusDoesNotForceKeyboard()throws Exception{
  start(1920,1080,24);route("go","settings");
  for(String name:new String[]{"wireless-pairing","chooseWeatherCity","renameApp","renameNavigation","searchPicker"}){
   if(name.equals("wireless-pairing"))route("hubAction",name);
   else if(name.equals("renameNavigation")){
    call(name,new Class[]{String.class,NavigationPreferences.class},"home",new NavigationPreferences(activity,true));
    waitForLayout();
   }else if(name.equals("renameApp"))route(name,"local.test.app");
   else call(name);
   Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
   assertTrue(name,d.isShowing());
   assertTrue(name,d.getCurrentFocus() instanceof android.widget.EditText);
   android.widget.EditText input=(android.widget.EditText)d.getCurrentFocus();
   // Only the TV pairing fields have a local keypad and an explicit IME option.
   if(name.equals("wireless-pairing"))assertFalse(name,input.getShowSoftInputOnFocus());
   else assertTrue(name,input.getShowSoftInputOnFocus());
   assertEquals(name,android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
           d.getWindow().getAttributes().softInputMode & android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);
   if(name.equals("wireless-pairing"))assertEquals("配对端口",input.getHint().toString());
   d.cancel();waitForLayout();
  }
 }
 private void checkFunctionPanel(String action)throws Exception{
  route("hubAction",action);
  Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertTrue(d.isShowing());
  View first=d.getCurrentFocus();assertNotNull(first);
  assertTrue(first instanceof TextView);
  if(action.equals("feature-management"))assertEquals("feature:stream.discovery",first.getTag());
  else assertEquals("检查更新",((TextView)first).getText().toString());
  ScrollView scroll=(ScrollView)first.getParent().getParent();
  View body=scroll.getChildAt(0);
  assertTrue(action+" "+body.getHeight()+"/"+scroll.getHeight(),body.getHeight()<=scroll.getHeight());
  assertEquals(0,scroll.getScrollY());
  assertTrue(d.getWindow().getDecorView().getHeight()<=900);
  d.cancel();waitForLayout();
 }
 @Test public void televisionFiveFeaturesFitAboveClose()throws Exception{
  start(1920,1080,24);route("go","settings");checkFunctionPanel("feature-management");
 }
 private void openUpdateSettingsWithoutStartupCheck()throws Exception{
  // Set this before HomeActivity starts so a live check cannot race the panel under test.
  UpdateCenter.prefs(RuntimeEnvironment.getApplication()).edit().putBoolean("auto",false).commit();
  start(1920,1080,24);route("go","settings");
 }
 @Test public void televisionUpdateControlsFitAboveClose()throws Exception{
  openUpdateSettingsWithoutStartupCheck();
  boolean savedReady=UpdateCenter.ready,savedBusy=UpdateCenter.busy;
  try{
   UpdateCenter.busy=false;UpdateCenter.ready=true;
   checkFunctionPanel("check-update");
  }finally{UpdateCenter.ready=savedReady;UpdateCenter.busy=savedBusy;}
 }
 @Test public void televisionUpdateReturnsFocusAfterFailedCheckRefresh()throws Exception{
  openUpdateSettingsWithoutStartupCheck();
  boolean savedReady=UpdateCenter.ready,savedBusy=UpdateCenter.busy;
  String savedStatus=UpdateCenter.status;
  try{
   UpdateCenter.busy=true;UpdateCenter.ready=false;UpdateCenter.status="正在检查更新…";
   route("hubAction","check-update");
   Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
   assertNotNull(d);assertTrue(d.isShowing());
   try{
    assertTrue(d.getCurrentFocus() instanceof TextView);
    TextView status=(TextView)d.getCurrentFocus();
    assertEquals("正在检查更新…",status.getText().toString());

    String failure=UpdateCenter.failure(new java.net.UnknownHostException());
    UpdateCenter.status=failure;UpdateCenter.busy=false;
    assertSame(status,d.getCurrentFocus());
    assertEquals("正在检查更新…",status.getText().toString());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);
    assertEquals(failure,status.getText().toString());
    assertFalse(status.isFocusable());
    View check=d.getCurrentFocus();
    assertTrue(check instanceof TextView);
    assertTrue(check.isEnabled());
    assertEquals("检查更新",((TextView)check).getText().toString());
   }finally{d.cancel();}
  }finally{UpdateCenter.status=savedStatus;UpdateCenter.ready=savedReady;UpdateCenter.busy=savedBusy;}
 }

 @Test public void televisionMappingToolsHaveFocusBeforeFirstArrow()throws Exception{
  Context context=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(context,AppleTvStyle.TELEVISION);
  Intent intent=new Intent(context,RemoteLearningActivity.class).putExtra("poster-control-glass",true);
  try(ActivityController<RemoteLearningActivity> c=Robolectric.buildActivity(RemoteLearningActivity.class,intent).setup().visible().windowFocusChanged(true)){
   RemoteLearningActivity a=c.get();
   a.showMappingTools();
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals("back",a.getCurrentFocus().getTag());
   View second=a.getWindow().getDecorView().findViewWithTag("bluetooth");
   assertSame(second,a.getCurrentFocus().focusSearch(View.FOCUS_DOWN));
   assertTrue(second.requestFocusFromTouch());
   c.pause().resume().windowFocusChanged(true);
   assertEquals("bluetooth",a.getCurrentFocus().getTag());
  }
 }

 @Test public void televisionWallpaperUploadFocusAfterLoadingAndExpiry()throws Exception{
  Context context=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(context,AppleTvStyle.TELEVISION);
  try(ActivityController<WallpaperUploadActivity> c=Robolectric.buildActivity(WallpaperUploadActivity.class).setup().visible().windowFocusChanged(true)){
   WallpaperUploadActivity a=c.get();
   Field worker=PhoneSetupActivity.class.getDeclaredField("worker");worker.setAccessible(true);
   ((ExecutorService)worker.get(a)).submit(()->{}).get(5,TimeUnit.SECONDS);
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   Method show=PhoneSetupActivity.class.getDeclaredMethod("showCode",Bitmap.class);
   show.setAccessible(true);show.invoke(a,Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888));
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals("完成并返回",((TextView)a.getCurrentFocus()).getText().toString());
   Field generation=PhoneSetupActivity.class.getDeclaredField("generation");generation.setAccessible(true);
   Method failed=PhoneSetupActivity.class.getDeclaredMethod("failed",int.class,String.class);
   failed.setAccessible(true);failed.invoke(a,generation.getInt(a),"本次扫码配置已结束。");
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals("重新生成二维码",((TextView)a.getCurrentFocus()).getText().toString());
  }
 }
 @Test public void manualGameFromEditor235()throws Exception{
  start(1920,1080,24);
  String first=focused();assertTrue(first,first.startsWith("apps:pin:"));
  String id=first.substring("apps:pin:".length());
  String pkg=ComponentName.unflattenFromString(id).getPackageName();
  assertTrue(pkg,pkg.startsWith("fixture.tv."));
  long t=SystemClock.uptimeMillis();
  assertTrue(activity.getCurrentFocus().dispatchKeyEvent(new KeyEvent(t,t+600,0,23,1,0,-1,0,KeyEvent.FLAG_LONG_PRESS)));
  waitForLayout();assertEquals("edit:"+id,field("page"));
  for(boolean add:new boolean[]{true,false}){
   if(!add)route("go","edit:"+id);
   assertTrue(tag(add?"row:加入游戏库":"row:移出游戏库").performClick());waitForLayout();
   assertEquals(add,new HomeStore(activity).games().contains(id));
   route("topPage","games");
   assertEquals("games",field("page"));
   assertEquals("game card after add="+add,add,tag("game:card:app:"+pkg)!=null);
  }
 }
}
