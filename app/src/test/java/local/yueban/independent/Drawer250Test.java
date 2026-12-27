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
public class Drawer250Test {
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

 private static long now(){return System.nanoTime();}
 private static double ms(long start){return (now()-start)/1e6;}
 private void exercise(int count)throws Exception{
  start(1920,1080,count);
  key(22);
  String origin=focused();
  Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(bitmap);
  try{
   for(int cycle=0;cycle<4;cycle++){
    View before=tag("home:shortcuts");
    long t=now();
    key(20);
    double open=ms(t);
    View sheet=tag("drawer:sheet");
    assertNotNull(sheet);
    assertNotNull(before);
    assertSame(before,tag("home:shortcuts"));
    assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,((ViewGroup)field("body")).getDescendantFocusability());
    assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,((View)field("body")).getImportantForAccessibility());
    assertTrue(focused().startsWith("apps:all:"));
    ScrollView scroll=(ScrollView)field("drawerScroll");
    ViewGroup grid=(ViewGroup)scroll.getChildAt(0);
    int all=0,visible=0;
    for(int i=0;i<grid.getChildCount();i++){
     ViewGroup row=(ViewGroup)grid.getChildAt(i);
     for(int j=0;j<row.getChildCount();j++){
      View cell=row.getChildAt(j);
      if(cell.getTag()==null)continue;
      all++;
      if(row.getTop()<scroll.getHeight())visible++;
     }
    }
    t=now();sheet.getBackground().draw(canvas);double glass=ms(t);
    t=now();sheet.draw(canvas);double draw=ms(t);
    if(cycle==0)shot("drawer"+count,sheet);
    t=now();
    int distance=grid.getHeight()-scroll.getHeight();
    for(int step=1;step<=6;step++){
     scroll.scrollTo(0,Math.max(0,distance)*step/6);
     sheet.draw(canvas);
    }
    double scrollTime=ms(t)/6;
    assertTrue(count<30 || scroll.getScrollY()>0);
    scroll.scrollTo(0,0);
    t=now();key(4);double close=ms(t);
    assertNull(tag("drawer:sheet"));assertEquals(origin,focused());
    assertSame(before,tag("home:shortcuts"));
    assertNull(field("overviewRows"));
    assertNull(field("drawerBindings"));
    assertNull(field("drawerScroll"));
    assertNotEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,((ViewGroup)field("body")).getDescendantFocusability());
    assertNotEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,((View)field("body")).getImportantForAccessibility());
    System.out.printf(Locale.US,"DRAWER %d %d cards=%d visible=%d open=%.2f glass=%.2f draw=%.2f scroll=%.2f close=%.2f homeRebuilt=%b%n",
       count,cycle,all,visible,open,glass,draw,scrollTime,close,before!=tag("home:shortcuts"));
   }
  }finally{bitmap.recycle();}
 }
 @Test public void renderDuringScrollReplacesOverview()throws Exception{
  start(1920,1080,48);
  key(22);
  String origin=focused();
  View old=tag("home:shortcuts");
  key(20);
  for(int i=0;i<5;i++)key(20);
  String entry=focused();
  assertTrue(entry.startsWith("apps:all:"));
  assertSame(old,tag("home:shortcuts"));
  call("render");
  assertNotSame(old,tag("home:shortcuts"));
  assertNull(field("overviewRows"));
  assertEquals(entry,focused());
  key(4);
  assertEquals(origin,focused());
  View current=tag("home:shortcuts");
  key(20);
  assertNotNull(tag("drawer:sheet"));
  key(4);
  assertSame(current,tag("home:shortcuts"));
  assertEquals(origin,focused());
 }
 @Test public void regularGrid()throws Exception{exercise(24);}
 @Test public void largeGrid()throws Exception{exercise(120);}
}
