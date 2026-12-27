package local.yueban.independent;

import android.app.Activity;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi",shadows=SettingsPanelTest.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SettingsOverviewTest {
 private ActivityController<TvNavigationRecoveryTest.CompactHome> c;private HomeActivity a;
 private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
 private View tag(String value){return a.getWindow().getDecorView().findViewWithTag(value);}
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(a);}
 private void call(String name,Class<?>[] types,Object...values)throws Exception{Method m=HomeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(a,values);idle();}
 @Before public void start()throws Exception{
  AppleTvStyle.choose(RuntimeEnvironment.getApplication(),AppleTvStyle.CLASSIC);
  PhoneBasicSettingsTest.addPresentation(2);c=Robolectric.buildActivity(TvNavigationRecoveryTest.CompactHome.class).setup().visible().windowFocusChanged(true);a=c.get();call("go",new Class[]{String.class},"settings");
 }
 @After public void close(){c.pause().stop().destroy();idle();}
 private void click(String id){assertNotNull(tag(id));tag(id).performClick();idle();}
 @Test public void overviewActionsReturnToTheirExactEntry()throws Exception{
  for(String[] route:new String[][]{{"pet","flippet"},{"background","background"}}){
   click("settings:quick:"+route[0]);assertEquals(route[1],field("page"));a.onBackPressed();idle();assertEquals("settings",field("page"));assertEquals("settings:quick:"+route[0],a.getCurrentFocus().getTag());
  }
 }
 @Test public void fullSettingsIsOneExplicitLayerAndBackReturnsToOverview()throws Exception{
  click("settings:quick:all");assertEquals("settings_all",field("page"));assertNotNull(tag("settings:category:6"));a.onBackPressed();idle();assertEquals("settings",field("page"));assertEquals("settings:quick:all",a.getCurrentFocus().getTag());a.onBackPressed();idle();assertEquals(new NavigationPreferences(a).startup(),field("page"));
 }

 @Test public void versionEntryOpensTheManualCheckAndKeepsItsFocusOnReturn(){
  String entry="settings:quick:update";
  if(BuildConfig.COEXIST_TEST){assertNull(tag(entry));return;}
  org.robolectric.shadows.ShadowActivity shadow=Shadows.shadowOf(a);
  while(shadow.getNextStartedActivity()!=null){}
  View version=tag(entry);
  assertTrue(version.requestFocusFromTouch());
  a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));
  a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
  idle();
  android.content.Intent update=shadow.getNextStartedActivity();
  assertNotNull(update);
  assertEquals(UpdateActivity.class.getName(),update.getComponent().getClassName());
  assertTrue(update.getBooleanExtra("check_now",false));
  c.pause().stop().restart().start().resume().visible().windowFocusChanged(true);
  idle();
  assertSame(version,a.getCurrentFocus());
 }
 @Test public void quickBluetoothUsesSameTaskAndPairingRemainsReachable()throws Exception{
  org.robolectric.shadows.ShadowActivity shadow=Shadows.shadowOf(a);while(shadow.getNextStartedActivity()!=null){}
  click("settings:quick:bluetooth");android.content.Intent intent=shadow.getNextStartedActivity();assertEquals(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS,intent.getAction());assertEquals(0,intent.getFlags()&android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
  click("settings:quick:pair");intent=shadow.getNextStartedActivity();assertEquals(PhonePairActivity.class.getName(),intent.getComponent().getClassName());
  assertNull(tag("settings:quick:setup"));assertNull(tag("settings:quick:split"));
 }
 @Test public void directionalKeysTraverseGridAndReachPet()throws Exception{
  tag("settings:quick:wifi").requestFocusFromTouch();
  int[] keys={KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_DOWN};
  String[] ids={"bluetooth","pair","physical-remote","navigation","background","pet"};
  for(int i=0;i<keys.length;i++){a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,keys[i]));idle();assertEquals("settings:quick:"+ids[i],a.getCurrentFocus().getTag());}
 }
 @Test public void compactAndLargeFontTilesRemainReadableAndPetCanScrollIntoView(){
  for(String qualifier:new String[]{"w374dp-h360dp-mdpi","w960dp-h540dp-land-mdpi","w320dp-h360dp-mdpi"})for(float font:new float[]{1f,1.5f}){
   RuntimeEnvironment.setQualifiers(qualifier);ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible();Activity host=controller.get();
   try{android.content.res.Configuration config=new android.content.res.Configuration(host.getResources().getConfiguration());config.fontScale=font;host.getResources().updateConfiguration(config,host.getResources().getDisplayMetrics());
    LinearLayout root=new LinearLayout(host);root.setOrientation(1);host.setContentView(root);List<List<View>> rows=new ArrayList<>();
    new SettingsOverview(host,rows,(v,t)->{v.setTag(t);v.setFocusable(true);}).render(root,"正在使用 Wi-Fi","100% · 调整大小",id->{});
    int w=config.screenWidthDp,h=config.screenHeightDp;root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);
    for(List<View> row:rows)for(View item:row){TextView text=(TextView)item;assertTrue(text.getHeight()>=48);assertNotNull(text.getLayout());assertTrue("clipped: "+text.getText(),text.getLayout().getHeight()<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom());for(int line=0;line<text.getLineCount();line++)assertEquals(0,text.getLayout().getEllipsisCount(line));}
    View all=root.findViewWithTag("settings:quick:all");assertTrue(all.getBottom()<=h);ScrollView scroll=root.findViewWithTag("settings:overview-scroll");scroll.fullScroll(View.FOCUS_DOWN);assertNull(root.findViewWithTag("settings:quick:help"));assertTrue(root.findViewWithTag("settings:quick:pet").requestFocus());
    if(w==374&&font==1f){View wifi=root.findViewWithTag("settings:quick:wifi"),bluetooth=root.findViewWithTag("settings:quick:bluetooth");assertEquals(wifi.getTop(),bluetooth.getTop());assertTrue(bluetooth.getLeft()>wifi.getLeft());}
   }finally{controller.pause().stop().destroy();}
  }
 }
}
