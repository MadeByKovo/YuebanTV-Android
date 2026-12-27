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

/** Real TV drawer: open, scroll and close without launching an application. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class Wallpaper251Test {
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
 private void start(WallpaperMode mode, boolean video)throws Exception{
  int w=1920,h=1080,count=24;
  width=w;height=h;fixtures=count;
  Field instance=PhoneRemoteHost.class.getDeclaredField("instance");
  instance.setAccessible(true);instance.set(null,null);
  Context ctx=RuntimeEnvironment.getApplication();
  seed(ctx);
  mode.select(ctx);
  ctx.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",video).commit();
  new PetSettingsRepository(ctx).enabled(true);
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  new HomeStore(ctx).reduceMotion(false);
  Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(ctx,HomeActivity.class);
  controller=Robolectric.buildActivity(HomeActivity.class,home).setup().visible().windowFocusChanged(true);
  activity=controller.get();waitForLayout();key(22);
 }
 private void waitForLayout()throws Exception{for(int i=0;i<3;i++)settle();}
 @After public void close(){if(controller!=null)controller.pause().stop().destroy();}
 private void call(String name)throws Exception{call(name,new Class[]{});waitForLayout();}
 private void route(String name,String id)throws Exception{call(name,new Class[]{String.class},id);waitForLayout();}
 private void key(int code)throws Exception{
  long t=SystemClock.uptimeMillis();
  activity.dispatchKeyEvent(new KeyEvent(t,t,0,code,0));activity.dispatchKeyEvent(new KeyEvent(t,t+1,1,code,0));
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(520,TimeUnit.MILLISECONDS);waitForLayout();
 }

 private AerialWallpaper aerial()throws Exception{return (AerialWallpaper)field("aerial");}
 private boolean active(AerialWallpaper view)throws Exception{
  Field f=AerialWallpaper.class.getDeclaredField("playbackActive");
  f.setAccessible(true);return f.getBoolean(view);
 }
 private void cycle(WallpaperMode mode)throws Exception{
  start(mode,true);
  AerialWallpaper wall=aerial();
  assertNotNull(wall);assertTrue(active(wall));
  Field ready=AerialWallpaper.class.getDeclaredField("frameReady");
  ready.setAccessible(true);ready.setBoolean(wall,true);wall.setFrameVisible(true);
  String origin=focused();
  for(int i=0;i<2;i++){
   key(20);
   assertNotNull(tag("drawer:sheet"));assertSame(wall,aerial());
   assertFalse(active(wall));assertEquals(1f,wall.getAlpha(),0f);
   key(4);
   assertNull(tag("drawer:sheet"));assertSame(wall,aerial());
   assertTrue(active(wall));assertEquals(1f,wall.getAlpha(),0f);
   assertEquals(origin,focused());assertEquals(mode,WallpaperMode.current(activity));
  }
 }
 @Test public void originalRetainsFrameAndFocus()throws Exception{cycle(WallpaperMode.ORIGINAL);}
 @Test public void balancedRetainsFrameAndFocus()throws Exception{cycle(WallpaperMode.BALANCED);}
 @Test public void refreshAndResumeWhileCoveredStayPaused()throws Exception{
  start(WallpaperMode.ORIGINAL,true);
  key(20);
  AerialWallpaper first=aerial();
  call("render");
  assertSame(first,aerial());assertFalse(active(first));
  controller.pause();assertNull(aerial());
  controller.resume().windowFocusChanged(true);waitForLayout();
  assertNotNull(tag("drawer:sheet"));assertNotSame(first,aerial());assertFalse(active(aerial()));
  key(4);assertNull(tag("drawer:sheet"));assertTrue(active(aerial()));
 }
 @Test public void energySavingNeverCreatesPlayer()throws Exception{
  start(WallpaperMode.STILL,true);
  Field player=AerialWallpaper.class.getDeclaredField("player");player.setAccessible(true);
  key(20);assertNotNull(tag("drawer:sheet"));assertNull(player.get(aerial()));
  key(4);assertNull(tag("drawer:sheet"));assertNull(player.get(aerial()));
  assertEquals(WallpaperMode.STILL,WallpaperMode.current(activity));
 }
 @Test public void staticWallpaperAndPetKeepExistingLifecycle()throws Exception{
  start(WallpaperMode.ORIGINAL,false);
  FlipPetController pet=(FlipPetController)field("flipPet");
  assertNull(aerial());assertTrue(pet.running);
  key(20);assertNotNull(tag("drawer:sheet"));assertFalse(pet.running);assertNull(aerial());
  key(4);assertNull(tag("drawer:sheet"));assertTrue(pet.running);assertNull(aerial());
 }
}
