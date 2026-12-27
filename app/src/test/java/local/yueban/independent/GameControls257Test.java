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

/** Game controls through the TV toolbar, game menus and persisted marks. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",shadows={TvPoster227Test.WindowFocusShadow.class,Stream196Test.Arm.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class GameControls257Test {
 private ActivityController<HomeActivity> controller;
 private HomeActivity activity;
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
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
            if(i==0)a.applicationInfo.category=android.content.pm.ApplicationInfo.CATEGORY_GAME;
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
  new HomeStore(ctx).game("fixture.tv.sample0/fixture.tv.sample0.Main");
  start(1920,1080,4);
 }
 private void tab(String page)throws Exception{
  focus("nav:"+page);
  assertTrue(tag("nav:"+page).performClick());waitForLayout();
  assertEquals(page,field("page"));assertEquals("nav:"+page,focused());
  assertTrue(tag(focused()).isSelected());
 }
 private static final String A="game:card:local-a",B="game:card:local-b",APP="game:card:app:fixture.tv.sample0";
 private GameControls marks(){return new GameControls(activity);}
 private Dialog dialog(){
  Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertNotNull(d);assertTrue(d.isShowing());return d;
 }
 private TextView text(View root,String value){
  if(root instanceof TextView && ((TextView)root).getText().toString().equals(value))return (TextView)root;
  if(root instanceof ViewGroup){
   ViewGroup group=(ViewGroup)root;
   for(int i=0;i<group.getChildCount();i++){
    TextView v=text(group.getChildAt(i),value);if(v!=null)return v;
   }
  }
  return null;
 }
 private void choose(String value)throws Exception{
  TextView item=text(dialog().getWindow().getDecorView(),value);
  assertNotNull(value,item);assertTrue(item.performClick());waitForLayout();
 }
 private void click(String id)throws Exception{
  focus(id);assertTrue(tag(id).performClick());waitForLayout();
 }
 private void filter(String current,String next)throws Exception{
  click("game:category:"+current);
  Dialog d=dialog();
  View target=d.getWindow().getDecorView().findViewWithTag("game:source:"+next);
  assertNotNull(target);assertTrue(target.performClick());waitForLayout();
  assertFalse(d.isShowing());assertTrue(tag("game:category:"+next).isSelected());
 }
 private void edit(String target,String current,String option)throws Exception{
  focus(target);assertTrue(tag(target).performLongClick());waitForLayout();
  choose("操作方式 · "+current);choose(option);
 }
 private void status(String id,String status){
  assertNotNull(id,tag(id));assertTrue(tag(id).getContentDescription().toString(),tag(id).getContentDescription().toString().endsWith("，"+status));
 }
 private void empty(String title){
  assertNull(tag(A));assertNull(tag(B));assertNull(tag(APP));
  assertEquals("0 / 0",((TextView)tag("game:position")).getText().toString());
  assertNotNull(title,text(activity.getWindow().getDecorView(),title));
 }
 private void counts(String current,int pad,int remote,int unknown)throws Exception{
  click("game:category:"+current);
  Dialog d=dialog();
  String[] keys={GameControls.PAD,GameControls.REMOTE,GameControls.UNKNOWN};
  String[] labels={"手柄  "+pad,"遥控器  "+remote,"未确认  "+unknown};
  for(int i=0;i<keys.length;i++){
   TextView option=d.getWindow().getDecorView().findViewWithTag("game:source:"+keys[i]);
   assertNotNull(keys[i],option);
   assertEquals(keys[i].equals(current),option.isSelected());
   assertEquals(labels[i]+(keys[i].equals(current)?"   ✓":""),option.getText().toString());
  }
  d.onBackPressed();waitForLayout();
 }
 @Test public void unknownGamesStayVisibleOnlyInUnconfirmedAndAll()throws Exception{
  tab("games");assertNotNull(tag(A));assertNotNull(tag(B));assertNotNull(tag(APP));
  filter("source","gamepad");empty("暂无已确认支持手柄的游戏");
  filter("gamepad","remote");empty("暂无已确认支持遥控器的游戏");
  filter("remote",GameControls.UNKNOWN);status(A,"未确认");status(B,"未确认");status(APP,"未确认");
  click("game:category:all");assertNotNull(tag(A));assertNotNull(tag(B));assertNotNull(tag(APP));
  assertTrue(marks().snapshot().isEmpty());
 }
 @Test public void sourceMenuIsReachableByDpadAndBackDoesNotSelect()throws Exception{
  tab("games");click("game:category:source");
  Dialog d=dialog();
  for(int i=0;i<4;i++){
   d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,20));
   d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,20));
  }
  assertEquals("game:source:remote",d.getCurrentFocus().getTag());
  d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
  d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN));
  assertEquals("game:source:unconfirmed",d.getCurrentFocus().getTag());
  d.onBackPressed();waitForLayout();
  assertEquals("game:category:source",focused());assertTrue(tag("game:category:all").isSelected());
 }
 @Test public void padAndRemoteIncludeOnlyConfirmedMatches()throws Exception{
  marks().mark("file:local-a",1);marks().mark("file:local-b",2);
  tab("games");filter("source","gamepad");status(A,"已确认");assertNull(tag(B));assertNull(tag(APP));
  filter("gamepad","remote");assertNull(tag(A));status(B,"已确认");assertNull(tag(APP));
  filter("remote",GameControls.UNKNOWN);assertNull(tag(A));assertNull(tag(B));status(APP,"未确认");
  click("game:category:all");assertNotNull(tag(A));assertNotNull(tag(B));assertNotNull(tag(APP));
 }
 @Test public void fileMarkAndResetThroughLongPress()throws Exception{
  tab("games");edit(B,"未确认","仅手柄");
  assertEquals(1,GameControls.value(marks().snapshot(),"file:local-b"));
  filter("source","gamepad");status(B,"已确认");assertNull(tag(A));assertNull(tag(APP));
  assertEquals(0,((PosterGameList.Line)tag(B)).index);
  edit(B,"仅手柄","未确认");empty("暂无已确认支持手柄的游戏");
  assertEquals("game:category:gamepad",focused());assertTrue(marks().snapshot().isEmpty());
  counts("gamepad",0,0,3);filter("gamepad",GameControls.UNKNOWN);status(B,"未确认");
 }
 @Test public void appSupportsBothAndExcludesUnknownFiles()throws Exception{
  tab("games");edit(APP,"未确认","手柄和遥控器");
  filter("source","gamepad");status(APP,"已确认");assertEquals(0,((PosterGameList.Line)tag(APP)).index);
  assertNull(tag(A));assertNull(tag(B));
  filter("gamepad","remote");status(APP,"已确认");assertEquals(0,((PosterGameList.Line)tag(APP)).index);
  assertNull(tag(A));assertNull(tag(B));
  filter("remote",GameControls.UNKNOWN);assertNull(tag(APP));status(A,"未确认");status(B,"未确认");
  assertTrue(new HomeStore(activity).recentGames(Collections.singleton("fixture.tv.sample0")).isEmpty());
 }
 @Test public void gridAndListShareMarksAndAnchor()throws Exception{
  tab("games");filter("source",GameControls.UNKNOWN);click("game:view");
  assertTrue(tag("game:shelf") instanceof PosterGameGrid);
  edit(B,"未确认","仅遥控器");assertNull(tag(B));status(A,"未确认");status(APP,"未确认");
  filter(GameControls.UNKNOWN,"remote");status(B,"已确认");assertNull(tag(A));assertNull(tag(APP));
  assertNotNull(text(tag(B),"已确认"));click("game:view");status(B,"已确认");
  assertNull(tag(A));assertNull(tag(APP));
  assertTrue(tag(B).isSelected());assertTrue(tag("game:category:remote").isSelected());
 }
 @Test public void changingToOppositeRestoresCategory()throws Exception{
  marks().mark("file:local-a",2);marks().mark("file:local-b",2);
  tab("games");filter("source","remote");edit(A,"仅遥控器","仅手柄");status(B,"已确认");
  assertNull(tag(A));assertEquals("game:category:remote",focused());
  click("game:category:all");assertNotNull(tag(A));
 }
 @Test public void cancelledEditorLeavesGameUntouched()throws Exception{
  tab("games");focus(A);assertTrue(tag(A).performLongClick());waitForLayout();
  choose("操作方式 · 未确认");dialog().onBackPressed();waitForLayout();
  assertTrue(marks().snapshot().isEmpty());assertTrue(tag(A).isSelected());
 }
 @Test public void identityIsSeparateForFileAndComponentAndInvalidIsUnknown(){
  ComponentName component=new ComponentName("x","x.Main");
  String app=GameControls.key(null,new AppCatalog.Entry(component,"g",null,null));
  String file=GameControls.key(new GameLibrary.Game(component.flattenToString(),"g","","Switch","",false),null);
  assertNotEquals(app,file);marks().mark(file,3);
  assertEquals(0,GameControls.value(marks().snapshot(),app));
  for(Object invalid:new Object[]{-1,4,"1",true})assertEquals(0,GameControls.value(Collections.singletonMap(app,invalid),app));
 }
 @Test public void previousCategoriesAndPlatformPreferenceRemainIndependent()throws Exception{
  GameLibrary lib=new GameLibrary(activity);String saved=lib.filter();
  marks().mark("file:local-a",2);tab("games");filter("source","gamepad");
  assertNull(tag(A));filter("gamepad","Switch");assertNotNull(tag(A));assertNotNull(tag(B));assertNull(tag(APP));
  click("game:category:favorites");assertNull(tag(A));assertNull(tag(B));assertNull(tag(APP));
  click("game:category:recent");assertNull(tag(A));assertNull(tag(APP));assertEquals(saved,lib.filter());
 }
 @Test public void emptyFiltersKeepCountsAndMessageAcrossListAndGrid()throws Exception{
  tab("games");counts("source",0,0,3);
  filter("source","gamepad");empty("暂无已确认支持手柄的游戏");counts("gamepad",0,0,3);
  click("game:view");assertTrue(tag("game:shelf") instanceof PosterGameGrid);
  empty("暂无已确认支持手柄的游戏");
  filter("gamepad","remote");empty("暂无已确认支持遥控器的游戏");counts("remote",0,0,3);
  filter("remote",GameControls.UNKNOWN);counts(GameControls.UNKNOWN,0,0,3);status(APP,"未确认");
 }
 @Test public void countsIncludeBothInEachFilterWithoutDuplicatingAll()throws Exception{
  marks().mark("file:local-a",1);marks().mark("file:local-b",2);
  tab("games");counts("source",1,1,1);
  edit(APP,"未确认","手柄和遥控器");counts("source",2,2,0);
  filter("source","gamepad");counts("gamepad",2,2,0);status(A,"已确认");status(APP,"已确认");assertNull(tag(B));
  filter("gamepad","remote");counts("remote",2,2,0);status(B,"已确认");status(APP,"已确认");assertNull(tag(A));
  filter("remote",GameControls.UNKNOWN);empty("暂无未确认的游戏");
  click("game:category:all");focus(APP);
  assertEquals("3 / 3",((TextView)tag("game:position")).getText().toString());
  assertEquals(0,((PosterGameList.Line)tag(A)).index);assertEquals(1,((PosterGameList.Line)tag(B)).index);
 }
 @Test public void staleAndMalformedMarksDoNotInflateCounts()throws Exception{
  SharedPreferences prefs=activity.getSharedPreferences("game_controls_v1",0);
  assertTrue(prefs.edit().putInt("file:removed",3).putInt("app:removed/removed.Main",1)
      .putString("file:local-a","1").putInt("file:local-b",4)
      .putInt("app:fixture.tv.sample0/fixture.tv.sample0.Main",2).commit());
  Map<String,?> before=prefs.getAll();
  tab("games");counts("source",0,1,2);filter("source","gamepad");empty("暂无已确认支持手柄的游戏");
  filter("gamepad","remote");status(APP,"已确认");assertNull(tag(A));assertNull(tag(B));
  filter("remote",GameControls.UNKNOWN);status(A,"未确认");status(B,"未确认");assertNull(tag(APP));
  counts(GameControls.UNKNOWN,0,1,2);assertEquals(before,prefs.getAll());
 }
 @Test public void confirmingLastUnknownInGridReturnsFocusToFilter()throws Exception{
  marks().mark("file:local-a",1);marks().mark("file:local-b",2);
  tab("games");filter("source",GameControls.UNKNOWN);click("game:view");
  assertTrue(tag("game:shelf") instanceof PosterGameGrid);status(APP,"未确认");
  edit(APP,"未确认","手柄和遥控器");empty("暂无未确认的游戏");
  assertEquals("game:category:unconfirmed",focused());counts(GameControls.UNKNOWN,2,2,0);
  click("game:view");empty("暂无未确认的游戏");
  filter(GameControls.UNKNOWN,"remote");status(APP,"已确认");status(B,"已确认");assertNull(tag(A));
 }
}
