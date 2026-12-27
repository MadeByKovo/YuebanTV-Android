package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.view.View;
import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.util.ArrayList;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = PublicClassicCompanionTest.SocketlessServer.class)
public class PublicManagerAcquisitionTest {
    private static final OfflineComponents.Entry[] MANAGERS = {
            OfflineComponents.SHIZUKU_STANDARD, OfflineComponents.SHIZUKU_731B
    };
    private Application app;
    private PhoneRemoteHost host;
    private PhoneSetupServer server;
    private String auth;

    @Before public void setUp() throws Exception {
        assertTrue(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS);
        app = RuntimeEnvironment.getApplication();
        host = new PhoneRemoteHost(app);
        server = new PhoneSetupServer(app, null, false, host);
        ReflectionHelpers.setField(host, "server", server);
        ReflectionHelpers.setField(host, "visiblePairingScreens", 1);
        String invite = Uri.parse(host.invitation()).getFragment();
        auth = "Bearer " + host.handle(server, "pair", "Bearer " + invite, new JSONObject()).getString("token");
    }

    private JSONObject request(String operation) throws Exception {
        return host.handle(server, operation, auth, new JSONObject());
    }

    private void installManagerFixture() {
        PackageInfo info = new PackageInfo();
        info.packageName = OfflineComponents.MANAGER_PACKAGE;
        shadowOf(app.getPackageManager()).installPackage(info);
    }

    @Test public void pairedLegacyInstallActionCannotPrepareManagerOrOpenUnknownSources() throws Exception {
        for (boolean granted : new boolean[]{false, true}) {
            shadowOf(app.getPackageManager()).setCanRequestPackageInstalls(granted);
            JSONObject state = request("shizukuState");
            assertFalse(state.getBoolean("canInstall"));
            assertFalse(state.getBoolean("installed"));
            assertFalse(request("guideState").getBoolean("canInstall"));
            PhoneSetupConfig.InputError blocked = assertThrows(PhoneSetupConfig.InputError.class,
                    () -> request("installShizuku"));
            assertEquals(OfflineComponents.MANAGER_GUIDANCE, blocked.getMessage());
            assertNull(shadowOf(app).getNextStartedActivity());
            assertFalse(new File(app.getFilesDir(), "advanced-components").exists());
        }
    }

    @Test public void recheckDistinguishesInstalledManagerFromRunningServiceAndPreservesActivation() throws Exception {
        assertFalse(request("shizukuState").getBoolean("installed"));
        installManagerFixture();
        JSONObject state = request("shizukuState");
        assertTrue(state.getBoolean("installed"));
        assertFalse(state.getBoolean("running"));
        assertFalse(state.getBoolean("ready"));
        assertEquals("已完成", request("guideState").getJSONObject("tasks").getString("shizuku"));
        assertThrows(PhoneSetupConfig.InputError.class, () -> request("installShizuku"));
        assertNull(shadowOf(app).getNextStartedActivity());
        // 151: legacy controllers may inspect the service, never request activation.
        PhoneSetupConfig.InputError denied = assertThrows(PhoneSetupConfig.InputError.class,
                () -> request("activateDisplayHelper"));
        assertEquals("请在主机上启动 Shizuku 服务并授权悦伴", denied.getMessage());
        assertNull(shadowOf(app).getNextStartedActivity());
        assertFalse(request("shizukuState").getBoolean("ready"));
    }

