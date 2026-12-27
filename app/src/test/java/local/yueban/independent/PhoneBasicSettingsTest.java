package local.yueban.independent;

import android.app.Dialog;
import android.media.AudioManager;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w960dp-h540dp-land-mdpi", shadows=SettingsPanelTest.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhoneBasicSettingsTest {
    private ActivityController<? extends HomeActivity> controller;
    private HomeActivity home;

    // Display.TYPE_HDMI (2), Display.TYPE_VIRTUAL (5) are hidden on API 28.
    static int addPresentation(int type) {
        DisplayManager manager = RuntimeEnvironment.getApplication().getSystemService(DisplayManager.class);
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", type);
        Display display = manager.getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        Shadows.shadowOf(display).setState(Display.STATE_ON);
        return id;
    }
    private void start(boolean apple) {
        AppleTvStyle.select(RuntimeEnvironment.getApplication(), apple);
        controller = apple ? Robolectric.buildActivity(HomeActivity.class).create().start().visible()
                           : Robolectric.buildActivity(TvNavigationRecoveryTest.CompactHome.class).create().start().visible();
        home = controller.get();
        idle();
    }
    private void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    @After public void finish() { if (controller != null) controller.stop().destroy(); }
    private View tagged(String id) { return home.getWindow().getDecorView().findViewWithTag(id); }
    private void click(String id) {
        View view = tagged(id);
        assertNotNull(id, view);
        view.requestFocusFromTouch();
        assertTrue(view.performClick());
        idle();
    }
    private void back() { home.onBackPressed(); idle(); }
    private void checkSettings(boolean apple) {
        start(apple);
        assertTrue(home.phoneSettingsMode());
        click("nav:settings");
        if(apple){
            assertNull(tagged("settings:quick:all"));
            click("settings:category:7");click("setting:support");
            assertEquals(SupportActivity.class.getName(),Shadows.shadowOf(home).getNextStartedActivity().getComponent().getClassName());
            back();click("settings:category:0");click("setting:apps");back();
            assertEquals("setting:apps",home.getCurrentFocus().getTag());
            click("setting:overview-info");ShadowDialog.getLatestDialog().dismiss();idle();
            assertEquals("setting:overview-info",home.getCurrentFocus().getTag());
            back();click("settings:category:1");click("setting:wallpaper");back();
            assertEquals("setting:wallpaper",home.getCurrentFocus().getTag());
            back();click("settings:category:3");assertNotNull(tagged("setting:volume"));
            back();click("settings:category:6");
            boolean ready=UpdateCenter.ready;
            UpdateCenter.ready=true;
            try {
                click("setting:check-update");
                assertNull(Shadows.shadowOf(home).getNextStartedActivity());
                Dialog sheet=ShadowDialog.getLatestDialog();
                assertTrue(sheet.isShowing());
                assertNotNull(text(sheet,"检查更新"));
                assertNotNull(text(sheet,"使用悦伴时自动检查"));
                sheet.dismiss();idle();
            } finally { UpdateCenter.ready=ready; }
            assertEquals("setting:check-update",home.getCurrentFocus().getTag());
            back();back();assertEquals("nav:settings",home.getCurrentFocus().getTag());
            return;
        }
        String[] keys={"volume","apps","wallpaper","overview","version"};
        click("setting:support");
        assertEquals(SupportActivity.class.getName(),
                Shadows.shadowOf(home).getNextStartedActivity().getComponent().getClassName());
        for(String key:keys) assertNotNull(key,tagged("setting:phone-"+key));
        click("setting:phone-apps"); back(); assertEquals("setting:phone-apps", home.getCurrentFocus().getTag());
        click("setting:phone-wallpaper"); back(); assertEquals("setting:phone-wallpaper", home.getCurrentFocus().getTag());
        click("setting:phone-overview"); ShadowDialog.getLatestDialog().dismiss(); idle();
        assertEquals("setting:phone-overview",home.getCurrentFocus().getTag());
        click("setting:phone-version"); Dialog version=ShadowDialog.getLatestDialog();
        if (BuildConfig.COEXIST_TEST) {
            assertTrue(text(version,"当前未配置手机版更新源") instanceof TextView);
        } else {
            String info = home.getString(R.string.about_product, home.getString(R.string.launcher_name), BuildConfig.VERSION_NAME+"（"+BuildConfig.VERSION_CODE+"）");
            assertTrue(text(version,info) instanceof TextView);
            assertTrue(info.contains("Android"));
            assertFalse(info.contains("Galaxy"));
            assertTrue(text(version,"检查更新").performClick());
            idle();
            android.content.Intent update = Shadows.shadowOf(home).getNextStartedActivity();
            assertEquals(UpdateActivity.class.getName(), update.getComponent().getClassName());
            assertTrue(update.getBooleanExtra("check_now", false));
        }
        version.dismiss(); idle();
        assertEquals("setting:phone-version",home.getCurrentFocus().getTag());
        back(); assertEquals("nav:settings",home.getCurrentFocus().getTag());
    }
    @Test public void classicReturnsToExactEntries() { checkSettings(false); }
    @Test @Config(shadows=VisiblePosterDesktop.class) public void appleReturnsToExactEntries() { checkSettings(true); }
    @Test @Config(sdk=35, qualifiers="w374dp-h360dp-land-mdpi")
    public void coverSizedPhoneWindowKeepsSettingsAndReturnFocus() {
        checkSettings(false);
    }
    @Test @Config(sdk=35, qualifiers="w374dp-h360dp-land-mdpi",shadows=VisiblePosterDesktop.class)
    public void coverSizedAppleWindowKeepsSettingsAndReturnFocus() {
        checkSettings(true);
    }
    @Test public void virtualPresentationUsesPhoneSettings() {
        addPresentation(5);
        start(false);
        assertTrue(home.phoneSettingsMode());
        click("nav:settings");
        assertNotNull(tagged("setting:phone-volume"));
    }
    @Test public void wiredPresentationUsesFullOverview() {
        addPresentation(2);
        start(false);
        assertFalse(home.phoneSettingsMode());
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU));
        idle();
        text(ShadowDialog.getLatestDialog(),"悦伴设置").performClick(); idle();
        assertNotNull(tagged("settings:quick:wifi"));
        assertNull(tagged("setting:phone-volume"));
    }
    private View text(Dialog dialog,String needle) {
        ArrayList<View> views=new ArrayList<>();
        dialog.getWindow().getDecorView().findViewsWithText(views,needle,View.FIND_VIEWS_WITH_TEXT);
        assertEquals(needle,1,views.size()); return views.get(0);
    }
    private void verifyPlayback(Dialog volume) {
        AudioManager audio=home.getSystemService(AudioManager.class);
        ShadowAudioManager shadow=Shadows.shadowOf(audio);
        shadow.clearDispatchedMediaKeyEvents();
        assertTrue(text(volume,"播放／暂停").performClick());
        List<KeyEvent> keys=shadow.getDispatchedMediaKeyEvents();
        assertEquals(2,keys.size());
        assertEquals(KeyEvent.ACTION_DOWN, keys.get(0).getAction());
        assertEquals(KeyEvent.ACTION_UP, keys.get(1).getAction());
        for(KeyEvent event:keys)assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,event.getKeyCode());
    }
    @Test public void dailyAndQuickVolumeUseSystemMediaKeysAndRestoreFocus() {
        start(false);
        click("nav:settings"); click("setting:phone-volume");
        Dialog volume=ShadowDialog.getLatestDialog();
        verifyPlayback(volume);
        assertTrue(text(volume,"静音").performClick());
        volume.dismiss(); idle();
        assertEquals("setting:phone-volume",home.getCurrentFocus().getTag());
        back();
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MENU));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_MENU));
        idle();
        Dialog quick=ShadowDialog.getLatestDialog();
        View tile=text(quick,"媒体音量");
        tile.requestFocusFromTouch();
        tile.performClick();idle();
        volume=ShadowDialog.getLatestDialog();
        assertNotSame(quick,volume);
        verifyPlayback(volume);
        volume.dismiss();idle();
        assertTrue(quick.isShowing());
        assertTrue(tile.isFocused());
        quick.dismiss();
    }
}
