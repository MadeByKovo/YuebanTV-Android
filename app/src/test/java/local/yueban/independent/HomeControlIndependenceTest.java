package local.yueban.independent;

import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeControlIndependenceTest {
 @Test public void homepageAndSettingsOpenWithoutControllerProvider()throws Exception{
  AppleTvStyle.choose(RuntimeEnvironment.getApplication(),AppleTvStyle.CLASSIC);
  ActivityController<HomeActivity> controller=Robolectric.buildActivity(HomeActivity.class).create().start().visible();
  HomeActivity home=controller.get();
  try{
   assertNull(home.getPackageManager().resolveContentProvider("local.coverpanel.audio",0));
   assertFalse(home.isFinishing());
   assertNotNull(home.getWindow().getDecorView().findViewWithTag("material:nav-library"));
   View settings=home.getWindow().getDecorView().findViewWithTag("material:nav-settings");assertNotNull(settings);assertTrue(settings.performClick());
   java.lang.reflect.Field page=HomeActivity.class.getDeclaredField("page");page.setAccessible(true);assertEquals("home",page.get(home));
   MaterialHome desktop=home.getWindow().getDecorView().findViewWithTag("material:container");
   assertEquals("settings",desktop.position.section);
   assertNull(Shadows.shadowOf(home).getNextStartedActivity());
  }finally{controller.stop().destroy();}
 }
}
