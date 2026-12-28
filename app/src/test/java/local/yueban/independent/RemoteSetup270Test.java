package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.util.ReflectionHelpers;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Authenticated /api/guideOpen requests, real activity callbacks and /api/control keys.
 * Only the listener socket and the display inventory are simulated. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad",
        application=RemoteInput.class, shadows={TvPoster227Test.WindowFocusShadow.class,
        PublicClassicCompanionTest.SocketlessServer.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class RemoteSetup270Test {
    private static final String WIZARD = "setup-wizard", CHECK = "system-check";
    private final Application app = RuntimeEnvironment.getApplication();
    private final DisplayManager displays = app.getSystemService(DisplayManager.class);
    private final ExecutorService http = Executors.newFixedThreadPool(2);
    private final List<Integer> attached = new ArrayList<>();
    private PhoneRemoteHost host;
    private PhoneSetupServer server;
    private String auth;
    private Map<String, ?> pairing;
    private ActivityController<? extends Activity> source;
    private ActivityController<PhonePairActivity> page;

    @Before public void pairedHandset() throws Exception {
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class, "instance", null);
        // Model the already running service without starting a second real network worker.
        ReflectionHelpers.setStaticField(PhoneRemoteService.class, "owner", new Object());
        PhoneRemoteAccessibility.connected = null;
        UpdateCenter.prefs(app).edit().putBoolean("auto", false).commit();
        app.getSharedPreferences("welcome", 0).edit().putBoolean("pending", false).commit();
        Inet4Address ip = (Inet4Address) InetAddress.getByName("192.0.2.10");
        new OrdinaryChecks269Test().addWifi(101, ip);
        host = PhoneRemoteHost.get(app);
        server = new PhoneSetupServer(app, ip, false, host);
        ReflectionHelpers.setField(host, "server", server);
        ReflectionHelpers.setField(host, "address", ip);
        auth = pair();
        pairing = app.getSharedPreferences("phone_remote_pairing", 0).getAll();
    }

    private String pair() throws Exception {
        ReflectionHelpers.setField(host, "visiblePairingScreens", 1);
        try {
            String invite = Uri.parse(host.invitation()).getFragment();
            return "Bearer " + host.handle(server, "pair", "Bearer " + invite,
                    new JSONObject()).getString("token");
        } finally {
            ReflectionHelpers.setField(host, "visiblePairingScreens", 0);
        }
    }

    @After public void cleanup() throws Exception {
        http.shutdownNow();
        http.awaitTermination(1, TimeUnit.SECONDS);
        idle();
        if (page != null) page.close();
        if (source != null) source.close();
        for (int id : attached) ShadowDisplayManager.removeDisplay(id);
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class, "instance", null);
        ReflectionHelpers.setStaticField(PhoneRemoteService.class, "owner", null);
    }

    private int attach(int type, String name, int state) {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", type);
        attached.add(id);
        Display d = displays.getDisplay(id);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setName(name);
        shadowOf(d).setState(state);
        return id;
    }

    private int mirror() {
        int id = attach(2, "HDMI", Display.STATE_OFF);
        assertTrue(HdmiDiagnostics.wired(displays.getDisplay(id)));
        assertFalse(DeviceCapabilities.isPresentation(displays.getDisplay(id)));
        return id;
    }

    private void unplug(int id) {
        attached.remove(Integer.valueOf(id));
        ShadowDisplayManager.removeDisplay(id);
        idle();
    }

    private void foreground(boolean desktop) throws Exception {
        if (desktop) {
            AppleTvStyle.choose(app, AppleTvStyle.TELEVISION);
            new HomeStore(app).reduceMotion(true);
            source = Robolectric.buildActivity(HomeActivity.class).setup().windowFocusChanged(true);
            settle(source.get());
        } else {
            source = Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);
        }
        idle();
        visible(source.get());
        assertTrue(source.get().hasWindowFocus());
        assertEquals(Display.DEFAULT_DISPLAY, ScreenRoute.target(source.get()));
        assertNull(shadowOf(source.get()).peekNextStartedActivityForResult());
    }

    // Robolectric omits the window visibility callback on some visible activities.
    private void visible(Activity activity) {
        View decor=activity.getWindow().getDecorView();
        ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
        decor.dispatchWindowVisibilityChanged(View.VISIBLE);
        assertTrue(decor.isShown());
        assertSame(activity,PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false));
    }

    private void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    private void settle(Object owner) throws Exception {
        ExecutorService worker = ReflectionHelpers.getField(owner, "worker");
        for (int i = 0; i < 2; i++) {
            idle();
            worker.submit(() -> {}).get(6, TimeUnit.SECONDS);
            idle();
        }
    }

    private Future<JSONObject> open(String target) {
        String credential = auth;
        return http.submit(() -> host.handle(server, "guideOpen", credential,
                new JSONObject().put("target", target)));
    }

    private JSONObject await(Future<JSONObject> reply) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!reply.isDone() && System.nanoTime() < end) {
            idle();
            Thread.sleep(4);
        }
        idle();
        return reply.get(1, TimeUnit.SECONDS);
    }

    private void rejected(Future<JSONObject> reply, Class<? extends Exception> type) {
        Throwable cause = assertThrows(ExecutionException.class, () -> await(reply)).getCause();
        assertTrue(String.valueOf(cause), type.isInstance(cause));
        if (cause instanceof PhoneSetupConfig.InputError) {
            assertNotNull(cause.getMessage());
            assertFalse(cause.getMessage().trim().isEmpty());
        }
    }

    private Intent takeLaunch(Future<JSONObject> reply, String mode) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        ShadowActivity.IntentForResult launch = null;
        while (launch == null && System.nanoTime() < end) {
            idle();
            launch = shadowOf(source.get()).getNextStartedActivityForResult();
            if (reply.isDone()) fail("Answered before window focus: " + reply.get());
            if (launch == null) Thread.sleep(4);
        }
        assertNotNull(launch);
        Intent intent = launch.intent;
        assertEquals(PhonePairActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(app.getPackageName(), intent.getComponent().getPackageName());
        assertEquals(mode, intent.getStringExtra(OrdinarySetup.MODE));
        assertFalse(intent.hasExtra("welcome"));
        assertFalse(intent.hasExtra(PhonePairActivity.GUIDE_PAIR));
        assertEquals(0, intent.getFlags() & (Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK));
        assertNotNull(launch.options);
        ActivityOptions options = ReflectionHelpers.callStaticMethod(ActivityOptions.class,
                "fromBundle", from(Bundle.class, launch.options));
        assertEquals(Display.DEFAULT_DISPLAY, options.getLaunchDisplayId());
        return intent;
    }

    private OrdinarySetupFlow show(String mode) throws Exception {
        Future<JSONObject> reply = open(mode);
        Intent intent = takeLaunch(reply, mode);
        source.windowFocusChanged(false).pause();
        page = Robolectric.buildActivity(PhonePairActivity.class, intent).setup();
        PhonePairActivity activity = page.get();
        assertNotNull(activity.setup);
        assertNull(activity.findViewById(R.id.pair_scroll));
        visible(activity);
        page.windowFocusChanged(true);
        assertTrue(await(reply).getBoolean("ok"));
        settle(activity.setup);
        assertFalse(activity.isFinishing());
        assertTrue(activity.hasWindowFocus());
        assertSame(activity, PhoneRemoteInput.hdmiOwner());
        assertNull(shadowOf(activity).peekNextStartedActivityForResult());
        assertTrue(activity.setup.flow.state.canTestPhone());
        assertTrue(Boolean.TRUE.equals(activity.setup.flow.state.wired));
        return activity.setup.flow;
    }

    private void key(String action) throws Exception {
        Future<JSONObject> reply = http.submit(() -> host.handle(server, "control", auth,
                new JSONObject().put("action", action)));
        assertTrue(await(reply).getBoolean("ok"));
        settle(page.get().setup);
    }

    private void unchanged() {
        assertEquals(1L, host.pairGeneration());
        assertEquals(pairing, app.getSharedPreferences("phone_remote_pairing", 0).getAll());
        assertNull(host.invitation());
        assertTrue(host.authorized(server, "/api/guideOpen", auth));
        assertFalse(PhoneRemoteHost.networkRequested());
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        assertTrue(app.getSharedPreferences("wireless_status", 0).getAll().isEmpty());
        assertTrue(app.getSharedPreferences("shared_hdmi_pairing", 0).getAll().isEmpty());
        assertNull(PhoneRemoteAccessibility.connected);
        if (page != null) assertNull(shadowOf(page.get()).peekNextStartedActivityForResult());
    }

    @Test public void mirrorOpensRealWizardAndOnlyHandsetDirectionValidatesThePhone() throws Exception {
        mirror();
        foreground(true);
        OrdinarySetupFlow flow = show(WIZARD);
        assertEquals(WELCOME, flow.screen);
        assertFalse(flow.direction);
        key("ok");
        assertEquals(STEP, flow.screen);
        assertEquals(PHONE, flow.current);
        assertFalse(flow.direction);
        key("right");
        assertTrue(flow.direction);
        assertEquals(STEP, flow.screen);
        assertEquals(PHONE, flow.current);
        key("back");
        assertEquals(WELCOME, flow.screen);
        key("back");
        assertTrue(page.get().isFinishing());
        unchanged();
    }

    @Test public void mirrorOpensNativeChecksAndReturnsToTheSelectedRow() throws Exception {
        mirror();
        foreground(false);
        OrdinarySetupFlow flow = show(CHECK);
        assertEquals(CHECKS, flow.screen);
        assertEquals(LAN, flow.report.selected);
        key("down");
        assertEquals(PHONE, flow.report.selected);
        key("ok");
        assertEquals(STEP, flow.screen);
        assertEquals(PHONE, flow.current);
        key("back");
        assertEquals(CHECKS, flow.screen);
        assertEquals(PHONE, flow.report.selected);
        assertFalse(flow.report.reviewed);
        key("back");
        assertTrue(page.get().isFinishing());
        unchanged();
    }

    @Test public void existingFocusedPageAcceptsRepeatWithoutStackingAnotherActivity() throws Exception {
        mirror();
        foreground(false);
        OrdinarySetupFlow flow = show(WIZARD);
        key("ok");
        assertTrue(await(open(WIZARD)).getBoolean("ok"));
        assertEquals(STEP, flow.screen);
        assertEquals(PHONE, flow.current);
        unchanged();
    }

    @Test public void competingRequestCannotStealTheFirstLaunchReceipt() throws Exception {
        mirror();
        foreground(false);
        Future<JSONObject> first = open(WIZARD);
        Intent intent = takeLaunch(first, WIZARD);
        rejected(open(CHECK), PhoneSetupConfig.InputError.class);
        assertNull(shadowOf(source.get()).peekNextStartedActivityForResult());
        assertFalse(first.isDone());
        source.windowFocusChanged(false).pause();
        page = Robolectric.buildActivity(PhonePairActivity.class, intent).setup().windowFocusChanged(true);
        assertTrue(await(first).getBoolean("ok"));
        unchanged();
    }

    @Test public void absentOrVirtualOutputNeverStartsAHandsetPage() throws Exception {
        foreground(false);
        rejected(open(WIZARD), PhoneSetupConfig.InputError.class);
        attach(5, "投屏", Display.STATE_ON);
        rejected(open(CHECK), PhoneSetupConfig.InputError.class);
        assertNull(shadowOf(source.get()).peekNextStartedActivityForResult());
        unchanged();
    }

    @Test public void lockedHostAndUnknownTargetsDoNotLaunchSettings() throws Exception {
        mirror();
        foreground(false);
        var lock = shadowOf(app.getSystemService(KeyguardManager.class));
        lock.setIsDeviceLocked(true);
        try { rejected(open(CHECK), PhoneSetupConfig.InputError.class); }
        finally { lock.setIsDeviceLocked(false); }
        rejected(open("arbitrary-activity"), PhoneSetupConfig.InputError.class);
        assertNull(shadowOf(source.get()).peekNextStartedActivityForResult());
        unchanged();
    }

    @Test public void previousControllerCannotOpenEitherRouteAfterAPairingTransfer() throws Exception {
        mirror();
        foreground(false);
        String current = pair();
        assertTrue(host.authorized(server, "/api/guideOpen", current));
        rejected(open(WIZARD), SecurityException.class);
        rejected(open(CHECK), SecurityException.class);
        assertNull(shadowOf(source.get()).peekNextStartedActivityForResult());
    }

    @Test public void pairingTransferDuringLaunchCannotConfirmAnOldRequest() throws Exception {
        mirror();
        foreground(false);
        Future<JSONObject> reply = open(CHECK);
        Intent intent = takeLaunch(reply, CHECK);
        String current = pair();
        source.windowFocusChanged(false).pause();
        page = Robolectric.buildActivity(PhonePairActivity.class, intent).create().start().resume();
        rejected(reply, SecurityException.class);
        assertTrue(page.get().isFinishing());
        assertTrue(host.authorized(server, "/api/guideOpen", current));
    }

    @Test public void wrongDisplayOnResumeCannotConfirmTheRequestedMirror() throws Exception {
        int hdmi = mirror();
        foreground(false);
        Future<JSONObject> reply = open(CHECK);
        Intent intent = takeLaunch(reply, CHECK);
        source.windowFocusChanged(false).pause();
        page = Robolectric.buildActivity(PhonePairActivity.class, intent).create().start();
        // Model Android putting the activity on the secondary display despite the
        // launch options. Keep the actual request ticket and target untouched.
        Context base = page.get().getBaseContext();
        while (base instanceof ContextWrapper) base = ((ContextWrapper) base).getBaseContext();
        Display original = ReflectionHelpers.getField(base, "mDisplay");
        ReflectionHelpers.setField(base, "mDisplay", displays.getDisplay(hdmi));
        try {
            assertEquals(hdmi, ScreenRoute.target(page.get()));
            page.resume();
            rejected(reply, PhoneSetupConfig.InputError.class);
            assertTrue(page.get().isFinishing());
        } finally {
            ReflectionHelpers.setField(base, "mDisplay", original);
        }
    }

    @Test public void unplugBeforeResumeRejectsThePendingLaunch() throws Exception {
        int hdmi = mirror();
        foreground(false);
        Future<JSONObject> reply = open(WIZARD);
        Intent intent = takeLaunch(reply, WIZARD);
        unplug(hdmi);
        source.windowFocusChanged(false).pause();
        page = Robolectric.buildActivity(PhonePairActivity.class, intent).create().start().resume();
        rejected(reply, PhoneSetupConfig.InputError.class);
        assertTrue(page.get().isFinishing());
        unchanged();
    }

    @Test public void unplugAfterReceiptClosesOnlyTheRemotelyRequestedPage() throws Exception {
        int hdmi = mirror();
        foreground(false);
        show(CHECK);
        unplug(hdmi);
        assertTrue(page.get().isFinishing());
        assertFalse(source.get().isFinishing());
        unchanged();
    }

    @Test public void launchThatNeverGainsFocusTimesOutAndLateActivityIsRejected() throws Exception {
        mirror();
        foreground(false);
        Future<JSONObject> reply = open(WIZARD);
        Intent intent = takeLaunch(reply, WIZARD);
        rejected(reply, PhoneSetupConfig.InputError.class);
        source.windowFocusChanged(false).pause();
        page = Robolectric.buildActivity(PhonePairActivity.class, intent).create().start().resume();
        assertTrue(page.get().isFinishing());
        unchanged();
    }
}
