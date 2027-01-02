package local.yueban.independent;

import android.app.Application;
import android.hardware.display.DisplayManager;
import android.view.Display;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static android.hardware.display.DeviceProductInfo.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.getStaticField;

/** Reconnect between the original-task probe and WATCH. Neither a successful
 * handoff here nor a product hint is a TV foreground or canvas receipt. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,shadows=SamsungReconnect300Test.Evidence.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SamsungReconnect300Test {
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private static final MirrorSettings.CanvasWriter NO_WRITE=(d,m)->fail("unexpected canvas write");

    // Replay the missing type and product fields only. Keep Android display
    // discovery, the route decision, connection generation and mirror lock live.
    @Implements(value=DisplayInventory.class,isInAndroidSdk=false)
    public static class Evidence {
        @Implementation protected static String type(String description,String name) {
            return switch(String.valueOf(name)) {
                case "panel","conflict" -> "INTERNAL";
                case "confirmed" -> "EXTERNAL";
                default -> "";
            };
        }
        @Implementation protected static int connection(Display d) {
            return switch(String.valueOf(d.getName())) {
                case "panel" -> CONNECTION_TO_SINK_BUILT_IN;
                case "direct","conflict","confirmed" -> CONNECTION_TO_SINK_DIRECT;
                case "adapter" -> CONNECTION_TO_SINK_TRANSITIVE;
                default -> CONNECTION_TO_SINK_UNKNOWN;
            };
        }
    }

    private Display add(String name,int type) {
        int id=ShadowDisplayManager.addDisplay("w1280dp-h720dp-land-mdpi",type);
        Display d=dm.getDisplay(id);
        shadowOf(d).setName(name);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setState(Display.STATE_ON);
        return d;
    }

    // Each fixture creates a new Application with display IDs starting at 0.
    @Before @org.junit.After public void resetReceipt(){
        org.robolectric.util.ReflectionHelpers.setStaticField(SamsungCoverHardware.class,"applied",null);
        MirrorSettings.connectionChanged();
    }

    @Before public void folded() {
        ShadowBuild.setManufacturer("samsung");
        ShadowBuild.setModel("SM-F731B");
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        assertEquals(1,add("panel",1).getDisplayId());
    }

    private void refused(int id,boolean verified,BooleanSupplier live)throws Exception {
        var reasons=new ArrayList<String>();
        assertFalse(MirrorSettings.beforeWake(app,id,live,NO_WRITE,verified,reasons::add));
        assertTrue("missing rejection reason",reasons.stream().anyMatch(s->s!=null && !s.trim().isEmpty()));
        assertFalse(SamsungCoverHardware.pending(app));
        assertFalse(SamsungCoverHardware.applied(id,DisplaySession.observedConnection()));
    }

    private void readOnly(Display sink)throws Exception {
        int id=sink.getDisplayId();
        long generation=DisplaySession.connection(app);
        DisplayRoute route=DisplayRoute.read(app);
        assertEquals(id,route.id());
        assertFalse(route.confirmed());
        assertFalse(SamsungCoverHardware.canvasTarget(app,id,true));
        var prefs=app.getSharedPreferences("mirror_output",0);
        var before=prefs.getAll();
        AtomicInteger polls=new AtomicInteger();
        assertTrue(MirrorSettings.beforeWake(app,id,()->polls.incrementAndGet()>0,NO_WRITE,true,
                reason->fail("unexpected rejection: "+reason)));
        assertTrue("must recheck live session",polls.get()>=2);
        assertTrue(DisplaySession.sameConnection(generation));
        assertFalse(SamsungCoverHardware.applied(id,generation));
        assertFalse(SamsungCoverHardware.pending(app));
        assertEquals(before,prefs.getAll());
        assertFalse(DisplayRoute.read(app).canResize(id));
    }

    @Test public void hotplugRetiresOldOutputAndUsesNewProductHintWithoutClaimingCanvas()throws Exception {
        int old=add("direct",2).getDisplayId();
        long generation=DisplaySession.connection(app);
        ShadowDisplayManager.removeDisplay(old);
        DisplaySession.connection(app);
        assertFalse(DisplaySession.sameConnection(generation));
        Display sink=add("direct",2);
        assertNotEquals(old,sink.getDisplayId());
        DisplaySession.connection(app);
        refused(old,true,()->true);
        readOnly(sink);
    }

    @Test public void adapterKeepsExistingOutputPreferenceAndDoesNotIssueAWriteReceipt()throws Exception {
        Display sink=add("adapter",2);
        assertTrue(app.getSharedPreferences("mirror_output",0).edit()
                .putString(MirrorSettings.key(sink),MirrorSettings.signature(sink.getMode())).commit());
        readOnly(sink);
    }

    @Test public void productHintWithoutOriginalTaskProbeCannotResume()throws Exception {
        int id=add("direct",2).getDisplayId();
        DisplaySession.connection(app);
        assertFalse(MirrorSettings.beforeWake(app,id,()->true,NO_WRITE));
        refused(id,false,()->true);
    }

    @Test public void koreanFlipNeedsVerifiedOriginalTaskBeforeHandoff()throws Exception {
        ShadowBuild.setModel("SM-F731N");
        Display sink=add("direct",2);
        DisplaySession.connection(app);
        refused(sink.getDisplayId(),false,()->true);
        refused(sink.getDisplayId(),true,()->false);
        readOnly(sink);
    }

    @Test public void alternateModelOrManufacturerCannotUseProductOnlyHandoff()throws Exception {
        int id=add("direct",2).getDisplayId();
        DisplaySession.connection(app);
        for(String model:new String[]{"SM-F741N","SM-F9460","SM-F731B2"}) {
            ShadowBuild.setModel(model);
            refused(id,true,()->true);
        }
        ShadowBuild.setModel("SM-F731B");
        ShadowBuild.setManufacturer("other");
        refused(id,true,()->true);
    }

    @Test public void confirmedCableCannotBypassInvalidModeUsingProductEvidence()throws Exception {
        Display sink=add("confirmed",2);
        DisplaySession.connection(app);
        assertTrue(DisplayRoute.read(app).confirmed());
        assertTrue(app.getSharedPreferences("mirror_output",0).edit()
                .putString(MirrorSettings.key(sink),"stale-mode").commit());
        refused(sink.getDisplayId(),true,()->true);
    }

    @Test public void hdmiNameAloneIsStillInsufficientAfterProbe()throws Exception {
        int id=add("HDMI",2).getDisplayId();
        DisplaySession.connection(app);
        assertEquals(id,DisplayRoute.read(app).id());
        refused(id,true,()->true);
    }

    @Test public void ambiguousOutputOrContradictoryProductBlocksReconnect()throws Exception {
        int id=add("direct",2).getDisplayId();
        int other=add("confirmed",2).getDisplayId();
        DisplaySession.connection(app);
        assertTrue(DisplayRoute.read(app).multipleCables());
        refused(id,true,()->true);
        ShadowDisplayManager.removeDisplay(other);
        add("conflict",2);
        DisplaySession.connection(app);
        assertTrue(DisplayRoute.read(app).ambiguous());
        refused(id,true,()->true);
    }

    @Test public void productDoesNotGrantAccessToPrivateOrNonPresentationSink()throws Exception {
        Display sink=add("direct",2);
        for(int flags:new int[]{Display.FLAG_PRIVATE|Display.FLAG_PRESENTATION,0}) {
            shadowOf(sink).setFlags(flags);
            DisplaySession.connection(app);
            refused(sink.getDisplayId(),true,()->true);
        }
    }

    @Test public void sleepingCoverOrNonOffSourceCannotPass()throws Exception {
        int id=add("direct",2).getDisplayId();
        DisplaySession.connection(app);
        for(int state:new int[]{Display.STATE_ON,Display.STATE_DOZE}) {
            shadowOf(dm.getDisplay(0)).setState(state);
            refused(id,true,()->true);
        }
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        shadowOf(dm.getDisplay(1)).setState(Display.STATE_OFF);
        refused(id,true,()->true);
    }

    @Test public void cancelledSessionAndReusedIdCannotProceedToWatch()throws Exception {
        int id=add("direct",2).getDisplayId();
        long generation=DisplaySession.connection(app);
        AtomicInteger polls=new AtomicInteger();
        refused(id,true,()->polls.incrementAndGet()==1);
        assertTrue(polls.get()>=2);
        DisplaySession session=getStaticField(DisplaySession.class,"current");
        refused(id,true,()->{
            if(DisplaySession.sameConnection(generation))session.onDisplayRemoved(id);
            return true;
        });
        assertFalse(DisplaySession.sameConnection(generation));
        assertEquals(id,DisplayRoute.read(app).id());
    }

    @Test public void withdrawnProductHintDuringRecheckCannotBecomeLabelOnlyHandoff()throws Exception {
        Display sink=add("direct",2);
        DisplaySession.connection(app);
        AtomicInteger polls=new AtomicInteger();
        refused(sink.getDisplayId(),true,()->{
            if(polls.incrementAndGet()==2)shadowOf(sink).setName("HDMI");
            return true;
        });
        assertTrue(polls.get()>=2);
        assertEquals(sink.getDisplayId(),DisplayRoute.read(app).id());
    }

    @Test public void busyMirrorRetainsItsLockAndAllowsALaterReadOnlyRetry()throws Exception {
        Display sink=add("direct",2);
        DisplaySession.connection(app);
        AtomicBoolean busy=getStaticField(MirrorSettings.class,"busy");
        assertTrue(busy.compareAndSet(false,true));
        try {
            refused(sink.getDisplayId(),true,()->true);
            assertTrue(busy.get());
        } finally { busy.set(false); }
        readOnly(sink);
        assertFalse(busy.get());
    }
}
