package local.yueban.independent;

import android.app.Application;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.net.Uri;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PublicEdenAcquisitionTest {
    @Test public void installationAndSetupActivitiesAreAbsentFromRelease() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        for (String name : new String[]{"GameComponentDownloadActivity", "EdenSetupActivity"}) {
            ComponentName component = new ComponentName(app, "local.yueban.independent." + name);
            assertThrows(PackageManager.NameNotFoundException.class,
                    () -> app.getPackageManager().getActivityInfo(component, 0));
        }
    }

    @Test @Config(shadows = PublicClassicCompanionTest.SocketlessServer.class)
    public void retiredPairedRemoteTargetsCannotOpenActivities() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        PhoneRemoteHost host = new PhoneRemoteHost(app);
        PhoneSetupServer server = new PhoneSetupServer(app, null, false, host);
        ReflectionHelpers.setField(host, "server", server);
        ReflectionHelpers.setField(host, "visiblePairingScreens", 1);
        String invite = Uri.parse(host.invitation()).getFragment();
        String token = host.handle(server, "pair", "Bearer " + invite, new JSONObject()).getString("token");
        for (String target : new String[]{"edenInstall", "eden", "classic"}) {
            try {
                host.handle(server, "guideOpen", "Bearer " + token, new JSONObject().put("target", target));
            } catch (PhoneSetupConfig.InputError expected) {
                // Older remote clients may submit retired targets.
            }
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
}
