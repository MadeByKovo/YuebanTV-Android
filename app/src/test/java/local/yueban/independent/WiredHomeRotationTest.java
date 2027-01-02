package local.yueban.independent;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.view.Display;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WiredHomeRotationTest {
    @Test public void enabledV2KeepsTheOpenPhoneMirroringAfterLeavingHome() {
        assertTrue(MirrorSettings.innerMirror(0, true, false, false));
        assertFalse(MirrorSettings.innerMirror(0, false, false, false));
        assertFalse(MirrorSettings.innerMirror(0, false, true, false));
        assertFalse(MirrorSettings.innerMirror(0, true, true, false));
    }

    @Test public void concurrentRemoteNeedsALiveMainDisplayAndNeverBorrowsTheCoverLock() {
        assertTrue(MirrorSettings.innerMirror(0, true, true, true));
        assertFalse(MirrorSettings.innerMirror(0, false, true, true));
        assertFalse(MirrorSettings.innerMirror(CoverExtension.COVER, true, true, true));
        assertFalse(MirrorSettings.innerMirror(138, true, true, true));
    }

    @Test public void flipUnplugCanRestoreTheCanvasWithoutAnEnabledExtension() {
        Context app=RuntimeEnvironment.getApplication();
        assertFalse(CoverExtension.enabled(app));
        String receipt=WirelessAdbClient.canvasRecord("null","1080x2640","reset","1080x1920");
        assertEquals("reset",WirelessAdbClient.unplugTarget(receipt,
                "Physical size: 1080x2640\nOverride size: 1080x1920"));
    }

    @Test public void canvasTrackingLeavesOrdinaryPhonesAndWirelessOutputsAlone() {
        Context app=RuntimeEnvironment.getApplication();
        int wifi=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w720dp-h480dp-land-mdpi",3);
        Display screen=app.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(wifi);
        org.robolectric.Shadows.shadowOf(screen).setState(Display.STATE_ON);
        org.robolectric.Shadows.shadowOf(screen).setFlags(Display.FLAG_PRESENTATION);
        assertTrue(DisplayRoute.read(app).canResize(wifi));
        assertFalse(SamsungCoverHardware.canTrack(DisplayRoute.read(app),wifi));
        assertFalse(SamsungCoverHardware.pending(app));
    }

    @Test @Config(qualifiers="w360dp-h640dp-port-mdpi") @LooperMode(LooperMode.Mode.PAUSED)
    public void sameWiredRequestCanRepairOneResetAndReleaseCancelsIt() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        Display inner=app.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(0);
        org.robolectric.Shadows.shadowOf(inner).setState(Display.STATE_ON);
        assertFalse(HomeRotation.matches(inner,1));
        HomeRotation wired=new HomeRotation(app,true);
        java.lang.reflect.Field pending=HomeRotation.class.getDeclaredField("pending");
        java.lang.reflect.Field corrected=HomeRotation.class.getDeclaredField("corrected");
        pending.setAccessible(true);
        corrected.setAccessible(true);
        wired.update(inner,1);
        wired.recheckInner(inner,1);
        assertFalse(corrected.getBoolean(wired));
        // Simulate completion without executing a real display command.
        pending.setInt(wired,-1);
        wired.update(inner,1);
        wired.recheckInner(inner,1);
        assertTrue(corrected.getBoolean(wired));
        assertTrue(pending.getInt(wired)>=0);
        pending.setInt(wired,-1);
        wired.recheckInner(inner,1);
        assertEquals(-1,pending.getInt(wired));
        wired.release();
        wired.recheckInner(inner,1);
        assertFalse(corrected.getBoolean(wired));
        assertEquals(-1,pending.getInt(wired));
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void manualRotationBlocksBothDesktops() {
        Context app = RuntimeEnvironment.getApplication();
        HomeStore preferences = new HomeStore(app);
        AppleTvStyle.select(app, true);
        assertFalse(WiredHomeRotation.landscapeSelected(app));
        preferences.homeOrientation(1);
        assertTrue(WiredHomeRotation.landscapeSelected(app));
        app.getSharedPreferences("manual_rotation", 0).edit().putBoolean("enabled", true).commit();
        assertFalse(WiredHomeRotation.landscapeSelected(app));
        preferences.homeOrientation(1);
        AppleTvStyle.select(app, false);
        assertTrue(WiredHomeRotation.landscapeSelected(app));
    }

    @Test public void rc4AndOtherActivitiesDoNotOwnTheOrdinaryHomeLock() {
        Context app = RuntimeEnvironment.getApplication();
        ResolveInfo home = new ResolveInfo();
        home.activityInfo = new ActivityInfo();
        home.activityInfo.name = HomeActivity.class.getName();
        home.activityInfo.packageName = "local.yueban.android.templaterc4";
        assertFalse(WiredHomeRotation.ownsDefaultHome(app, home));
        home.activityInfo.packageName = app.getPackageName();
        assertTrue(WiredHomeRotation.ownsDefaultHome(app, home));
        home.activityInfo.name = SplitHomeActivity.class.getName();
        assertFalse(WiredHomeRotation.ownsDefaultHome(app, home));
        assertFalse(WiredHomeRotation.ownsDefaultHome(app, null));
    }

    @Test public void anExternalPresentationDoesNotUseThePrimaryScreenLock() {
        Context app = RuntimeEnvironment.getApplication();
        android.hardware.display.DisplayManager displays =
                app.getSystemService(android.hardware.display.DisplayManager.class);
        int id = org.robolectric.shadows.ShadowDisplayManager.addDisplay("w960dp-h540dp");
        try {
            Display presentation = displays.getDisplay(id);
            assertNotEquals(Display.DEFAULT_DISPLAY, presentation.getDisplayId());
            WiredHomeRotation watcher = WiredHomeRotation.install(app);
            assertNotNull(watcher);
            assertFalse(watcher.holds(presentation));
        } finally {
            org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);
        }
    }
}
