package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Real focus selector and reconnect precheck. All system services below are fixtures. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35})
public class CoverResumeReceiptTest {
    private static final String APP="com.phoenix.read";
    private static final String HOME="local.yueban.android/local.yueban.independent.HomeActivity";
    private static final String PLAYER=APP+"/.Player";
    private static final String MIRROR="local.yueban.android/local.yueban.independent.CoverRemoteActivity";
    private static final String SUB="com.android.systemui/com.android.systemui.subscreen.SubHomeActivity";
    private static final String MOCK="""
        sleep(){ :; }
        flock(){ return 0; }
        cmd(){ echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL,
        Display id 34: type EXTERNAL,'; }
        sha256sum(){ shasum -a 256; }
        dumpsys(){
          case "$*" in
            device_state)
              echo 'mBaseState=DeviceState{identifier=0, name="CLOSED"}'
              if [ "$MODE" = mirror ]; then
                echo 'mCommittedState=DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}'
                echo 'mOverrideState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
              else
                echo 'mOverrideState=Optional.empty'
                echo '4=DeviceState{identifier=4, name="CONCURRENT_INNER_DEFAULT"}'
              fi ;;
            "window policy") echo 'inputRestricted=false' ;;
            power) echo "mWakefulness=Awake" ;;
            input) echo "Viewport EXTERNAL: displayId=34, uniqueId=local:$PHYSICAL," ;;
            "window displays")
              echo 'Display: mDisplayId=1 (organized)'
              echo "mFocusedApp=ActivityRecord{11 u0 $PANEL t1}"
              echo "mCurrentFocus=Window{12 u0 $PANEL}"
              echo 'Display: mDisplayId=0 (organized)'
              echo "mFocusedApp=ActivityRecord{33 u0 $FOREGROUND t$TASK}"
              echo "mCurrentFocus=Window{34 u0 $FOREGROUND}" ;;
            *) exit 70 ;;
          esac
        }
        """;
    private static String run(boolean probe,String expected,String front,int task,int screen)throws Exception{
        String guard=probe ? SamsungCoverInput.command(34,0,expected,0,true)
                : "(\n"+SamsungDisplayProtocol.bind(SamsungDisplayProtocol.PRECHECK,34,expected)
                    .replace("exec 0<>/data/local/tmp/yueban-fold.lock",":")+") && echo YES || echo NO";
        assertFalse(guard.contains("input -d") || guard.contains("/data/") || guard.contains("cmd device_state"));
        ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",MOCK+guard);
        b.environment().put("MODE",probe?"mirror":"reconnect");
        b.environment().put("PANEL",probe?MIRROR:SUB);
        b.environment().put("FOREGROUND",front);
        b.environment().put("TASK",Integer.toString(task));
        b.environment().put("PHYSICAL",Integer.toString(screen));
        Process p=b.redirectErrorStream(true).start();
        String out=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertEquals(out,0,p.waitFor());
        return out;
    }
    private static String digest(String pkg,int task){
        String sink=BindingStatusAccess.digest("uniqueId=local:137,\n".getBytes(StandardCharsets.UTF_8));
        return CoverSession.resumeDigest(sink,pkg,"t"+task+"}");
    }
    @Test public void onlyBoundPlayerOrExactHomeCarriesTask()throws Exception{
        assertEquals("OK t314}",run(true,APP,PLAYER,314,137));
        assertEquals("WAIT",run(true,APP,HOME,314,137));
        assertEquals("WAIT",run(true,null,PLAYER,314,137));
        assertEquals("OK",run(true,null,"org.example.video/.Player",314,137));
        assertEquals("OK",run(true,null,HOME.replace("HomeActivity","PhonePairActivity"),314,137));
        assertEquals("OK t88}",run(true,null,HOME,88,137));
    }
    @Test public void sameTvSameConfirmedTaskMayReconnectAfterOpeningPlayer()throws Exception{
        String player=digest(APP,314);
        assertTrue(player.matches("[0-9a-f]{64}"));
        assertEquals("YES",run(false,player,PLAYER,314,137));
        assertEquals("NO",run(false,player,PLAYER,315,137));
        assertEquals("NO",run(false,player,PLAYER,314,138));
        assertEquals("NO",run(false,player,HOME,314,137));
        String home=digest(null,88);
        assertEquals("NO",run(false,home,PLAYER,314,137));
        assertEquals("YES",run(false,home,HOME,88,137));
    }
    @Test public void invalidReceiptsCannotAuthorizeResume(){
        assertEquals("",CoverSession.resumeDigest("",APP,"t1}"));
        assertEquals("",CoverSession.resumeDigest("a".repeat(64),APP,"t-1}"));
        assertEquals("",CoverSession.resumeDigest("a".repeat(64),"com.android.settings","t1}"));
        assertEquals("",CoverSession.resumeDigest("a".repeat(64),"local.yueban.android","t1}"));
    }

