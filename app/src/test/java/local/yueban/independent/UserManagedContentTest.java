package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class UserManagedContentTest {
    private static final Uri FILE = Uri.parse("content://test.files/tree/games/document/iso");
    private static final String PSP = "org.ppsspp.ppsspp";
    private static final String LEMUROID = "com.swordfish.lemuroid";
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void detectingInstalledAppsDoesNotPopulateColdCatalogs() throws Exception {
        install(PSP, "1.17.1", "org.ppsspp.ppsspp.PpssppActivity", true);
        install(EmulatorCompatibility.COMPANION, "2.0", "local.flipbox.chinesegames.Library", true);
        if(NavigationPreferences.CLASSIC_GAMES_ENABLED){
            assertEquals(2, new EmulatorCompatibility(context).installed(null).size());
        }else{
            java.util.List<EmulatorCompatibility.Installed> visible=new EmulatorCompatibility(context).installed(null);
            assertEquals(1,visible.size());
            assertEquals(PSP,visible.get(0).rule.packageName);
            assertTrue(NavigationPreferences.hiddenCompanion(EmulatorCompatibility.COMPANION));
        }
        assertTrue(new GameLibrary(context).all().isEmpty());
        assertTrue(ClassicUserCatalog.all(context).isEmpty());
        assertTrue(new LocalVideoLibrary(context).all().isEmpty());
        assertTrue(context.getContentResolver().getPersistedUriPermissions().isEmpty());

        try (org.robolectric.android.controller.ActivityController<Activity> controller =
                     Robolectric.buildActivity(Activity.class).setup()) {
            ClassicGamesSection classic = new ClassicGamesSection(controller.get());
            LinearLayout body = new LinearLayout(controller.get());
            List<List<View>> rows = new ArrayList<>();
            classic.render(body, rows, View::setTag, () -> {});
            assertEquals(1, rows.size());
            assertEquals("classic:add-configuration", rows.get(0).get(0).getTag());
            assertNull(body.findViewWithTag("classic:grid"));
        }
    }

    @Test public void installedVersionAndPublicEntryChangeDirectSupport() {
        String entry = "org.ppsspp.ppsspp.PpssppActivity";
        install(PSP, "1.14.4", entry, true);
        EmulatorCompatibility compatibility = new EmulatorCompatibility(context);
        EmulatorCompatibility.Installed old = compatibility.installed("PSP").get(0);
        assertNull(EmulatorCompatibility.direct(context.getPackageManager(), old, FILE, null));
        install(PSP, "1.17.1", entry, true);
        EmulatorCompatibility.Installed current = compatibility.installed("PSP").get(0);
        Intent direct = EmulatorCompatibility.direct(context.getPackageManager(), current, FILE, null);
        assertNotNull(direct);
        assertEquals(FILE, direct.getData());
        assertEquals(PSP, direct.getComponent().getPackageName());
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, direct.getFlags());
        assertEquals(FILE, direct.getClipData().getItemAt(0).getUri());
        assertNull(EmulatorCompatibility.direct(context.getPackageManager(), current, Uri.parse("file:///psp.iso"), null));

        install(PSP, "1.17.1", entry, false);
        assertNull(EmulatorCompatibility.direct(context.getPackageManager(), compatibility.installed("PSP").get(0), FILE, null));
        Shadows.shadowOf(context.getPackageManager()).removePackage(PSP);
        assertTrue(compatibility.installed("PSP").isEmpty());
        install(PSP, "1.16.0", entry, true);
        assertEquals("1.16.0", compatibility.installed("PSP").get(0).version);
    }

    @Test public void edenUsesTheDocumentedFileEntryAndRequiresExport() {
        String pkg = EmulatorCompatibility.EDEN;
        String component = "org.yuzu.yuzu_emu.activities.EmulationActivity";
        install(pkg, "0.2.1", component, true);
        EmulatorCompatibility compatibility = new EmulatorCompatibility(context);
        EmulatorCompatibility.Installed eden = compatibility.installed("Switch").get(0);
        Intent direct = EmulatorCompatibility.direct(context.getPackageManager(), eden, FILE, null);
        assertNotNull(direct);
        assertEquals("android.nfc.action.TECH_DISCOVERED", direct.getAction());
        assertEquals(component, direct.getComponent().getClassName());
        assertEquals(FILE, direct.getData());
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, direct.getFlags());
        install(pkg, "0.2.2", component, false);
        assertNull(EmulatorCompatibility.direct(context.getPackageManager(),
                compatibility.installed("Switch").get(0), FILE, null));
    }

    @Test public void libraryFallbackDoesNotReportGameLaunchOrGiveTheAppAFile() {
        install(LEMUROID, "1.16.2", "com.swordfish.lemuroid.MainActivity", true);
        try (org.robolectric.android.controller.ActivityController<Activity> controller =
                     Robolectric.buildActivity(Activity.class).setup()) {
            Activity host = controller.get();
            AtomicInteger submitted = new AtomicInteger();
            EmulatorCompatibility.Result result = new EmulatorCompatibility(host).launch(host, "FC", FILE, null,
                    () -> {}, submitted::incrementAndGet);
            assertEquals(EmulatorCompatibility.Result.LIBRARY, result);
            assertEquals(0, submitted.get());
            Intent launched = Shadows.shadowOf(host).getNextStartedActivity();
            assertNotNull(launched);
            assertEquals(Intent.ACTION_MAIN, launched.getAction());
            assertEquals(LEMUROID, launched.getComponent().getPackageName());
            assertNull(launched.getData());
            assertNull(launched.getClipData());
        }
    }

    @Test public void oneTreeScanUsesFolderNamesEvenWithOpaqueProviderIds() throws Exception {
        EmulatorCompatibility compatibility = new EmulatorCompatibility(context);
        List<String> platforms = new ArrayList<>();
        GameScanner.scan(id -> {
            if ("root".equals(id)) return Arrays.asList(new GameScanner.Entry("a", "PSP", true),
                    new GameScanner.Entry("b", "PS1", true), new GameScanner.Entry("sfc", "game.sfc", false));
            if ("a".equals(id) || "b".equals(id))
                return Collections.singletonList(new GameScanner.Entry(id + "21", "game.chd", false));
            return Collections.emptyList();
        }, "root", entry -> platforms.add(compatibility.platform(entry.name, entry.path)));
        assertEquals(Arrays.asList("PSP", "PS1", "SFC"), platforms);
        install(PSP, "1.17.1", "org.ppsspp.ppsspp.PpssppActivity", true);
        assertEquals("", compatibility.platform("unknown.iso", "opaque"));
        assertEquals("Switch", compatibility.platform("game.nsp", "opaque"));
        assertEquals("", compatibility.platform("sample.mp4", "opaque"));

        GameLibrary library = new GameLibrary(context);
        GameLibrary.Game psp = library.resolveFile("game.chd", FILE, new GameMetadata(new org.json.JSONObject()), "PSP");
        library.remember(psp);
        library.bind(psp, FILE);
        assertEquals(1, library.visible().size());
        assertEquals("PSP", library.visible().get(0).platform);
        assertEquals(FILE.toString(), library.uri(library.visible().get(0)));

        Uri tree = Uri.parse("content://test.files/tree/games");
        ClassicUserCatalog.save(context, tree, Collections.singletonList(ClassicUserCatalog.entry("SFC", "game.sfc", FILE)));
        assertEquals("game", ClassicUserCatalog.all(context).get(0).getString("title"));
        assertEquals(Collections.singletonList(tree), GameLocations.all(context, new GameLibrary(context)));
    }

    @Test public void importedRulesCanOnlyAddLibrariesAndCannotOverrideBuiltInRules() throws Exception {
        EmulatorCompatibility compatibility = new EmulatorCompatibility(context);
        String basic = "{\"package\":\"org.test.emulator\",\"name\":\"User app\",\"platforms\":[\"FC\"]";
        install("org.test.emulator", "1.0", "org.test.emulator.Menus", true);
        assertTrue(compatibility.installed("FC").isEmpty());
        compatibility.importRules(rules(basic + "}"));
        EmulatorCompatibility registry = new EmulatorCompatibility(context);
        assertEquals("library", registry.installed("FC").get(0).rule.launch);
        assertNull(EmulatorCompatibility.direct(context.getPackageManager(), registry.installed("FC").get(0), FILE, null));
        for (String entry : Arrays.asList(basic + ",\"intent\":\"android.intent.action.VIEW\"}",
                basic.replace("org.test.emulator", PSP) + "}",
                basic + ",\"minVersionCode\":4,\"maxVersionCode\":1}")) {
            try { registry.importRules(rules(entry)); fail("Invalid rule was imported"); }
            catch (JSONException rejected) { }
        }
        assertEquals("org.test.emulator", new EmulatorCompatibility(context).installed("FC").get(0).rule.packageName);
    }

    private static ByteArrayInputStream rules(String entry) {
        String json = "{\"schema\":1,\"emulators\":[" + entry + "]}";
        return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
    }

    private void install(String pkg, String version, String component, boolean exported) {
        PackageManager pm = context.getPackageManager();
        ShadowPackageManager shadow = Shadows.shadowOf(pm);
        shadow.removePackage(pkg);
        ApplicationInfo app = new ApplicationInfo();
        app.packageName = pkg;
        app.enabled = true;
        ActivityInfo activity = new ActivityInfo();
        activity.name = component;
        activity.packageName = pkg;
        activity.enabled = true;
        activity.exported = exported;
        activity.applicationInfo = app;
        PackageInfo info = new PackageInfo();
        info.packageName = pkg;
        info.applicationInfo = app;
        info.versionName = version;
        info.activities = new ActivityInfo[]{activity};
        shadow.installPackage(info);
        ResolveInfo launcher = new ResolveInfo();
        launcher.activityInfo = activity;
        shadow.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg), launcher);
    }
}
