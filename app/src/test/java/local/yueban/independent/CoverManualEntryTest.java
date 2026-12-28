package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Replay the SM-F731B post-upgrade task stack. Service calls are local fixtures. */
public class CoverManualEntryTest {
    private static final String SAMSUNG="com.sec.android.app.launcher/.activities.LauncherActivity";
    private static final String HOME="local.yueban.android/local.yueban.independent.HomeActivity";
    private static final String VIDEO="com.phoenix.read/com.dragon.read.pages.main.MainFragmentActivity";
    private static final String SUB="com.android.systemui/.subscreen.SubHomeActivity";
    private static final String PANEL="""
        Display: mDisplayId=1 (organized)
          mSleeping=false mAllSleepTokens=[]
          mCurrentFocus=Window{994568c u0 %s}
          mFocusedApp=ActivityRecord{240400996 u0 %s t3143}
        """.formatted(HOME,HOME);
    private static final String INNER="""
        Display: mDisplayId=16 (organized)
          mSleeping=true mAllSleepTokens=[]
          mCurrentFocus=null
          mFocusedApp=null
        Display: mDisplayId=0 (organized)
          mSleeping=true mAllSleepTokens=[{"Display-off"}]
          mCurrentFocus=null
          mFocusedApp=null
              * Task{374fe85 #1 type=home U=0 visible=true visibleRequested=false mode=fullscreen translucent=false sz=1}
                * Task{e1f8609 #2944 type=home I=%s U=0 rootTaskId=1 visible=true visibleRequested=false mode=fullscreen translucent=false sz=1}
                  * ActivityRecord{121033819 u0 %s t2944}
              * Task{8e511d #3128 type=standard A=10374:com.phoenix.read U=0 visible=false visibleRequested=false mode=fullscreen sz=1}
                * ActivityRecord{64703476 u0 %s t3128}
        """.formatted(SAMSUNG,SAMSUNG,VIDEO);
    private static final String SERVICES="""
        cmd(){ test "$*" = 'display get-displays' && echo 'Display id 16: DisplayInfo{type EXTERNAL, state OFF}'; }
        dumpsys(){
          case "$*" in
            device_state) echo 'mBaseState=Optional[DeviceState{identifier=0, name="CLOSED"}]
        mOverrideState=Optional.empty
        mDeviceStates={4=DeviceState{identifier=4, name="CONCURRENT_INNER_DEFAULT"}}' ;;
            'window policy') echo 'inputRestricted=false' ;;
            'window displays') printf '%s' "$WINDOWS" ;;
            *) exit 70 ;;
          esac
        }
        """;
    private static String run(String command,String services,String dump)throws Exception{
        assertFalse(command.contains("am start") || command.contains("input -") || command.contains("cmd device_state"));
        ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",services+PermissionShellOutput.command(command));
        b.environment().put("WINDOWS",dump);
        Process p=b.redirectErrorStream(true).start();
        assertTrue(p.waitFor(5,TimeUnit.SECONDS));
        String output=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(output,0,p.exitValue());
        return Objects.requireNonNull(PermissionShellOutput.completed(output)).trim();
    }
    private static String check(String dump)throws Exception{
        return run(CoverSession.bind(CoverSession.ENTRY,16,"").trim(),SERVICES,dump);
    }
    private static String own(){return INNER.replace(SAMSUNG,HOME).replace("2944","3144");}
    private static String standard(){
        // Same stack as 731B, with a separate app task above the sleeping
        // Samsung launcher. The cover launcher's task is still on display 1.
        String task="      * Task{aabb #3147 type=standard A=10372:local.yueban.android U=0 visible=true visibleRequested=false mode=fullscreen translucent=false sz=1}\n"
                +"        * ActivityRecord{9988 u0 "+HOME+" t3147}\n";
        return INNER.replace("      * Task{374fe85",task+"      * Task{374fe85");
    }
    @Test public void explicitStandardTaskAboveSleepingSamsungMustSurviveHandoff()throws Exception{
        List<String> actions=new ArrayList<>();
        String result=CoverSession.prepareManual(16,cmd->{
            actions.add("read");
            return run(cmd,SERVICES,standard()+PANEL);
        },()->actions.add("release"));
        assertEquals("home 3147",result);
        assertEquals(List.of("read","release"),actions);
        String sub=PANEL.replace(HOME,SUB);
        String before="(dumpsys window displays | awk -v mode=before -v wakeTask=3147 '"+CoverSession.WINDOWS+"') || echo rejected";
        String row="ok local.yueban.android:t3147}";
        assertEquals(row,run(before,SERVICES,standard()+sub));
        assertEquals("rejected",run(before,SERVICES,INNER+sub));
        String ready=before.replace("mode=before","mode=ready");
        String focused=standard().replace("mDisplayId=0 (organized)\n  mSleeping=true mAllSleepTokens=[{\"Display-off\"}]\n  mCurrentFocus=null\n  mFocusedApp=null",
                "mDisplayId=0 (organized)\n  mSleeping=false\n  mCurrentFocus=Window{abc u0 "+HOME+"}\n  mFocusedApp=ActivityRecord{9988 u0 "+HOME+" t3147}");
        assertEquals(row,run(ready,SERVICES,focused+sub));
        assertEquals("rejected",run(ready,SERVICES,focused.replace("t3147","t3143")+sub));
    }
    @Test public void redirectedToSamsungLike277NeverReleasesOrTriesAgain()throws Exception{
        String sub=PANEL.replace(HOME,SUB).replace("t3143","t4");
        Queue<String> panels=new ArrayDeque<>(List.of(PANEL,sub));
        String result=CoverSession.prepareManual(16,cmd->run(cmd,SERVICES,INNER+panels.remove()),()->{fail();return false;});
        assertEquals("",result);
        assertTrue(panels.isEmpty());
    }
    @Test public void migratingCoverRootIsNeverAcceptedAsAnotherTask()throws Exception{
        assertEquals("unavailable",check(standard().replace("3147","3143")+PANEL));
        assertEquals("unavailable",check(standard().replace("9988 u0","9988 u10")+PANEL));
    }
    @Test public void samsungBehindTheCoverRequestsHomeOnceBeforeReleasingLauncher()throws Exception{
        // Hand off one verified task number. The sleeping source must not
        // receive a HOME request while the cover launcher still owns focus.
        List<String> calls=new ArrayList<>();
        String result=CoverSession.prepareManual(16,cmd->{
            calls.add("read");
            assertEquals(CoverSession.bind(CoverSession.ENTRY,16,"").trim(),cmd.trim());
            return run(cmd,SERVICES,INNER+PANEL);
        },()->calls.add("release"));
        assertEquals("samsung 2944",result);
        assertEquals(List.of("read","read","release"),calls);
    }
    @Test public void existingHomeOrPlayerNeverRestarts()throws Exception{
        for(String target:List.of(HOME,VIDEO)){
            List<String> actions=new ArrayList<>();
            String result=CoverSession.prepareManual(16,cmd->{
                actions.add("read");
                return run(cmd,SERVICES,INNER.replace(SAMSUNG,target)+PANEL);
            },()->actions.add("release"));
            assertEquals(target.equals(HOME)?"home 2944":"keep",result);
            assertEquals(List.of("read","release"),actions);
        }
    }
    @Test public void policyFoldOutputAndOtherOverridesAreRequiredBeforeRelease()throws Exception{
        for(String svc:List.of(SERVICES.replace("CLOSED","OPENED"),SERVICES.replace("16:","17:"),
                SERVICES.replace("inputRestricted=false","inputRestricted=true"),
                SERVICES.replace("Optional.empty","Optional.busy"),SERVICES.replace("CONCURRENT_INNER_DEFAULT","UNSUPPORTED"))){
            assertEquals("",CoverSession.prepareManual(16,cmd->run(cmd,svc,INNER+PANEL),()->{fail();return false;}));
        }
    }
    @Test public void onlyVisibleSleepingPrimarySamsungHomeWithMatchingTaskIsEligible()throws Exception{
        for(String dump:List.of(INNER.replace("visible=true","visible=false"),INNER.replace("mode=fullscreen","mode=freeform"),
                INNER.replace("t2944","t1933"),INNER.replace("u0 ","u10 "),INNER.replace("type=home","type=standard"),
                INNER.replace("mSleeping=true","mSleeping=false"),INNER.replace("mCurrentFocus=null","mCurrentFocus=Window{bb u0 com.android.systemui/.Dialog}"),
                INNER.replace(SAMSUNG,"com.android.settings/.Settings"),INNER.replace("LauncherActivity","RecentsActivity"),
                INNER.replace("mDisplayId=0","mDisplayId=3"),INNER.replace("2944","3143"))){
            assertEquals(dump,"unavailable",check(dump+PANEL));
        }
    }
    @Test public void cannotStartFromAnotherPanelOrDialog()throws Exception{
        for(String panel:List.of(PANEL.replace(HOME,SUB),PANEL.replace("u0 ","u10 "),
                PANEL.replace("mDisplayId=1","mDisplayId=2"),PANEL.replace("994568c u0 "+HOME,"994568c u0 com.android.systemui/.Dialog"),
                PANEL.replace("Window{994568c u0 "+HOME+"}","null"))){
            assertEquals("unavailable",check(INNER+panel));
        }
    }
    @Test public void noReleaseAfterDenialTimeoutOrPlayerReplacement()throws Exception{
        for(String answer:List.of("samsung","samsung 0","samsung 2944;","unavailable","home 0","home 12;","home 3\nkeep")){
            assertEquals("",CoverSession.prepareManual(16,c->answer,()->{fail();return false;}));
        }
        for(String answer:List.of("samsung 2945","unavailable","keep","home 3144","")){
            Queue<String> rows=new ArrayDeque<>(List.of("samsung 2944",answer));
            assertEquals("",CoverSession.prepareManual(16,c->rows.remove(),()->{fail();return false;}));
            assertTrue(rows.isEmpty());
        }
        for(String answer:List.of("samsung 2944","home 42","keep")){
            List<String> releases=new ArrayList<>();
            assertEquals("",CoverSession.prepareManual(16,c->answer,()->{releases.add("release");return false;}));
            assertEquals(List.of("release"),releases);
        }
    }
    private static final String SUBHOME=PANEL.replace(HOME,SUB).replace("t3143","t4")
            .replace("994568c u0 "+SUB,"994568c u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity");
    private static String focused(String app,int task){
        String window=app.equals(SAMSUNG)?"com.sec.android.app.launcher/com.sec.android.app.launcher.activities.LauncherActivity":app;
        return "Display: mDisplayId=0 (organized)\nmSleeping=false mAllSleepTokens=[]\n"
                +"mFocusedApp=ActivityRecord{88 u0 "+app+" t"+task+"}\nmCurrentFocus=Window{99 u0 "+window+"}\n";
    }
    private static String mode(String name,String dump)throws Exception{
        return run("(dumpsys window displays | awk -v mode="+name+" -v wakeTask=2944 '"
                +CoverSession.WINDOWS+"') || echo rejected",SERVICES,dump);
    }
    @Test public void coldRequiresOriginalSleepingSamsungRootAndSubHome()throws Exception{
        assertEquals("ok com.sec.android.app.launcher:t2944}",mode("cold",INNER+SUBHOME));
        for(String inner:List.of(INNER.replace("2944","2945"),INNER.replace("t2944","t2945"),
                INNER.replace("mSleeping=true","mSleeping=false"),INNER.replace("visible=true","visible=false"),
                INNER.replace("type=home","type=standard"),INNER.replace(SAMSUNG,VIDEO),own(),standard())){
            assertEquals("rejected",mode("cold",inner+SUBHOME));
        }
        assertEquals("rejected",mode("cold",INNER+PANEL));
    }
    @Test public void sourceOnlyRequestsStartOnTheSameFocusedSamsungTask()throws Exception{
        String samsung=focused(SAMSUNG,2944);
        assertEquals("start",mode("source",samsung+SUBHOME));
        assertEquals("wait",mode("source",INNER+SUBHOME));
        assertEquals("wait",mode("source",samsung.replace("Window{99 u0 com.sec.android.app.launcher/com.sec.android.app.launcher.activities.LauncherActivity}","null")+SUBHOME));
        for(String inner:List.of(focused(SAMSUNG,2945),focused(VIDEO,2944),
                samsung.replace("99 u0 com.sec.android.app.launcher/","99 u0 com.android.systemui/"))){
            assertEquals("rejected",mode("source",inner+SUBHOME));
        }
        assertEquals("rejected",mode("source",samsung+PANEL));
    }
    @Test public void sourceReportsActualYuebanTaskOnlyWithBothWindowsVerified()throws Exception{
        String active=focused(HOME,3333);
        assertEquals("ok local.yueban.android:t3333}",mode("source",active+SUBHOME));
        assertEquals("wait",mode("source",own()+SUBHOME));
        assertEquals("wait",mode("source",active.replace("Window{99 u0 "+HOME+"}","null")+SUBHOME));
        for(String inner:List.of(active.replace("99 u0 "+HOME,"99 u0 "+VIDEO),active.replace("88 u0","88 u10"))){
            assertEquals("rejected",mode("source",inner+SUBHOME));
        }
        assertEquals("rejected",mode("source",active+PANEL));
    }
    @Test public void samsungNeverQualifiesForWakeInputOrAutomaticHandoff()throws Exception{
        for(String mode:List.of("before","ready","key","manual","manualready")){
            String panel=PANEL.replace(HOME,mode.equals("key")?HOME.replace("HomeActivity","CoverRemoteActivity"):mode.startsWith("manual")?HOME:SUB);
            String row=run("(dumpsys window displays | awk -v mode="+mode+" '"+CoverSession.WINDOWS+"') || echo rejected",SERVICES,INNER+panel);
            assertEquals("rejected",row);
        }
    }
    @Test public void onlyOneAppLaunchAfterConcurrentGuardThenReadReady()throws Exception{
        List<String> steps=new ArrayList<>();
        String receipt=CoverSession.openFromSamsung(16,2944,cmd->{
            assertFalse(cmd.contains("am start") || cmd.contains("input -d"));
            if(steps.isEmpty()){
                assertTrue(cmd.contains("windows cold") && cmd.contains("wakeTask=\"2944\""));
                assertTrue(cmd.indexOf("cmd device_state state 4")<cmd.indexOf("windows source"));
                steps.add("watch");return "OPEN /data/local/tmp/yueban-fold.abc123";
            }
            assertTrue(cmd.startsWith("(dir=/data/local/tmp/yueban-fold.abc123;"));
            assertFalse(cmd.contains("cmd device_state") || cmd.contains("start"));
            steps.add("receipt");return "OK";
        },()->steps.add("app"));
        assertEquals("OK",receipt);
        assertEquals(List.of("watch","app","receipt"),steps);
    }
    @Test public void noStartOnAutoRestoreBadMarkerOrChangedLease()throws Exception{
        for(String reply:List.of("OK","","OPEN /tmp/other","OPEN /data/local/tmp/yueban-fold.abc123;","OPEN /data/local/tmp/yueban-fold.abc123\nOK")){
            String result=CoverSession.openFromSamsung(16,2944,c->reply,()->{fail();return false;});
            assertEquals(reply.equals("OK")?"OK":"",result);
        }
        assertEquals("",CoverSession.openFromSamsung(16,2944,c->"OPEN /data/local/tmp/yueban-fold.abc123",()->false));
        assertThrows(java.io.IOException.class,()->CoverSession.openFromSamsung(16,0,c->{fail();return "";},()->true));
        assertThrows(java.io.IOException.class,()->CoverSession.openFromSamsung(1,2944,c->{fail();return "";},()->true));
    }
    // Execute the full state transition with local stand-ins for Android services.
    private static String watch(String initial,String after,String resume,String policy)throws Exception{
        String harness="""
            dir=$1
            sleep(){ :; }
            flock(){ return 0; }
            cmd(){
              case "$*" in
                'display get-displays') echo 'Display id 16: DisplayInfo{type EXTERNAL, state ON}' ;;
                'device_state state 4') active=1; echo wake ;;
                'device_state state reset') echo reset ;;
                'package resolve-activity '*) echo "$DEFAULT" ;;
                *) exit 1 ;;
              esac
            }
            dumpsys(){
              case "$*" in
                device_state)
                  echo 'mBaseState=Optional[DeviceState{identifier=0, name="CLOSED"}]'
                  if [ "$active" = 1 ]; then
                    echo 'mCommittedState=Optional[DeviceState{identifier=4, '
                    echo 'mOverrideState=Optional[DeviceState{identifier=4, '
                  else
                    echo 'mOverrideState=Optional.empty'
                    echo '4=DeviceState{identifier=4, name="CONCURRENT_INNER_DEFAULT"}'
                  fi ;;
                'window displays')
                  if [ -f "$dir/start" ]; then printf '%s' "$RESTORED"
                  elif [ "$active" = 1 ]; then printf '%s' "$SOURCE"
                  else printf '%s' "$INITIAL"; fi ;;
                'window policy') echo 'inputRestricted=false' ;;
                input) echo 'Viewport EXTERNAL: displayId=16, uniqueId=local:137,' ;;
                *) exit 1 ;;
              esac
            }
            sha256sum(){
              IFS= read -r value
              case "$value" in
                'uniqueId=local:137,') echo 'sink' ;;
                'uniqueId=local:137, local.yueban.android:t3333}') echo 'newtask' ;;
                *) echo 'wrong' ;;
              esac
            }
            """;
        String script=CoverSession.bind(CoverSession.COLD_WATCH.replace("%HOME_TASK%","2944"),16,"")
                .replace("exec 0<>/data/local/tmp/yueban-fold.lock",":")
                .replace(CoverSession.WATCH_LOOP,"cat \"$dir/ready\"\n");
        assertFalse(script.contains("/data/") || script.contains("am start") || script.contains("input -d"));
        java.nio.file.Path temp=java.nio.file.Files.createTempDirectory("entry-");
        ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",harness+script,"cover",temp.toString());
        b.environment().put("INITIAL",initial+SUBHOME);
        b.environment().put("SOURCE",after+SUBHOME);
        b.environment().put("RESTORED",resume+SUBHOME);
        b.environment().put("DEFAULT",policy);
        Process p=b.redirectErrorStream(true).start();
        assertTrue(p.waitFor(6,TimeUnit.SECONDS));
        String out=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertFalse(out,java.nio.file.Files.exists(temp));
        return out;
    }
    @Test public void coldWatchBindsTheNewTaskAndSkipsAlreadyRestoredHome()throws Exception{
        String ok="wake\nOK newtask sink\nreset";
        assertEquals(ok,watch(INNER,focused(SAMSUNG,2944),focused(HOME,3333),HOME));
        assertEquals(ok,watch(INNER,focused(HOME,3333),focused(VIDEO,22),HOME));
    }
    @Test public void coldWatchDropsWrongTaskPlayerOrDefaultChangeAndCleansUp()throws Exception{
        String samsung=focused(SAMSUNG,2944);
        assertEquals("",watch(INNER.replace("2944","2948"),samsung,focused(HOME,3333),HOME));
        assertEquals("wake\nreset",watch(INNER,samsung,focused(HOME,3333),SAMSUNG));
        assertEquals("wake\nreset",watch(INNER,focused(VIDEO,33),focused(HOME,3333),HOME));
        assertEquals("wake\nreset",watch(INNER,samsung,focused(VIDEO,33),HOME));
    }
    @Test public void realHomeTaskIsBoundThroughWakeAndReady()throws Exception{
        CoverSession.open(16,false,"",cmd->{
            assertTrue(cmd.contains("wakeTask=\"3144\"") && cmd.contains("windows before") && cmd.contains("windows ready"));
            assertFalse(cmd.contains("am start") || cmd.contains("input -d"));
            return "OK";
        },3144);
        String probe="(dumpsys window displays | awk -v mode=ready -v wakeTask=3144 '"+CoverSession.WINDOWS+"') || echo rejected";
        String after=PANEL.replace(HOME,SUB);
        assertEquals("rejected",run(probe,SERVICES,own()+after));
        String ready="Display: mDisplayId=0 (organized)\nmFocusedApp=ActivityRecord{88 u0 "+HOME+" t3144}\nmCurrentFocus=Window{99 u0 "+HOME+"}\n";
        assertEquals("ok local.yueban.android:t3144}",run(probe,SERVICES,ready+after));
        assertEquals("rejected",run(probe,SERVICES,ready.replace("t3144","t3145")+after));
        assertEquals("rejected",run(probe,SERVICES,ready.replace(HOME,VIDEO)+after));
    }
}
