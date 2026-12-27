package local.yueban.independent;
import android.app.AlertDialog;
import android.app.Dialog;
import android.widget.ListView;
import org.robolectric.shadows.ShadowDialog;
import android.content.*;
import android.graphics.*;
import android.os.SystemClock;
import java.io.*;
import java.util.*;

import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Folder membership and legacy tile choices must never override standard app artwork. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class Folders253Test {
 private ActivityController<HomeActivity> controller;
 private HomeActivity activity;
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 private void call(String name,Class<?>[] types,Object...args)throws Exception{Method m=HomeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(activity,args);}
 private void settle()throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ((ExecutorService)field("worker")).submit(()->{}).get(5,TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  View decor=activity.getWindow().getDecorView();int w=width,h=height;
  decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 private View tag(String tag){return activity.getWindow().getDecorView().findViewWithTag(tag);}
 private void focus(String tag){assertNotNull(tag(tag));assertTrue(tag(tag).requestFocusFromTouch());assertEquals(tag,focused());}
 private String focused(){assertNotNull(activity.getCurrentFocus());return String.valueOf(activity.getCurrentFocus().getTag());}
    private void seed(Context ctx){
        for(int i=0;i<fixtures;i++){
            android.content.pm.ResolveInfo r=new android.content.pm.ResolveInfo();
            r.nonLocalizedLabel="示例 "+(i+1);
            android.content.pm.ActivityInfo a=r.activityInfo=new android.content.pm.ActivityInfo();
            a.packageName="fixture.tv.sample"+i;
            a.name=a.packageName+".Main";
            a.exported=a.enabled=true;
            a.applicationInfo=new android.content.pm.ApplicationInfo();
            a.applicationInfo.packageName=a.packageName;
            a.applicationInfo.enabled=true;
            Shadows.shadowOf(ctx.getPackageManager()).addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),r);
        }
    }

 private int width,height,fixtures;
 private void start(int w,int h,int count)throws Exception{
  width=w;height=h;fixtures=count;
  Field instance=PhoneRemoteHost.class.getDeclaredField("instance");
  instance.setAccessible(true);instance.set(null,null);
  Context ctx=RuntimeEnvironment.getApplication();
  seed(ctx);
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  new HomeStore(ctx).reduceMotion(true);
  Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(ctx,HomeActivity.class);
  controller=Robolectric.buildActivity(HomeActivity.class,home).setup().visible().windowFocusChanged(true);
  activity=controller.get();waitForLayout();
 }
 private void waitForLayout()throws Exception{for(int i=0;i<3;i++)settle();}
 @After public void close(){if(controller!=null)controller.pause().stop().destroy();}
 private void call(String name)throws Exception{call(name,new Class[]{});waitForLayout();}
 private void route(String name,String id)throws Exception{call(name,new Class[]{String.class},id);waitForLayout();}
 private void key(int code)throws Exception{
  long t=SystemClock.uptimeMillis();
  activity.dispatchKeyEvent(new KeyEvent(t,t,0,code,0));activity.dispatchKeyEvent(new KeyEvent(t,t+1,1,code,0));
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);waitForLayout();
 }
 private void shot(String name,View root)throws Exception{
  String path=System.getenv("YUEBAN_C4_CAPTURES");
  if(path==null)return;
  Bitmap b=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
  root.draw(new Canvas(b));
  try(FileOutputStream f=new FileOutputStream(new File(path,width+"-"+name+".png"))){
   assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,f));
  }finally{b.recycle();}
 }
 private void shot(String name)throws Exception{shot(name,(View)field("root"));}

 private DrawerFolders model(){return new DrawerFolders(RuntimeEnvironment.getApplication());}
 @SuppressWarnings("unchecked") private List<String> ids()throws Exception{
  Method m=HomeActivity.class.getDeclaredMethod("drawerIds");m.setAccessible(true);
  return (List<String>)m.invoke(activity);
 }
 private AlertDialog popup()throws Exception{
  waitForLayout();
  AlertDialog window=(AlertDialog)ShadowDialog.getLatestDialog();
  assertTrue(window.isShowing());
  View decor=window.getWindow().getDecorView();
  int panelWidth=window.getWindow().getAttributes().width;
  decor.measure(View.MeasureSpec.makeMeasureSpec(panelWidth>0?Math.min(panelWidth,width):width,
          panelWidth>0?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST),
          View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.AT_MOST));
  decor.layout(0,0,decor.getMeasuredWidth(),decor.getMeasuredHeight());
  return window;
 }
 private void button(AlertDialog window,int which)throws Exception{
  assertTrue(window.getButton(which).performClick());waitForLayout();
 }
 private void item(AlertDialog dialog,int index)throws Exception{
  ListView view=dialog.getListView();
  assertTrue(view.performItemClick(view.getChildAt(index-view.getFirstVisiblePosition()),index,view.getItemIdAtPosition(index)));
  waitForLayout();
 }
 private String drawer()throws Exception{
  key(22);key(20);assertTrue(focused().startsWith("apps:all:"));return focused();
 }
 @Test public void defaultOffAndTogglingOnlyProjectsVisibleMembers(){
  DrawerFolders f=model();List<String> ids=Arrays.asList("a/A","b/B","c/C","d/D");
  assertFalse(f.enabled());assertSame(ids,f.cards(ids));
  f.enable(true);
  f.assign("客厅",ids,new boolean[]{true,false,true,false});
  assertEquals(Arrays.asList("@folder:客厅","b/B","d/D"),f.cards(ids));
  assertEquals(Collections.singletonList("c/C"),f.members("客厅",ids.subList(1,4)));
  assertEquals(Arrays.asList("b/B","d/D"),f.cards(Arrays.asList("b/B","d/D")));
  f.enable(false);assertEquals(ids,f.cards(ids));
  f.enable(true);assertEquals(f.cards(ids),model().cards(ids));
 }
 @Test public void membershipEditsRetainOtherFoldersHiddenAppsAndDock(){
  DrawerFolders f=model();f.enable(true);
  List<String> ids=Arrays.asList("a/A","b/B","c/C","d/D");
  TvDesktop desktop=new TvDesktop(RuntimeEnvironment.getApplication());desktop.lock(ids);desktop.hide("b/B",true);
  f.assign("甲",ids,new boolean[]{true,true,false,false});
  f.assign("乙",ids.subList(2,4),new boolean[]{true,true});
  f.assign("甲",Arrays.asList("a/A","c/C"),new boolean[]{false,true});
  assertEquals(Arrays.asList("b/B","c/C"),f.members("甲",ids));assertEquals("乙",f.group("d/D"));
  f.rename("甲","乙");assertEquals("甲",f.group("c/C"));
  f.rename("甲","收藏");assertEquals("收藏",f.group("b/B"));
  f.rename("收藏","");assertEquals("",f.group("b/B"));assertEquals("乙",f.group("d/D"));
  assertEquals(ids,desktop.slots());assertTrue(desktop.hidden("b/B"));
 }
 private SharedPreferences groups(){return activity.getSharedPreferences("drawer_groups_v1",0);}
 private void legacy(List<String> ids){
  groups().edit().putStringSet("tiles",new HashSet<>(ids)).apply();
 }
 private void standard(String tag){
  ViewGroup face=(ViewGroup)((ViewGroup)tag(tag)).getChildAt(0);
  android.graphics.drawable.Drawable art=((android.widget.ImageView)face.getChildAt(0)).getDrawable();
  assertTrue(tag,art instanceof PosterTvIcon);
  assertEquals(192,art.getIntrinsicWidth());assertEquals(108,art.getIntrinsicHeight());
 }
 @Test public void settingsOnlyExposeFolderToggleAndKeepMembership()throws Exception{
  start(1920,1080,16);List<String> ids=ids();legacy(ids);
  assertFalse(model().enabled());route("openShortSettings","dock");
  Dialog sheet=(Dialog)field("shortPanel");
  View surface=sheet.getWindow().getDecorView();
  View toggle=surface.findViewWithTag("sheet:应用文件夹");
  assertNotNull(toggle);
  assertNull(surface.findViewWithTag("sheet:文件夹与图标"));
  assertNull(surface.findViewWithTag("sheet:批量预览横版磁贴"));
  assertTrue(toggle.performClick());waitForLayout();assertTrue(model().enabled());
  assertNull(surface.findViewWithTag("sheet:批量预览横版磁贴"));
  model().assign("客厅",ids.subList(0,2),new boolean[]{true,true});
  toggle.performClick();waitForLayout();assertFalse(model().enabled());assertEquals(ids,model().cards(ids));
  toggle.performClick();waitForLayout();assertEquals("@folder:客厅",model().card(ids.get(0)));
  assertEquals(new HashSet<>(ids),groups().getStringSet("tiles",null));assertEquals(ids,ids());
 }
 @Test public void longPressCreateOpenAndDissolveRestoresFocus()throws Exception{
  start(1920,1080,16);model().enable(true);
  List<String> ids=ids();
  String before=drawer();
  assertTrue(tag(before).performLongClick());waitForLayout();
  assertTrue(tag("row:加入文件夹").performClick());
  button(popup(),AlertDialog.BUTTON_POSITIVE);
  AlertDialog chooser=popup();
  assertTrue(chooser.getListView().isItemChecked(0));item(chooser,1);
  button(chooser,AlertDialog.BUTTON_POSITIVE);
  assertEquals(2,model().members("文件夹 1",ids).size());
  key(4);
  String folder="apps:all:@folder:文件夹 1";
  assertEquals(folder,focused());assertNotNull(tag(folder));
  assertEquals(ids,ids());
  shot("group");
  tag(folder).performClick();
  AlertDialog list=popup();
  assertEquals(2,list.getListView().getCount());
  button(list,AlertDialog.BUTTON_NEGATIVE);
  assertEquals(folder,focused());
  assertTrue(tag(folder).performLongClick());item(popup(),2);
  button(popup(),AlertDialog.BUTTON_POSITIVE);
  assertEquals(before,focused());assertTrue(model().names().isEmpty());
 }
 @Test public void editorKeepsCustomIconAndAliasWithoutTileActions()throws Exception{
  start(1920,1080,12);model().enable(true);
  List<String> ids=ids();String id=ids.get(0);legacy(ids.subList(0,2));
  TvDesktop desktop=new TvDesktop(activity);desktop.rename(id,"保留别名");
  String first=drawer();assertEquals("apps:all:"+id,first);standard(first);
  assertTrue(tag(first).performLongClick());waitForLayout();
  assertNull(tag("row:批量预览横版磁贴"));assertNull(tag("row:恢复此应用图标"));
  assertNotNull(tag("row:自选图标"));assertNotNull(tag("row:恢复名称和图标"));
  assertTrue(tag("row:加入文件夹").performClick());button(popup(),AlertDialog.BUTTON_POSITIVE);
  AlertDialog d=popup();assertTrue(d.getListView().isItemChecked(0));item(d,0);item(d,1);
  button(d,AlertDialog.BUTTON_NEGATIVE);
  assertTrue(model().names().isEmpty());assertEquals("保留别名",desktop.alias(id));
  assertEquals(new HashSet<>(ids.subList(0,2)),groups().getStringSet("tiles",null));
 }
 @Test public void editMemberFromFolderAndMoveOut()throws Exception{
  start(1920,1080,15);model().enable(true);
  List<String> two=ids().subList(0,2);
  model().assign("客厅",two,new boolean[]{true,true});
  legacy(two);
  String card=drawer();assertEquals("apps:all:@folder:客厅",card);
  tag(card).performClick();
  AlertDialog list=popup();ListView view=list.getListView();
  assertEquals(2,view.getCount());assertTrue(view.isLongClickable());
  for(int i=0;i<2;i++){
   TextView row=(TextView)view.getChildAt(i);
   assertTrue(row.getCompoundDrawables()[0] instanceof PosterTvIcon);
  }
  shot("members",list.getWindow().getDecorView());
  assertTrue(view.getOnItemLongClickListener().onItemLongClick(view,view.getChildAt(0),0,view.getItemIdAtPosition(0)));
  waitForLayout();assertFalse(list.isShowing());
  assertTrue(tag("row:移出文件夹").performClick());waitForLayout();
  assertEquals("",model().group(two.get(0)));assertEquals("客厅",model().group(two.get(1)));
  assertTrue(groups().getStringSet("tiles",null).contains(two.get(0)));
  key(4);assertEquals("apps:all:"+two.get(0),focused());assertNotNull(tag(card));
  standard(focused());shot("moved-out");
 }
 @Test public void homePinsRemainRealWithFolderAndLegacyChoices()throws Exception{
  start(1920,1080,14);
  List<String> ids=ids();TvDesktop desktop=new TvDesktop(activity);
  List<String> six=ids.subList(0,6);desktop.lock(six);call("render");
  shot("before");
  model().enable(true);
  model().assign("视频",six,new boolean[]{true,true,true,true,true,true});
  legacy(six);call("render");
  for(String id:six){assertNotNull(tag("apps:pin:"+id));standard("apps:pin:"+id);}
  assertNull(tag("apps:pin:@folder:视频"));assertEquals(six,desktop.slots());
  assertEquals(ids,ids());shot("after");
  assertEquals("apps:all:@folder:视频",drawer());
  key(4);assertNull(tag("drawer:sheet"));
  model().enable(false);assertEquals("apps:all:"+ids.get(0),drawer());
 }
 private boolean custom(String tag){
  ViewGroup card=(ViewGroup)tag(tag);
  assertNotNull(tag,card);
  ViewGroup face=(ViewGroup)card.getChildAt(0);
  return ((android.widget.ImageView)face.getChildAt(0)).getDrawable() instanceof DrawerArtwork;
 }
 private Map<String,Rect> positions(){
  Map<String,Rect> pins=new LinkedHashMap<>();
  ViewGroup dock=(ViewGroup)tag("home:shortcuts");
  for(int i=0;i<dock.getChildCount();i++){
   ViewGroup row=(ViewGroup)dock.getChildAt(i);
   for(int j=0;j<row.getChildCount();j++){
    View v=row.getChildAt(j);
    String tag=String.valueOf(v.getTag());
    if(!tag.startsWith("apps:pin:"))continue;
    // Focus magnifies a view around its center. Compare the slot before that transform.
    int[] xy=new int[2];row.getLocationInWindow(xy);
    Rect slot=new Rect(v.getLeft(),v.getTop(),v.getRight(),v.getBottom());
    slot.offset(xy[0],xy[1]);
    assertNull(pins.put(tag.substring("apps:pin:".length()),slot));
   }
  }
  return pins;
 }
 @Test public void legacySelectionLeavesFiveStandardPinsInPlace()throws Exception{
  start(1920,1280,16);
  TvDesktop desktop=new TvDesktop(activity);desktop.count(5);call("render");
  assertFalse(desktop.locked());
  Map<String,Rect> pins=positions();assertEquals(5,pins.size());
  List<String> order=new ArrayList<>(pins.keySet()),all=ids();
  List<String> selected=Arrays.asList(order.get(0),order.get(2),all.get(all.size()-1));
  assertFalse(pins.containsKey(selected.get(2)));
  shot("five-before");
  legacy(selected);model().enable(true);call("render");
  assertEquals(pins,positions());assertFalse(desktop.locked());shot("five-after");
  for(String id:order)standard("apps:pin:"+id);
  assertEquals(new HashSet<>(selected),groups().getStringSet("tiles",null));
 }
 @Test public void lockedOrderAndStandardArtworkSurviveUpgrade()throws Exception{
  start(1920,1080,16);
  TvDesktop desktop=new TvDesktop(activity);
  List<String> slots=new ArrayList<>(ids().subList(0,6));Collections.reverse(slots);
  desktop.lock(slots);call("render");
  Map<String,Rect> before=positions();assertEquals(6,before.size());
  List<String> two=slots.subList(0,2);
  model().enable(true);model().assign("视频",two,new boolean[]{true,true});
  legacy(two);
  controller.recreate();activity=controller.get();waitForLayout();
  assertEquals(before,positions());
  for(String id:slots)standard("apps:pin:"+id);
  legacy(two.subList(1,2));call("render");
  for(String id:two)standard("apps:pin:"+id);
  model().enable(false);call("render");standard("apps:pin:"+two.get(1));
  model().enable(true);call("render");standard("apps:pin:"+two.get(1));
  assertEquals(two,model().members("视频",slots));
  assertEquals(slots,desktop.slots());assertEquals(before,positions());
 }
 @Test public void squareAndRoundPinsIgnoreHorizontalArtAndKeepLockedGap()throws Exception{
  start(1920,1080,16);
  TvDesktop desktop=new TvDesktop(activity);desktop.count(4);
  List<String> slots=ids().subList(0,4);desktop.lock(slots);desktop.hide(slots.get(1),true);
  model().enable(true);
  for(int shape:new int[]{1,2}){
   desktop.shape(shape);legacy(Collections.emptyList());call("render");
   Map<String,Rect> before=positions();assertEquals(3,before.size());
   legacy(slots);call("render");
   assertEquals(before,positions());assertFalse(before.containsKey(slots.get(1)));
   for(String id:before.keySet())assertFalse(custom("apps:pin:"+id));
   assertEquals(slots,desktop.slots());
  }
 }
 @Test public void phoneImageIsStillTheSourceForStandardBanner()throws Exception{
  start(1920,1080,14);String id=ids().get(0);
  TvDesktop desktop=new TvDesktop(activity);
  Bitmap bitmap=Bitmap.createBitmap(32,18,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.MAGENTA);
  ByteArrayOutputStream data=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,data);
  bitmap.recycle();
  String image=android.util.Base64.encodeToString(data.toByteArray(),android.util.Base64.NO_WRAP);
  desktop.saveStyle(id,"自选图片",image);legacy(Collections.singletonList(id));model().enable(true);
  desktop.lock(ids().subList(0,6));controller.recreate();activity=controller.get();waitForLayout();
  String pin="apps:pin:"+id;standard(pin);
  assertEquals("自选图片",tag(pin).getContentDescription().toString());
  ViewGroup face=(ViewGroup)((ViewGroup)tag(pin)).getChildAt(0);
  android.graphics.drawable.Drawable banner=((android.widget.ImageView)face.getChildAt(0)).getDrawable();
  Bitmap pixels=Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888);
  banner.setBounds(0,0,192,108);banner.draw(new Canvas(pixels));
  assertEquals(Color.MAGENTA,pixels.getPixel(96,54));pixels.recycle();
  assertTrue(desktop.customIcon(id));assertEquals("自选图片",desktop.alias(id));
 }
}
