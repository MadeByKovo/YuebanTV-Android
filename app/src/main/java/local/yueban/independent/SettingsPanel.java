package local.yueban.independent;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.util.*;

/** A category changes the pane, never the activity back stack. */
final class SettingsPanel {
 static final String[] TITLES={"网络与连接","画面与声音","首页与外观","手机与遥控","桌面宠物","系统设置","关于悦伴"};
 interface Content { void fill(int category,LinearLayout rows); }
 interface Style { void apply(View view,String tag); }
 /** Restore after the new viewport and children are laid out, not against a hidden pane's old height. */
 static final class PanelScrollView extends ScrollView {
  private Integer pendingPosition;
  private final boolean clipContent;
  PanelScrollView(Activity activity){
   super(activity);
   clipContent=AmbientStyle.from(activity)!=null;
  }
  @Override protected void dispatchDraw(android.graphics.Canvas canvas){
   if(!clipContent){super.dispatchDraw(canvas);return;}
   // Elevated focus outlines may extend past a row, but must stop at the scrolling viewport.
   int saved=canvas.save();
   canvas.clipRect(getScrollX(),getScrollY(),getScrollX()+getWidth(),getScrollY()+getHeight());
   super.dispatchDraw(canvas);
   canvas.restoreToCount(saved);
  }
  void restorePosition(int position){pendingPosition=Math.max(0,position);requestLayout();}
  int position(){return pendingPosition==null?getScrollY():pendingPosition;}
  @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){super.onLayout(changed,left,top,right,bottom);if(pendingPosition!=null&&right>left&&bottom>top){int position=pendingPosition;pendingPosition=null;scrollTo(0,position);}}
 }
 private final Activity activity;private final Bundle state;private final Content content;private final Style style;private final Runnable layerChanged;
 private final List<View> tabs=new ArrayList<>(),items=new ArrayList<>();
 MaterialStyle material;
 private LinearLayout rows,pane;private PanelScrollView scroll,rail;private int category;private boolean filling,restoring=true,singlePane,showingContent;
 SettingsPanel(Activity a,Bundle s,Content c,Style f){this(a,s,c,f,()->{});}
 SettingsPanel(Activity a,Bundle s,Content c,Style f,Runnable changed){activity=a;state=s;content=c;style=f;layerChanged=changed;category=Math.max(0,Math.min(6,s.getInt("category",0)));}
 private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
 private TextView label(String s,int size){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);AmbientStyle style=AmbientStyle.from(activity);t.setTextColor(material!=null?material.text:style==null?SettingsUi.TEXT:style.palette.textPrimary);AmbientControlGlass.bindLabel(activity,t,false);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
 private GradientDrawable background(){AmbientStyle style=AmbientStyle.from(activity);if(style!=null)return style.surface(style.palette.surface,0);GradientDrawable d=new GradientDrawable();d.setColor(material!=null?material.page:SettingsUi.BACKGROUND);d.setCornerRadius(dp(16));return d;}
 private void surface(View view){
  view.setBackground(background());
  if(material==null && activity instanceof HomeActivity){
   int radius=AmbientControlGlass.buttonRadius(activity);
   ((HomeActivity) activity).bindControl(view,(panel,skin)->panel.setBackground(skin.inset(radius)));
  }
 }
 void build(LinearLayout parent){
  ResponsiveLayout window=ResponsiveLayout.from(activity);
  singlePane=!window.twoPane();
  showingContent=singlePane&&state.getBoolean("content",state.getBoolean("coverContent",false));
  boolean narrow=window.width<720;
  LinearLayout columns=new LinearLayout(activity);columns.setOrientation(singlePane?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);columns.setClipChildren(false);
  parent.addView(columns,new LinearLayout.LayoutParams(-1,0,1));
  rail=new PanelScrollView(activity);surface(rail);rail.setClipToPadding(false);
  LinearLayout labels=new LinearLayout(activity);labels.setOrientation(LinearLayout.VERTICAL);labels.setClipChildren(false);labels.setClipToPadding(false);labels.setPadding(dp(8),dp(8),dp(8),dp(8));rail.addView(labels);
  columns.addView(rail,new LinearLayout.LayoutParams(singlePane?-1:dp(narrow?122:198),-1));
  pane=new LinearLayout(activity);pane.setOrientation(LinearLayout.VERTICAL);
  LinearLayout.LayoutParams paneParams=new LinearLayout.LayoutParams(singlePane?-1:0,-1,singlePane?0:1);paneParams.leftMargin=singlePane?0:dp(narrow?10:20);columns.addView(pane,paneParams);
  scroll=new PanelScrollView(activity);scroll.setFillViewport(true);surface(scroll);scroll.setClipToPadding(false);
  pane.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  rows=new LinearLayout(activity);rows.setOrientation(LinearLayout.VERTICAL);rows.setClipChildren(false);rows.setClipToPadding(false);rows.setPadding(dp(narrow?12:22),dp(16),dp(narrow?12:22),dp(16));scroll.addView(rows);
  for(int i=0;i<TITLES.length;i++){final int index=i;TextView t=label(TITLES[i]+(singlePane?"  ›":""),singlePane?18:narrow?16:19);t.setPadding(dp(12),dp(10),dp(12),dp(10));t.setMinHeight(dp(singlePane?52:48));style.apply(t,"settings:category:"+i);t.setSelected(i==category);
   View.OnFocusChangeListener old=t.getOnFocusChangeListener();t.setOnFocusChangeListener((v,on)->{if(old!=null)old.onFocusChange(v,on);if(on&&!singlePane&&!restoring&&!filling){state.putBoolean("content",false);if(index!=category)select(index);}});
   t.setOnClickListener(v->{select(index);if(singlePane)showCategory();else enter();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(singlePane?6:4);labels.addView(t,lp);tabs.add(t);
  }
  if(!singlePane||showingContent)fill();updateVisibility();
 }
 private void updateVisibility(){rail.setVisibility(singlePane&&showingContent?View.GONE:View.VISIBLE);pane.setVisibility(singlePane&&!showingContent?View.GONE:View.VISIBLE);layerChanged.run();}
 private void showCategory(){if(!singlePane)return;state.putInt("coverCategoryScroll",rail.position());boolean wasRestoring=restoring;restoring=true;showingContent=true;state.putBoolean("coverContent",true);state.putBoolean("content",true);fill();updateVisibility();enter();restoring=wasRestoring;}
 private void showCategories(){if(!singlePane)return;saveScroll();final int position=state.getInt("coverCategoryScroll",0);boolean wasRestoring=restoring;restoring=true;showingContent=false;state.putBoolean("coverContent",false);state.putBoolean("content",false);updateVisibility();tabs.get(category).requestFocus();restoring=wasRestoring;rail.restorePosition(position);}
 private void select(int next){if(next==category)return;saveScroll();category=next;state.putInt("category",category);state.putBoolean("content",false);for(int i=0;i<tabs.size();i++)tabs.get(i).setSelected(i==category);if(!singlePane||showingContent)fill();}
 private void fill(){filling=true;items.clear();rows.removeAllViews();TextView heading=label(TITLES[category],singlePane?20:23);heading.setPadding(0,0,0,dp(14));rows.addView(heading);content.fill(category,rows);
  if(material!=null)for(int i=1;i<rows.getChildCount();i++){
   View row=rows.getChildAt(i);
   if(row instanceof TextView)((TextView)row).setTextColor(row.isFocusable()?material.text:material.secondary);
  }
  collect(rows);
  for(int i=0;i<items.size();i++){View v=items.get(i);final int index=i;String tag=String.valueOf(v.getTag());if(!tag.startsWith("setting:"))v.setTag("settings:item:"+category+":"+i);
   View.OnFocusChangeListener old=v.getOnFocusChangeListener();v.setOnFocusChangeListener((view,on)->{if(old!=null)old.onFocusChange(view,on);if(on&&!restoring&&!filling){state.putInt("item:"+category,index);state.putString("tag:"+category,String.valueOf(view.getTag()));state.putBoolean("content",true);}});
   v.setOnTouchListener((view,event)->{if(event.getActionMasked()==MotionEvent.ACTION_DOWN){state.putBoolean("content",true);state.putInt("item:"+category,index);state.putString("tag:"+category,String.valueOf(view.getTag()));}return false;});
  }
  filling=false;if(singlePane)scroll.restorePosition(state.getInt("scroll:"+category,0));else{final int expected=category;scroll.post(()->{if(category==expected)scroll.scrollTo(0,state.getInt("scroll:"+category,0));});}
 }
 private void collect(View v){if(v.isFocusable()&&v.isEnabled())items.add(v);if(v instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)v).getChildCount();i++)collect(((android.view.ViewGroup)v).getChildAt(i));}
 void saveScroll(){if(scroll!=null&&!filling&&(!singlePane||showingContent))state.putInt("scroll:"+category,scroll.position());if(rail!=null&&(!singlePane||!showingContent))state.putInt("coverCategoryScroll",rail.position());}
 private void enter(){if(items.isEmpty())return;String tag=state.getString("tag:"+category,"");for(View v:items)if(tag.equals(v.getTag())){v.requestFocus();return;}items.get(Math.min(state.getInt("item:"+category,0),items.size()-1)).requestFocus();}
 void restore(){restoring=true;try{if(singlePane){if(showingContent)enter();else{tabs.get(category).requestFocus();rail.restorePosition(state.getInt("coverCategoryScroll",0));}}else if(state.getBoolean("content",false))enter();else tabs.get(category).requestFocus();}finally{restoring=false;}}
 boolean back(){if(singlePane){if(showingContent){showCategories();return true;}return false;}if(items.contains(activity.getCurrentFocus())){tabs.get(category).requestFocus();return true;}return false;}
 boolean key(int key){View current=activity.getCurrentFocus();int tab=tabs.indexOf(current),item=items.indexOf(current);
  if(singlePane){
   if(tab>=0){if(key==KeyEvent.KEYCODE_DPAD_RIGHT){select(tab);showCategory();return true;}if(key==KeyEvent.KEYCODE_DPAD_UP&&tab==0)return false;}
   if(item>=0){if(key==KeyEvent.KEYCODE_DPAD_LEFT){showCategories();return true;}if(key==KeyEvent.KEYCODE_DPAD_UP&&item==0){View back=activity.getWindow().getDecorView().findViewWithTag("settings:host-back");return back!=null&&back.requestFocus();}}
  }
  if(tab>=0){
   if(key==KeyEvent.KEYCODE_DPAD_RIGHT){restoring=false;select(tab);enter();return true;}
   if(key==KeyEvent.KEYCODE_DPAD_LEFT)return true;
   if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){
    int next=Math.max(0,Math.min(tabs.size()-1,tab+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)));
    restoring=false;
    if(tabs.get(next).requestFocus()&&!singlePane)select(next);
    return true;
   }
  }
  if(item>=0){if(key==KeyEvent.KEYCODE_DPAD_LEFT){tabs.get(category).requestFocus();return true;}if(key==KeyEvent.KEYCODE_DPAD_RIGHT)return true;if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){items.get(Math.max(0,Math.min(items.size()-1,item+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)))).requestFocus();return true;}}
  return false;
 }
}
