package local.yueban.independent;

import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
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

/** Exercises the real settings page, not a second model of its navigation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi",shadows=SettingsPanelTest.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SettingsPanelTest {
 @Implements(Activity.class)
 public static class WindowFocusShadow extends org.robolectric.shadows.ShadowActivity {
  @RealObject private Activity activity;
  @Implementation protected View getCurrentFocus(){return activity.getWindow().getDecorView().findFocus();}
 }
 private ActivityController<HomeActivity> controller;
 private HomeActivity activity;
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 private Object panelField(String name)throws Exception{Field f=SettingsPanel.class.getDeclaredField(name);f.setAccessible(true);return f.get(field("settingsPanel"));}
 private void call(String name,Class<?>[] types,Object...args)throws Exception{Method m=HomeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(activity,args);}
 private void settle()throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ((ExecutorService)field("worker")).submit(()->{}).get(5,TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  View decor=activity.getWindow().getDecorView();int w=activity.getResources().getConfiguration().screenWidthDp,h=activity.getResources().getConfiguration().screenHeightDp;
  decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 private View tag(String tag){return activity.getWindow().getDecorView().findViewWithTag(tag);}
 private void focus(String tag){assertNotNull(tag(tag));assertTrue(tag(tag).requestFocusFromTouch());assertEquals(tag,focused());}
 private String focused(){assertNotNull(activity.getCurrentFocus());return String.valueOf(activity.getCurrentFocus().getTag());}
 private void key(int code)throws Exception{activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));settle();}
 private void category(int i)throws Exception{focus("settings:category:"+i);settle();}
 @Before public void start()throws Exception{
  AppleTvStyle.choose(RuntimeEnvironment.getApplication(),AppleTvStyle.CLASSIC);
  RuntimeEnvironment.getApplication().getSharedPreferences("screen_adaptation",0).edit().clear().commit();
  controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);activity=controller.get();settle();
  call("go",new Class[]{String.class},"settings_all");settle();
 }
 @After public void close(){if(controller!=null)controller.pause().stop().destroy();Shadows.shadowOf(Looper.getMainLooper()).idle();}
 private void deliverDisplayChange(int id)throws Exception{
  assertTrue("Display callbacks should be handled by the foreground window",activity.hasWindowFocus());
  activity.onDisplayChanged(id);
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(150,TimeUnit.MILLISECONDS);
  settle();
 }


 @Test @Config(shadows=VisiblePosterDesktop.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
 public void posterRowsCannotDrawAboveOrBelowTheScrolledViewport()throws Exception{
  AppleTvStyle.select(activity,true);
  call("render",new Class[]{});
  settle();
  assertNotNull(AmbientStyle.from(activity));
  SettingsPanel.PanelScrollView viewport=new SettingsPanel.PanelScrollView(activity);
  viewport.setClipChildren(false);
  viewport.setClipToPadding(false);
  View rowContent=new View(activity);
  rowContent.setMinimumHeight(240);
  rowContent.setBackgroundColor(android.graphics.Color.RED);
  viewport.addView(rowContent);
  viewport.measure(View.MeasureSpec.makeMeasureSpec(100,View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(80,View.MeasureSpec.EXACTLY));
  viewport.layout(0,0,100,80);
  viewport.scrollTo(0,60);
  assertEquals(60,viewport.getScrollY());
  android.graphics.Bitmap pixels=android.graphics.Bitmap.createBitmap(100,240,android.graphics.Bitmap.Config.ARGB_8888);
  pixels.eraseColor(android.graphics.Color.WHITE);
  viewport.dispatchDraw(new android.graphics.Canvas(pixels));
  assertEquals(android.graphics.Color.WHITE,pixels.getPixel(50,30));
  assertEquals(android.graphics.Color.RED,pixels.getPixel(50,90));
  assertEquals(android.graphics.Color.WHITE,pixels.getPixel(50,170));
  pixels.recycle();
 }

 @Test public void unchangedDisplayPreservesSettingsCategoryItemAndViewport()throws Exception{
  deliverDisplayChange(android.view.Display.DEFAULT_DISPLAY);
  category(1);
  focus("setting:margin");
  settle();
  View selectedCategory=tag("settings:category:1"),focusedItem=activity.getCurrentFocus();
  ScrollView viewport=(ScrollView)panelField("scroll");
  int offset=viewport.getScrollY();
  deliverDisplayChange(android.view.Display.DEFAULT_DISPLAY);
  assertSame(selectedCategory,tag("settings:category:1"));
  assertTrue(selectedCategory.isSelected());
  assertSame(focusedItem,activity.getCurrentFocus());
  assertSame(viewport,panelField("scroll"));
  assertEquals(offset,viewport.getScrollY());
 }

 @Test public void displayDetailsRefreshOnlyWhenTheVisibleExternalScreenRowChanges()throws Exception{
  String secondaryActivities=android.content.pm.PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS;
  // Settle attachment with the local launcher still active; a routable new TV
  // normally finishes this primary Activity and launches a different one.
  Shadows.shadowOf(activity.getPackageManager()).setSystemFeature(secondaryActivities,false);
  int id=PhoneBasicSettingsTest.addPresentation(2);
  try{
   settle();
   Shadows.shadowOf(activity.getPackageManager()).setSystemFeature(secondaryActivities,true);
   android.view.Display screen=activity.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
   // The Activity has its own cached Display object on API 28.
   Shadows.shadowOf(screen).setFlags(android.view.Display.FLAG_PRESENTATION);
   assertFalse(activity.isFinishing());
   assertTrue("Secondary display must be offered as a launch target",DeviceCapabilities.canOpenHome(activity,screen));
   call("go",new Class[]{String.class},"display");
   settle();
   deliverDisplayChange(id);
   android.util.DisplayMetrics size=new android.util.DisplayMetrics();
   screen.getRealMetrics(size);
   String rowTag="row:屏幕 "+id+" · "+size.widthPixels+" × "+size.heightPixels;
   TextView initial=(TextView)tag(rowTag);
   assertNotNull("Expected "+rowTag+" in "+field("renderedDisplayRows"),initial);
   assertTrue(initial.getText().toString().contains("已点亮"));
   deliverDisplayChange(id);
   assertSame(initial,tag(rowTag));
   Shadows.shadowOf(screen).setState(android.view.Display.STATE_DOZE);
   deliverDisplayChange(id);
   TextView updated=(TextView)tag(rowTag);
   assertNotNull(updated);
   assertTrue(updated.getText().toString().contains("未点亮"));
  }finally{
   org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);
  }
 }

 @Test public void pictureSizeOpensDedicatedPageAndKeepsExistingShortcuts()throws Exception{
  category(1);
  View shortcut=tag("setting:screen");
  assertNotNull(shortcut);
  assertNotNull(tag("setting:scale"));
  assertNotNull(tag("setting:margin"));
  assertNotNull(tag("setting:direction"));
  assertNotNull(tag("setting:calibration"));
  org.robolectric.shadows.ShadowActivity shadow=Shadows.shadowOf(activity);
  while(shadow.getNextStartedActivity()!=null){}
  focus("setting:screen");
  key(KeyEvent.KEYCODE_DPAD_CENTER);
  android.content.Intent screen=shadow.getNextStartedActivity();
  assertNotNull(screen);
  assertEquals(ScreenSettingsActivity.class.getName(),screen.getComponent().getClassName());
  assertEquals("settings_all",field("page"));
  controller.pause().stop().restart().start().resume().visible().windowFocusChanged(true);
  settle();
  assertEquals("setting:screen",focused());
 }

 @Test public void mappedPictureSizeOpensFromCurrentHomeWithoutResettingSettings()throws Exception{
  category(1);
  org.robolectric.shadows.ShadowActivity shadow=Shadows.shadowOf(activity);
  while(shadow.getNextStartedActivity()!=null){}
  RemoteInput.Dispatch remote=new RemoteInput.Dispatch(activity.getWindow(),activity);
  remote.mapped=true;
  assertTrue(remote.remoteAction(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_TV_INPUT)));
  android.content.Intent screen=shadow.getNextStartedActivity();
  assertNotNull(screen);
  assertEquals(ScreenSettingsActivity.class.getName(),screen.getComponent().getClassName());
  assertEquals(0,screen.getFlags() & android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
  assertEquals("settings_all",field("page"));
  assertTrue(tag("settings:category:1").isSelected());
  assertTrue(remote.remoteAction(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_TV_INPUT)));
  assertNull(shadow.getNextStartedActivity());
 }

 @Test public void deliberateRemoteInputSelectsCategoryBeforePostedRestore()throws Exception{
  Bundle state=(Bundle)field("settingsState");
  state.putInt("category",0);
  state.putBoolean("content",false);
  call("render",new Class[]{});
  focus("settings:category:4");
  SettingsPanel panel=(SettingsPanel)field("settingsPanel");
  assertTrue(panel.key(KeyEvent.KEYCODE_DPAD_DOWN));
  assertEquals(5,state.getInt("category"));
  assertTrue(tag("settings:category:5").isSelected());
  settle();
  assertEquals("settings:category:5",focused());
 }

 @Test public void categoryNavigationDoesNotAddBackStackEntries()throws Exception{
  int size=((Deque<?>)field("history")).size();
  for(int i=0;i<7;i++){category(i);assertEquals("settings_all",field("page"));assertEquals(size,((Deque<?>)field("history")).size());}
  activity.onBackPressed();settle();assertEquals("home",field("page"));
 }
 @Test public void aboutCategoryChecksForUpdatesUsingTheRemote()throws Exception{
  category(6);
  if(BuildConfig.COEXIST_TEST){assertNull(tag("setting:check-update"));return;}
  org.robolectric.shadows.ShadowActivity shadow=Shadows.shadowOf(activity);
  while(shadow.getNextStartedActivity()!=null){}
  key(KeyEvent.KEYCODE_DPAD_RIGHT);
  assertEquals("setting:version-info",focused());
  key(KeyEvent.KEYCODE_DPAD_DOWN);
  assertEquals("setting:check-update",focused());
  key(KeyEvent.KEYCODE_DPAD_CENTER);
  android.content.Intent update=shadow.getNextStartedActivity();
  assertNotNull(update);
  assertEquals(UpdateActivity.class.getName(),update.getComponent().getClassName());
  assertTrue(update.getBooleanExtra("check_now",false));
 }
 @Test public void directionalNavigationStaysInItsColumnAndRestoresContentItem()throws Exception{
  category(0);key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("setting:wifi",focused());
  key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals("setting:gamepad",focused());
  key(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals("setting:bluetooth",focused());
  key(KeyEvent.KEYCODE_DPAD_LEFT);assertEquals("settings:category:0",focused());
  key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("setting:bluetooth",focused());
  activity.onBackPressed();settle();assertEquals("settings_all",field("page"));assertEquals("settings:category:0",focused());
 }
 @Test public void eachCategoryRemembersItsOwnContentFocus()throws Exception{
  category(0);focus("setting:bluetooth");key(KeyEvent.KEYCODE_DPAD_LEFT);
  category(2);focus("setting:motion");key(KeyEvent.KEYCODE_DPAD_LEFT);
  category(0);key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("setting:bluetooth",focused());
  key(KeyEvent.KEYCODE_DPAD_LEFT);category(2);key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("setting:motion",focused());
 }
 @Test public void scrollPositionIsKeptPerCategoryWithoutChangingBackStack()throws Exception{
  category(2);ScrollView scroll=(ScrollView)panelField("scroll");scroll.scrollTo(0,180);assertTrue(scroll.getScrollY()>0);int expected=scroll.getScrollY();
  category(0);category(2);assertEquals(expected,((ScrollView)panelField("scroll")).getScrollY());
 }
 @Test public void dynamicToggleKeepsItsRowFocusedAfterRebuild()throws Exception{
  category(4);key(KeyEvent.KEYCODE_DPAD_RIGHT);String id=focused();String before=((TextView)activity.getCurrentFocus()).getText().toString();
  assertTrue(activity.getCurrentFocus().performClick());settle();assertEquals(id,focused());assertNotEquals(before,((TextView)activity.getCurrentFocus()).getText().toString());
 }
 @Test public void savedInstanceRestoresCategoryAndContentFocus()throws Exception{
  category(2);focus("setting:motion");Bundle state=new Bundle();activity.onSaveInstanceState(state);
  controller.pause().stop().destroy();controller=null;
  controller=Robolectric.buildActivity(HomeActivity.class).create(state).start().resume().visible().windowFocusChanged(true);activity=controller.get();settle();
  assertEquals("settings_all",field("page"));assertTrue(tag("settings:category:2").isSelected());assertEquals("setting:motion",focused());
 }
 @Test public void detailReturnRestoresTheOriginalSettingsRow()throws Exception{
  category(2);focus("setting:apps");assertTrue(activity.getCurrentFocus().performClick());settle();assertEquals("manage",field("page"));
  activity.onBackPressed();settle();assertEquals("settings_all",field("page"));assertEquals("setting:apps",focused());assertTrue(tag("settings:category:2").isSelected());
 }
 @Test public void automaticFocusBeforeRestoreCannotReplaceSavedCategoryOrColumn()throws Exception{
  for(boolean inContent:new boolean[]{false,true}){
   Bundle state=(Bundle)field("settingsState");state.putInt("category",0);state.putBoolean("content",inContent);state.putString("tag:0","setting:wifi");
   call("render",new Class[]{});
   // Android may assign a geometric default before the posted restoration runs.
   focus("settings:category:5");
   assertEquals(0,state.getInt("category"));assertEquals(inContent,state.getBoolean("content"));
   assertTrue(tag("settings:category:0").isSelected());assertNotNull(tag("setting:wifi"));
   settle();assertEquals(inContent?"setting:wifi":"settings:category:0",focused());
  }
 }
 private void assertTextFits(TextView text){
  assertNotNull(text.getLayout());assertTrue("Text must have a positive content width: "+text.getText(),text.getWidth()>text.getCompoundPaddingLeft()+text.getCompoundPaddingRight());
  assertTrue("Text clipped vertically: "+text.getText(),text.getLayout().getHeight()<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom());
  for(int line=0;line<text.getLayout().getLineCount();line++)assertEquals("Setting label must remain readable",0,text.getLayout().getEllipsisCount(line));
 }
 @Test public void narrowAndLargeTextLayoutsKeepBothColumnsReadableAndNavigable()throws Exception{
  for(String qualifier:new String[]{"w540dp-h960dp-port-mdpi","w960dp-h540dp-land-mdpi"}){
   RuntimeEnvironment.setQualifiers(qualifier);
   android.content.res.Configuration config=new android.content.res.Configuration(activity.getResources().getConfiguration());config.fontScale=1.5f;
   activity.getResources().updateConfiguration(config,activity.getResources().getDisplayMetrics());activity.onConfigurationChanged(config);settle();
   category(0);
   for(int i=0;i<7;i++){
    if(i>0)key(KeyEvent.KEYCODE_DPAD_DOWN);
    assertEquals("settings:category:"+i,focused());assertTextFits((TextView)activity.getCurrentFocus());
    key(KeyEvent.KEYCODE_DPAD_RIGHT);assertFalse(focused().startsWith("settings:category:"));assertTextFits((TextView)activity.getCurrentFocus());
    if(i==6){assertEquals("setting:version-info",focused());assertFalse(activity.getCurrentFocus().isClickable());}
    View item=activity.getCurrentFocus();android.graphics.Rect visible=new android.graphics.Rect();assertTrue(item.getGlobalVisibleRect(visible));
    assertTrue("Focused option must not be clipped horizontally",visible.width()>=item.getWidth());
    key(KeyEvent.KEYCODE_DPAD_LEFT);assertEquals("settings:category:"+i,focused());
   }
  }
 }

 @Test public void bluetoothTileOpensSystemDeviceList()throws Exception{
  category(0);focus("setting:bluetooth");
  assertTrue(activity.getCurrentFocus().performClick());
  android.content.Intent launched=Shadows.shadowOf(activity).getNextStartedActivity();
  assertNotNull(launched);
  assertEquals(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS,launched.getAction());
 }

 public static class CoverActivity extends Activity {
  android.view.Display coverDisplay;
  @Override public android.view.Display getDisplay(){return coverDisplay;}
 }
 /** Phone panel on a simulated secondary display with a cover-sized viewport. */
 private static final class CoverPanel implements AutoCloseable {
  final ActivityController<CoverActivity> controller=Robolectric.buildActivity(CoverActivity.class).setup().visible();
  final CoverActivity activity=controller.get();final Bundle state=new Bundle();SettingsPanel panel;android.widget.LinearLayout root;int displayId;
  CoverPanel(){displayId=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w374dp-h360dp-mdpi");assertEquals(1,displayId);activity.coverDisplay=activity.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(displayId);activity.getWindow().setLayout(374,360);build();}
  void build(){
   root=new android.widget.LinearLayout(activity);root.setOrientation(1);activity.setContentView(root);
   TextView back=new TextView(activity);back.setText("‹ 返回");back.setTag("settings:host-back");back.setFocusable(true);back.setFocusableInTouchMode(true);back.setOnClickListener(v->panel.back());root.addView(back,new android.widget.LinearLayout.LayoutParams(-1,48));
   TextView start=new TextView(activity);start.setText("开始设置");start.setTag("setup:start");start.setFocusable(true);start.setFocusableInTouchMode(true);root.addView(start,new android.widget.LinearLayout.LayoutParams(-1,52));
   panel=new SettingsPanel(activity,state,(category,rows)->{for(int i=0;i<12;i++){TextView row=new TextView(activity);row.setText("可读设置选项 "+i+"\n完整说明与当前设置值");row.setTextSize(18);row.setMinHeight(64);row.setTag("setting:test:"+category+":"+i);row.setFocusable(true);row.setFocusableInTouchMode(true);rows.addView(row,new android.widget.LinearLayout.LayoutParams(-1,-2));}},(view,tag)->{view.setTag(tag);view.setFocusable(true);view.setFocusableInTouchMode(true);},()->start.setVisibility(state.getBoolean("coverContent",false)?View.GONE:View.VISIBLE));
   panel.build(root);settle();panel.restore();settle();
  }
  void settle(){root.measure(View.MeasureSpec.makeMeasureSpec(374,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY));root.layout(0,0,374,360);Shadows.shadowOf(Looper.getMainLooper()).idle();root.measure(View.MeasureSpec.makeMeasureSpec(374,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY));root.layout(0,0,374,360);}
  View tag(String tag){return root.findViewWithTag(tag);}
  ScrollView scroll(String field)throws Exception{Field f=SettingsPanel.class.getDeclaredField(field);f.setAccessible(true);return (ScrollView)f.get(panel);}
  void open(int category){assertTrue(tag("settings:category:"+category).performClick());settle();}
  public void close(){controller.pause().stop().destroy();org.robolectric.shadows.ShadowDisplayManager.removeDisplay(displayId);}
 }
 @Test @Config(sdk=35,qualifiers="w374dp-h360dp-mdpi") public void phoneSecondaryDisplayRemembersSeparateCategoryAndContentScrollPositions()throws Exception{
  try(CoverPanel c=new CoverPanel()){
   assertFalse(ScreenRoute.cover(c.activity));
   assertTrue(c.tag("settings:category:0").isShown());
   assertNull(c.tag("setting:test:0:0"));
   c.scroll("rail").scrollTo(0,80);int categories=c.scroll("rail").getScrollY();assertTrue(categories>0);c.open(4);
   c.scroll("scroll").scrollTo(0,180);int content=c.scroll("scroll").getScrollY();assertTrue(content>0);assertTrue(c.panel.back());c.settle();assertEquals(categories,c.scroll("rail").getScrollY());
   c.open(1);c.scroll("scroll").scrollTo(0,90);c.panel.back();c.settle();c.open(4);assertEquals(content,c.scroll("scroll").getScrollY());
  }
 }

}
