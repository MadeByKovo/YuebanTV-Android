package local.yueban.independent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Exercise the generated key command with simulated Android services, never a live input device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=33)
public class CoverKeyReceiptTest {
    private static final String SERVICES="""
        tail_data(){
          if [ "$1" = "$SCENARIO" ]; then
            awk 'BEGIN{for(i=0;i<32768;i++)print "extra display service output"}' ||
              echo "Failed to write while dumping service $1: Broken pipe" >&2
          fi
        }
        cmd(){
          if [ "$SCENARIO" != unplug ]; then echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL,
        Display id 12: type EXTERNAL,'; fi
          tail_data display
        }
        dumpsys(){
          case "$*" in
            "window policy")
              if [ "$SCENARIO" = locked ]; then echo inputRestricted=true; else echo inputRestricted=false; fi
              tail_data window ;;
            device_state)
              echo 'mBaseState=Optional[DeviceState{identifier=0, name=CLOSED}]'
              echo 'mCommittedState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
              echo 'mOverrideState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]' ;;
            "window displays")
              echo 'Display: mDisplayId=1 (organized)'
              echo 'mFocusedApp=ActivityRecord{123 u0 local.yueban.android/local.yueban.independent.CoverRemoteActivity t10}'
              echo 'Display: mDisplayId=0 (organized)'
              echo 'mFocusedApp=ActivityRecord{456 u0 local.yueban.android/local.yueban.independent.HomeActivity t20}'
              echo 'mCurrentFocus=Window{789 u0 local.yueban.android/local.yueban.independent.HomeActivity}' ;;
            *) exit 1 ;;
          esac
        }
        input(){
          echo "$*" >> "$EVENTS"
          [ "$SCENARIO" != denied ]
        }
        """;

    private String back(String scenario,boolean sent)throws Exception{
        Path events=Files.createTempFile("cover-events",".txt");
        try {
            return SamsungDisplayProtocol.command(12,6,cmd->{
                ProcessBuilder pb=new ProcessBuilder("/bin/sh","-c",SERVICES+PermissionShellOutput.command(cmd));
                pb.environment().put("SCENARIO",scenario);
                pb.environment().put("EVENTS",events.toString());
                Process p=pb.redirectErrorStream(true).start();
                String result=new String(p.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                assertEquals(0,p.waitFor());
                assertEquals(sent?"-d 0 keyevent 4\n":"",Files.readString(events));
                return PermissionShellOutput.completed(result);
            });
        } finally {Files.deleteIfExists(events);}
    }

    @Test public void windowPolicyDrainsBeforeBack()throws Exception{
        assertEquals("OK",back("window",true));
    }
    @Test public void externalDisplayDrainsBeforeBack()throws Exception{
        assertEquals("OK",back("display",true));
    }
    @Test public void rejectedKeyIsNotRetriedOrAcknowledged(){
        assertThrows(IOException.class,()->back("denied",true));
    }
    @Test public void lockedPhoneBlocksKey(){
        assertThrows(IOException.class,()->back("locked",false));
    }
    @Test public void disconnectedTvBlocksKey(){
        assertThrows(IOException.class,()->back("unplug",false));
    }
    @Test public void stillRequireCleanReceiptAndCompleteFooter()throws Exception{
        String footer=PermissionShellOutput.FOOTER;
        assertNull(PermissionShellOutput.completed("OK\r\n"));
        assertThrows(IOException.class,()->PermissionShellOutput.completed("OK\n"+footer+"1\n"));
        String noisy="Failed to write while dumping service window: Broken pipe\r\nOK\r\n"+footer+"0\r\n";
        assertNotEquals("OK",PermissionShellOutput.completed(noisy).trim());
        assertEquals("OK",PermissionShellOutput.completed("OK\r\n"+footer+"0\r\n").trim());
    }
}
