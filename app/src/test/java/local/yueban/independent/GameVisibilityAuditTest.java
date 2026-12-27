package local.yueban.independent;
import android.app.Activity;
import android.view.View;
import android.widget.TextView;
import android.os.Looper;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class GameVisibilityAuditTest {
    private void check(boolean apple) throws Exception {
        AppleTvStyle.select(RuntimeEnvironment.getApplication(),apple);
        ActivityController<HomeActivity> c=Robolectric.buildActivity(HomeActivity.class).create().start().visible();
        try {
            HomeActivity h=c.get();
            View root=h.getWindow().getDecorView();
            String nav=apple?"nav:":"material:nav-";
            View games=root.findViewWithTag(nav+"games"), classic=root.findViewWithTag(nav+"classic");
            assertNotNull(games); if(NavigationPreferences.CLASSIC_GAMES_ENABLED)assertNotNull(classic);else assertNull(classic); assertTrue(games.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            View play = root.findViewWithTag("game:play");
            assertTrue(play == null || !play.isShown());
            assertTrue(root.findViewWithTag("game:options").isShown());
            assertTrue(new GameLibrary(h).visible().isEmpty());
            if(!NavigationPreferences.CLASSIC_GAMES_ENABLED){
                assertNull(root.findViewWithTag(nav+"classic"));
                assertNull(root.findViewWithTag("classic:add-configuration"));
                assertNull(root.findViewWithTag("classic:download"));
                assertNull(root.findViewWithTag("classic:grid"));
                return;
            }
            assertTrue(root.findViewWithTag(nav+"classic").performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(root.findViewWithTag("classic:add-configuration").isShown());
            assertNull(root.findViewWithTag("classic:download"));
        } finally {c.stop().destroy();}
    }
    @Test @Config(qualifiers="w360dp-h780dp-port-mdpi") public void classicPortrait() throws Exception {check(false);}
    @Test @Config(qualifiers="w360dp-h780dp-port-mdpi",shadows=VisiblePosterDesktop.class) public void applePortrait() throws Exception {check(true);}
    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void classicWide() throws Exception {check(false);}
    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi",shadows=VisiblePosterDesktop.class) public void appleWide() throws Exception {check(true);}
}
