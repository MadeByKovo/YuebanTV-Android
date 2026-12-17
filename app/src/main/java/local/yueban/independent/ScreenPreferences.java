package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/** App-only density override; never changes Android's global density or video geometry. */
final class ScreenPreferences {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("screen_adaptation",Context.MODE_PRIVATE);}
 static int validScale(int value){return value==85||value==100||value==115||value==130?value:100;}
 static int scale(Context c){return validScale(prefs(c).getInt("ui_scale",100));}
 static int safeArea(Context c){SharedPreferences legacy=c.getSharedPreferences("home",Context.MODE_PRIVATE);int fallback=legacy.contains("safe_area")?legacy.getInt("safe_area",3):3;return Math.max(0,Math.min(8,prefs(c).getInt("safe_area",fallback)));}
 static Configuration adjusted(Configuration source,int percent){
  Configuration result=new Configuration(source);int scale=validScale(percent);
  if(scale==100)return result;
  result.densityDpi=Math.max(1,Math.round(source.densityDpi*scale/100f));
  if(source.screenWidthDp>0)result.screenWidthDp=Math.max(1,Math.round(source.screenWidthDp*100f/scale));
  if(source.screenHeightDp>0)result.screenHeightDp=Math.max(1,Math.round(source.screenHeightDp*100f/scale));
  if(source.smallestScreenWidthDp>0)result.smallestScreenWidthDp=Math.max(1,Math.round(source.smallestScreenWidthDp*100f/scale));
  return result;
 }
 static Context wrap(Context base){return base.createConfigurationContext(adjusted(base.getResources().getConfiguration(),scale(base)));}
 // Window bounds are pixels; take the baseline density from an unwrapped display context.
 // Incoming configurations may already include our override and must not be scaled again.
 static Configuration forWindow(Configuration source,int widthPixels,int heightPixels,int baselineDensity,int percent){
  Configuration result=new Configuration(source);
  result.densityDpi=Math.max(1,Math.round(Math.max(1,baselineDensity)*validScale(percent)/100f));
  float density=result.densityDpi/160f;
  result.screenWidthDp=Math.max(1,Math.round(widthPixels/density));
  result.screenHeightDp=Math.max(1,Math.round(heightPixels/density));
  result.smallestScreenWidthDp=Math.min(result.screenWidthDp,result.screenHeightDp);
  return result;
 }
 // Samsung may report a compatibility window wider than the physical cover panel.
 // Normalize using the current window, so native and compatibility rendering both
 // provide the same 400dp cover canvas without modifying Android display settings.
 static Configuration forDisplayWindow(Configuration source,int width,int height,int baselineDensity,int percent,boolean cover){
  int density=cover?Math.max(1,Math.round(width*160f/400f)):baselineDensity;
  return forWindow(source,width,height,density,percent);
 }
 // Mirror output already scales the system density to a 960dp canvas. A second
 // height/panel ratio would shrink 720p twice and depend on callback order.
 static int mirrorDensity(int windowWidth){
  return Math.max(72,Math.round(windowWidth*160f/960f));
 }
 static void apply(android.app.Activity activity,Configuration incoming){
  android.view.Display display=activity.getWindowManager().getDefaultDisplay();
  if(display==null)return;
  android.util.DisplayMetrics baseline=activity.getApplicationContext().createDisplayContext(display).getResources().getDisplayMetrics();
  int width,height;
  if(android.os.Build.VERSION.SDK_INT>=30){android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();width=bounds.width();height=bounds.height();}
  else {float density=Math.max(1,incoming.densityDpi)/160f; width=Math.round(incoming.screenWidthDp*density);height=Math.round(incoming.screenHeightDp*density); }
  if(width<=0||height<=0)return;
  // A mirrored phone keeps handset density even when its HDMI canvas is wide.
  // Give the landscape home a TV-sized logical viewport before applying the user's scale.
  int density=baseline.densityDpi;
  if(activity instanceof HomeActivity && width>height && MonitorLayout.enabled(activity)){
   int physicalShortSide=Math.min(display.getMode().getPhysicalWidth(),display.getMode().getPhysicalHeight());
   if(display.getDisplayId()==android.view.Display.DEFAULT_DISPLAY &&
      DeviceCapabilities.wiredMirror(DeviceCapabilities.mirrorDisplay(activity))){
    density=mirrorDensity(width);
   }else if(display.getDisplayId()==android.view.Display.DEFAULT_DISPLAY && physicalShortSide>0){
    density=Math.max(1,Math.round(density*(height/(float)physicalShortSide)));
   }
   density=Math.min(density,Math.max(1,Math.round(width*160f/960f)));
  }
  Configuration adjusted=forWindow(incoming,width,height,density,scale(activity));
  android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();metrics.setTo(baseline);metrics.widthPixels=width;metrics.heightPixels=height;metrics.densityDpi=adjusted.densityDpi;metrics.density=adjusted.densityDpi/160f;metrics.scaledDensity=metrics.density*adjusted.fontScale;
  activity.getResources().updateConfiguration(adjusted,metrics);
 }
}
