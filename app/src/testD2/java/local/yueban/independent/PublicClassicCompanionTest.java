package local.yueban.independent;

import android.app.Activity;
import android.app.Application;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.LinearLayout;
import java.io.InputStream;
import java.net.Inet4Address;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = {PublicClassicCompanionTest.DownloadObserver.class,
        PublicClassicCompanionTest.SocketlessServer.class})
public class PublicClassicCompanionTest {
    private Application app;
    private DownloadManager downloads;

    // Observe calls before the direct downloader could create a thread or contact a server.
    @Implements(value = ClassicCompanionDownload.class, isInAndroidSdk = false)
    public static class DownloadObserver {
        static int starts;
        @Implementation protected static void start(Context context, Uri source) { starts++; }
    }

    // Only the guide action and its paired-session dispatch are under test here.
    @Implements(value = PhoneSetupServer.class, isInAndroidSdk = false)
    public static class SocketlessServer {
        @org.robolectric.annotation.RealObject PhoneSetupServer real;
        @Implementation protected void __constructor__(Context context, Inet4Address address,
                boolean wallpaper, PhoneRemoteHost remote) {
            // Exercise real active() semantics without opening a socket.
            ReflectionHelpers.setField(real, "remote", remote);
            ReflectionHelpers.setField(real, "origin", "http://192.0.2.1:" + PhoneRemoteHost.PORT);
        }
    }

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        downloads = app.getSystemService(DownloadManager.class);
        DownloadObserver.starts = 0;
        ClassicCompanionDownload.running = true;
        try {
            ClassicCompanionDownload.start(app, Uri.EMPTY);
            assertEquals("direct downloader observer is active", 1, DownloadObserver.starts);
        } finally {
            ClassicCompanionDownload.running = false;
            DownloadObserver.starts = 0;
        }
    }

    private void assertUnavailable() {
        Intent old = new Intent().setComponent(new android.content.ComponentName(app,
                "local.yueban.independent.GameComponentDownloadActivity")).putExtra("classic_companion", true);
        assertNull(app.getPackageManager().resolveActivity(old, 0));
        assertNull(shadowOf(app).getNextStartedActivity());
        assertEquals(0, DownloadObserver.starts);
    }

    @Test public void emptyShelfOffersOnlyConfigurationWithoutQueueing() {
        try (ActivityController<Activity> shelf = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = shelf.get();
            LinearLayout body = new LinearLayout(activity);
            activity.setContentView(body);
            java.util.List<java.util.List<View>> rows = new ArrayList<>();
            new ClassicGamesSection(activity).render(body, rows, View::setTag, () -> {});
            assertEquals(1, rows.size());
            assertEquals("classic:add-configuration", rows.get(0).get(0).getTag());
            assertNull(shadowOf(activity).getNextStartedActivity());
            assertEquals(0, shadowOf(downloads).getRequestCount());
        }
    }

    @Test public void cachedApkOldQueueAndPermissionReturnSurviveRecreationWithoutInstall() throws Exception {
        Path cached = ClassicCompanionDownload.apk(app).toPath();
        Files.createDirectories(cached.getParent());
        byte[] apkBytes = {80, 75, 3, 4};
        Files.write(cached, apkBytes);
        Path partial = cached.resolveSibling("download.part");
        byte[] partialBytes = {41, 42, 43};
        Files.write(partial, partialBytes);
        Path oldDownload = app.getExternalFilesDir("Download").toPath().resolve("classic_companion_10.apk");
        Files.write(oldDownload, apkBytes);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse("https://example.invalid/fixture.apk"))
                .setDestinationUri(Uri.fromFile(oldDownload.toFile()));
        long previous = downloads.enqueue(request);
        SharedPreferences records = app.getSharedPreferences("component_downloads", 0);
        records.edit().putLong("classic_companion_10", previous).putLong("eden_standard_021", 123).commit();
        Map<String, ?> before = records.getAll();
        SharedPreferences games = app.getSharedPreferences("classic_games", 0);
        games.edit().putBoolean("fav:fixture", true).putLong("played:fixture", 888).commit();
        Map<String, ?> libraryBefore = games.getAll();
        // This fixture models an existing installation returning from a permission screen.
        // A clean launch intentionally opens the welcome pairing activity.
        assertTrue(app.getSharedPreferences("welcome", 0).edit().putBoolean("pending", false).commit());
        Bundle returned = new Bundle();
        returned.putBoolean("permission", true); // C saved this while unknown-sources permission was pending.
        shadowOf(app.getPackageManager()).setCanRequestPackageInstalls(true);
        assertTrue(app.getPackageManager().canRequestPackageInstalls());
        assertUnavailable();
        shadowOf(request).setStatus(DownloadManager.STATUS_SUCCESSFUL);
        try (ActivityController<HomeActivity> notice = Robolectric.buildActivity(HomeActivity.class).setup(returned)) {
            assertUnavailable();
            notice.recreate();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            assertUnavailable();
            assertEquals(1, shadowOf(downloads).getRequestCount());
            assertNotNull(shadowOf(downloads).getRequest(previous));
            assertEquals(before, records.getAll());
            assertEquals(libraryBefore, games.getAll());
            assertArrayEquals(apkBytes, Files.readAllBytes(cached));
            assertArrayEquals(apkBytes, Files.readAllBytes(oldDownload));
            assertArrayEquals(partialBytes, Files.readAllBytes(partial));
        }
    }

    @Test public void previousTransferFailureDoesNotExposeRetry() {
        ClassicCompanionDownload.error = "previous transfer failed";
        try {
            assertUnavailable();
            assertEquals(0, shadowOf(downloads).getRequestCount());
        } finally {
            ClassicCompanionDownload.error = null;
        }
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-mdpi")
    public void installedCompanionKeepsCatalogFavoriteAndLaunchContract() throws Exception {
        String pkg = ClassicGamesSection.PLAYER;
        android.content.pm.ApplicationInfo application = new android.content.pm.ApplicationInfo();
        application.packageName = pkg;
        application.enabled = true;
        android.content.pm.ActivityInfo entry = new android.content.pm.ActivityInfo();
        entry.packageName = pkg;
        entry.name = "local.flipbox.chinesegames.Library";
        entry.applicationInfo = application;
        entry.enabled = true;
        entry.exported = true;
        PackageInfo companion = new PackageInfo();
        companion.packageName = pkg;
        companion.applicationInfo = application;
        companion.activities = new android.content.pm.ActivityInfo[]{entry};
        shadowOf(app.getPackageManager()).installPackage(companion);
        try (ActivityController<Activity> shelf = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = shelf.get();
            LinearLayout body = new LinearLayout(activity);
            activity.setContentView(body);
            String gameId = "catalog-fixture";
            SharedPreferences data = app.getSharedPreferences("classic_games", 0);
            data.edit().putBoolean("fav:" + gameId, true).putLong("played:" + gameId, 123)
                    .putInt("launches:" + gameId, 3).putLong("played:other", 456).commit();
            ClassicGamesSection section = new ClassicGamesSection(activity);
            section.loadCatalog(app.getAssets(), new JSONArray().put(new JSONObject()
                    .put("image", gameId).put("title", "测试游戏").put("platform", "FC")));
            section.render(body, new ArrayList<>(), View::setTag, () -> {});
            assertNull(body.findViewWithTag("classic:download"));
            GridView grid = body.findViewWithTag("classic:grid");
            assertEquals(1, grid.getCount());
            assertTrue(grid.performItemClick(null, 0, 0));
            Intent play = shadowOf(activity).getNextStartedActivity();
            if (!NavigationPreferences.CLASSIC_GAMES_ENABLED) {
                assertTrue(NavigationPreferences.hiddenCompanion(pkg));
                assertNull(play);
                assertTrue(data.getBoolean("fav:" + gameId, false));
                assertEquals(3, data.getInt("launches:" + gameId, 0));
                assertEquals(123L, data.getLong("played:" + gameId, 0));
                assertEquals(456L, data.getLong("played:other", 0));
                assertEquals(0, DownloadObserver.starts);
                return;
            }
            assertEquals("local.flipbox.PLAY_CLASSIC", play.getAction());
            assertEquals(ClassicGamesSection.PLAYER, play.getComponent().getPackageName());
            assertEquals("local.flipbox.chinesegames.Library", play.getComponent().getClassName());
            assertEquals(gameId, play.getStringExtra("game"));
            assertTrue(data.getBoolean("fav:" + gameId, false));
            assertEquals(4, data.getInt("launches:" + gameId, 0));
            assertTrue(data.getLong("played:" + gameId, 0) > 123);
            assertEquals(456L, data.getLong("played:other", 0));
        }
    }
}
