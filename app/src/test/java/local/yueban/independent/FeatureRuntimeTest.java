package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static local.yueban.independent.FeatureRuntime.Feature.*;
import static local.yueban.independent.FeatureRuntime.Mode.*;
import static local.yueban.independent.FeatureRuntime.State.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=33,application=RemoteInput.class)
public class FeatureRuntimeTest {
    private final Context app=RuntimeEnvironment.getApplication();
    private final FeatureRuntime runtime=FeatureRuntime.get(app);
    private final SharedPreferences modes=app.getSharedPreferences("feature_modes_v1",0);
    private final SharedPreferences pairing=app.getSharedPreferences("phone_remote_pairing",0);

    @Test public void inspectDoesNotStartOrMigrateAnything() {
        assertSame(runtime,FeatureRuntime.get(app));
        assertEquals(ON_DEMAND,runtime.mode(STREAM_DISCOVERY));
        assertEquals(IDLE,runtime.state(STREAM_DISCOVERY));
        assertEquals(ON_DEMAND,runtime.mode(PHONE_REMOTE));
        assertEquals(IDLE,runtime.state(PHONE_REMOTE));
        assertTrue(modes.getAll().isEmpty());
        assertTrue(pairing.getAll().isEmpty());
        assertFalse(PhoneRemoteHost.networkRequested());
    }

    @Test public void lastOwnerReleasesAndDoubleCloseIsSafe() {
        AtomicInteger stops=new AtomicInteger();
        FeatureRuntime.Use first=runtime.acquire(STREAM_DISCOVERY,stops::incrementAndGet);
        FeatureRuntime.Use second=runtime.acquire(STREAM_DISCOVERY,stops::incrementAndGet);
        first.close();first.close();
        assertFalse(first.active());
        assertTrue(second.active());
        assertEquals(1,stops.get());
        assertEquals(IN_USE,runtime.state(STREAM_DISCOVERY));
        second.close();
        assertEquals(2,stops.get());
        assertEquals(IDLE,runtime.state(STREAM_DISCOVERY));
    }

    @Test public void offPersistsWithoutRevivingOldOwners() {
        AtomicInteger stops=new AtomicInteger();
        FeatureRuntime.Use old=runtime.acquire(STREAM_DISCOVERY,stops::incrementAndGet);
        runtime.setMode(STREAM_DISCOVERY,OFF);
        runtime.setMode(STREAM_DISCOVERY,OFF);
        assertFalse(old.active());
        assertNull(runtime.acquire(STREAM_DISCOVERY,stops::incrementAndGet));
        assertEquals(DISABLED,new FeatureRuntime(app).state(STREAM_DISCOVERY));
        runtime.setMode(STREAM_DISCOVERY,ON_DEMAND);
        assertEquals(IDLE,runtime.state(STREAM_DISCOVERY));
        FeatureRuntime.Use fresh=runtime.acquire(STREAM_DISCOVERY,stops::incrementAndGet);
        old.close();
        assertTrue(fresh.active());
        assertEquals(1,stops.get());
        fresh.close();
    }

    @Test public void oneBrokenReleaseDoesNotStrandOthers() {
        AtomicInteger cleaned=new AtomicInteger();
        AtomicReference<FeatureRuntime.Use> second=new AtomicReference<>();
        runtime.acquire(STREAM_DISCOVERY,()->{
            assertFalse(second.get().active());
            assertNull(runtime.acquire(STREAM_DISCOVERY,cleaned::incrementAndGet));
            throw new IllegalStateException("injected");
        });
        second.set(runtime.acquire(STREAM_DISCOVERY,cleaned::incrementAndGet));
        assertThrows(IllegalStateException.class,()->runtime.setMode(STREAM_DISCOVERY,OFF));
        assertEquals(1,cleaned.get());
        assertEquals(DISABLED,runtime.state(STREAM_DISCOVERY));
        second.get().close();
        assertEquals(1,cleaned.get());
    }

    @Test public void invalidConfigurationNeverOptsIntoBackground() {
        assertThrows(IllegalArgumentException.class,()->runtime.setMode(STREAM_DISCOVERY,BACKGROUND));
        assertThrows(IllegalStateException.class,()->runtime.setMode(PHONE_REMOTE,BACKGROUND));
        assertThrows(IllegalArgumentException.class,()->runtime.acquire(PHONE_REMOTE,()->{}));
        modes.edit().putString("stream.discovery","BACKGROUND").commit();
        assertEquals(OFF,runtime.mode(STREAM_DISCOVERY));
        modes.edit().putInt("stream.discovery",1).commit();
        assertEquals(OFF,runtime.mode(STREAM_DISCOVERY));
        assertFalse(PhoneRemoteHost.pairedSessionEnabled(app));
    }

    @Test public void mainThreadOwnsPolicyAndLifetime() throws Exception {
        FeatureRuntime.Use use=runtime.acquire(STREAM_DISCOVERY,()->{});
        AtomicInteger rejected=new AtomicInteger();
        Thread thread=new Thread(()->{
            try{runtime.setMode(STREAM_DISCOVERY,OFF);}catch(IllegalStateException e){rejected.incrementAndGet();}
            try{use.close();}catch(IllegalStateException e){rejected.incrementAndGet();}
        });
        thread.start();thread.join(3000);
        assertEquals(2,rejected.get());
        assertTrue(use.active());
        use.close();
    }

    @Test public void pairingRemainsAuthoritativeAcrossPauseResumeAndRevoke() {
        pairing.edit().putString("controller","existing").commit();
        assertEquals(BACKGROUND,runtime.mode(PHONE_REMOTE));
        PhoneRemoteHost host=PhoneRemoteHost.get(app);
        host.serviceActive(true);
        assertEquals(IN_USE,runtime.state(PHONE_REMOTE));
        runtime.setMode(PHONE_REMOTE,OFF);
        assertEquals(DISABLED,runtime.state(PHONE_REMOTE));
        assertFalse(PhoneRemoteHost.networkRequested());
        PhoneRemoteService.resumePairedSession(app);
        assertFalse(PhoneRemoteHost.networkRequested());
        assertEquals("existing",pairing.getString("controller",null));
        assertEquals(OFF,new FeatureRuntime(app).mode(PHONE_REMOTE));
        runtime.setMode(PHONE_REMOTE,BACKGROUND);
        assertTrue(PhoneRemoteHost.pairedSessionEnabled(app));
        assertEquals(IN_USE,runtime.state(PHONE_REMOTE));
        host.revoke();
        assertEquals(ON_DEMAND,runtime.mode(PHONE_REMOTE));
        assertEquals(IDLE,runtime.state(PHONE_REMOTE));
        assertFalse(pairing.contains("controller"));
        assertTrue(modes.getAll().isEmpty());
    }
}
