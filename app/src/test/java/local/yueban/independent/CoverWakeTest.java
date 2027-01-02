package local.yueban.independent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static local.yueban.independent.CoverSession.Pending.*;
import static org.junit.Assert.*;

/** Replay the order seen on a folded 731B. No live device or shell transport. */
public class CoverWakeTest {
    private static final String SINK="a".repeat(64);
    private static final String TASK="b".repeat(64);
    private static final String MATCH="wake:"+SINK+":3114";
    private static CoverWake stopping(){
        CoverWake w=new CoverWake();
        assertTrue(w.stopping(100,12,SINK,3114,false));
        return w;
    }
    private static CoverWake lit(){
        CoverWake w=stopping();
        w.screenOff(500);
        w.screenOn(1500);
        return w;
    }
    @Test public void noOfferForInteractiveClosureMissingHomeOrUnknownSink(){
        CoverWake w=new CoverWake();
        assertFalse(w.stopping(0,12,SINK,3114,true));
        assertFalse(w.stopping(0,12,SINK,-1,false));
        assertFalse(w.stopping(0,12,"",3114,false));
        assertFalse(w.stopping(0,1,SINK,3114,false));
        w.screenOff(50);
        w.screenOn(900);
        assertEquals(DROP,w.check(1000,12,true,true,true,true));
    }
    @Test public void requiresOrderedOffAndOnEvenWhenControllerStopsFirst(){
        CoverWake w=stopping();
        w.screenOn(900);
        assertFalse(w.pending());
        w=stopping();
        w.screenOff(3200);
        w.screenOn(3500);
        assertFalse(w.pending());
        w=stopping();
        w.screenOff(500);
        assertEquals(WAIT,w.check(1000,12,true,true,true,true));
        w.screenOn(1500);
        assertEquals(START,w.check(1600,12,true,true,true,true));
        assertEquals(MATCH,w.take());
        assertEquals(DROP,w.check(1650,12,true,true,true,true));
        assertEquals("",w.take());
    }
    @Test public void screenOffFirstKeepsTheResumedTaskThroughLaterPause(){
        CoverWake w=stopping();
        w.screenOff(100);
        assertFalse(w.stopping(300,12,SINK,3112,false));
        assertEquals(WAIT,w.check(400,12,false,true,false,false));
        w.screenOn(1200);
        assertEquals(START,w.check(1300,12,true,true,true,true));
        assertEquals(MATCH,w.take());
        w=lit();
        assertEquals(WAIT,w.check(1750,12,true,true,true,false));
        assertEquals("",w.take());
    }
    @Test public void waitsForInteractiveUnlockedCoverAndSleepingInnerWithinLimit(){
        CoverWake w=lit();
        assertEquals(WAIT,w.check(1600,12,false,true,true,true));
        assertEquals(WAIT,w.check(1700,12,true,true,false,true));
        assertEquals(WAIT,w.check(1800,12,true,false,true,true));
        assertEquals(WAIT,w.check(1900,12,true,true,true,false));
        assertEquals(START,w.check(2000,12,true,true,true,true));
        assertEquals(DROP,w.check(500+CoverWake.WINDOW,12,true,true,true,true));
        assertEquals("",w.take());
    }
    @Test public void unplugUnfoldExplicitDismissalAndSecondSleepRevokeTheOffer(){
        for(int id:new int[]{-1,13}){
            CoverWake w=lit();
            assertEquals(DROP,w.check(1700,id,true,true,true,true));
            assertEquals(DROP,w.check(1800,12,true,true,true,true));
        }
        CoverWake w=lit();
        assertEquals(DROP,w.check(1700,12,true,false,false,true));
        w=lit();
        w.clear();
        assertEquals(DROP,w.check(1700,12,true,true,true,true));
        w=lit();
        w.screenOff(1750);
        w.screenOn(1900);
        assertEquals(DROP,w.check(2000,12,true,true,true,true));
    }
    private static final String HOME="local.yueban.android/local.yueban.independent.HomeActivity";
    private static final String DUMP="""
        Display: mDisplayId=1 (organized)
        mCurrentFocus=Window{11 u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity}
        mFocusedApp=ActivityRecord{22 u0 com.android.systemui/.subscreen.SubHomeActivity t4}
        Display: mDisplayId=0 (organized)
        mCurrentFocus=null
        mFocusedApp=ActivityRecord{33 u0 local.yueban.android/local.yueban.independent.HomeActivity t3114}
        """;
    // Fake both digest receipts, with separate expected inputs. Use the real
    // awk window selector, PRECHECK order and wake policy. Never execute WATCH.
    private static final String SERVICES="""
        sleep(){ :; }
        flock(){ return 0; }
        cmd(){ echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL,
        Display id 12: type EXTERNAL,'; }
        dumpsys(){
          case "$1:$2" in
            device_state:) echo 'mBaseState=DeviceState{identifier=0, name="CLOSED"}
        mOverrideState=Optional.empty
        4=DeviceState{identifier=4, name="CONCURRENT_INNER_DEFAULT"}' ;;
            window:policy) echo 'inputRestricted=false' ;;
            window:displays) printf '%s' "$DUMP" ;;
            power:) echo '  mWakefulness=Awake' ;;
            input:) echo 'Viewport EXTERNAL: displayId=12, uniqueId=local:137,' ;;
            *) exit 70 ;;
          esac
        }
        sha256sum(){
          IFS= read -r value
          case "$value" in
            'uniqueId=local:137,') echo "$SINK" ;;
            'uniqueId=local:137, local.yueban.android:t3114}') echo "$TASK" ;;
            *) echo 'different' ;;
          esac
        }
        """;
    private static boolean accepted(String services,String dump,String match)throws Exception{
        String guard=SamsungDisplayProtocol.bind(SamsungDisplayProtocol.PRECHECK,12,match)
                .replace("exec 0<>/data/local/tmp/yueban-fold.lock",":");
        assertFalse(guard.contains("/data/") || guard.contains("cmd device_state state"));
        ProcessBuilder shell=new ProcessBuilder("/bin/sh","-c",services+guard+"echo accepted\n");
        shell.environment().put("DUMP",dump);
        shell.environment().put("SINK",SINK);
        shell.environment().put("TASK",TASK);
        Process p=shell.redirectErrorStream(true).start();
        assertTrue(p.waitFor(5,TimeUnit.SECONDS));
        String result=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertEquals(p.exitValue()==0?"accepted":"",result);
        assertTrue(p.exitValue()==0 || p.exitValue()==1);
        return p.exitValue()==0;
    }
    @Test public void requiresLatestExactHomeInsteadOfOriginalTaskOrAnotherApp()throws Exception{
        assertTrue(accepted(SERVICES,DUMP,MATCH));
        assertFalse(accepted(SERVICES,DUMP,MATCH.replace("3114","3112")));
        assertFalse(accepted(SERVICES,DUMP.replace(HOME,"example.player/.Player"),MATCH));
        assertFalse(accepted(SERVICES,DUMP.replace("HomeActivity t3114","PhonePairActivity t3114"),MATCH));
        assertFalse(accepted(SERVICES,DUMP.replace(" u0 "," u10 "),MATCH));
        assertFalse(accepted(SERVICES,DUMP.replace("SubHomeActivity","Other"),MATCH));
        assertFalse(accepted(SERVICES,DUMP.replace("mCurrentFocus=null","mCurrentFocus=Window{33 u0 other/.Dialog}"),MATCH));
    }
    @Test public void sleepingInnerWithoutFocusRequiresTopVisibleFullscreenHome()throws Exception{
        String asleep=DUMP.replace("mFocusedApp=ActivityRecord{33 u0 "+HOME+" t3114}",
                "mFocusedApp=null\n * Task{100 U=0 visible=true mode=fullscreen }\n * ActivityRecord{33 u0 "+HOME+" t3114}");
        assertTrue(accepted(SERVICES,asleep,MATCH));
        assertFalse(accepted(SERVICES,asleep.replace("visible=true","visible=false"),MATCH));
        assertFalse(accepted(SERVICES,asleep.replace("t3114","t3112"),MATCH));
        assertFalse(accepted(SERVICES,asleep.replace("mode=fullscreen","mode=split"),MATCH));
    }
    @Test public void rechecksPhysicalSinkPowerPolicyAndPhysicalFoldBeforeEntry()throws Exception{
        assertFalse(accepted(SERVICES.replace("displayId=12, uniqueId=local:137","displayId=12, uniqueId=local:138"),DUMP,MATCH));
        assertFalse(accepted(SERVICES.replace("Awake","Asleep"),DUMP,MATCH));
        assertFalse(accepted(SERVICES.replace("inputRestricted=false","inputRestricted=true"),DUMP,MATCH));
        assertFalse(accepted(SERVICES.replace("CLOSED","OPEN"),DUMP,MATCH));
        assertFalse(accepted(SERVICES.replace("Optional.empty","Optional.busy"),DUMP,MATCH));
        // An ordinary cable interruption still uses the original combined digest.
        assertTrue(accepted(SERVICES,DUMP,TASK));
        assertFalse(accepted(SERVICES,DUMP,SINK));
    }
    @Test public void malformedWakeRequestsNeverReachTransportOrManualPath()throws Exception{
        for(String invalid:new String[]{MATCH+";",MATCH+"a",MATCH.replace("3114","0"),
                MATCH.replace(SINK,""),MATCH+":12","wake:"+SINK+":-1"})
            assertThrows(IOException.class,()->SamsungDisplayProtocol.open(12,false,invalid,c->{fail();return "";}));
        assertThrows(IOException.class,()->SamsungDisplayProtocol.open(12,true,MATCH,c->{fail();return "";}));
        SamsungDisplayProtocol.open(12,false,MATCH,cmd->{
            assertTrue(cmd.indexOf("mWakefulness=Awake")>0);
            assertFalse(cmd.contains("dumpsys power | grep -q"));
            assertTrue(cmd.indexOf("mWakefulness=Awake")<cmd.indexOf("cmd device_state state 4"));
            assertFalse(cmd.contains("input -d") || cmd.contains("am start") || cmd.contains("KEYCODE_WAKEUP"));
            return "";
        });
    }
}
