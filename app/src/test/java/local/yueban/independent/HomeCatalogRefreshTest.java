package local.yueban.independent;

import android.content.pm.LauncherApps;
import android.os.Looper;
import android.os.Process;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeCatalogRefreshTest {
    private Field field(String name) throws Exception {
        Field field = HomeActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test public void clockTicksSkipIconsAndForegroundPackageChangesCoalesce() throws Exception {
        ActivityController<HomeNavigationTest.TestHomeActivity> controller =
                Robolectric.buildActivity(HomeNavigationTest.TestHomeActivity.class).create().start().visible();
        HomeActivity activity = controller.get();
        try {
            HomeCatalogController catalog = (HomeCatalogController) field("catalog").get(activity);
            Field generation = HomeCatalogController.class.getDeclaredField("generation");
            generation.setAccessible(true);
            int initial = generation.getInt(catalog);
            ((Runnable) field("refresh").get(activity)).run();
            assertEquals(initial, generation.getInt(catalog));
            LauncherApps.Callback callback = catalog;
            callback.onPackagesUnavailable(new String[]{"demo"}, Process.myUserHandle(), false);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
            assertEquals(initial, generation.getInt(catalog));

            field("resumed").setBoolean(activity, true);
            callback.onPackageChanged("demo", Process.myUserHandle());
            callback.onPackagesAvailable(new String[]{"demo"}, Process.myUserHandle(), true);
            callback.onPackagesUnsuspended(new String[]{"demo"}, Process.myUserHandle());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
            assertEquals(initial + 1, generation.getInt(catalog));
        } finally {
            controller.stop().destroy();
        }
    }
}
