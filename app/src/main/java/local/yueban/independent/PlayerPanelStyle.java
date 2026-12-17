package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.*;
import android.widget.*;

/** Player-only sheets: safe-area aware, readable, and independent of the video surface. */
final class PlayerPanelStyle {
 static final class Bounds {
  final int width,height,gravity,x,y;
  Bounds(int w,int h,int g,int x,int y){width=w;height=h;gravity=g;this.x=x;this.y=y;}
 }
 static Bounds bounds(int width,int height,float density,int safe,int rows,boolean episodes){
  int x=Math.max(Math.round(8*density),Math.round(width*safe/100f));
  int y=Math.max(Math.round(8*density),Math.round(height*safe/100f));
  int availableW=Math.max(1,width-2*x),availableH=Math.max(1,height-2*y);
  boolean side=!episodes&&width>height*1.2f;
  int w=Math.min(availableW,Math.round((side?340:520)*density));
  if(side&&availableW>Math.round(600*density))w=Math.min(w,Math.round(availableW*.43f));
  float bottomFraction=episodes?.72f:(height>width*1.35f?.40f:.82f);
  int maxHeight=side?availableH:Math.min(availableH,Math.round(height*bottomFraction));
  int desired=Math.round((Math.max(1,rows)*52+124)*density);
  int h=Math.max(1,Math.min(maxHeight,desired));
  return new Bounds(w,h,side?Gravity.END|Gravity.CENTER_VERTICAL:Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,side?x:0,side?0:y);
 }
 static void apply(Context context,AlertDialog dialog,View root,boolean episodes,AmbientStyle ambient){
  Window window=dialog.getWindow();if(window==null)return;
  float density=context.getResources().getDisplayMetrics().density;
  int width=root.getWidth(),height=root.getHeight();
  if(width<=0)width=context.getResources().getDisplayMetrics().widthPixels;
  if(height<=0)height=context.getResources().getDisplayMetrics().heightPixels;
  ListView list=dialog.getListView();
  Bounds b=bounds(width,height,density,ScreenPreferences.safeArea(context),list==null?3:list.getCount(),episodes);
  window.setBackgroundDrawable(ambient.surface(ambient.palette.surfaceRaised,0));
  window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
  WindowManager.LayoutParams attrs=window.getAttributes();attrs.width=b.width;attrs.height=b.height;attrs.gravity=b.gravity;attrs.x=b.x;attrs.y=b.y;attrs.dimAmount=.12f;window.setAttributes(attrs);
  window.getDecorView().setSystemUiVisibility(5894);
  styleText(window.getDecorView(),ambient);
  if(list!=null){
   ListAdapter original=list.getAdapter();int checked=list.getCheckedItemPosition();
   list.setAdapter(new BaseAdapter(){
    public int getCount(){return original.getCount();}public Object getItem(int p){return original.getItem(p);}public long getItemId(int p){return original.getItemId(p);}
    public boolean areAllItemsEnabled(){return original.areAllItemsEnabled();}public boolean isEnabled(int p){return original.isEnabled(p);}
    public int getItemViewType(int p){return original.getItemViewType(p);}public int getViewTypeCount(){return original.getViewTypeCount();}
    public View getView(int p,View convert,ViewGroup parent){View row=original.getView(p,convert,parent);styleText(row,ambient);row.setMinimumHeight(Math.round(52*density));row.setPadding(Math.round(20*density),Math.round(10*density),Math.round(20*density),Math.round(10*density));row.setBackground(ambient.states(ambient.palette.surface));return row;}
   });
   if(checked>=0)list.setItemChecked(checked,true);
   list.setDivider(null);list.setDividerHeight(0);list.setPadding(Math.round(8*density),0,Math.round(8*density),0);list.setClipToPadding(false);list.setSelector(ambient.surface(Color.TRANSPARENT,ambient.palette.focusRing));
   list.requestFocus();if(checked>=0)list.setSelection(checked);else list.setSelection(0);
  }
  for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}){
   Button button=dialog.getButton(id);if(button!=null){button.setAllCaps(false);ambient.control(button);}
  }
 }
 private static void styleText(View view,AmbientStyle ambient){
  if(view instanceof TextView){
   TextView text=(TextView)view;
   text.setTextColor(ambient.palette.textPrimary);
   if(text instanceof CheckedTextView)((CheckedTextView)text).setCheckMarkTintList(ColorStateList.valueOf(ambient.palette.selectedIndicator));
  }
  if(view instanceof ViewGroup)for(int n=0;n<((ViewGroup)view).getChildCount();n++)styleText(((ViewGroup)view).getChildAt(n),ambient);
 }
}
