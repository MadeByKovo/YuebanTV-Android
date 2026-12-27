package local.yueban.independent;
import android.app.Dialog;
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

/** TV column navigation through the real HomeActivity and quick panel. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",shadows={TvPoster227Test.WindowFocusShadow.class,Stream196Test.Arm.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class ColumnFocus247Test {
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
  width=w;height=h;fixtures=count;
  Field instance=PhoneRemoteHost.class.getDeclaredField("instance");
  instance.setAccessible(true);instance.set(null,null);
  Context ctx=RuntimeEnvironment.getApplication();
  seed(ctx);
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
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
 @Before public void boot()throws Exception{
  org.robolectric.shadows.ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
  Context ctx=RuntimeEnvironment.getApplication();
  ctx.getSharedPreferences("game_library",0).edit()
      .putString("discovered","[{\"id\":\"local-a\",\"title\":\"A\",\"platform\":\"Switch\"},{\"id\":\"local-b\",\"title\":\"B\",\"platform\":\"Switch\"}]")
      .putString("uri:local-a","content://fixture/a").putString("uri:local-b","content://fixture/b").commit();
  new NavigationPreferences(ctx).add("pcstream");
  start(1920,1080,36);
 }
 private void tab(String page)throws Exception{
  focus("nav:"+page);
  assertTrue(tag("nav:"+page).performClick());waitForLayout();
  assertEquals(page,field("page"));assertEquals("nav:"+page,focused());
  assertTrue(tag(focused()).isSelected());
 }
 private Dialog menu(int code)throws Exception{
  String page=(String)field("page");key(code);assertEquals(page,field("page"));
  Dialog d=(Dialog)field("trafficQuick");assertNotNull(d);assertTrue(d.isShowing());
  assertNotNull(d.getWindow().getDecorView().findFocus());return d;
 }
 private void back(Dialog d,String expected)throws Exception{
  d.onBackPressed();waitForLayout();assertFalse(d.isShowing());assertEquals(expected,focused());
 }
 @Test public void focusIsIndependentFromSelectedColumn()throws Exception{
  for(String page:new String[]{"games","library","pcstream"}){
   tab(page);key(22);assertNotEquals("nav:"+page,focused());
   assertTrue(tag("nav:"+page).isSelected());assertFalse(tag(focused()).isSelected());
   assertEquals(page,field("page"));key(21);assertEquals("nav:"+page,focused());
  }
 }
 @Test public void gamesKeepRowAndSelectionAcrossMenu()throws Exception{
  tab("games");key(20);focus("game:card:local-b");
  back(menu(82),"game:card:local-b");
  assertTrue(tag("game:card:local-b").isSelected());key(19);assertEquals("game:card:local-a",focused());
 }
 @Test public void gamesKeepFilterAndReturnToToolbar()throws Exception{
  tab("games");key(20);focus("game:category:favorites");
  assertTrue(tag(focused()).performClick());waitForLayout();
  assertTrue(tag("game:category:favorites").isSelected());
  back(menu(82),"game:category:favorites");
  key(19);assertEquals("nav:games",focused());key(20);assertEquals("game:category:favorites",focused());
 }
 @Test public void appsMoreReturnsFromTab()throws Exception{
  tab("library");key(20);assertTrue(focused(),focused().startsWith("apps:pin:"));
  focus("apps:open");key(19);assertEquals("nav:library",focused());key(20);assertEquals("apps:open",focused());
 }
 @Test public void applicationsKeepScrolledCard()throws Exception{
  tab("library");key(20);
  List<List<View>> rows=(List<List<View>>)field("focusRows");
  String last=(String)rows.get(rows.size()-1).get(0).getTag();
  focus(last);waitForLayout();
  int y=tag("browse:viewport").getScrollY();assertTrue(y>0);
  back(menu(82),last);assertEquals(y,tag("browse:viewport").getScrollY());
 }
 @Test public void streamToolIsRememberedAcrossTabs()throws Exception{
  tab("pcstream");key(20);assertEquals("pcstream:stream-retry",focused());
  focus("pcstream:stream-help");tab("games");tab("pcstream");key(20);
  assertEquals("pcstream:stream-help",focused());
 }
 @Test public void startButtonOpensQuickFromStream()throws Exception{
  tab("pcstream");key(20);focus("pcstream:stream-controller");
  back(menu(KeyEvent.KEYCODE_BUTTON_START),"pcstream:stream-controller");
 }
 @Test public void nestedSettingsReturnToMenuThenOrigin()throws Exception{
  tab("library");key(20);key(22);String original=focused();
  Dialog d=menu(82);
  assertTrue(d.getWindow().getDecorView().findViewWithTag("tv:quick:悦伴设置").performClick());waitForLayout();
  assertEquals("settings",field("page"));key(4);assertEquals("library",field("page"));
  Dialog again=(Dialog)field("trafficQuick");assertNotNull(again);
  assertEquals("tv:quick:悦伴设置",again.getWindow().getDecorView().findFocus().getTag());
  back(again,original);
 }
 @Test public void longPressRemainsEditorOnly()throws Exception{
  tab("library");key(20);String id=focused().substring("apps:pin:".length());
  long t=SystemClock.uptimeMillis();
  assertTrue(activity.getCurrentFocus().dispatchKeyEvent(new KeyEvent(t,t+600,0,23,1,0,-1,0,KeyEvent.FLAG_LONG_PRESS)));
  waitForLayout();assertEquals("edit:"+id,field("page"));assertNull(field("trafficQuick"));
 }
 @Test public void unavailableStreamActionsSkipToLiveControlAndBack()throws Exception{
  tab("pcstream");
  for(String s:new String[]{"retry","add","settings"})tag("pcstream:stream-"+s).setEnabled(false);
  key(20);assertEquals("pcstream:stream-controller",focused());
  key(19);assertEquals("nav:pcstream",focused());
 }
 @Test public void appOpenerSurvivesOverlayAndDrawer()throws Exception{
  tab("library");key(20);focus("apps:open");
  back(menu(82),"apps:open");assertTrue(tag("apps:open").performClick());waitForLayout();
  assertNotNull(tag("drawer:sheet"));key(4);assertNull(tag("drawer:sheet"));assertEquals("apps:open",focused());
 }
 @Test public void navigationHighlightRemainsSeparateAfterMenu()throws Exception{
  tab("games");key(22);String hover=focused();assertNotEquals("nav:games",hover);
  back(menu(82),hover);assertFalse(tag(hover).isSelected());assertTrue(tag("nav:games").isSelected());
 }
 @Test public void directSettingsStillOpensWithoutOverlay()throws Exception{
  tab("games");focus("nav:settings");assertTrue(tag("nav:settings").performClick());waitForLayout();
  assertEquals("settings",field("page"));assertNull(field("trafficQuick"));
  key(4);assertEquals("games",field("page"));assertEquals("nav:settings",focused());
 }
 @Test public void streamMissingHostDoesNotStealNavigationFocus()throws Exception{
  tab("pcstream");key(20);
  com.limelight.nvstream.http.ComputerDetails pc=new com.limelight.nvstream.http.ComputerDetails();
  pc.name=pc.uuid="fixture";pc.state=com.limelight.nvstream.http.ComputerDetails.State.ONLINE;
  ((StreamPane)tag("pcstream:page")).update(pc);waitForLayout();
  focus("pcstream:stream-pc-fixture");call("render");
  focus("nav:library");((StreamPane)tag("pcstream:page")).update(pc);waitForLayout();
  assertEquals("nav:library",focused());assertTrue(tag("nav:pcstream").isSelected());
 }
}
