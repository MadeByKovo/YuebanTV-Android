package local.yueban.independent;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.os.Looper;
import java.time.Duration;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowActivity;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w400dp-h400dp-mdpi",shadows=LauncherEntryTest.FocusedActivity.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class LauncherEntryTest {
 @Implements(Activity.class) public static class FocusedActivity extends ShadowActivity {
  @Implementation protected boolean hasWindowFocus(){return true;}
 }
 private Context context;
 @Before public void setUp(){
  context=RuntimeEnvironment.getApplication();
  ResolveInfo info=new ResolveInfo();info.activityInfo=new ActivityInfo();
  info.activityInfo.packageName="com.phoenix.read";info.activityInfo.name="com.phoenix.read.Main";info.activityInfo.enabled=true;info.activityInfo.exported=true;
  Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("com.phoenix.read"),info);
 }
 private Intent oldIcon(){return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(context,SplitHomeActivity.class);}
 private void advance(){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));}
 @Test @Config(qualifiers="zh-rCN-w400dp-h400dp-mdpi") public void packageHasOnlyOneNormalLauncher(){
  List<ResolveInfo> entries=context.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.getPackageName()),0);
  assertEquals(1,entries.size());assertEquals(HomeActivity.class.getName(),entries.get(0).activityInfo.name);
  assertEquals(BuildConfig.COEXIST_TEST ? "悦伴 RC1 Test" : "悦伴",context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
 }
 @Test @Config(qualifiers="en-rUS-w400dp-h400dp-mdpi") public void englishLauncherLabelUsesDistributionName(){
  assertEquals(BuildConfig.COEXIST_TEST ? "悦伴 RC1 Test" : "Yueban",
      context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
 }
 @Test public void cachedSplitIconReturnsHomeWithoutPartner(){
  ActivityController<SplitHomeActivity> c=Robolectric.buildActivity(SplitHomeActivity.class,oldIcon()).create().start().visible();
  try{c.get().onWindowFocusChanged(true);advance();Intent next=Shadows.shadowOf(c.get()).getNextStartedActivity();assertNotNull(next);assertEquals(HomeActivity.class.getName(),next.getComponent().getClassName());assertTrue(c.get().isFinishing());assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());}finally{c.stop().destroy();}
 }
 @Test public void implicitSplitEntryDoesNotOpenPartner(){
  ActivityController<SplitHomeActivity> c=Robolectric.buildActivity(SplitHomeActivity.class).create().start().visible();
  try{c.get().onWindowFocusChanged(true);advance();assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());}finally{c.stop().destroy();}
 }
 @Test public void explicitInAppSplitStillOpensPartner(){
  ActivityController<SplitHomeActivity> c=Robolectric.buildActivity(SplitHomeActivity.class,SplitHomeActivity.splitIntent(context)).create().start().visible();
  try{c.get().onWindowFocusChanged(true);advance();Intent next=Shadows.shadowOf(c.get()).getNextStartedActivity();assertNotNull(next);assertEquals("com.phoenix.read",next.getComponent().getPackageName());assertTrue((next.getFlags()&Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)!=0);}finally{c.stop().destroy();}
 }
 @Test public void cachedIconCancelsPendingPartner(){
  ActivityController<SplitHomeActivity> c=Robolectric.buildActivity(SplitHomeActivity.class,SplitHomeActivity.splitIntent(context)).create().start().visible();
  try{c.get().onWindowFocusChanged(true);c.newIntent(oldIcon());advance();assertEquals(HomeActivity.class.getName(),Shadows.shadowOf(c.get()).getNextStartedActivity().getComponent().getClassName());assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());}finally{c.stop().destroy();}
 }
 @Test public void controlsIntentCancelsPendingPartner(){
  ActivityController<SplitHomeActivity> c=Robolectric.buildActivity(SplitHomeActivity.class,SplitHomeActivity.splitIntent(context)).create().start().visible();
  try{c.get().onWindowFocusChanged(true);c.newIntent(SplitHomeActivity.splitIntent(context).putExtra("remote_action","split_controls"));advance();assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());}finally{c.stop().destroy();}
 }
}
