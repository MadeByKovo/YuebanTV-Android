package local.yueban.independent;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,shadows=TvNavigationRecoveryTest.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ClassicDesktopLayoutTest {
 static void checkLayout(int width,int height) {
  AppleTvStyle.choose(RuntimeEnvironment.getApplication(),AppleTvStyle.CLASSIC);
  try(var controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
   HomeActivity a=controller.get();
   View root=a.getWindow().getDecorView();
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
       View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
   root.layout(0,0,width,height);
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   MaterialHome desktop=root.findViewWithTag("material:container");
   assertNotNull(desktop);
   assertEquals("卡片桌面",AppleTvStyle.label(a));
   for(String key:new String[]{"home","games","library","settings"}){
    View item=desktop.findViewWithTag("material:nav-"+key);
    assertNotNull(key,item);
    assertTrue(key,item.isShown() && item.getHeight()>0 && item.getWidth()>0);
    assertTrue(key,item.requestFocusFromTouch());
    assertTrue(item.performClick());
    assertEquals(key,desktop.position.section);
   }
   for(String old:new String[]{"home:dock","home:watch","home:game","home:media","home:library","material:nav-classic"})
    assertNull(root.findViewWithTag(old));
  }
 }
 @Test @Config(qualifiers="w320dp-h540dp-port-mdpi") public void narrowLayoutKeepsDestinations(){checkLayout(320,500);}
 @Test @Config(qualifiers="w740dp-h320dp-land-mdpi") public void shortLandscapeKeepsSettingsFocusable(){checkLayout(740,260);}
 @Test @Config(qualifiers="w1600dp-h640dp-land-mdpi") public void wideLayoutKeepsDestinations(){checkLayout(1600,600);}
 @Test public void preferencesKeepBothStylesAndUserData() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  var prefs=app.getSharedPreferences("home_appearance",0);
  var material=app.getSharedPreferences("material_home",0);
  material.edit().putInt("rail_mode",0).putInt("theme",2).commit();
  assertArrayEquals(new String[]{"卡片桌面","极简桌面"},AppleTvStyle.names());
  for(boolean apple:new boolean[]{true,false})for(boolean enabled:new boolean[]{true,false}){
   prefs.edit().putBoolean("apple_tv",apple).putBoolean("material",enabled).commit();
   boolean poster=apple&&!enabled;
   assertEquals(poster,AppleTvStyle.enabled(app));
   assertEquals(poster?"极简桌面":"卡片桌面",AppleTvStyle.label(app));
   assertEquals(poster?"tv_poster":"material",new PhoneSetupConfig(app).remoteState().getString("style"));
  }
  AppleTvStyle.choose(app,1);
  assertTrue(AppleTvStyle.classic(app));
  AppleTvStyle.choose(app,2);
  assertTrue(AppleTvStyle.television(app));
  assertEquals("极简桌面",AppleTvStyle.label(app));
  AppleTvStyle.choose(app,3);
  assertEquals(2,AppleTvStyle.selected(app));
  assertTrue(AppleTvStyle.enabled(app));
  AppleTvStyle.choose(app,0);
  assertTrue(AppleTvStyle.classic(app));
  assertEquals(0,material.getInt("rail_mode",-1));
  assertEquals(2,material.getInt("theme",-1));
 }
 @Test public void oldClassicRemoteUsesNewClassicOnly()throws Exception{
  Context app=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(app,AppleTvStyle.TELEVISION);
  var panel=new org.json.JSONObject().put("panel","style").put("value","classic");
  var choices=RemoteHostPanel.handle(app,panel).getJSONArray("options");
  assertEquals(2,choices.length());
  assertTrue(choices.getJSONObject(0).getBoolean("selected"));
  assertEquals("卡片桌面",choices.getJSONObject(0).getString("label"));
  assertEquals("material",choices.getJSONObject(0).getString("id"));
  assertEquals("极简桌面",choices.getJSONObject(1).getString("label"));
  assertEquals("tv_poster",choices.getJSONObject(1).getString("id"));
  assertFalse(choices.getJSONObject(1).getBoolean("selected"));
  assertThrows(PhoneSetupConfig.InputError.class,()->RemoteHostPanel.handle(app,panel.put("value","bogus")));
  assertTrue(AppleTvStyle.classic(app));
 }
}