    private String initialLookup(String available,String count)throws Exception{
        String mock=MOCK.replace("input) echo","input) echo lookup >&2; [ \"$attempt\" -ge "+available+" ] || return 0; echo");
        String guard=SamsungDisplayProtocol.bind(SamsungDisplayProtocol.PRECHECK,34,"").replace("exec 0<>/data/local/tmp/yueban-fold.lock",":");
        assertFalse(guard.contains("input -d")||guard.contains("cmd device_state")||guard.contains("/data/"));
        ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",mock+"(\n"+guard+"\necho \"OK $token $sink\"\n)");
        b.environment().put("MODE","reconnect");b.environment().put("PANEL",SUB);
        b.environment().put("FOREGROUND",HOME);b.environment().put("TASK","88");b.environment().put("PHYSICAL","137");
        Process p=b.start();
        String result=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        String trace=new String(p.getErrorStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(0,p.waitFor());
        assertEquals(count,Long.toString(trace.lines().count()));
        return result;
    }
    @Test public void latePhysicalViewportIsRetriedOnlyWhenMissing()throws Exception{
        String immediate=initialLookup("1","1");
        assertTrue(immediate.matches("OK [0-9a-f]{64} [0-9a-f]{64}"));
        assertEquals(immediate,initialLookup("2","2"));
        assertEquals(immediate,initialLookup("3","3"));
        assertEquals("OK",initialLookup("4","3"));
    }
    // Verify the exact same shell precheck without executing any display
    // command. The extra digest belongs to a just-resumed Home, not a player.
    private static final String TOP=" * Task{100 #57 type=home U=0 visible=true mode=fullscreen }\n"
            +" * ActivityRecord{33 u0 "+HOME+" t57}";
    private static final String FOCUSED="mFocusedApp=ActivityRecord{33 u0 "+HOME+" t57}\n"
            +"mCurrentFocus=Window{34 u0 "+HOME+"}\n"+TOP;
    private static boolean returned(String snapshot,int physical,boolean ready)throws Exception{
        String sink=BindingStatusAccess.digest("uniqueId=local:137,\n".getBytes(StandardCharsets.UTF_8));
        String match=BindingStatusAccess.digest(("cover-home "+sink+" local.yueban.android:t57}\n")
                .getBytes(StandardCharsets.UTF_8));
        String precheck=SamsungDisplayProtocol.bind(SamsungDisplayProtocol.PRECHECK,34,match)
                .replace("exec 0<>/data/local/tmp/yueban-fold.lock",":");
        assertFalse(precheck.contains("/data/") || precheck.contains("cmd device_state state"));
        String services=MOCK.replace("case \"$*\" in",
                "case \"$*\" in\n power) echo '  mWakefulness=Awake' ;;")
                .replace("echo \"mFocusedApp=ActivityRecord{33 u0 $FOREGROUND t$TASK}\"",
                        "printf '%s\\n' \"$SNAPSHOT\"")
                .replace("echo \"mCurrentFocus=Window{34 u0 $FOREGROUND}\"",":");
        String after=ready?"[ \"$(windows ready)\" = \"ok $original\" ] || exit 1\n":"";
        ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",services+"(\n"+precheck+after+") && echo YES || echo NO");
        b.environment().put("PANEL",SUB);
        b.environment().put("PHYSICAL",Integer.toString(physical));
        b.environment().put("SNAPSHOT",snapshot);
        Process p=b.redirectErrorStream(true).start();
        String out=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertEquals(out,0,p.waitFor());
        assertTrue(out,out.equals("YES")||out.equals("NO"));
        return out.equals("YES");
    }
    @Test public void unconfirmedHomeRequiresExactOwnerWindowAndTask()throws Exception{
        assertTrue(returned(FOCUSED,137,true));
        assertFalse(returned(FOCUSED,138,false));
        for(String invalid:new String[]{
                FOCUSED.replace("57","58"), FOCUSED.replace(" u0 "," u10 "),
                FOCUSED.replace("U=0","U=10"),FOCUSED.replace("visible=true","visible=false"),
                FOCUSED.replace("mode=fullscreen","mode=split"),
                FOCUSED.replace("HomeActivity","PhonePairActivity"),FOCUSED.replace(HOME,PLAYER),
                FOCUSED.replace("34 u0 "+HOME,"34 u0 android/.Dialog"),
                FOCUSED.replace("#57","#99"),FOCUSED.replace(TOP,"")
        })assertFalse(invalid,returned(invalid,137,false));
    }
    @Test public void sleepingHomeWithoutWindowIsOnlyAPreliminaryMatch()throws Exception{
        String sleeping="mSleeping=true\nmFocusedApp=null\nmCurrentFocus=null\n"+TOP;
        assertTrue(returned(sleeping,137,false));
        assertFalse(returned(sleeping,137,true));
        assertFalse(returned(sleeping.replace("mSleeping=true","mSleeping=false"),137,false));
        assertFalse(returned(sleeping.replace("mode=fullscreen","mode=freeform"),137,false));
    }

    @Test public void sleepingGuardRejectsSamePhysicalTaskBeforeOpening()throws Exception{
        String request=SamsungDisplayProtocol.bind(SamsungDisplayProtocol.PRECHECK,34,digest(APP,314))
                .replace("exec 0<>/data/local/tmp/yueban-fold.lock",":");
        assertFalse(request.contains("/data/") || request.contains("cmd device_state"));
        for(String power:new String[]{"Awake","Dozing","Asleep",""}){
            ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",MOCK.replace("mWakefulness=Awake","mWakefulness="+power)
                    +"(\n"+request+") && echo YES || echo NO");
            b.environment().put("MODE","reconnect");b.environment().put("PANEL",SUB);
            b.environment().put("FOREGROUND",PLAYER);b.environment().put("TASK","314");b.environment().put("PHYSICAL","137");
            Process p=b.redirectErrorStream(true).start();
            String answer=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
            assertEquals(0,p.waitFor());
            assertEquals("Awake".equals(power)?"YES":"NO",answer);
        }
    }
}