    @Test public void hostActivationWithMissingManagerExplainsSelfInstallation() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            DisplayHelper.activate(controller.get());
            // Host activation now opens wireless pairing. Legacy install guidance is checked above.
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(dialog);
            try {
                assertTrue(dialog.isShowing());
                assertEquals("无线调试配对", shadowOf(dialog).getTitle().toString());
                assertEquals("配对", dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
                assertEquals("打开设置", dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
                assertNull(shadowOf(controller.get()).getNextStartedActivity());

                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                assertEquals("请检查端口和六位配对码", ShadowToast.getTextOfLatestToast());
                assertTrue(dialog.isShowing());
                assertNull(shadowOf(controller.get()).getNextStartedActivity());

                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
                Intent settings = shadowOf(controller.get()).getNextStartedActivity();
                assertNotNull(settings);
                assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, settings.getAction());
                assertNull(shadowOf(controller.get()).getNextStartedActivity());
                assertFalse(new File(app.getFilesDir(), "advanced-components").exists());
            } finally {
                dialog.dismiss();
            }
        }
    }

    private View recheck(Activity activity) {
        ArrayList<View> matches = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches, "重新检测", View.FIND_VIEWS_WITH_TEXT);
        for (View match : matches) if (match instanceof android.widget.Button) return match;
        throw new AssertionError("缺少可点击的重新检测入口");
    }

    @Test public void legacyPermissionAndInstallWaitsOnlyRecheckOnResumeAndProcessRestore() {
        shadowOf(app.getPackageManager()).setCanRequestPackageInstalls(true);
        for (String wait : new String[]{"permission", OfflineComponents.MANAGER_PACKAGE}) {
            Bundle old = new Bundle();
            old.putString("waiting", wait);
            old.putBoolean("stopped", true);
            old.putString("notice", "继续安装");
            try (ActivityController<OfflineComponentsActivity> controller =
                         Robolectric.buildActivity(OfflineComponentsActivity.class).setup(old)) {
                controller.recreate();
                assertTrue(recheck(controller.get()).performClick());
                assertNull(shadowOf(controller.get()).getNextStartedActivity());
                controller.pause().resume();
                assertNull(shadowOf(controller.get()).getNextStartedActivityForResult());
                assertFalse(controller.get().isFinishing());
            }
        }
        try (ActivityController<OfflineComponentsActivity> controller =
                     Robolectric.buildActivity(OfflineComponentsActivity.class).setup()) {
            installManagerFixture();
            assertTrue(recheck(controller.get()).performClick());
            assertTrue(controller.get().isFinishing());
            assertEquals(Activity.RESULT_OK, shadowOf(controller.get()).getResultCode());
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
        }
    }

    @Test public void neitherManagerCanBePreparedDownloadedOrInstalledFromOldCache() throws Exception {
        byte[] marker = {12, 64, 17};
        for (OfflineComponents.Entry manager : MANAGERS) {
            File old = new File(AdvancedComponentInstaller.directory(app), manager.release.sha256 + ".apk");
            Files.write(old.toPath(), marker);
            assertEquals(OfflineComponents.MANAGER_GUIDANCE, assertThrows(SecurityException.class,
                    () -> OfflineComponents.prepare(app, manager)).getMessage());
            assertEquals(OfflineComponents.MANAGER_GUIDANCE, assertThrows(SecurityException.class,
                    () -> AdvancedComponentInstaller.download(app, manager.release)).getMessage());
            assertEquals(OfflineComponents.MANAGER_GUIDANCE, assertThrows(SecurityException.class,
                    () -> AdvancedComponentInstaller.installIntent(app, manager.release, old)).getMessage());
            assertArrayEquals(marker, Files.readAllBytes(old.toPath()));
        }
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void verifiedProviderRefusesOldManagerGrantsAndContinuesServingSelfUpdates() throws Exception {
        String authority = app.getPackageName() + ".advanced.apk";
        ProviderInfo info = new ProviderInfo();
        info.authority = authority;
        AdvancedApkProvider provider = new AdvancedApkProvider();
        provider.attachInfo(app, info);
        byte[] marker = {56, 14, 3};
        for (OfflineComponents.Entry manager : MANAGERS) {
            String name = manager.release.sha256 + ".apk";
            File old = new File(AdvancedComponentInstaller.directory(app), name);
            Files.write(old.toPath(), marker);
            Uri uri = Uri.parse("content://" + authority + "/verified/" + name);
            assertThrows(FileNotFoundException.class, () -> provider.openFile(uri, "r"));
            assertThrows(IllegalArgumentException.class, () -> provider.query(uri, null, null, null, null));
            assertThrows(IllegalArgumentException.class, () -> provider.getType(uri));
            assertArrayEquals(marker, Files.readAllBytes(old.toPath()));
        }
        String updateName = "3aad03c83c1a7988eff9e47ffcf9e39679c12904cf3719ca1e97406d139195d9.apk";
        File update = new File(UpdateCenter.directory(app), updateName);
        Files.createDirectories(update.getParentFile().toPath());
        Files.write(update.toPath(), marker);
        Uri updateUri = Uri.parse("content://" + authority + "/update/" + updateName);
        assertEquals("application/vnd.android.package-archive", provider.getType(updateUri));
        try (ParcelFileDescriptor.AutoCloseInputStream read = new ParcelFileDescriptor.AutoCloseInputStream(provider.openFile(updateUri, "r"))) {
            for (byte value : marker) assertEquals(value, read.read());
            assertEquals(-1, read.read());
        }
    }
}
