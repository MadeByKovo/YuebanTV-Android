package local.yueban.independent;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class AppPickerTest {
 private ActivityController<HomeActivity> controller;
 private HomeActivity activity;
 private HomeStore store;
 private final List<AppCatalog.Entry> fixture=new ArrayList<>();
 private Field field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
 private String page()throws Exception{return (String)field("page").get(activity);}
 private void go(String page)throws Exception{Method m=HomeActivity.class.getDeclaredMethod("go",String.class);m.setAccessible(true);m.invoke(activity,page);}
 private View tag(String tag){return activity.getWindow().getDecorView().findViewWithTag(tag);}
 private String id(int index){return fixture.get(index).id();}
 @Before public void setup()throws Exception{
  AppleTvStyle.choose(RuntimeEnvironment.getApplication(),AppleTvStyle.CLASSIC);
  new NavigationPreferences(RuntimeEnvironment.getApplication()).reset();
  controller=Robolectric.buildActivity(HomeActivity.class).create().start().visible();activity=controller.get();
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ((ExecutorService)field("worker").get(activity)).submit(()->{}).get(5,TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  for(int i=0;i<37;i++)fixture.add(new AppCatalog.Entry(new ComponentName("fixture.picker.app"+i,"fixture.picker.app"+i+".Main"),String.format(Locale.ROOT,"测试应用 %02d",i),new ColorDrawable(Color.BLUE),null));
  HomeCatalogController catalog=(HomeCatalogController)field("catalog").get(activity);
  org.robolectric.util.ReflectionHelpers.setField(catalog,"apps",new ArrayList<>(fixture));
  org.robolectric.util.ReflectionHelpers.setField(catalog,"catalogLoaded",true);
  org.robolectric.util.ReflectionHelpers.setField(catalog,"catalogLoading",false);
  store=(HomeStore)field("store").get(activity);store.pins(Collections.emptyList());
  while(Shadows.shadowOf(activity).getNextStartedActivity()!=null){}
 }
 @After public void close(){AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();if(dialog!=null)dialog.dismiss();if(controller!=null)controller.stop().destroy();Shadows.shadowOf(Looper.getMainLooper()).idle();}
 private void collect(View view,List<String> ids){Object tag=view.getTag();if(tag!=null&&tag.toString().startsWith("picker:app:"))ids.add(tag.toString().substring("picker:app:".length()));if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),ids);}}
 private List<String> visibleIds(){List<String> result=new ArrayList<>();collect(activity.getWindow().getDecorView(),result);return result;}
 private EditText input(View view){if(view instanceof EditText)return (EditText)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){EditText found=input(group.getChildAt(i));if(found!=null)return found;}}return null;}
 private void search(String query){tag("picker:search").performClick();AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);assertTrue(dialog.isShowing());EditText edit=input(dialog.getWindow().getDecorView());assertNotNull(edit);edit.setText(query);dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();}
 @Test public void pagingVisitsEveryUnpinnedAppExactlyOnceInOrder()throws Exception{
  store.pins(Arrays.asList(id(1),id(25)));go("choose:add");assertFalse(tag("picker:previous").isEnabled());
  List<String> visited=new ArrayList<>();int pages=0;
  do{pages++;assertTrue(pages<20);List<String> current=visibleIds();assertFalse(current.isEmpty());visited.addAll(current);if(!tag("picker:next").isEnabled())break;tag("picker:next").performClick();assertTrue(tag("picker:previous").isEnabled());}while(true);
  List<String> expected=new ArrayList<>();for(AppCatalog.Entry app:fixture)if(!store.pins().contains(app.id()))expected.add(app.id());
  assertTrue(pages>1);assertEquals(expected,visited);assertEquals(visited.size(),new HashSet<>(visited).size());assertFalse(visited.contains(id(1)));assertFalse(visited.contains(id(25)));
  tag("picker:previous").performClick();assertTrue(tag("picker:next").isEnabled());
 }
 @Test public void searchMatchesNamesOrPackagesResetsPageAndHandlesNoResults()throws Exception{
  go("choose:add");tag("picker:next").performClick();assertTrue((Integer)field("pickerPage").get(activity)>0);
  search("测试应用 23");assertEquals(Collections.singletonList(id(23)),visibleIds());assertEquals(0,field("pickerPage").get(activity));assertFalse(tag("picker:previous").isEnabled());assertFalse(tag("picker:next").isEnabled());
  search("FIXTURE.PICKER.APP36");assertEquals(Collections.singletonList(id(36)),visibleIds());
  search("不存在的应用");assertTrue(visibleIds().isEmpty());assertNotNull(tag("picker:search"));assertFalse(tag("picker:next").isEnabled());
  tag("picker:clear").performClick();assertFalse(visibleIds().isEmpty());assertEquals(id(0),visibleIds().get(0));assertNull(tag("picker:clear"));
 }
 @Test public void choosingAppPinsAndReturnsWithoutLaunchingIt()throws Exception{
  go("choose:add");List<String> recent=new ArrayList<>(store.recent());View tile=tag("picker:app:"+id(0));assertNotNull(tile);assertFalse(tile.isLongClickable());tile.performClick();
  assertEquals("home",page());assertEquals("library",((MaterialHome)tag("material:container")).position.section);assertEquals(Collections.singletonList(id(0)),store.pins());assertEquals(recent,store.recent());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
 @Test public void replacementKeepsSlotAndBackReturnsToPriorPage()throws Exception{
  store.pins(Arrays.asList(id(0),id(1),id(2)));go("edit:"+id(1));go("choose:replace."+id(1));tag("picker:app:"+id(3)).performClick();
  assertEquals(Arrays.asList(id(0),id(3),id(2)),store.pins());assertEquals("edit:"+id(3),page());activity.onBackPressed();assertEquals("home",page());assertEquals("library",((MaterialHome)tag("material:container")).position.section);assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
 @Test public void obsoleteShortcutPickerLeavesPinsUntouched()throws Exception{
  store.pins(Collections.singletonList(id(0)));
  go("choose:shortcut.tv");
  assertNotEquals("choose:shortcut.tv",page());
  assertEquals(Collections.singletonList(id(0)),store.pins());
 }
 @Test public void mediaAndGameChoicesToggleWithoutLeavingPicker()throws Exception{
  if(PosterMediaSection.ENABLED){
  go("choose:media");tag("picker:app:"+id(0)).performClick();assertTrue(store.media().contains(id(0)));assertEquals("choose:media",page());assertTrue(tag("picker:app:"+id(0)).isSelected());tag("picker:app:"+id(0)).performClick();assertFalse(store.media().contains(id(0)));
   activity.onBackPressed();
  }else{
   java.util.List<String> old=new java.util.ArrayList<>(store.media());
   go("choose:media");
   assertNotEquals("choose:media",page());
   assertNull(tag("picker:app:"+id(0)));
   assertEquals(old,new java.util.ArrayList<>(store.media()));
  }
  go("choose:game");tag("picker:app:"+id(0)).performClick();assertTrue(store.games().contains(id(0)));assertEquals("choose:game",page());assertTrue(tag("picker:app:"+id(0)).isSelected());assertTrue(store.pins().isEmpty());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
 @Test @Config(qualifiers="w320dp-h320dp-land-mdpi") public void smallWindowKeepsPagingVisibleAndLimitsGridToOneRow()throws Exception{
  go("choose:add");View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY));decor.layout(0,0,320,320);Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertEquals(2,visibleIds().size());View next=tag("picker:next");android.graphics.Rect bounds=new android.graphics.Rect();assertTrue(next.getGlobalVisibleRect(bounds));assertTrue(bounds.bottom<=320);assertTrue(bounds.height()>=40);assertTrue(next.isEnabled());next.performClick();assertEquals(id(2),visibleIds().get(0));
 }

}
