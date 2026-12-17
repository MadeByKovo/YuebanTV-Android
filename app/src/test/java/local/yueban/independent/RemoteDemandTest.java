package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class RemoteDemandTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final ConnectivityManager connectivity = context.getSystemService(ConnectivityManager.class);
    private final SharedPreferences pairing = context.getSharedPreferences("phone_remote_pairing", 0);

    private int callbacks() {
        return shadowOf(connectivity).getNetworkCallbacks().size();
    }

    @Test public void invitationOnlyListensWhilePairingScreenIsVisible() {
        int before = callbacks();
        PhoneRemoteHost host = new PhoneRemoteHost(context);
        host.serviceActive(true);
        assertEquals(before, callbacks());
        host.openPairingScreen();
        assertEquals(before + 1, callbacks());
        host.closePairingScreen();
        assertEquals(before, callbacks());
        assertNull(host.invitation());
    }

    @Test public void existingPairCanPauseResumeAndRevokeWithoutLeakingCallbacks() {
        pairing.edit().putString("controller", "existing").commit();
        assertTrue(PhoneRemoteHost.pairedSessionEnabled(context));
        int before = callbacks();
        PhoneRemoteHost host = new PhoneRemoteHost(context);
        host.serviceActive(true);
        host.openPairingScreen();
        assertEquals(before + 1, callbacks());
        host.setEnabled(false);
        assertEquals(before, callbacks());
        assertFalse(PhoneRemoteHost.pairedSessionEnabled(context));
        assertTrue(host.paired());
        host.closePairingScreen();

        PhoneRemoteHost restored = new PhoneRemoteHost(context);
        restored.openPairingScreen();
        assertEquals(before, callbacks());
        restored.setEnabled(true);
        restored.serviceActive(true);
        restored.closePairingScreen();
        assertEquals(before + 1, callbacks());
        restored.revoke();
        assertFalse(restored.paired());
        assertEquals(before, callbacks());
    }
}
