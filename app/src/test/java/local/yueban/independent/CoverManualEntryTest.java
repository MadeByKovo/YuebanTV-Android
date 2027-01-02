package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
        cmd(){ test "$*" = 'display get-displays' && echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL,
        Display id 16: type EXTERNAL, state OFF}'; }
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
        return run(SamsungDisplayProtocol.bind(SamsungDisplayProtocol.ENTRY,16,"").trim(),SERVICES,dump);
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
        String result=SamsungDisplayProtocol.prepareManual(16,cmd->{
            actions.add("read");
            return run(cmd,SERVICES,standard()+PANEL);
        },()->actions.add("release"));
        assertEquals("home 3147",result);
        assertEquals(List.of("read","release"),actions);
        String sub=PANEL.replace(HOME,SUB);
        String before="(dumpsys window displays | awk -v mode=before -v wakeTask=3147 '"+SamsungDisplayProtocol.WINDOWS+"') || echo rejected";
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
        String result=SamsungDisplayProtocol.prepareManual(16,cmd->run(cmd,SERVICES,INNER+panels.remove()),()->{fail();return false;});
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
        String result=SamsungDisplayProtocol.prepareManual(16,cmd->{
            calls.add("read");
            assertEquals(SamsungDisplayProtocol.bind(SamsungDisplayProtocol.ENTRY,16,"").trim(),cmd.trim());
            return run(cmd,SERVICES,INNER+PANEL);
        },()->calls.add("release"));
        assertEquals("samsung 2944",result);
        assertEquals(List.of("read","read","release"),calls);
    }
    @Test public void existingHomeOrPlayerNeverRestarts()throws Exception{
        for(String target:List.of(HOME,VIDEO)){
            List<String> actions=new ArrayList<>();
            String result=SamsungDisplayProtocol.prepareManual(16,cmd->{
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
            assertEquals("",SamsungDisplayProtocol.prepareManual(16,cmd->run(cmd,svc,INNER+PANEL),()->{fail();return false;}));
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
            assertEquals("",SamsungDisplayProtocol.prepareManual(16,c->answer,()->{fail();return false;}));
        }
        for(String answer:List.of("samsung 2945","unavailable","keep","home 3144","")){
            Queue<String> rows=new ArrayDeque<>(List.of("samsung 2944",answer));
            assertEquals("",SamsungDisplayProtocol.prepareManual(16,c->rows.remove(),()->{fail();return false;}));
            assertTrue(rows.isEmpty());
        }
        for(String answer:List.of("samsung 2944","home 42","keep")){
            List<String> releases=new ArrayList<>();
            assertEquals("",SamsungDisplayProtocol.prepareManual(16,c->answer,()->{releases.add("release");return false;}));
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
                +SamsungDisplayProtocol.WINDOWS+"') || echo rejected",SERVICES,dump);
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
        // No launch or ready receipt. Keep the exact Home task during the window gap.
        assertEquals("pending local.yueban.android:t3333}",mode("source",active.replace("Window{99 u0 "+HOME+"}","null")+SUBHOME));
        for(String inner:List.of(active.replace("99 u0 "+HOME,"99 u0 "+VIDEO),active.replace("88 u0","88 u10"))){
            assertEquals("rejected",mode("source",inner+SUBHOME));
        }
        assertEquals("rejected",mode("source",active+PANEL));
    }
    @Test public void samsungNeverQualifiesForWakeInputOrAutomaticHandoff()throws Exception{
        for(String mode:List.of("before","ready","key","manual","manualready")){
            String panel=PANEL.replace(HOME,mode.equals("key")?HOME.replace("HomeActivity","CoverRemoteActivity"):mode.startsWith("manual")?HOME:SUB);
            String row=run("(dumpsys window displays | awk -v mode="+mode+" '"+SamsungDisplayProtocol.WINDOWS+"') || echo rejected",SERVICES,INNER+panel);
            assertEquals("rejected",row);
        }
    }
    @Test public void onlyOneAppLaunchAfterConcurrentGuardThenReadReady()throws Exception{
        List<String> steps=new ArrayList<>();
        String receipt=SamsungDisplayProtocol.openFromSamsung(16,2944,cmd->{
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
            String result=SamsungDisplayProtocol.openFromSamsung(16,2944,c->reply,()->{fail();return false;});
            assertEquals(reply.equals("OK")?"OK":"",result);
        }
        assertEquals("",SamsungDisplayProtocol.openFromSamsung(16,2944,c->"OPEN /data/local/tmp/yueban-fold.abc123",()->false));
        assertThrows(java.io.IOException.class,()->SamsungDisplayProtocol.openFromSamsung(16,0,c->{fail();return "";},()->true));
        assertThrows(java.io.IOException.class,()->SamsungDisplayProtocol.openFromSamsung(1,2944,c->{fail();return "";},()->true));
    }
    // Execute the full state transition with local stand-ins for Android services.
    private static String watch(String initial,String after,String resume,String policy)throws Exception{
        return watch(initial,after,resume,policy,List.of(),"");
    }
    // Feed distinct snapshots to repeated reads in the same poll. Once a start
    // is requested, use RESTORED instead, so an unnecessary launch fails the test.
    private static String watch(String initial,String after,String resume,String policy,
                                List<String> frames,String interrupt)throws Exception{
        String harness="""
            dir=$1
            sleep(){ :; }
            flock(){ return 0; }
            cmd(){
              case "$*" in
                'display get-displays')
                  [ "$INTERRUPT" != unplug ] || [ ! -f "$dir/../sample" ] || return 1
                  echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL,
        Display id 16: type EXTERNAL, state ON}' ;;
                'device_state state 4') active=1; echo wake ;;
                'device_state state reset')
                  if [ "$INTERRUPT" = last ] && [ -f "$dir/start" ]; then echo unexpected-start; fi
                  echo reset ;;
                'package resolve-activity '*) echo "$DEFAULT" ;;
                *) exit 1 ;;
              esac
            }
            dumpsys(){
              case "$*" in
                device_state)
                  if [ "$INTERRUPT" = unfold ] && [ -f "$dir/../sample" ]; then
                    echo 'mBaseState=Optional[DeviceState{identifier=2, name="OPEN"}]'
                  else
                    echo 'mBaseState=Optional[DeviceState{identifier=0, name="CLOSED"}]'
                  fi
                  if [ "$active" = 1 ]; then
                    if [ "$INTERRUPT" = state ] && [ -f "$dir/../sample" ]; then
                      echo 'mCommittedState=Optional[DeviceState{identifier=0, '
                    else
                      echo 'mCommittedState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
                    fi
                    if [ "$INTERRUPT" = override ] && [ -f "$dir/../sample" ]; then
                      echo 'mOverrideState=Optional.empty'; return
                    fi
                    echo 'mOverrideState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
                  else
                    echo 'mOverrideState=Optional.empty'
                    echo '4=DeviceState{identifier=4, name="CONCURRENT_INNER_DEFAULT"}'
                  fi ;;
                'window displays')
                  if [ -f "$dir/start" ]; then printf '%s' "$RESTORED"
                  elif [ "$active" = 1 ] && [ "$COUNT" -gt 0 ]; then
                    n=0
                    if [ -f "$dir/../sample" ]; then read -r n < "$dir/../sample"; fi
                    n=$((n+1))
                    echo "$n" > "$dir/../sample"
                    [ "$n" -le "$COUNT" ] || n=$COUNT
                    cat "$dir/../frame$n"
                  elif [ "$active" = 1 ]; then printf '%s' "$SOURCE"
                  else printf '%s' "$INITIAL"; fi ;;
                'window policy')
                  [ "$INTERRUPT" != lock ] || [ ! -f "$dir/../sample" ] || return 1
                  echo 'inputRestricted=false' ;;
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
        String script=SamsungDisplayProtocol.bind(SamsungDisplayProtocol.COLD_WATCH.replace("%HOME_TASK%","2944"),16,"")
                .replace("exec 0<>/data/local/tmp/yueban-fold.lock",":")
                .replace(SamsungDisplayProtocol.WATCH_LOOP,"cat \"$dir/ready\"\n");
        assertFalse(script.contains("/data/") || script.contains("am start") || script.contains("input -d"));
        Path temp=Files.createTempDirectory("entry-");
        try{
            Path dir=Files.createDirectory(temp.resolve("watch"));
            for(int i=0;i<frames.size();i++)Files.writeString(temp.resolve("frame"+(i+1)),frames.get(i));
            ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",harness+script,"cover",dir.toString());
            b.environment().put("COUNT",String.valueOf(frames.size()));
            b.environment().put("INTERRUPT",interrupt);
            b.environment().put("INITIAL",initial+SUBHOME);
            b.environment().put("SOURCE",after+SUBHOME);
            b.environment().put("RESTORED",resume+SUBHOME);
            b.environment().put("DEFAULT",policy);
            Process p=b.redirectErrorStream(true).start();
            assertTrue(p.waitFor(6,TimeUnit.SECONDS));
            String out=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
            assertFalse(out,Files.exists(dir));
            if(!frames.isEmpty()){
                int reads=Integer.parseInt(Files.readString(temp.resolve("sample")).trim());
                // 16 polls, up to two reads each, plus one start -> Home recheck.
                assertTrue("bounded source probes: "+reads,reads<=33);
                if("timeout".equals(interrupt))assertEquals(16,reads);
                if("boundary".equals(interrupt))assertEquals(33,reads);
                if("override".equals(interrupt)||"state".equals(interrupt))assertEquals(1,reads);
            }
            return out;
        }finally{
            try(var files=Files.list(temp)){
                for(Path path:files.toList())Files.deleteIfExists(path);
            }
            Files.delete(temp);
        }
    }
    private static final String SHELL=focused(SAMSUNG,2944), YUEBAN=focused(HOME,3333);
    private static final String NO_APP=SUBHOME.replace("mFocusedApp=ActivityRecord{240400996 u0 "+SUB+" t4}","mFocusedApp=null");
    private static final String BLANK=NO_APP.replace("Window{994568c u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity}","null");
    private static final String READY=YUEBAN+SUBHOME, EXPECT_OK="wake\nOK newtask sink\nreset", STOP="wake\nreset";
    private static String automatic(String... frames)throws Exception{
        return watch(INNER,"",focused(VIDEO,22),HOME,List.of(frames),"");
    }
    @Test public void explicitCoverFocusGapWaitsWithoutAuthorizingStartOrReady()throws Exception{
        for(String panel:List.of(BLANK,NO_APP)){
            assertEquals("wait",mode("source",SHELL+panel));
            assertEquals("pending local.yueban.android:t3333}",mode("source",YUEBAN+panel));
        }
    }
    @Test public void waitsForSubHomeAndReusesAlreadyRestoredDesktop()throws Exception{
        assertEquals(EXPECT_OK,automatic(YUEBAN+BLANK,YUEBAN+NO_APP,READY));
    }
    @Test public void transientGapBeforeSamsungRequestStillOpensOnce()throws Exception{
        assertEquals(EXPECT_OK,watch(INNER,"",YUEBAN,HOME,
                List.of(SHELL+NO_APP,SHELL+BLANK,SHELL+SUBHOME),""));
    }
    @Test public void systemRestoresYuebanBetweenStartChecksWithoutAnotherLaunch()throws Exception{
        assertEquals(EXPECT_OK,automatic(SHELL+SUBHOME,READY));
    }
    @Test public void secondStartCheckCanLoseFocusBeforeSystemRestore()throws Exception{
        assertEquals(EXPECT_OK,automatic(SHELL+SUBHOME,SHELL+BLANK,YUEBAN+NO_APP,READY));
    }
    @Test public void finalGapRechecksTheSameTaskWithoutLaunching()throws Exception{
        assertEquals(EXPECT_OK,automatic(READY,YUEBAN+BLANK,READY));
        assertEquals(EXPECT_OK,automatic(READY,YUEBAN.replace("Window{99 u0 "+HOME+"}","null")+SUBHOME,READY));
    }
    @Test public void missingMainWindowCannotLoseTheAlreadyObservedHomeTask()throws Exception{
        String gap=YUEBAN.replace("Window{99 u0 "+HOME+"}","null")+SUBHOME;
        assertEquals(EXPECT_OK,automatic(gap,READY));
        assertEquals(STOP,automatic(gap,focused(HOME,3344)+SUBHOME));
        assertEquals(STOP,automatic(READY,gap.replace("t3333","t3344"),READY));
        assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,List.of(gap,SHELL+SUBHOME),""));
    }
    @Test public void rechecksConcurrentOwnershipBeforeStartingAndConfirming()throws Exception{
        for(String reason:List.of("state","override")){
            String expected=reason.equals("override")?"wake":STOP;
            for(String first:List.of(READY,SHELL+SUBHOME))
                assertEquals(expected,watch(INNER,"",YUEBAN,HOME,List.of(first),reason));
        }
    }
    @Test public void repeatedFinalFocusLossConsumesOnlyTheOriginal16Polls()throws Exception{
        List<String> frames=new ArrayList<>(List.of(SHELL+SUBHOME));
        for(int i=0;i<16;i++){
            frames.add(READY);
            frames.add(YUEBAN+NO_APP);
        }
        frames.add(READY);
        assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,frames,"boundary"));
    }
    @Test public void finalPollMayConfirmHomeButCannotSubmitANewRequest()throws Exception{
        List<String> frames=new ArrayList<>(Collections.nCopies(15,SHELL+BLANK));
        frames.add(SHELL+SUBHOME);
        assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,frames,"last"));
        frames.set(15,READY);
        assertEquals(EXPECT_OK,watch(INNER,"",YUEBAN,HOME,frames,"last"));
    }
    @Test public void emptyFocusNeverBecomesPermissionAndKeepsOriginalDeadline()throws Exception{
        for(String frame:List.of(SHELL+BLANK,YUEBAN+NO_APP))
            assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,List.of(frame),"timeout"));
    }
    @Test public void neverAcceptsAnotherHomeTaskOrRevertsToSamsungAfterPending()throws Exception{
        for(String gap:List.of(YUEBAN+BLANK,YUEBAN+NO_APP)){
            assertEquals(STOP,automatic(gap,focused(HOME,3344)+SUBHOME));
            assertEquals(STOP,automatic(READY,gap,focused(HOME,3344)+SUBHOME));
            assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,List.of(gap,SHELL+SUBHOME),""));
        }
    }
    @Test public void abortsForConflictingWindowsEvenWhenTheCoverLosesFocus()throws Exception{
        for(String bad:List.of(focused(VIDEO,22),focused(SAMSUNG,33),
                YUEBAN.replace("99 u0 "+HOME,"99 u0 "+VIDEO),YUEBAN.replace("u0 ","u10 "),
                SHELL.replace("99 u0 com.sec.android.app.launcher/","99 u0 com.android.systemui/"))){
            assertEquals(STOP,automatic(bad+NO_APP,READY));
        }
    }
    @Test public void missingCoverOrUntrustedCoverDoesNotCountAsTransient()throws Exception{
        for(String panel:List.of("",PANEL,NO_APP.replace("mFocusedApp=null",""),
                BLANK.replace("mCurrentFocus=null",""),NO_APP.replace("u0 ","u10 "),
                SUBHOME.replace("u0 ","u10 "),NO_APP.replace("SubHomeActivity","NotificationShade"))){
            assertEquals(STOP,automatic(YUEBAN+panel,READY));
        }
    }
    @Test public void losesEligibilityOnLockUnfoldOrUnplugDuringGap()throws Exception{
        for(String reason:List.of("lock","unfold","unplug"))
            assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,List.of(SHELL+NO_APP,READY),reason));
    }
    @Test public void conflictingSecondStartCheckDoesNotLaunchOrWaitForAnotherApp()throws Exception{
        for(String second:List.of(focused(VIDEO,22)+SUBHOME,focused(SAMSUNG,44)+SUBHOME,YUEBAN+PANEL))
            assertEquals(STOP,watch(INNER,"",YUEBAN,HOME,List.of(SHELL+SUBHOME,second,READY),""));
    }
    @Test public void realSubHomeWithNoWindowStillConfirmsHome()throws Exception{
        assertEquals(EXPECT_OK,automatic(YUEBAN+SUBHOME.replace(
                "Window{994568c u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity}","null")));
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
        SamsungDisplayProtocol.open(16,false,"",cmd->{
            assertTrue(cmd.contains("wakeTask=\"3144\"") && cmd.contains("windows before") && cmd.contains("windows ready"));
            assertFalse(cmd.contains("am start") || cmd.contains("input -d"));
            return "OK";
        },3144);
        String probe="(dumpsys window displays | awk -v mode=ready -v wakeTask=3144 '"+SamsungDisplayProtocol.WINDOWS+"') || echo rejected";
        String after=PANEL.replace(HOME,SUB);
        assertEquals("rejected",run(probe,SERVICES,own()+after));
        String ready="Display: mDisplayId=0 (organized)\nmFocusedApp=ActivityRecord{88 u0 "+HOME+" t3144}\nmCurrentFocus=Window{99 u0 "+HOME+"}\n";
        assertEquals("ok local.yueban.android:t3144}",run(probe,SERVICES,ready+after));
        assertEquals("rejected",run(probe,SERVICES,ready.replace("t3144","t3145")+after));
        assertEquals("rejected",run(probe,SERVICES,ready.replace(HOME,VIDEO)+after));
    }
}
