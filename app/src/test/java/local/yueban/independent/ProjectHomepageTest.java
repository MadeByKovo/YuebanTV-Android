package local.yueban.independent;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w360dp-h780dp-port-mdpi", shadows=SettingsPanelTest.WindowFocusShadow.class)
public class ProjectHomepageTest {
    private ActivityController<TestHome> controller;
    private TestHome home;
    private Dialog panel;

    public static class TestHome extends HomeActivity {
        @Override public boolean isInMultiWindowMode(){return true;}
        String testUrl;
        RuntimeException launchError;
        @Override String projectHomepageUrl() {
            return testUrl == null ? super.projectHomepageUrl() : testUrl;
        }
        @Override public void startActivity(Intent intent) {
            if (launchError != null && Intent.ACTION_VIEW.equals(intent.getAction())) throw launchError;
            super.startActivity(intent);
        }
    }

    private void start() {
        // These cases target the phone version row and the original quick panel.
        AppleTvStyle.choose(org.robolectric.RuntimeEnvironment.getApplication(),AppleTvStyle.CLASSIC);
        controller = Robolectric.buildActivity(TestHome.class).create().start().resume().visible();
        home = controller.get();
        idle();
    }
    private void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    @After public void finish() {
        if (panel != null && panel.isShowing()) panel.dismiss();
        if (controller != null) controller.pause().stop().destroy();
    }
    private View versionEntry() {
        assertTrue(home.getWindow().getDecorView().findViewWithTag("nav:settings").performClick());
        View version = home.getWindow().getDecorView().findViewWithTag("setting:phone-version");
        assertNotNull(version);
        assertTrue(version.requestFocusFromTouch());
        assertTrue(version.performClick());
        AlertDialog details = ShadowAlertDialog.getLatestAlertDialog();
        panel = details;
        idle(); // Finish the dialog’s initial focus assignment before simulating input.
        return details.getButton(AlertDialog.BUTTON_NEUTRAL);
    }
    private View quickEntry() {
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU));
        idle();
        panel = ShadowDialog.getLatestDialog();
        ArrayList<View> entries = new ArrayList<>();
        panel.getWindow().getDecorView().findViewsWithText(entries, "支持悦伴", View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, entries.size());
        return entries.get(0);
    }
    private void activate(View entry) {
        assertEquals("项目主页，在系统浏览器中打开", entry.getContentDescription());
        assertTrue(entry.requestFocusFromTouch());
        assertTrue(entry.performClick());
        idle();
    }
    private void verifyBrowserReturn(View entry) {
        home.testUrl = "https://example.invalid/rc1-fixture";
        activate(entry);
        Intent intent = Shadows.shadowOf(home).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertEquals(home.testUrl, intent.getDataString());
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE));
        controller.pause().stop().restart().start().resume().visible();
        idle();
        assertTrue(panel.isShowing());
        assertTrue(entry.isFocused());
    }
    @Test public void portraitBrowserReturn() { start(); verifyBrowserReturn(versionEntry()); }
    @Test @Config(qualifiers="w374dp-h360dp-mdpi")
    public void compactBrowserReturn() { start(); verifyBrowserReturn(versionEntry()); }
    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi")
    public void hdmiQuickPanelSupportReturn() {
        PhoneBasicSettingsTest.addPresentation(2);
        start();
        View entry = quickEntry();
        entry.clearFocus();
        assertTrue(entry.performClick());
        Intent intent = Shadows.shadowOf(home).getNextStartedActivity();
        assertEquals(SupportActivity.class.getName(), intent.getComponent().getClassName());
        assertFalse(intent.getBooleanExtra("open_wechat", false));
        home.onActivityResult(7313,android.app.Activity.RESULT_CANCELED,null);
        idle();
        assertTrue(panel.isShowing());
        assertTrue(entry.isFocused());
    }
    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi")
    public void quickMirrorWithoutDisplayShowsConnectionHint() {
        start();
        quickEntry();
        ArrayList<View> entries = new ArrayList<>();
        panel.getWindow().getDecorView().findViewsWithText(entries, "镜像画面", View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, entries.size());
        assertTrue(entries.get(0).performClick());
        assertEquals("请先连接外接显示器", ShadowToast.getTextOfLatestToast());
    }

    @Test public void missingOrInvalidAddressKeepsSettingsOpen() {
        start();
        View entry = versionEntry();
        Intent firstRun = Shadows.shadowOf(home).getNextStartedActivity();
        if (firstRun != null) assertEquals(PhonePairActivity.class.getName(), firstRun.getComponent().getClassName());
        for (String url : new String[]{"", "http://example.invalid", "https:///index", "https://name@example.invalid"}) {
            home.testUrl = url;
            activate(entry);
            assertNull(Shadows.shadowOf(home).getNextStartedActivity());
            assertEquals("项目主页地址待确认", ShadowToast.getTextOfLatestToast());
            assertTrue(panel.isShowing());
            assertTrue(entry.isFocused());
        }
    }
    @Test public void browserMissingOrBlockedKeepsSettingsOpen() {
        start();
        View entry = versionEntry();
        home.testUrl = "https://example.invalid/rc1-fixture";
        home.launchError = new ActivityNotFoundException();
        activate(entry);
        assertEquals("未找到系统浏览器", ShadowToast.getTextOfLatestToast());
        home.launchError = new SecurityException();
        activate(entry);
        assertEquals("系统未允许打开浏览器", ShadowToast.getTextOfLatestToast());
        assertTrue(panel.isShowing());
        assertTrue(entry.isFocused());
    }
}
