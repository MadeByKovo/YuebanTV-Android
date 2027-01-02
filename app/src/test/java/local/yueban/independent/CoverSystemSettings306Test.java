package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Replay the 731B window layout on a local shell. All services including input are fakes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class CoverSystemSettings306Test {
    private static final String PKG="com.android.settings", MENU=".homepage.SettingsHomepageActivity";
    private static final String PANEL="local.yueban.android/local.yueban.independent.CoverRemoteActivity";
    private static final String HOME="local.yueban.android/local.yueban.independent.HomeActivity";
    private static final String VIDEO="org.example.video";
    private static final String SERVICES="""
        cmd(){
          echo 'Display id 0: type INTERNAL, state ON,'
          echo 'Display id 1: type INTERNAL, state ON,'
          if [ "$CASE" != unplug ]; then echo 'Display id 9: type EXTERNAL, state OFF,'; fi
        }
        dumpsys(){
          case "$*" in
            'window policy')
              if [ "$CASE" = locked ]; then echo inputRestricted=true; else echo inputRestricted=false; fi ;;
            device_state)
              if [ "$CASE" = open ]; then echo 'mBaseState=Optional[DeviceState{identifier=2, name=OPEN}]'
              else echo "mBaseState=Optional[DeviceState{identifier=0, name='CLOSED', app_accessible=false}]"; fi
              echo "mCommittedState=Optional[DeviceState{identifier=4, name='CONCURRENT_INNER_DEFAULT', app_accessible=false}]"
              if [ "$CASE" != noLease ]; then
                echo "mOverrideState=Optional[DeviceState{identifier=4, name='CONCURRENT_INNER_DEFAULT', app_accessible=false}]"
              fi
              echo 'FoldingSensorPolicy:'
              echo '  mBaseState=0' ;;
            'window displays') printf '%s' "$WINDOWS" ;;
            *) return 1 ;;
          esac
        }
        input(){ echo "SEND $*"; [ "$CASE" != refused ]; }
        """;
    private static String window(String app,String focused){
        return "Display: mDisplayId=9 (organized)\nmCurrentFocus=null\nmFocusedApp=null\n"+
            "Display: mDisplayId=1 (organized)\nmCurrentFocus=null\n"+
            "mFocusedApp=ActivityRecord{aaa u0 "+PANEL+" t10}\n"+
            "Display: mDisplayId=0 (organized)\n"+
            "mCurrentFocus="+(focused==null?"null":"Window{bbb u0 "+focused+"}")+"\n"+
            "mFocusedApp=ActivityRecord{ccc u0 "+app+" t20}\n";
    }
    private static String page(String component){
        return window(PKG+"/"+component,PKG+"/"+PKG+component);
    }
    private static final String LIVE=page(MENU);
    private static String run(String script,String dump,String scenario)throws Exception{
        ProcessBuilder pb=new ProcessBuilder("/bin/sh","-c",SERVICES+script+" || echo DENIED");
        pb.environment().put("CASE",scenario);
        pb.environment().put("WINDOWS",dump);
        Process process=pb.redirectErrorStream(true).start();
        String result=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertEquals(result,0,process.waitFor());
        return result;
    }
    private static String key(int action,String dump,String scenario)throws Exception{
        return SamsungDisplayProtocol.command(9,action,script->run(script,dump,scenario));
    }
    private static String key(int action,String dump)throws Exception{return key(action,dump,"normal");}
    private static String probe(String dump)throws Exception{
        return run(SamsungCoverInput.command(9,0,null,0,true),dump,"normal");
    }
    @Test public void backLeavesSystemSettingsOnMirrorExactlyOnce()throws Exception{
        assertEquals("SEND -d 0 keyevent 4\nOK",key(6,LIVE));
    }
    @Test public void mirrorNavigationCenterAndHomeUseSourceNotHdmiOrPanel()throws Exception{
        int[] codes={0,19,20,21,22,23,4,3};
        for(int action:new int[]{1,2,3,4,5,7})
            assertEquals("SEND -d 0 keyevent "+codes[action]+"\nOK",key(action,LIVE));
    }
    @Test public void readOnlyStatusDoesNotRememberSettingsForReconnect()throws Exception{
        assertEquals("OK",probe(LIVE));
        assertEquals("OK t20}",probe(window(HOME,HOME)));
        assertEquals("",CoverSession.resumeDigest("a".repeat(64),PKG,"t20}"));
    }
    @Test public void ordinarySettingsShortcutsAcceptEquivalentComponentSpellings()throws Exception{
        for(String cls:new String[]{MENU,".Settings",".Settings$WifiSettingsActivity",".Settings$BluetoothSettingsActivity",
                ".Settings$StorageDashboardActivity",".Settings$DisplaySettingsActivity",".Settings$SoundSettingsActivity",
                ".Settings$ConnectionsSettingsActivity"}){
            String shortName=PKG+"/"+cls,fullName=PKG+"/"+PKG+cls;
            assertEquals(cls,"SEND -d 0 keyevent 20\nOK",key(2,window(shortName,fullName)));
            assertEquals(cls,"SEND -d 0 keyevent 23\nOK",key(5,window(fullName,shortName)));
            assertEquals(cls,"SEND -d 0 keyevent 4\nOK",key(6,window(fullName,fullName)));
        }
    }
    @Test public void nestedPagesCanExitButDoNotGainConfirmationOrTaskBinding()throws Exception{
        for(String cls:new String[]{".SubSettings",".Settings$ManageApplicationsActivity",".Settings$AccessibilitySettingsActivity"}){
            String dump=page(cls);
            assertEquals("SEND -d 0 keyevent 4\nOK",key(6,dump));
            assertEquals("SEND -d 0 keyevent 3\nOK",key(7,dump));
            assertEquals("DENIED",key(5,dump));
            assertEquals("WAIT",probe(dump));
        }
    }
    @Test public void losingOwnerWindowOrControllerBlocksEvenBack()throws Exception{
        for(String dump:new String[]{window(PKG+"/"+MENU,null),window(PKG+"/"+MENU,PKG+"/.SubSettings"),
                window(PKG+"/"+MENU,PKG+"/.homepage.SettingsHomepageActivityOverlay"),
                window(PKG+"/"+MENU,"com.android.systemui/.Dialog"),LIVE.replace(PANEL,HOME),
                LIVE.replace("bbb u0","bbb u10"),LIVE.replace("aaa u0","aaa u10"),
                LIVE.replace(" t20}"," invalid}"),LIVE.replace(" t20}"," t10}"),
                LIVE.replace("mCurrentFocus=null","mCurrentFocus=Window{dd u0 com.android.systemui/.Dialog}"),
                LIVE+"mCurrentFocus=Window{eee u0 "+PKG+"/"+MENU+"}\n",
                LIVE.replace("mFocusedApp=ActivityRecord{ccc","mFocusedApp=null\nmFocusedApp=ActivityRecord{ccc"),
                LIVE+"Display: mDisplayId=0 (organized)\n"}){
            assertEquals(dump,"DENIED",key(6,dump));
            assertEquals(dump,"WAIT",probe(dump));
        }
    }
    @Test public void newWindowNeverInheritsAnOlderSuccessfulProbe()throws Exception{
        assertEquals("OK",probe(LIVE));
        assertEquals("DENIED",key(5,window(PKG+"/"+MENU,"com.android.permissioncontroller/.GrantPermissionsActivity")));
        assertEquals("DENIED",key(6,LIVE.replace(PANEL,HOME)));
        assertEquals("SEND -d 0 keyevent 4\nOK",key(6,window(HOME,HOME)));
    }
    @Test public void systemDialogsAndCredentialActivitiesRemainProtected()throws Exception{
        for(String target:new String[]{"com.android.systemui/.SubHomeActivity","com.android.permissioncontroller/.GrantPermissionsActivity",
                "com.google.android.packageinstaller/.Install","com.sec.android.app.launcher/.activities.LauncherActivity",
                "com.android.settings/.password.ConfirmLockPassword","com.android.settings/.Player",
                "com.android.settings/.homepage.SettingsHomepageActivityOverlay"}){
            for(int action:new int[]{2,5,6,7})assertEquals(target,"DENIED",key(action,window(target,target)));
            assertEquals("WAIT",probe(window(target,target)));
        }
    }
    @Test public void keyRefusalNeverTriggersRetryOrDifferentDisplay()throws Exception{
        assertEquals("SEND -d 0 keyevent 4\nDENIED",key(6,LIVE,"refused"));
    }
    @Test public void lockUnfoldLossOfOverrideAndDisconnectStillBlockAllInput()throws Exception{
        for(String scenario:new String[]{"locked","open","noLease","unplug"})
            for(int action:new int[]{2,5,6,7})assertEquals(scenario,"DENIED",key(action,LIVE,scenario));
    }
    @Test public void boundPlayerNeverRedirectsToSettingsAndSettingsCannotBeLaunchedAsPlayer()throws Exception{
        assertFalse(CoverTarget.application(PKG));
        assertThrows(java.io.IOException.class,()->SamsungCoverInput.command(9,0,PKG,6));
        assertThrows(java.io.IOException.class,()->CoverTarget.independentCommand(1,9,PKG,6,true));
        assertEquals("WAIT",run(SamsungCoverInput.command(9,0,VIDEO,0,true),LIVE,"normal"));
        for(int action:new int[]{2,5,6})
            assertEquals("DENIED",run(SamsungCoverInput.command(9,0,VIDEO,action),LIVE,"normal"));
    }
    @Test public void manualEntryWatchSourceAndReconnectDoNotAdoptSettings()throws Exception{
        for(String mode:new String[]{"entry","before","ready","manual","manualready","cold","source"}){
            String script="dumpsys window displays | awk -v mode="+mode+" '"+SamsungDisplayProtocol.WINDOWS+"'";
            assertEquals(mode,"DENIED",run(script,LIVE.replace(PANEL,HOME),"normal"));
        }
    }
}
