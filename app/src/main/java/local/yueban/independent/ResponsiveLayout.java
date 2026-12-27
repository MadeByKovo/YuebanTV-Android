package local.yueban.independent;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowMetrics;

/** All dimensions except the explicitly marked pixel values are usable window dp. */
final class ResponsiveLayout {
 enum Mode { PORTRAIT, COMPACT, LANDSCAPE, WIDE }
 final int width,height,horizontalInset,verticalInset,contentWidth,contentHeight;
 final int availableWidthPx,availableHeightPx;
 final float fontScale;
 final Mode mode;
 final boolean halfFolded;

 ResponsiveLayout(int width,int height,int safePercent){
  this(width,height,safePercent,1f,1f,false);
 }

 ResponsiveLayout(int widthPx,int heightPx,int safePercent,float density,float fontScale,boolean halfFolded){
  availableWidthPx=Math.max(1,widthPx);
  availableHeightPx=Math.max(1,heightPx);
  width=Math.max(1,Math.round(availableWidthPx/density));
  height=Math.max(1,Math.round(availableHeightPx/density));
  this.halfFolded=halfFolded;
  this.fontScale=Math.max(.5f,fontScale);
  int safe=clamp(safePercent,0,8);
  horizontalInset=Math.min(width/4,Math.max(12,Math.round(width*safe/100f)));
  verticalInset=Math.min(height/4,Math.max(8,Math.round(height*safe/100f)));
  contentWidth=Math.max(1,width-2*horizontalInset);
  contentHeight=Math.max(1,height-2*verticalInset-60);
  float textScale=Math.max(1f,this.fontScale);
  if(width<300*textScale || (width<490*textScale && height<490*textScale)) mode=Mode.COMPACT;
  else if(!halfFolded && width>=700*textScale && height>=500*textScale) mode=Mode.WIDE;
  else mode=width>height?Mode.LANDSCAPE:Mode.PORTRAIT;
 }

 static ResponsiveLayout from(Activity activity){
  if(activity instanceof HomeActivity && ((HomeActivity)activity).projected!=null)
   return ((HomeActivity)activity).projected.layout();
  Configuration config=activity.getResources().getConfiguration();
  float density=activity.getResources().getDisplayMetrics().density;
  int w=Math.round(config.screenWidthDp*density), h=Math.round(config.screenHeightDp*density);
  View decor=activity.getWindow().getDecorView();
  if(Build.VERSION.SDK_INT>=30){
   WindowMetrics metrics=activity.getWindowManager().getCurrentWindowMetrics();
   Rect bounds=metrics.getBounds();
   Rect safe=obscuredEdges(activity,metrics.getWindowInsets());
   if(!bounds.isEmpty()){
    w=bounds.width()-safe.left-safe.right;
    h=bounds.height()-safe.top-safe.bottom;
   }
  } else if(decor.getWidth()>0 && decor.getHeight()>0){
   Rect safe=obscuredEdges(activity,decor.getRootWindowInsets());
   w=decor.getWidth()-safe.left-safe.right;
   h=decor.getHeight()-safe.top-safe.bottom;
  }
  boolean folded=activity instanceof HomeActivity && ((HomeActivity)activity).isHalfFolded();
  return new ResponsiveLayout(w,h,ScreenPreferences.safeArea(activity),density,config.fontScale,folded);
 }

 // Keep window measurement and the actual content frame in the same coordinates.
 // TV safety padding is applied separately. Retain visible system bars.
 private static boolean televisionHdmi(Activity owner){
  // A wired mirror still reports the handset's hidden gesture regions.
  // Use the same output bounds in the layout metrics and the content listener.
  return (owner instanceof HomeActivity || owner instanceof PosterSettingsActivity)
          && AppleTvStyle.television(owner)
          && owner.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE
          && MonitorLayout.wiredOutput(owner);
 }
 static Rect obscuredEdges(Activity owner,WindowInsets insets){
  if(insets!=null && Build.VERSION.SDK_INT>=30 && (MonitorLayout.materialHdmi(owner) || televisionHdmi(owner))){
   android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());
   return new Rect(bars.left,bars.top,bars.right,bars.bottom);
  }
  Rect safe=obscuredEdges(insets);
  // A mirrored phone can retain a mandatory gesture strip even when the
  // navigation bar is hidden. Keep the phone fallback until the cutout clears.
  if(insets!=null && Build.VERSION.SDK_INT>=30 && (safe.left!=0 || safe.right!=0)
          && owner instanceof HomeActivity && ((HomeActivity)owner).settingsSurface()
          && owner.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE
          && !owner.isInMultiWindowMode() && !ScreenRoute.cover(owner)
          && owner.getWindowManager().getDefaultDisplay().getDisplayId()==android.view.Display.DEFAULT_DISPLAY
          // Read the same Activity display as the settings header. Application
          // display inventory can differ while the cover is also active.
          && DeviceCapabilities.wiredMirror(DeviceCapabilities.settingsMirror(owner))){
   android.graphics.Insets camera=insets.getInsets(WindowInsets.Type.displayCutout());
   if(camera.left==0 && camera.right==0){
    android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());
    safe.left=bars.left;
    safe.right=bars.right;
   }
  }
  return safe;
 }

 static Rect obscuredEdges(WindowInsets insets){
  if(insets==null)return new Rect();
  if(Build.VERSION.SDK_INT>=30){
   android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()
           |WindowInsets.Type.displayCutout()|WindowInsets.Type.systemGestures());
   return new Rect(safe.left,safe.top,safe.right,safe.bottom);
  }
  Rect result=new Rect(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
          insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
  if(Build.VERSION.SDK_INT>=28){
   DisplayCutout cutout=insets.getDisplayCutout();
   if(cutout!=null){
    result.left=Math.max(result.left,cutout.getSafeInsetLeft());
    result.top=Math.max(result.top,cutout.getSafeInsetTop());
    result.right=Math.max(result.right,cutout.getSafeInsetRight());
    result.bottom=Math.max(result.bottom,cutout.getSafeInsetBottom());
   }
  }
  if(Build.VERSION.SDK_INT>=29){
   android.graphics.Insets gestures=insets.getSystemGestureInsets();
   result.left=Math.max(result.left,gestures.left);result.top=Math.max(result.top,gestures.top);
   result.right=Math.max(result.right,gestures.right);result.bottom=Math.max(result.bottom,gestures.bottom);
  }
  return result;
 }

 boolean twoPane(){return !halfFolded && (mode==Mode.WIDE || (mode==Mode.LANDSCAPE && width>=680*Math.max(1f,fontScale) && height>=300));}
 int appColumns(){return columns(mode==Mode.COMPACT?96:width>height?142:118,8);}
 static int clamp(int n,int min,int max){return Math.max(min,Math.min(max,n));}
 boolean narrow(){return contentWidth<600;}
 boolean compact(){return contentHeight<560;}
 boolean tiny(){return contentHeight<330;}
 int columns(int minimumWidth,int maximum){return Math.max(1,Math.min(maximum,(int)(contentWidth/(Math.max(1,minimumWidth)*Math.max(1f,fontScale)))));}
 int posterWidth(){return clamp((int)(contentWidth/(narrow()?2.2f:4f))-24,100,240);}
 int shelfHeight(boolean media){return clamp(contentHeight-(compact()?media?250:220:media?350:340),170,390);}
 static boolean sameAspect(int w,int h,int physicalW,int physicalH){
  if(w<=0||h<=0||physicalW<=0||physicalH<=0)return false;
  return Math.abs((double)w/h-(double)physicalW/physicalH)<0.035;
 }
}
