package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class NativeAppLaunchTest {
 @Test public void taskResetModesStayOnExistingPath(){
  ActivityInfo info=new ActivityInfo();assertTrue(NativeAppLaunch.safeMode(info));
  for(int mode:new int[]{ActivityInfo.LAUNCH_SINGLE_TOP,ActivityInfo.LAUNCH_SINGLE_TASK,ActivityInfo.LAUNCH_SINGLE_INSTANCE}){info.launchMode=mode;assertFalse(NativeAppLaunch.safeMode(info));}
  info.launchMode=ActivityInfo.LAUNCH_MULTIPLE;
  info.flags=ActivityInfo.FLAG_CLEAR_TASK_ON_LAUNCH;assertFalse(NativeAppLaunch.safeMode(info));
  info.flags=ActivityInfo.FLAG_FINISH_ON_TASK_LAUNCH;assertFalse(NativeAppLaunch.safeMode(info));
 }
 @Test public void onlyFocusedUnlockedInnerRouteIsEligible(){
  assertTrue(NativeAppLaunch.eligible(true,false,0,true,true,false));
  assertFalse(NativeAppLaunch.eligible(false,false,0,true,true,false));
  assertFalse(NativeAppLaunch.eligible(true,true,0,true,true,false));
  assertFalse(NativeAppLaunch.eligible(true,false,1,true,true,false));
  assertFalse(NativeAppLaunch.eligible(true,false,0,false,true,false));
  assertFalse(NativeAppLaunch.eligible(true,false,0,true,false,false));
  assertFalse(NativeAppLaunch.eligible(true,false,0,true,true,true));
 }
 @Test public void recoveryAndHomePackagesStayOnExistingPath(){
  assertFalse(NativeAppLaunch.allowedPackage("local.yueban.independent"));
  assertFalse(NativeAppLaunch.allowedPackage("local.coverpanel"));
  assertFalse(NativeAppLaunch.allowedPackage(null));
  assertTrue(NativeAppLaunch.allowedPackage("example.player"));
 }
 @Test public void backgroundContextCannotSubmitNativeLaunch(){
  assertEquals(NativeAppLaunch.Result.NOT_ATTEMPTED,NativeAppLaunch.tryOpen(RuntimeEnvironment.getApplication(),new ComponentName("example.player","example.player.Main")));
 }
 @Test public void arbitraryExportedActivityIsNotLauncher(){
  assertNull(NativeAppLaunch.launcher(RuntimeEnvironment.getApplication(),new ComponentName("example.player","example.player.Hidden")));
 }
 @Test public void standardLauncherPreservesTaskFlags(){
  Context c=RuntimeEnvironment.getApplication();ComponentName name=new ComponentName("example.player","example.player.Main");
  Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(name.getPackageName());
  ResolveInfo info=new ResolveInfo();info.activityInfo=new ActivityInfo();info.activityInfo.packageName=name.getPackageName();info.activityInfo.name=name.getClassName();info.activityInfo.enabled=true;info.activityInfo.exported=true;
  Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(query,info);
  Intent result=NativeAppLaunch.launcher(c,name);assertNotNull(result);assertEquals(name,result.getComponent());
  assertEquals(0x10200000,result.getFlags());assertTrue(result.hasCategory(Intent.CATEGORY_LAUNCHER));
 }
 @Test public void nonExportedLauncherIsRejected(){
  Context c=RuntimeEnvironment.getApplication();ComponentName name=new ComponentName("example.player","example.player.Private");
  Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(name.getPackageName());
  ResolveInfo info=new ResolveInfo();info.activityInfo=new ActivityInfo();info.activityInfo.packageName=name.getPackageName();info.activityInfo.name=name.getClassName();info.activityInfo.enabled=true;info.activityInfo.exported=false;
  Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(query,info);assertNull(NativeAppLaunch.launcher(c,name));
 }
}
