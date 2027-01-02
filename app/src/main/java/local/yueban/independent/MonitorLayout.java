package local.yueban.independent;
import android.app.Activity;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;

/** Cutout handling follows the active output, independently from responsive layout. */
final class MonitorLayout {
 // The physical monitor has no handset cutout. One UI can keep a wired
 // mirror while reporting its separate logical display as OFF.
 static boolean materialHdmi(Activity a){
  if(a==null || a.isInMultiWindowMode() || ScreenRoute.cover(a))return false;
  if(a instanceof HomeActivity){
   if(!AppleTvStyle.classic(a))return false;
  }else if(a instanceof PosterSettingsActivity){
   AmbientControlGlass.Skin skin=((PosterSettingsActivity)a).controlGlass();
   if(skin==null || skin.desktop==null)return false;
  }else return false;
  return wiredOutput(a);
 }
 static boolean wiredOutput(Activity a){
  if(a==null || a.isInMultiWindowMode() || ScreenRoute.cover(a))return false;
  Display current=ScreenRoute.display(a);
  if(current==null)return false;
  // Default-canvas insets follow the application inventory across transitions.
  // A window already on an external display uses its own inventory.
  Display sink=DisplayRoute.read(current.getDisplayId()==Display.DEFAULT_DISPLAY
          ? a.getApplicationContext() : a).mirror();
  return sink!=null && (current.getDisplayId()==Display.DEFAULT_DISPLAY || current.getDisplayId()==sink.getDisplayId());
 }
 static boolean windowOutput(Activity a){
  if(a instanceof GameRecordsActivity)return wiredOutput(a);
  return enabled(a) || materialHdmi(a);
 }
 static boolean fitWindow(Activity activity){
  return fitWindow(activity,false);
 }
 static boolean fitWindow(Activity activity,boolean innerBackdrop){
  boolean external=windowOutput(activity);
  // The phone wallpaper can extend into the cutout. Content still consumes
  // handset insets in HomeActivity. Only a monitor may hide navigation here.
  boolean edge=external || innerBackdrop;
  android.view.Window window=activity.getWindow();
  if(android.os.Build.VERSION.SDK_INT>=30)window.setDecorFitsSystemWindows(!edge);
  if(android.os.Build.VERSION.SDK_INT>=28){
   android.view.WindowManager.LayoutParams attrs=window.getAttributes();
   int cutout=edge&&android.os.Build.VERSION.SDK_INT>=30?android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS:android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
   if(attrs.layoutInDisplayCutoutMode!=cutout){attrs.layoutInDisplayCutoutMode=cutout;window.setAttributes(attrs);}
  }
  android.view.View decor=window.getDecorView();
  int layout=android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
      android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
  int flags=layout | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
  int current=decor.getSystemUiVisibility();
  decor.setSystemUiVisibility((current & ~flags) | (external ? flags : innerBackdrop ? layout : 0));
  return external;
 }
 static boolean publicOutput(Display d){return DeviceCapabilities.isPresentation(d);}
 static boolean enabled(Context context){
  if(!(context instanceof Activity))return false;
  Activity activity=(Activity)context;
  if(ScreenRoute.cover(activity))return false;
  if(activity.isInMultiWindowMode())return false;
  Display current=activity.getWindowManager().getDefaultDisplay();
  if(publicOutput(current))return !DisplayRoute.read(activity).local(current.getDisplayId());
  if(current==null||current.getDisplayId()!=Display.DEFAULT_DISPLAY)return false;
  return DeviceCapabilities.presentationDisplay(context)!=null;
 }
}
