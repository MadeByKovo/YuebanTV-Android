package local.yueban.independent;

import android.content.Context;
import android.content.ServiceConnection;
import android.os.Looper;
import android.view.View;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.Shadows.shadowOf;
import static local.yueban.independent.FeatureRuntime.Feature.*;
import static local.yueban.independent.FeatureRuntime.Mode.*;
import static local.yueban.independent.FeatureRuntime.State.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=RemoteInput.class, qualifiers="w1280dp-h720dp-land-mdpi",
        shadows={Stream196Test.Arm.class,TvNavigationRecoveryTest.WindowFocusShadow.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class FeatureIntegrationTest {
    private final Context context=RuntimeEnvironment.getApplication();
    private final FeatureRuntime runtime=FeatureRuntime.get(context);
    private ActivityController<HomeActivity> controller;
    private StreamPane pane;

    private void open(boolean poster){
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        AppleTvStyle.select(context,poster);
        new HomeStore(context).reduceMotion(true);
        new NavigationPreferences(context).startup("pcstream");
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        shadowOf(Looper.getMainLooper()).idle();
        pane=controller.get().getWindow().getDecorView().findViewWithTag(
                poster?"pcstream:page":"material:page-pcstream");
        assertNotNull(pane);
    }
    private ServiceConnection connection(){return ReflectionHelpers.getField(pane,"connection");}
    @After public void finish(){
        if(controller!=null)controller.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotEquals(IN_USE,runtime.state(STREAM_DISCOVERY));
    }

    private void exercise(boolean poster) {
        runtime.setMode(STREAM_DISCOVERY,OFF);
        open(poster);
        assertNull(connection());
        assertEquals(DISABLED,runtime.state(STREAM_DISCOVERY));
        runtime.setMode(STREAM_DISCOVERY,ON_DEMAND);
        assertNull(connection());
        pane.setVisibility(View.GONE);
        pane.setVisibility(View.VISIBLE);
        ServiceConnection original=connection();
        assertNotNull(original);
        assertEquals(IN_USE,runtime.state(STREAM_DISCOVERY));
        runtime.setMode(STREAM_DISCOVERY,OFF);
        assertNull(connection());
        original.onServiceConnected(null,null);
        assertNull(ReflectionHelpers.getField(pane,"waiting"));
        runtime.setMode(STREAM_DISCOVERY,ON_DEMAND);
        pane.setVisibility(View.GONE);
        pane.setVisibility(View.VISIBLE);
        ServiceConnection current=connection();
        assertNotNull(current);
        assertNotSame(original,current);
        original.onBindingDied(null);
        assertSame(current,connection());
        current.onNullBinding(null);
        assertNull(connection());
        assertEquals(IDLE,runtime.state(STREAM_DISCOVERY));
        assertEquals("pcstream",new NavigationPreferences(context).startup());
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterOffAndStaleCallbacks(){exercise(true);}
    @Test public void classicOffAndStaleCallbacks(){exercise(false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void tenVisitsReleaseEveryBinding(){
        open(true);
        for(int i=0;i<10;i++){
            assertNotNull(connection());
            connection().onServiceConnected(null,null);
            assertNull(ReflectionHelpers.getField(pane,"waiting"));
            pane.setVisibility(View.GONE);
            assertNull(connection());
            assertEquals(IDLE,runtime.state(STREAM_DISCOVERY));
            pane.setVisibility(View.VISIBLE);
        }
    }
}
