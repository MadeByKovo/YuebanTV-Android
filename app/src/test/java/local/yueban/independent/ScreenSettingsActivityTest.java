package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w960dp-h540dp-land-mdpi")
public class ScreenSettingsActivityTest {
    @Test
    public void enteringAndResizingScreenSettingsKeepsTheParentDensity() {
        try (ActivityController<Activity> parent = Robolectric.buildActivity(Activity.class).setup();
             ActivityController<ScreenSettingsActivity> screen =
                     Robolectric.buildActivity(ScreenSettingsActivity.class)) {
            Activity home = parent.get();
            int originalDensity = home.getResources().getDisplayMetrics().densityDpi;
            int originalScale = ScreenPreferences.scale(home);
            int originalMargin = ScreenPreferences.safeArea(home);

            ScreenSettingsActivity activity = screen.setup().get();
            Configuration resized = new Configuration(activity.getResources().getConfiguration());
            resized.screenWidthDp /= 2;
            screen.configurationChange(resized);
            activity.finish();

            assertEquals(originalDensity, home.getResources().getDisplayMetrics().densityDpi);
            assertEquals(originalScale, ScreenPreferences.scale(home));
            assertEquals(originalMargin, ScreenPreferences.safeArea(home));
        }
    }

    @Test
    public void screenSizeUsesDarkCardFocusAndRetainsTheCurrentPresetOnCancel() {
        try (ActivityController<ScreenSettingsActivity> controller =
                     Robolectric.buildActivity(ScreenSettingsActivity.class).setup()) {
            ScreenSettingsActivity activity = controller.get();
            ScreenPreferences.prefs(activity).edit()
                    .putInt("ui_scale", 115).putInt("safe_area", 5).commit();

            ViewGroup content = activity.findViewById(android.R.id.content);
            ScrollView scroll = (ScrollView) content.getChildAt(0);
            View scale = scroll.findViewWithTag("界面大小");
            assertEquals(SettingsUi.BACKGROUND, ((ColorDrawable) scroll.getBackground()).getColor());
            assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS, scroll.getDescendantFocusability());
            assertFalse(scroll.getDefaultFocusHighlightEnabled());
            assertFalse(scale.getDefaultFocusHighlightEnabled());
            assertTrue(scale.requestFocusFromTouch());
            assertTrue(scale.isFocused());

            assertTrue(scale.performClick());
            AlertDialog preset = (AlertDialog) ShadowDialog.getLatestDialog();
            assertEquals(2, preset.getListView().getCheckedItemPosition());
            preset.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(preset.isShowing());
            assertEquals(115, ScreenPreferences.scale(activity));
            assertEquals(5, ScreenPreferences.safeArea(activity));
        }
    }
}
