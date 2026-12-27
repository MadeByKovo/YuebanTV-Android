package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeFalse;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w540dp-h960dp-port-mdpi", shadows=SettingsPanelTest.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeUpdatePromptTest {
    private void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void welcomeAndSettingsTakePriorityUntilTheLauncherIsVisible() throws Exception {
        assumeFalse(BuildConfig.COEXIST_TEST);
        Context app = RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(app, AppleTvStyle.CLASSIC);
        UpdateCenter.offer = null;
        UpdateCenter.prefs(app).edit().putBoolean("auto", false).commit();
        app.getSharedPreferences("welcome", 0).edit().putBoolean("pending", true).commit();
        ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class)
                .setup().visible().windowFocusChanged(true);
        HomeActivity home = controller.get();
        try {
            idle();
            Intent welcome = Shadows.shadowOf(home).getNextStartedActivity();
            assertNotNull(welcome);
            assertEquals(PhonePairActivity.class.getName(), welcome.getComponent().getClassName());
            assertFalse(home.canPromptForUpdate());

            controller.pause().stop().restart().start().resume().visible().windowFocusChanged(true);
            idle();
            assertTrue(home.canPromptForUpdate());
            View settings = home.getWindow().getDecorView().findViewWithTag("material:nav-settings");
            assertTrue(settings.performClick());
            idle();
            assertFalse(home.canPromptForUpdate());

            // Simulate a manifest that arrived while the user was in settings.
            CnbRelease offer = new CnbRelease(app, new JSONObject()
                    .put("schema", 2).put("channel", "stable").put("repository", BuildConfig.CNB_UPDATE_REPO)
                .put("apkCertificate", BuildConfig.UPDATE_CERT).put("tag", "qa").put("packageName", app.getPackageName())
                    .put("versionCode", BuildConfig.VERSION_CODE + 1).put("versionName", "test")
                    .put("releaseNotes", "内部验收说明").put("apk", "test.apk").put("size", 1)
                    .put("sha256", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"));
            UpdateCenter.offer = offer;
            UpdateCenter.prefs(app).edit().putBoolean("auto", true).commit();
            MaterialHome desktop=home.getWindow().getDecorView().findViewWithTag("material:container");
            assertEquals("settings",desktop.position.section);
            for(int i=0;i<4 && "settings".equals(desktop.position.section);i++){home.onBackPressed();idle();}
            assertTrue(home.canPromptForUpdate());
            AlertDialog prompt = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(prompt);
            assertTrue(prompt.isShowing());
            TextView notes = prompt.findViewById(android.R.id.message);
            assertEquals("内部验收说明", notes.getText().toString());
            assertFalse(UpdateCenter.busy);
            assertFalse(UpdateCenter.verified(app, offer).exists());
            UpdateCenter.prefs(app).edit().putBoolean("auto", false).commit();
            assertTrue(prompt.getButton(AlertDialog.BUTTON_NEGATIVE).performClick());
            idle();
            assertEquals(offer.code, UpdateCenter.prefs(app).getLong("notified", 0));
            assertFalse(UpdateCenter.verified(app, offer).exists());
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
