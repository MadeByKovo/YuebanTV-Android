package local.yueban.independent;

import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.os.UserManager;
import java.io.File;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class SharedHdmiRecoveryTest {
    private Context app;
    private JobScheduler scheduler;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        scheduler = app.getSystemService(JobScheduler.class);
        Shadows.shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(true);
    }

    @Test public void replacementRestoresExistingIdentityWithoutRequiringManualEnable() throws Exception {
        setHome(app.getPackageName());
        saveIdentityMarker();
        deliver(Intent.ACTION_MY_PACKAGE_REPLACED);
        assertEquals(3, scheduler.getAllPendingJobs().size());
        assertFalse(app.getSharedPreferences("shared_hdmi_pairing", 0).contains("enabled"));
        deliver(Intent.ACTION_BOOT_COMPLETED);
        assertEquals(3, scheduler.getAllPendingJobs().size());
    }

    @Test public void bootSchedulesWithAnExistingIdentityAfterUnlock() throws Exception {
        setHome(app.getPackageName());
        saveIdentityMarker();
        Shadows.shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(false);
        deliver(Intent.ACTION_BOOT_COMPLETED);
        assertTrue(scheduler.getAllPendingJobs().isEmpty());
        Shadows.shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(true);
        deliver(Intent.ACTION_BOOT_COMPLETED);
        assertEquals(3, scheduler.getAllPendingJobs().size());
    }

    @Test public void bootDoesNotCreateAKeyAndRc4DoesNotInheritOrdinaryRecovery() throws Exception {
        setHome(app.getPackageName());
        deliver(Intent.ACTION_BOOT_COMPLETED);
        assertTrue(scheduler.getAllPendingJobs().isEmpty());
        assertFalse(identityFile().exists());
        saveIdentityMarker();
        setHome("local.yueban.android.templaterc4");
        deliver(Intent.ACTION_MY_PACKAGE_REPLACED);
        assertTrue(scheduler.getAllPendingJobs().isEmpty());
    }

    private void deliver(String action) {
        new SharedHdmiRecovery.Receiver().onReceive(app, new Intent(action));
    }

    private void setHome(String packageName) {
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = packageName;
        info.activityInfo.name = HomeActivity.class.getName();
        info.isDefault = true;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        Shadows.shadowOf(app.getPackageManager()).setResolveInfosForIntent(home, List.of(info));
    }

    private File identityFile() {
        return new File(app.getNoBackupFilesDir(), "wireless-control/identity-v1.enc");
    }

    private void saveIdentityMarker() throws Exception {
        File identity = identityFile();
        assertTrue(identity.getParentFile().mkdirs());
        assertTrue(identity.createNewFile());
    }
}
