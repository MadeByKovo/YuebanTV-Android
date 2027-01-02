package local.yueban.independent;

import android.app.Application;
import android.hardware.display.DisplayManager;
import android.view.Display;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,shadows=SamsungCoverHardware298Test.Types.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SamsungCoverHardware298Test {
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    // SDK 35's shadow omits the type field. Replay just this system field,
    // leaving discovery, route conflicts, power and connection tracking live.
    @Implements(value=DisplayInventory.class,isInAndroidSdk=false)
    public static class Types {
        @Implementation protected static String type(String description,String name) {
            return switch(name){
                case "panel" -> "INTERNAL";
                case "sink", "another" -> "EXTERNAL";
                default -> "";
            };
        }
    }
    private Display add(String name,int type,int state) {
        int id=ShadowDisplayManager.addDisplay("w1280dp-h720dp-land-mdpi",type);
        Display d=dm.getDisplay(id);
        shadowOf(d).setName(name);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setState(state);
        return d;
    }
    private Display sleepingMirror() {
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        add("panel",1,Display.STATE_ON);
        Display sink=add("sink",2,Display.STATE_OFF);
        DisplaySession.connection(app);
        return sink;
    }

    @Test public void borrowedModelNameOrSinglePanelNeverAuthorizesDefaultCanvas()throws Exception {
        ShadowBuild.setModel("SM-F731B");
        Display sink=add("sink",2,Display.STATE_ON);
        DisplaySession.connection(app);
        assertTrue(DisplayRoute.read(app).confirmed());
        assertFalse(SamsungCoverHardware.canTrack(DisplayRoute.read(app),sink.getDisplayId()));
        assertFalse(MirrorSettings.beforeWake(app,sink.getDisplayId(),()->true,(d,m)->fail()));
        assertFalse(SamsungCoverHardware.pending(app));
    }

    @Test public void wakingRequiresOriginalTaskAndControllerButNotAnAwakeTvWindow()throws Exception {
        ShadowBuild.setModel("SM-F9460");
        Display sink=sleepingMirror();
        int id=sink.getDisplayId();
        assertNull(DisplayRoute.read(app).television());
        assertTrue(SamsungCoverHardware.canvasTarget(app,id,true));
        assertFalse(SamsungCoverHardware.canTrack(DisplayRoute.read(app),id));
        assertFalse(MirrorSettings.beforeWake(app,id,()->false,(d,m)->fail()));
        assertFalse(SamsungCoverHardware.pending(app));
        AtomicInteger writes=new AtomicInteger();
        assertTrue(MirrorSettings.beforeWake(app,id,()->true,(d,m)->writes.incrementAndGet()));
        assertTrue(SamsungCoverHardware.pending(app));
        ShadowBuild.setModel("Unknown variant");
        assertTrue(MirrorSettings.beforeWake(app,id,()->true,(d,m)->fail("duplicate resize")));
        assertEquals(1,writes.get());
        shadowOf(dm.getDisplay(1)).setState(Display.STATE_OFF);
        assertFalse(MirrorSettings.beforeWake(app,id,()->true,(d,m)->fail()));
    }

    @Test public void systemPreferenceAndCancelledDiscoveryNeverWrite()throws Exception {
        Display sink=sleepingMirror();
        int id=sink.getDisplayId();
        var prefs=app.getSharedPreferences("mirror_output",0);
        prefs.edit().putString(MirrorSettings.key(sink),"system").commit();
        assertTrue(MirrorSettings.beforeWake(app,id,()->true,(d,m)->fail()));
        assertFalse(SamsungCoverHardware.pending(app));
        prefs.edit().remove(MirrorSettings.key(sink)).commit();
        AtomicInteger polls=new AtomicInteger();
        assertFalse(MirrorSettings.beforeWake(app,id,()->polls.incrementAndGet()==1,(d,m)->fail()));
        assertThrows(IOException.class,()->WirelessAdbClient.resumeCanvas(app,sink,sink.getMode(),
                cmd->{throw new AssertionError(cmd);},()->false));
    }

    @Test public void sameLogicalIdAfterConnectionChangeDoesNotReuseTheOldReceipt()throws Exception {
        Display sink=sleepingMirror();
        int id=sink.getDisplayId();
        long first=DisplaySession.connection(app);
        assertTrue(MirrorSettings.beforeWake(app,id,()->true,(d,m)->{}));
        DisplaySession listener=org.robolectric.util.ReflectionHelpers.getStaticField(DisplaySession.class,"current");
        listener.onDisplayRemoved(id);
        assertFalse(DisplaySession.sameConnection(first));
        AtomicInteger writes=new AtomicInteger();
        assertTrue(MirrorSettings.beforeWake(app,id,()->true,(d,m)->writes.incrementAndGet()));
        assertEquals(1,writes.get());
    }

    @Test public void independentWindowAndTwoCablesNeverGrantTheMirrorLease()throws Exception {
        Display sink=sleepingMirror();
        int id=sink.getDisplayId();
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_ON);
        shadowOf(sink).setState(Display.STATE_ON);
        assertTrue(SamsungCoverHardware.canvasTarget(app,id,false));
        assertNotNull(DisplayRoute.read(app).television());
        assertFalse(SamsungCoverHardware.canTrack(DisplayRoute.read(app),id));
        assertFalse(MirrorSettings.beforeWake(app,id,()->true,(d,m)->fail()));
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        add("another",2,Display.STATE_ON);
        assertFalse(SamsungCoverHardware.canvasTarget(app,id,true));
        assertFalse(MirrorSettings.beforeWake(app,id,()->true,(d,m)->fail()));
    }

    @Test public void aLabelWithoutTypeCannotAuthorizeResumeOrDefaultResize()throws Exception {
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        add("panel",1,Display.STATE_ON);
        Display sink=add("HDMI",2,Display.STATE_ON);
        DisplaySession.connection(app);
        assertNotNull(DisplayRoute.read(app).mirror());
        assertFalse(SamsungCoverHardware.canvasTarget(app,sink.getDisplayId(),true));
        assertThrows(IOException.class,()->WirelessAdbClient.resumeCanvas(app,sink,sink.getMode(),
                cmd->{throw new AssertionError(cmd);},()->true));
    }

    @Test public void unplugRequiresAnInternalDefaultAndNoResidualOrUnknownOutput() {
        String normal="Display id 0: DisplayInfo{\"main\", type INTERNAL, state ON}\n";
        assertTrue(SamsungCoverHardware.detached(normal+"Display id 1: type BUILT_IN"));
        assertFalse(SamsungCoverHardware.detached("Display id 0: type VIRTUAL\nDisplay id 1: type INTERNAL"));
        assertFalse(SamsungCoverHardware.detached(normal+"Display id 0: type INTERNAL"));
        assertFalse(SamsungCoverHardware.detached(normal+"Display id 8: DisplayInfo{\"HDMI, type INTERNAL,\"}"));
        for(String type:new String[]{"EXTERNAL","HDMI","WIFI","UNKNOWN"})
            assertFalse(SamsungCoverHardware.detached(normal+"Display id 8: type "+type));
    }

    private static final class DensityShell implements WirelessAdbClient.DisplayCommand {
        String lease="user";
        int capture, manual;
        public String run(String command) throws IOException {
            if(command.startsWith("cmd display get-user-preferred-display-mode "))return "User preferred display mode: null";
            if(command.equals("wm size"))return "Physical size: 1080x2640";
            if(command.equals("wm density"))return "Physical density: 480\nOverride density: 437";
            if(command.equals("settings --user current get secure yueban_density_lease_v2"))return lease;
            if(command.endsWith(" density capture && echo YUEBAN_MIRROR_DENSITY_OK")){
                capture++;
                return "YUEBAN_MIRROR_DENSITY_OK";
            }
            if(command.endsWith(" density manual-capture && echo YUEBAN_MIRROR_DENSITY_OK")){
                manual++;
                throw new IOException("stop at manual capture");
            }
            throw new AssertionError("unexpected command "+command);
        }
    }

    @Test public void legacyBinderCannotAuthorizeWiredCanvasByIdsAlone() {
        Display sink=sleepingMirror();
        int id=sink.getDisplayId(), mode=sink.getMode().getModeId();
        DisplayUserService service=new DisplayUserService(app);
        assertTrue(SamsungCoverHardware.canvasTarget(app,id,true));
        assertFalse(service.prepareCoverCanvas(id,mode));
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_ON);
        shadowOf(sink).setState(Display.STATE_ON);
        assertTrue(SamsungCoverHardware.canvasTarget(app,id,false));
        for(int request:new int[]{mode,-1,MirrorSettings.RELEASE_INNER,MirrorSettings.trackedMode(mode)})
            assertEquals("旧接口无法确认画布控制权",service.mirror(id,request));
    }

    @Test public void automaticAttachAndWakeRespectReleasedOrConflictingDensityLease() {
        Display sink=sleepingMirror();
        for(String lease:new String[]{"user","reset:320"}){
            DensityShell shell=new DensityShell();
            shell.lease=lease;
            shadowOf(dm.getDisplay(0)).setState(Display.STATE_ON);
            IOException attach=assertThrows(IOException.class,()->WirelessAdbClient.applyMirror(
                    sink,sink.getMode(),shell,WirelessAdbClient.MirrorWrite.request(true,DisplaySession.connection(app)),()->true));
            assertEquals("保留外部密度设置",attach.getMessage());
            assertThrows(IOException.class,()->WirelessAdbClient.applyMirror(
                    sink,sink.getMode(),shell,WirelessAdbClient.MirrorWrite.request(false,DisplaySession.connection(app)),()->true));
            shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
            assertThrows(IOException.class,()->WirelessAdbClient.resumeCanvas(app,sink,sink.getMode(),shell,()->true));
            assertEquals(3,shell.capture);
            assertEquals(0,shell.manual);
        }
    }

    @Test public void explicitSelectionAloneMayReplaceTheDensityLease() {
        Display sink=sleepingMirror();
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_ON);
        DensityShell shell=new DensityShell();
        IOException stopped=assertThrows(IOException.class,()->WirelessAdbClient.applyMirror(
                sink,sink.getMode(),shell,WirelessAdbClient.MirrorWrite.request(true,0),()->true));
        assertEquals("stop at manual capture",stopped.getMessage());
        assertEquals(1,shell.manual);
        assertEquals(0,shell.capture);
        assertEquals(WirelessAdbClient.MirrorWrite.MANUAL,WirelessAdbClient.MirrorWrite.request(false,0));
    }
}
