package local.yueban.independent;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class PackageIsolationTest {
    final Context app = RuntimeEnvironment.getApplication();

    @Test public void manifestAndCodeAgreeOnProviderOwnership() throws Exception {
        String id = BuildConfig.COEXIST_TEST ? "local.yueban.android.test" : "local.yueban.android";
        assertEquals(id, app.getPackageName());
        assertEquals(id + ".home", HomeProvider.ROOT.getAuthority());
        PackageInfo info = app.getPackageManager().getPackageInfo(id, PackageManager.GET_PROVIDERS);
        Set<String> providers = new HashSet<>();
        for (ProviderInfo provider : info.providers) {
            assertEquals(id, provider.packageName);
            assertTrue(providers.add(provider.authority));
            if((id+".stream.poster").equals(provider.authority)){
                assertFalse(provider.exported);
                assertEquals(com.limelight.PosterContentProvider.AUTHORITY,provider.authority);
                assertEquals(com.limelight.PosterContentProvider.class.getName(),provider.name);
            }
            if((id+".advanced.apk").equals(provider.authority)){
                assertFalse(provider.exported);
                assertTrue(provider.grantUriPermissions);
                assertEquals(AdvancedApkProvider.class.getName(),provider.name);
            }
        }
        assertTrue(providers.contains(id + ".home"));
        if(BuildConfig.COEXIST_TEST)assertFalse(providers.contains(id + ".advanced.apk"));
        else assertEquals(new HashSet<>(Arrays.asList(id+".advanced.apk",id+".home",id+".shizuku",id+".stream.poster")),providers);
        assertFalse(providers.contains(id + ".mirror"));
        for (String authority : providers) assertTrue(authority.startsWith(id + "."));
    }

    @Test public void installedVersionAndPrivateIdentityMatchDistribution() throws Exception {
        PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
        assertEquals(BuildConfig.COEXIST_TEST ? 306 : 203, info.getLongVersionCode());
        assertEquals(BuildConfig.VERSION_CODE,info.getLongVersionCode());
        assertEquals(BuildConfig.COEXIST_TEST ? "0.58.10-phone.71" : "1.0.5-cover.33", info.versionName);
        assertEquals(BuildConfig.VERSION_NAME,info.versionName);
        assertFalse((info.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0);
        assertNull(info.sharedUserId);
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
    }

    @Test public void standardShellAssetTargetsOnlyItsInstalledPackage() throws Exception {
        assertFalse(Arrays.asList(app.getAssets().list("")).contains("phone-hdmi-mirror.sh"));
        PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_PERMISSIONS);
        assertTrue(Arrays.asList(info.requestedPermissions).contains("moe.shizuku.manager.permission.API_V23"));
        for (String permission : Arrays.asList("android.permission.READ_PHONE_STATE",
                "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE",
                "android.permission.WRITE_SETTINGS", "android.permission.SYSTEM_ALERT_WINDOW")) {
            assertFalse(Arrays.asList(info.requestedPermissions).contains(permission));
        }
    }

    @Test public void servicesAndHomeUseInstalledIdentityAndSharedClasses() throws Exception {
        PackageManager pm = app.getPackageManager();
        for (Class<?> service : Arrays.asList(PhoneRemoteAccessibility.class, PhoneRemoteService.class)) {
            ComponentName name = new ComponentName(app, service);
            assertEquals(app.getPackageName(), pm.getServiceInfo(name, 0).packageName);
            assertEquals(service.getName(), name.getClassName());
        }
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(app.getPackageName());
        assertEquals(HomeActivity.class.getName(), pm.resolveActivity(home, 0).activityInfo.name);
    }

    @Test public void networkAndShellHelpersAreScopedToDistribution() throws Exception {
        assertEquals(BuildConfig.COEXIST_TEST ? 37963 : 37964, PhoneRemoteHost.PORT);
        boolean containsHelper = Arrays.asList(app.getAssets().list("")).contains("phone-hdmi-mirror.sh");
        assertFalse(containsHelper);
        app.getSharedPreferences("hdmi_mirror", 0).edit().putBoolean("recover_helpers", true).commit();
        assertThrows(ClassNotFoundException.class, () -> Class.forName("local.yueban.independent.PhoneHelperRecovery"));
    }

    @Test public void appLaunchAndRemoteControlsProtectBaselineInCoexistVariant() {
        assertFalse(NativeAppLaunch.allowedPackage(app.getPackageName()));
        assertEquals(BuildConfig.COEXIST_TEST, AppCatalog.protectedBaseline("local.yueban.phone"));
        assertFalse(AppCatalog.protectedBaseline("com.android.settings"));
        assertTrue(NativeAppLaunch.allowedPackage("com.android.settings"));
    }
}
