package local.yueban.independent;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.ListAdapter;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PublicApplicationCatalogTest {
    @Test public void knownEmulatorPackagesAndAliasesRemainGamesWithoutDownloadDestinations() {
        for (String pkg : new String[]{"dev.eden.eden_emulator", "org.ppsspp.ppsspp",
                "org.ppsspp.ppssppgold", "com.github.stenzek.duckstation",
                "com.retroarch", "com.retroarch.aarch64", "com.retroarch.ra32", "local.flipbox.lemuroidcn"}) {
            AppCatalog.Entry entry = new AppCatalog.Entry(new ComponentName(pkg, pkg + ".Main"), pkg, null, null);
            assertTrue(pkg, SectionApps.matchesGame(entry));
        }
    }

    private static void awaitCatalog(HomeActivity home) throws Exception {
        shadowOf(Looper.getMainLooper()).idle();
        ExecutorService worker = ReflectionHelpers.getField(home, "worker");
        worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static int row(AlertDialog menu, String label) {
        ListAdapter items = menu.getListView().getAdapter();
        for (int i = 0; i < items.getCount(); i++) {
            if (label.contentEquals(items.getItem(i).toString())) return i;
        }
        return -1;
    }

    @Test public void missingEmulatorsHaveNoDownloadOrSetupEntries() throws Exception {
        try (ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class).setup().visible()) {
            HomeActivity home = controller.get();
            awaitCatalog(home);
            while (shadowOf(home).getNextStartedActivity() != null) {}
            home.showGameApps();
            android.app.Dialog menu = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(menu.isShowing());
            assertEquals("暂未检测到已安装的兼容模拟器",
                    ((TextView) menu.getWindow().getDecorView().findViewWithTag("game:emulators:empty")).getText().toString());
            assertNull(shadowOf(home).getNextStartedActivity());
        }
    }

    private static String asset(Context app, String name) throws Exception {
        try (InputStream input = app.getAssets().open(name)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test public void remoteGuideExcludesEmulatorAcquisitionAndConfiguration() throws Exception {
        String guide = asset(RuntimeEnvironment.getApplication(), "remote-guide.json");
        JSONArray topics = new JSONArray(guide);
        for (int i = 0; i < topics.length(); i++) {
            String id = topics.getJSONObject(i).getString("id");
            assertFalse(id, java.util.Arrays.asList("edenInstall", "eden", "classic").contains(id));
        }
    }

    private static View exact(View root, String label) {
        ArrayList<View> found = new ArrayList<>();
        root.findViewsWithText(found, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        for (View view : found) {
            if (label.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())
                    || (view instanceof TextView && label.contentEquals(((TextView)view).getText()))) return view;
        }
        return null;
    }

    private static String decodeQr(View body, String description) throws Exception {
        ImageView image = (ImageView) exact(body, description);
        assertNotNull(description, image);
        Bitmap bitmap = ((BitmapDrawable) image.getDrawable()).getBitmap();
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        RGBLuminanceSource source = new RGBLuminanceSource(width, height, pixels);
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
    }

    @Test public void ordinarySupportLinksShowOfficialQrAndRestoreFocusAfterRecreation() throws Exception {
        String project = "https://cnb.cool/madebykovo/yueban-anzhuo";
        String[][] links = {
                {"项目主页", "project", project},
                {"分享软件", "share", project + "/-/releases"},
                {"反馈建议", "feedback", project + "/-/issues"}
        };
        try (ActivityController<SupportActivity> controller = Robolectric.buildActivity(SupportActivity.class).setup()) {
            JSONObject config = new JSONObject(asset(controller.get(), "support/config.json"));
            assertEquals("", config.getString("github"));
            for (String[] link : links) {
                String name = link[0];
                assertEquals(link[2], config.getString(link[1]));
                SupportActivity screen = controller.get();
                View entry = exact(screen.getWindow().getDecorView(), name);
                assertNotNull(entry);
                assertTrue(entry.performClick());
                assertNull(shadowOf(screen).getNextStartedActivity());
                controller.recreate();
                screen = controller.get();
                shadowOf(Looper.getMainLooper()).idle();
                Dialog modal = ShadowDialog.getLatestDialog();
                assertTrue(modal.isShowing());
                View body = modal.getWindow().getDecorView();
                assertNull(exact(body, "悦伴渠道地址待确认"));
                assertEquals(link[2], decodeQr(body, name + "二维码"));
                assertNull(shadowOf(screen).getNextStartedActivity());
                View open = exact(body, "打开项目主页");
                if ("project".equals(link[1])) {
                    assertNotNull(open);
                    assertTrue(open.performClick());
                    Intent browser = shadowOf(screen).getNextStartedActivity();
                    assertNotNull(browser);
                    assertEquals(Intent.ACTION_VIEW, browser.getAction());
                    assertEquals(project, browser.getDataString());
                } else {
                    assertNull(open);
                }
                modal.onBackPressed();
                shadowOf(Looper.getMainLooper()).idle();
                assertTrue(exact(screen.getWindow().getDecorView(), name).isFocused());
            }
            View wechat = exact(controller.get().getWindow().getDecorView(), "微信赞赏");
            if (config.getString("wechat").isEmpty()) {
                assertNull(wechat);
            } else {
                assertEquals("wechat.png", config.getString("wechat"));
                assertNotNull(wechat);
            }
        }
    }

    private void checkSupportCode(boolean television) throws Exception {
        try (ActivityController<SupportActivity> controller = Robolectric.buildActivity(SupportActivity.class).setup()) {
            SupportActivity screen = controller.get();
            View root = screen.getWindow().getDecorView();
            View row = exact(root, "微信赞赏");
            String file = new JSONObject(asset(screen, "support/config.json")).getString("wechat");
            if (file.isEmpty()) {
                assertNull(row);
                return;
            }
            assertEquals("wechat.png", file);
            assertNotNull(row);
            assertTrue(row.performClick());
            assertNull(shadowOf(screen).getNextStartedActivity());
            controller.recreate();
            screen = controller.get();
            shadowOf(Looper.getMainLooper()).idle();
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            View body = dialog.getWindow().getDecorView();
            ImageView image = (ImageView) exact(body, "微信赞赏码");
            assertNotNull(image);
            Bitmap actual = ((BitmapDrawable) image.getDrawable()).getBitmap();
            try (InputStream in = screen.getAssets().open("support/" + file)) {
                Bitmap expected = android.graphics.BitmapFactory.decodeStream(in);
                assertNotNull(expected);
                assertTrue(expected.sameAs(actual));
            }
            assertNotNull(exact(body, "赞赏金额在微信内选择"));
            assertEquals(!television, exact(body, "保存赞赏码") != null);
            assertNull(shadowOf(screen).getNextStartedActivity());
            dialog.onBackPressed();
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing());
            assertTrue(exact(screen.getWindow().getDecorView(), "微信赞赏").isFocused());
        }
    }

    @Test @Config(qualifiers = "w1920dp-h1080dp-land-television-notouch")
    public void supportCodeTelevision() throws Exception { checkSupportCode(true); }

    @Test @Config(qualifiers = "w412dp-h915dp-port-finger")
    public void supportCodeTouch() throws Exception { checkSupportCode(false); }
}
