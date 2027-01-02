package local.yueban.independent;

import android.app.Activity;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercise Android discovery, the local window and the actual startActivity boundary.
 * The shadow records a submission only. It never supplies a TV foreground receipt. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class DisplayRoute297Test {
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private Display add(int type,String name) {
        int id=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",type);
        Display d=dm.getDisplay(id);
        shadowOf(d).setName(name);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setState(Display.STATE_ON);
        return d;
    }
    private void allow(boolean enabled) {
        shadowOf(app.getPackageManager()).setSystemFeature(
                PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS,enabled);
    }
    private void waitForReceipt() {
        shadowOf(Looper.getMainLooper()).idleFor(2600,TimeUnit.MILLISECONDS);
    }
    private void visible(Activity a) {
        // setup().visible() on API 28 leaves the attached window GONE despite
        // focus. Supply the same Android visibility event as RemoteHdmi270Test.
        var view=a.getWindow().getDecorView();
        Object info=org.robolectric.util.ReflectionHelpers.getField(view,"mAttachInfo");
        org.robolectric.util.ReflectionHelpers.setField(info,"mWindowVisibility",android.view.View.VISIBLE);
        view.dispatchWindowVisibilityChanged(android.view.View.VISIBLE);
    }
    private void retained(Activity a) {
        assertFalse(a.isFinishing());
        assertTrue(a.getWindow().getDecorView().isShown());
        assertNull(shadowOf(a).getNextStartedActivity());
    }
    private void submitted(Activity a,int output) {
        var request=shadowOf(a).getNextStartedActivityForResult();
        assertNotNull(request);
        assertEquals(output,request.options.getInt("android.activity.launchDisplayId",-1));
        assertEquals(HomeActivity.class.getName(),request.intent.getComponent().getClassName());
        assertEquals(request.intent.getComponent(),shadowOf(a).getNextStartedActivity().getComponent());
        retained(a);
    }

    @Test public void phantomPanelCannotAuthorizeCanvasOrBackgroundRotation() throws Exception {
        Display phantom=add(1,"local");
        shadowOf(phantom).setState(Display.STATE_OFF);
        Display tv=add(2,"HDMI");
        DisplayRoute route=DisplayRoute.read(app);
        assertTrue(route.confirmed());
        assertFalse(route.localPeer(0));
        assertFalse(route.canResize(tv.getDisplayId()));
        for (String value:new String[]{"auto",MirrorSettings.signature(tv.getMode())}) {
            try {
                MirrorSettings.remote(app,tv,value);
                fail("unsafe canvas write");
            } catch (PhoneSetupConfig.InputError expected) {
                assertTrue(expected.getMessage(),expected.getMessage().contains("保留系统镜像"));
            }
        }
    }

    @Test public void hdmiOneAndLocalThreeDoNotTradeRolesWhenDefaultSleeps() {
        Display tv=add(2,"HDMI");
        add(5,"virtual");
        Display cover=add(1,"local");
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        assertEquals(1,tv.getDisplayId());
        assertEquals(3,cover.getDisplayId());
        for (String model:new String[]{"SM-F9460","SM-F731N","Generic"}) {
            ShadowBuild.setModel(model);
            DisplayRoute route=DisplayRoute.read(app);
            assertTrue(route.summary(),route.confirmed());
            assertFalse(route.local(0));
            assertTrue(route.local(3));
            assertFalse(route.local(1));
            assertEquals(1,route.id());
            assertEquals(1,ScreenRoute.television(app).getDisplayId());
            assertFalse(route.canAdjustDefault());
        }
    }

    @Test public void multipleCablesDoNotFallBackToLocalOrFirstPresentation() {
        Display first=add(2,"TV A");
        add(3,"HDMI");
        Display second=add(2,"TV B");
        DisplayRoute route=DisplayRoute.read(app);
        assertTrue(route.ambiguous());
        assertFalse(route.disconnected());
        assertNull(route.mirror());
        assertNull(route.settings());
        assertNull(ScreenRoute.television(app));
        ShadowDisplayManager.removeDisplay(first.getDisplayId());
        assertEquals(second.getDisplayId(),DisplayRoute.read(app).id());
    }

    @Test public void offCableIsNotAWindowAndPrivateOrSameNameNeverGrantsControl() {
        Display tv=add(2,"HDMI");
        shadowOf(tv).setState(Display.STATE_OFF);
        DisplayRoute route=DisplayRoute.read(app);
        assertTrue(route.confirmed());
        assertNotNull(route.mirror());
        assertNull(route.television());
        shadowOf(tv).setFlags(Display.FLAG_PRIVATE|Display.FLAG_PRESENTATION);
        assertNull(DisplayRoute.read(app).cable());
        add(2,dm.getDisplay(0).getName());
        assertFalse(DisplayRoute.read(app).confirmed());
        assertNull(ScreenRoute.television(app));
    }

    @Test public void pluggedBeforeStartupWithOnlyOneLocalWindowPreservesMirrorUntilExplicitRequest() {
        ShadowBuild.setModel("SM-F9460");
        allow(true);
        Display tv=add(2,"HDMI");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)) {
            Activity a=c.get();
            visible(a);
            assertTrue(DisplayRoute.read(a).local(0));
            assertFalse(DisplayRoute.read(a).localPeer(0));
            assertFalse(DisplayRoute.read(a).canAdjustDefault());
            DisplaySession.observe(a);
            waitForReceipt();
            retained(a);
            assertTrue(ScreenRoute.openTelevisionHome(a,tv));
            submitted(a,tv.getDisplayId());
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            waitForReceipt();
            DisplaySession.observe(a);
            assertTrue(DisplaySession.blocked(a,tv.getDisplayId()));
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            retained(a);
        }
    }

    @Test public void latePlugAndReplugInvalidateOldRequestWithoutAutomaticTask() {
        allow(true);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)) {
            Activity a=c.get();
            visible(a);
            DisplaySession.observe(a);
            assertTrue(DisplayRoute.read(a).disconnected());
            Display first=add(2,"HDMI");
            long lease=DisplaySession.connection(a);
            DisplaySession.observe(a);
            retained(a);
            assertTrue(ScreenRoute.openTelevisionHome(a,first));
            submitted(a,first.getDisplayId());
            ShadowDisplayManager.removeDisplay(first.getDisplayId());
            assertTrue(DisplayRoute.read(a).disconnected());
            Display next=add(2,"TV B");
            DisplaySession.observe(a);
            assertFalse(DisplaySession.sameConnection(lease));
            waitForReceipt();
            retained(a);
            assertFalse(DisplaySession.blocked(a,next.getDisplayId()));
            assertTrue(ScreenRoute.openTelevisionHome(a,next));
            submitted(a,next.getDisplayId());
        }
    }

    @Test public void lockLostFocusMissingCapabilityAndUnverifiedControllerNeverLaunch() {
        Display tv=add(2,"HDMI");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)) {
            Activity a=c.get();
            visible(a);
            allow(false);
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            assertFalse(DisplaySession.request(a,tv.getDisplayId(),a.getWindow().getDecorView(),
                    ()->{fail("no control evidence");return false;}));
            allow(true);
            c.windowFocusChanged(false);
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            c.windowFocusChanged(true);
            KeyguardManager key=app.getSystemService(KeyguardManager.class);
            shadowOf(key).setKeyguardLocked(true);
            try { assertFalse(ScreenRoute.openTelevisionHome(a,tv)); }
            finally { shadowOf(key).setKeyguardLocked(false); }
            retained(a);
            assertTrue(ScreenRoute.openTelevisionHome(a,tv));
            submitted(a,tv.getDisplayId());
        }
    }

    @Config(sdk={33,35})
    @Test public void publicHdmiLabelWithoutTypeCannotAuthorizeEvenExplicitStart() {
        allow(true);
        Display tv=add(2,"HDMI");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)) {
            Activity a=c.get();
            visible(a);
            assertEquals(tv.getDisplayId(),DisplayRoute.read(a).id());
            assertFalse(DisplayRoute.read(a).confirmed());
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            retained(a);
        }
    }

    @Test public void noCrossScreenFallbackDuringPlaybackOrAfterUnknownSubmission() {
        allow(true);
        Display tv=add(2,"HDMI");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)) {
            Activity a=c.get();
            visible(a);
            int output=tv.getDisplayId();
            shadowOf(app.getSystemService(android.media.AudioManager.class)).setIsMusicActive(true);
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            shadowOf(app.getSystemService(android.media.AudioManager.class)).setIsMusicActive(false);
            DisplaySession.uncertain(a,output);
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            waitForReceipt();
            assertTrue(DisplaySession.blocked(a,output));
            retained(a);
        }
    }

    @Test public void unplugAndReuseOfSameIdCannotConfirmOldPresentation() {
        Display tv=add(2,"HDMI");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)) {
            Activity a=c.get();
            visible(a);
            long before=DisplaySession.connection(a);
            int id=tv.getDisplayId();
            DisplaySession.uncertain(a,id);
            DisplaySession listener=org.robolectric.util.ReflectionHelpers.getStaticField(DisplaySession.class,"current");
            listener.onDisplayRemoved(id);
            assertFalse(DisplaySession.sameConnection(before));
            DisplaySession.presentation(a,id,before,true);
            assertFalse(DisplaySession.blocked(a,id));
            retained(a);
        }
    }
    @Test public void ambiguousIntervalCannotRearmAnUnconfirmedRequest()throws Exception{
        allow(true);
        Display first=add(2,"TV A");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            Activity a=c.get();
            visible(a);
            assertTrue(ScreenRoute.openTelevisionHome(a,first));
            submitted(a,first.getDisplayId());
            Display extra=add(2,"TV B");
            DisplaySession.observe(a);
            var panel=RemoteHostPanel.handle(app,new org.json.JSONObject().put("panel","mirror-picture"));
            assertFalse(panel.has("display"));
            assertEquals(0,panel.getJSONArray("options").length());
            ShadowDisplayManager.removeDisplay(extra.getDisplayId());
            assertFalse(ScreenRoute.openTelevisionHome(a,first));
            retained(a);
        }
    }
    @Test public void redirectionToLocalNeverAcknowledgesTheTelevisionOrFinishesTheOwner(){
        allow(true);
        Display tv=add(2,"HDMI");
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            Activity a=c.get();
            visible(a);
            assertTrue(ScreenRoute.openTelevisionHome(a,tv));
            a.setIntent(shadowOf(a).getNextStartedActivity());
            DisplaySession.observe(a);
            waitForReceipt();
            assertFalse(ScreenRoute.openTelevisionHome(a,tv));
            retained(a);
        }
    }
    @Test public void sleepingDefaultWithoutLocalWindowCannotReceiveRemoteSetup(){
        Display tv=add(2,"HDMI");
        shadowOf(tv).setState(Display.STATE_OFF);
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        add(1,"local");
        assertThrows(PhoneSetupConfig.InputError.class,()->RemoteSetup.screen(app,tv));
    }
}
