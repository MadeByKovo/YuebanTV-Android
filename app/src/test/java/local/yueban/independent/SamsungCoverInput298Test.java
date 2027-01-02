package local.yueban.independent;

import android.app.Activity;
import android.app.Application;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDisplayManager;

import static local.yueban.independent.CoverLaunch.Source.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** No device access. The shell fixtures define their own input and dumpsys. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=33,application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SamsungCoverInput298Test {
    private static final String VIDEO="org.example.video";
    private final Application app=RuntimeEnvironment.getApplication();

    @Test public void rolesAreNotOrderedByDisplayNumber() {
        assertEquals(1,CoverLaunch.target(3,1,1,HOME,true));
        assertEquals(3,CoverLaunch.target(3,-1,-1,HOME,false));
        assertEquals(0,CoverLaunch.target(0,-1,-1,HOME,false));
        assertEquals(-1,CoverLaunch.target(3,1,1,HOME,false));
        assertEquals(-1,CoverLaunch.target(3,1,1,MIRROR,true));
        assertEquals(-1,CoverLaunch.target(3,3,3,HOME,true));
        assertEquals(-1,CoverLaunch.target(3,0,0,HOME,true));
        assertEquals(-1,CoverLaunch.target(1,1,1,MIRROR,true));
        assertEquals(-1,CoverLaunch.target(3,1,7,HOME,true));
    }

    @Test public void externalOneStillRequiresForegroundAndLocalThreeDoesNot() {
        CoverLaunch tv=new CoverLaunch(new Handler(Looper.getMainLooper()));
        List<CoverTarget.Observation> replies=new ArrayList<>();
        List<Integer> recorded=new ArrayList<>();
        tv.start(1,false,VIDEO,()->true,()->true,(id,pkg,reply)->replies.add(reply),
                ()->recorded.add(1),()->fail("failed"),()->fail("rejected"));
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(recorded.isEmpty());
        assertNotNull(tv.pendingLaunch());
        replies.get(0).accept(true);
        assertEquals(List.of(1),recorded);
        CoverLaunch local=new CoverLaunch(new Handler(Looper.getMainLooper()));
        local.start(3,true,VIDEO,()->true,()->true,(id,pkg,reply)->fail("unwanted probe"),
                ()->recorded.add(3),()->fail("failed"),()->fail("rejected"));
        assertEquals(List.of(1,3),recorded);
        assertNull(local.pendingLaunch());
    }

    @Test public void ordinaryCableAndUnattachedControllerCannotTargetThePhone() {
        int panel=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1);
        int sink=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display tv=app.getSystemService(DisplayManager.class).getDisplay(sink);
        shadowOf(tv).setName("HDMI");
        shadowOf(tv).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(tv).setState(Display.STATE_ON);
        try {
            assertEquals(sink,CoverHost.outputId(app));
            Activity controller=Robolectric.buildActivity(CoverRemoteActivity.class).get();
            assertFalse(SamsungCoverInput.controls(controller,sink));
            assertFalse(SamsungCoverInput.key(controller,sink,7));
            assertFalse(CoverSession.controlsOutput(sink,-1L));
            assertThrows(PhoneSetupConfig.InputError.class,()->SamsungCoverInput.setupKey(controller,sink,5));
            assertThrows(PhoneSetupConfig.InputError.class,()->PhoneRemoteInput.coverKey(app,0,7));
            assertNull(shadowOf(app).getNextStartedActivity());
            List<Boolean> results=new ArrayList<>();
            new CoverTarget(controller).request(sink,0,VIDEO,5,results::add);
            assertEquals(List.of(false),results);
        }finally{
            ShadowDisplayManager.removeDisplay(sink);
            ShadowDisplayManager.removeDisplay(panel);
        }
    }

    @Test public void permissionLossWhileWaitingRejectsLateSuccess() {
        CoverLaunch gate=new CoverLaunch(new Handler(Looper.getMainLooper()));
        List<CoverTarget.Observation> replies=new ArrayList<>();
        List<Boolean> outcome=new ArrayList<>();
        long[] serial={9};
        gate.start(0,false,VIDEO,()->serial[0]==9,()->true,(id,pkg,reply)->replies.add(reply),
                ()->outcome.add(true),()->outcome.add(false),()->fail("rejected"));
        shadowOf(Looper.getMainLooper()).idle();
        serial[0]++;
        replies.get(0).observed(true,()->fail("obsolete receipt"));
        shadowOf(Looper.getMainLooper()).idleFor(5,TimeUnit.SECONDS);
        assertEquals(List.of(false),outcome);
        assertNull(gate.confirmedLaunch());
    }

    private static String independent(int controller,String foreground,int key) throws Exception {
        return independent(controller,foreground,key,"ON","ON");
    }
    private static String independent(int controller,String foreground,int key,String local,String tv) throws Exception {
        String script=CoverTarget.independentCommand(3,1,VIDEO,key,false);
        assertFalse(script.contains("device_state"));
        String fixtures="""
            cmd(){ echo "Display id 1: type EXTERNAL, state $TV,
            Display id 3: type INTERNAL, state $LOCAL,"; }
            dumpsys(){
              case "$*" in
                'window policy') echo inputRestricted=false ;;
                'window displays')
                  echo "Display: mDisplayId=$CONTROLLER"
                  echo 'mFocusedApp=ActivityRecord{aa u0 local.yueban.android/local.yueban.independent.HomeActivity t12}'
                  echo 'mCurrentFocus=Window{bb u0 YuebanCover}'
                  echo 'Display: mDisplayId=1'
                  echo "mFocusedApp=ActivityRecord{cc u0 $FOREGROUND/.Player t30}"
                  echo "mCurrentFocus=Window{dd u0 $FOREGROUND/.Player}" ;;
                *) return 1 ;;
              esac
            }
            input(){ echo "$*"; }
            """;
        ProcessBuilder shell=new ProcessBuilder("/bin/sh","-c",fixtures+script+" || echo DENIED");
        shell.environment().put("CONTROLLER",Integer.toString(controller));
        shell.environment().put("TV",tv);
        shell.environment().put("LOCAL",local);
        shell.environment().put("FOREGROUND",foreground);
        Process child=shell.redirectErrorStream(true).start();
        String text=new String(child.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertEquals(text,0,child.waitFor());
        return text;
    }

    @Test public void staleFocusCannotAuthorizeInputAfterEitherDisplaySleeps() throws Exception {
        for(String state:new String[]{"OFF","DOZE","UNKNOWN","ON, state OFF",""}){
            assertEquals("DENIED",independent(3,VIDEO,5,"ON",state));
            assertEquals("DENIED",independent(3,VIDEO,5,state,"ON"));
        }
    }

    @Test public void independentKeysNeedBothWindowsAndNeverUseSamsungState() throws Exception {
        assertEquals("OK",independent(3,VIDEO,0));
        assertEquals("-d 1 keyevent 23\nOK",independent(3,VIDEO,5));
        assertEquals("DENIED",independent(0,VIDEO,5));
        assertEquals("DENIED",independent(3,VIDEO+".other",6));
        assertThrows(IOException.class,()->CoverTarget.independentCommand(3,3,VIDEO,5,false));
        assertThrows(IOException.class,()->CoverTarget.independentCommand(3,0,VIDEO,5,false));
        assertThrows(IOException.class,()->CoverTarget.independentCommand(3,1,"android",5,false));
    }
}
