package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Replay window snapshots and the lease loop locally. No display or input commands. */
public class CoverStabilityTest {
    private static final String REMOTE="local.yueban.android/local.yueban.independent.CoverRemoteActivity";
    private static final String HOME="local.yueban.android/local.yueban.independent.HomeActivity";
    private static final String SUBHOME="com.android.systemui/.subscreen.SubHomeActivity";
    private static final String APP="example.player/.Main";

    private static String display(int id,String app,String window){
        return "Display: mDisplayId="+id+" (organized)\n"
                +"mFocusedApp="+(app==null?"null":"ActivityRecord{aa u0 "+app+" t12}")+"\n"
                +"mCurrentFocus="+(window==null?"null":"Window{bb u0 "+window+"}")+"\n";
    }
    private static int status(String mode,int target,String expected,String dump)throws Exception{
        if(mode.equals("external")){
            if(!CoverTarget.application(expected))return 1;
            String cmd=CoverTarget.independentCommand(1,target,expected,0,false);
            Process p=new ProcessBuilder("sh","-c","cmd(){ echo 'Display id 1: type INTERNAL, state ON,\nDisplay id "+target+": type EXTERNAL, state ON,'; }\n"
                    +"dumpsys(){ if [ \"$2\" = policy ]; then echo inputRestricted=false; else cat; fi; }\n"+cmd)
                    .redirectErrorStream(true).start();
            try(var in=p.getOutputStream()){in.write(dump.getBytes(StandardCharsets.UTF_8));}
            assertTrue(p.waitFor(5,TimeUnit.SECONDS));
            String reply=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
            assertTrue(reply,reply.equals("OK") || reply.equals("WAIT"));
            return reply.equals("OK") ? 0 : 1;
        }
        Process p=new ProcessBuilder("awk","-v","mode="+mode,"-v","target="+target,
                "-v","expected="+expected,SamsungDisplayProtocol.WINDOWS).redirectErrorStream(true).start();
        try(var in=p.getOutputStream()){in.write(dump.getBytes(StandardCharsets.UTF_8));}
        assertTrue(p.waitFor(5,TimeUnit.SECONDS));
        assertEquals("",new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8));
        return p.exitValue();
    }
    @Test public void absentCoverFocusNeverAuthorizesInput()throws Exception{
        String dump=display(1,null,null)+display(0,APP,APP);
        assertEquals(2,status("watch",0,"",dump));
        assertEquals(1,status("key",0,"",dump));
        String ready=display(1,REMOTE,null)+display(0,APP,APP);
        assertEquals(0,status("watch",0,"",ready));
        assertEquals(0,status("key",0,"example.player",ready));
        assertEquals(1,status("key",0,"example.other",ready));
    }
    @Test public void transientOverlayPreservesOwnerButBlocksInput()throws Exception{
        String overlay=display(1,REMOTE,"com.android.systemui/.Dialog")+display(0,APP,APP);
        assertEquals(0,status("watch",0,"",overlay));
        assertEquals(1,status("key",0,"",overlay));
        String own=display(1,REMOTE,"YuebanCover")+display(0,APP,APP);
        assertEquals(0,status("key",0,"",own));
        assertEquals(1,status("key",0,"",display(1,REMOTE,null)+display(0,APP,null)));
    }
    @Test public void differentCoverAppOrProfileReleasesImmediately()throws Exception{
        assertEquals(1,status("watch",0,"",display(1,APP,APP)));
        assertEquals(3,status("watch",0,"",display(1,SUBHOME,null)));
        String foreign=display(1,REMOTE,null).replace(" u0 "," u10 ")+display(0,APP,APP);
        assertEquals(1,status("watch",0,"",foreign));
        assertEquals(1,status("key",0,"",foreign));
    }
    @Test public void externalNeedsCoverHomeAndExpectedAppOnTheSameOutput()throws Exception{
        String cover=display(1,HOME,"YuebanCover");
        String ready=cover+display(0,HOME,HOME)+display(12,APP,APP);
        assertEquals(0,status("external",12,"example.player",ready));
        assertEquals(1,status("external",13,"example.player",ready));
        assertEquals(1,status("external",12,"example.other",ready));
        assertEquals(1,status("external",12,"example.player",ready.replace(HOME,REMOTE)));
        assertEquals(1,status("external",12,"example.player",cover+display(12,APP,HOME)));
        assertEquals(1,status("external",12,"example.player",cover+display(12,APP,APP).replace(" u0 "," u10 ")));
        String forbidden="com.android.settings/.Settings";
        assertEquals(1,status("external",12,"com.android.settings",cover+display(12,forbidden,forbidden)));
    }

    // r = remote, . = no focus, s = Samsung SubHome, x = other app.
    // The remaining events simulate device and policy changes before window reads.
    private static final String SERVICES="""
        i=0
        sleep(){
          i=$((i+1))
          [ "$i" -le 20 ] || exit 70
          event=$(printf '%s' "$TRACE" | cut -c "$i")
          [ -n "$event" ] || exit 71
          printf '%s' "$event"
        }
        phone(){ [ "$event" = o ] || echo 'mOverrideState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'; }
        closed(){ [ "$event" != f ]; }
        check(){ [ "$event" != l ] && [ "$event" != u ]; }
        windows(){
          case "$event" in
            r) return 0 ;;
            .) return 2 ;;
            s) return 3 ;;
            x) return 1 ;;
            *) exit 72 ;;
          esac
        }
        """;
    private static void watch(String trace,String visited)throws Exception{
        ProcessBuilder builder=new ProcessBuilder("/bin/sh","-c",SERVICES+SamsungDisplayProtocol.WATCH_LOOP+"exit 0\n");
        builder.environment().put("TRACE",trace);
        Process p=builder.redirectErrorStream(true).start();
        assertTrue(p.waitFor(5,TimeUnit.SECONDS));
        String result=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(result,0,p.exitValue());
        assertEquals(visited,result);
    }
    @Test public void recoverAfterBriefGapsButNeverKeepAMissingController()throws Exception{
        watch("r..r..rsr","r..r..rs");
        watch("r...r","r...");
    }
    @Test public void startupGraceEndsAtFirstAttachment()throws Exception{
        watch("s.srsr","s.srs");
        watch("sssssssssr","sssssssss");
        watch("xr","x");
        watch("r.xr","r.x");
    }
    @Test public void lockUnplugUnfoldOrOverrideLossBypassesGrace()throws Exception{
        for(String change:new String[]{"l","u","f","o"}){
            watch("r."+change+"r","r."+change);
            watch("s"+change+"r","s"+change);
        }
    }
    @Test public void oldHomeCannotReclaimThisFoldAfterControllerEnds(){
        CoverSession.Dismissal end=new CoverSession.Dismissal();
        end.ended(12);
        end.observe(12,false,true);
        assertTrue(end.blocks(12));
        end.observe(12,true,false);
        assertFalse(end.blocks(12));
        end.userExit(12);
        end.observe(12,false,false);
        assertTrue(end.blocks(12));
        end.observe(13,false,true);
        assertFalse(end.blocks(12));
        assertFalse(end.blocks(13));
    }
}
