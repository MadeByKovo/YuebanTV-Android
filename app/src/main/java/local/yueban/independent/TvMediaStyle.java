package local.yueban.independent;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

/** TV presentation only. Media identity, actions and focus navigation stay with their owners. */
final class TvMediaStyle {
 private TvMediaStyle() {}
 static int collectionHeight(int contentHeight){return Math.max(250,Math.min(360,Math.round(contentHeight*.72f)));}
 static int posterWidth(int contentWidth,int contentHeight,boolean compact){
  int desired=Math.max(150,Math.min(220,contentWidth/4-20));
  // Reserve rail insets, card margins/padding, and the noncompact caption/progress.
  int artHeight=Math.max(60,collectionHeight(contentHeight)-16-14-(compact?11:96));
  return Math.max(50,Math.min(desired,(int)(artHeight/1.5f)+10));
 }
 static void focusSurface(Activity activity,View view){
  float density=activity.getResources().getDisplayMetrics().density;
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{-android.R.attr.state_enabled},shape(density,0x55202630,0x00000000,0));
  states.addState(new int[]{android.R.attr.state_focused},shape(density,0xFF35475A,0xFFFFFFFF,2));
  states.addState(new int[]{android.R.attr.state_pressed},shape(density,0xFF35475A,0xFFFFFFFF,2));
  states.addState(new int[]{android.R.attr.state_selected},shape(density,0xC0273D43,0xFF8ECAB4,1));
  states.addState(new int[]{},shape(density,0xD9192332,0x28FFFFFF,1));
  view.setBackground(states);
 }
 private static GradientDrawable shape(float density,int fill,int stroke,int width){
  GradientDrawable background=new GradientDrawable();background.setColor(fill);background.setCornerRadius(12*density);
  if(width>0)background.setStroke(Math.max(1,Math.round(width*density)),stroke);return background;
 }
}
