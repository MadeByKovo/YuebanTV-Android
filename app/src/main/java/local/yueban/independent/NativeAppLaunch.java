package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;

/** Foreground inner-screen fallback only when no privileged launch was submitted. */
final class NativeAppLaunch {
 enum Result { NOT_ATTEMPTED, SUBMITTED, UNKNOWN }
 static boolean eligible(boolean focused, boolean locked, int sourceDisplay,
                         boolean innerOn, boolean coverOff, boolean otherDisplay) {
  return focused && !locked && sourceDisplay == 0 && innerOn && coverOff && !otherDisplay;
 }
 static boolean allowedPackage(String name) {
  return name != null && !name.equals(BuildConfig.APPLICATION_ID) && !name.equals("local.yueban.independent")
          && !name.equals("local.coverpanel") && !AppCatalog.protectedBaseline(name);
 }
 static Activity activity(Context context) {
  for(int n=0;n<16 && context!=null;n++) {
   if(context instanceof Activity)return (Activity)context;
   if(!(context instanceof ContextWrapper))return null;
   Context next=((ContextWrapper)context).getBaseContext();
   if(next==context)return null;
   context=next;
  }
  return null;
 }
 static boolean safeMode(android.content.pm.ActivityInfo info) {
  return info.launchMode==android.content.pm.ActivityInfo.LAUNCH_MULTIPLE &&
   (info.flags & (android.content.pm.ActivityInfo.FLAG_CLEAR_TASK_ON_LAUNCH|android.content.pm.ActivityInfo.FLAG_FINISH_ON_TASK_LAUNCH))==0;
 }
 static Intent launcher(Context context, ComponentName component) {
  if(component==null || !allowedPackage(component.getPackageName()))return null;
  for(String category:new String[]{Intent.CATEGORY_LAUNCHER,Intent.CATEGORY_LEANBACK_LAUNCHER}) {
   Intent query=new Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(component.getPackageName());
   for(ResolveInfo info:context.getPackageManager().queryIntentActivities(query,0)) {
    if(info.activityInfo!=null && info.activityInfo.enabled && info.activityInfo.exported && safeMode(info.activityInfo) &&
       component.equals(new ComponentName(info.activityInfo.packageName,info.activityInfo.name)))
     return new Intent(Intent.ACTION_MAIN).addCategory(category).setComponent(component)
       .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
   }
  }
  return null;
 }
 static Result tryOpen(Context context, ComponentName component) {
  if(Looper.myLooper()!=Looper.getMainLooper())return Result.NOT_ATTEMPTED;
  Activity owner=activity(context);
  if(owner==null || owner.isFinishing() || owner.isDestroyed())return Result.NOT_ATTEMPTED;
  try {
   DisplayManager manager=owner.getSystemService(DisplayManager.class);
   Display inner=manager.getDisplay(0), cover=manager.getDisplay(1);
   boolean other=false;
   for(Display display:manager.getDisplays())if(display.isValid()&&display.getDisplayId()>1)other=true;
   KeyguardManager keyguard=owner.getSystemService(KeyguardManager.class);
   if(!eligible(owner.hasWindowFocus(),keyguard==null||keyguard.isKeyguardLocked(),
     owner.getWindowManager().getDefaultDisplay().getDisplayId(),
     inner!=null&&inner.isValid()&&inner.getState()==Display.STATE_ON,
     cover==null||cover.getState()==Display.STATE_OFF,other))return Result.NOT_ATTEMPTED;
   Intent intent=launcher(owner,component);
   if(intent==null)return Result.NOT_ATTEMPTED;
   if(android.os.Build.VERSION.SDK_INT<29||!owner.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(owner,0,intent))return Result.NOT_ATTEMPTED;
   ActivityOptions options=ActivityOptions.makeBasic();options.setLaunchDisplayId(0);
   return submit(owner,intent,options.toBundle());
  } catch(RuntimeException unavailable) {
   // Preflight failed before entering startActivity.
   return Result.NOT_ATTEMPTED;
  }
 }
 static Result submit(Activity owner,Intent intent,android.os.Bundle options){
  try{owner.startActivity(intent,options);android.util.Log.i("NativeAppLaunch","submitted display=0");return Result.SUBMITTED;}
  catch(RuntimeException uncertain){android.util.Log.w("NativeAppLaunch","submission outcome unknown",uncertain);return Result.UNKNOWN;}
 }
}
