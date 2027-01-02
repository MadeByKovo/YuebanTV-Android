package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Run the generated command against fake displays and a local input recorder. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35})
public class CoverPlayerGuardTest {
    private static final String RED="com.phoenix.read";
    private static final String SERVICES="""
        cmd(){ echo "Display id 0: type INTERNAL, state ON,
        Display id 1: type INTERNAL, state ON,
        Display id 12: type EXTERNAL,$POWER"; }
        dumpsys(){
          case "$*" in
            "window policy") echo inputRestricted=false ;;
            device_state)
              echo 'mBaseState=Optional[DeviceState{identifier=0, name=CLOSED}]'
              echo 'mCommittedState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
              echo 'mOverrideState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]' ;;
            "window displays")
              if [ "$DISPLAY_ID" = 0 ]; then owner=CoverRemoteActivity; else owner=HomeActivity; fi
              echo 'Display: mDisplayId=1 (organized)'
              echo "mFocusedApp=ActivityRecord{abcd u0 local.yueban.android/local.yueban.independent.$owner t20}"
              echo 'mCurrentFocus=null'
              echo "Display: mDisplayId=$DISPLAY_ID (organized)"
              echo "mFocusedApp=ActivityRecord{abcd u0 $APP/.Player t31}"
              echo "mCurrentFocus=Window{def1 u0 $APP/.Player}" ;;
            *) return 1 ;;
          esac
        }
        input(){ echo "$*"; }
        """;

    private static String run(String pkg,int display,String script)throws Exception{
        return run(pkg,display,script,display==0?" state OFF,":" state ON,");
    }
    private static String run(String pkg,int display,String script,String power)throws Exception{
        ProcessBuilder shell=new ProcessBuilder("/bin/sh","-c",SERVICES+script+" || echo DENIED");
        shell.environment().put("POWER",power);
        shell.environment().put("APP",pkg);
        shell.environment().put("DISPLAY_ID",Integer.toString(display));
        Process process=shell.redirectErrorStream(true).start();
        String text=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
        assertEquals(text,0,process.waitFor());
        return text;
    }
    @Test public void uncheckedNavigationCannotBypassTheDedicatedMirrorPath()throws Exception{
        for(int key=1;key<=5;key++){
            assertEquals("DENIED",SamsungDisplayProtocol.command(12,key,script->run(RED,0,script)));
            assertEquals("DENIED",run(RED,0,SamsungCoverInput.command(12,0,RED,key)));
            assertEquals("-d 0 keyevent "+(18+key)+"\nOK",
                    SamsungDisplayProtocol.command(12,key,script->run("org.example.other",0,script)));
            assertEquals("-d 12 keyevent "+(18+key)+"\nOK",run(RED,12,SamsungCoverInput.command(12,12,RED,key)));
            assertEquals("DENIED",run(RED,12,SamsungCoverInput.command(12,12,RED,key),""));
            assertEquals("DENIED",run(RED,12,SamsungCoverInput.command(12,12,RED,key)," state OFF,"));
        }
    }
    @Test public void targetedProbeBackAndHomeRemainAvailableOnMirror()throws Exception{
        assertEquals("OK t31}",run(RED,0,SamsungCoverInput.command(12,0,RED,0,true)));
        assertEquals("WAIT",run(RED,0,SamsungCoverInput.command(12,0,null,0,true)));
        assertEquals("-d 0 keyevent 4\nOK",SamsungDisplayProtocol.command(12,6,script->run(RED,0,script)));
        assertEquals("-d 0 keyevent 3\nOK",SamsungDisplayProtocol.command(12,7,script->run(RED,0,script)));
        assertEquals("-d 0 keyevent 4\nOK",run(RED,0,SamsungCoverInput.command(12,0,RED,6)));
    }
}
