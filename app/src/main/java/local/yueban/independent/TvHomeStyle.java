package local.yueban.independent;

import android.app.Activity;

/** Presentation-only home styling, scoped to an active external landscape output. */
final class TvHomeStyle {
 private TvHomeStyle() {}
 static boolean eligible(boolean external,boolean cover,boolean multiWindow,int width,int height){
  return external&&!cover&&!multiWindow&&width>height;
 }
 static boolean enabled(Activity activity){
  ResponsiveLayout c=ResponsiveLayout.from(activity);
  return eligible(MonitorLayout.enabled(activity),ScreenRoute.cover(activity),activity.isInMultiWindowMode(),c.width,c.height);
 }
}
