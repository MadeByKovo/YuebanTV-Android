package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

/** A positive launch decision must never be used as proof that a process can be reclaimed. */
public class EdenSwitch220Test {
    private static final String GAME="org.yuzu.yuzu_emu.activities.EmulationActivity";
    private static final String PRIOR="1797907993.656 16687 16687 I wm_on_resume_called: [79827331,"+GAME+",RESUME_ACTIVITY,29]";
    private static final class Device implements WirelessAdbClient.DisplayCommand {
        long resumed=System.currentTimeMillis()-4000, back=resumed-90000;
        String events="", mode="menu", ids="18669 : 2826";
        int snapshots, probes, reads, guarded;
        boolean writing, started, replaced, unreadable;
        String runSwitch()throws Exception{
            return EdenExit.prepareSwitch(back-45000,back,resumed,this,()->true);
        }
        void exitAtLatestReturn(){
            String sec=Long.toString(resumed/1000);
            events=sec+".183 2826 3868 I wm_finish_activity: [0,79827331,3006,dev.eden.eden_emulator/"+GAME+",app-request]\n"
                  +sec+".746 18669 18669 I wm_on_destroy_called: [79827331,"+GAME+",performDestroy,8]";
        }
        @Override public String run(String cmd){
            assertFalse(cmd.contains("kill") || cmd.contains("force-stop") || cmd.contains("pm clear"));
            if(cmd.equals(EdenExit.IDS))return ids;
            if(cmd.equals(EdenExit.EVENTS))return ++reads>1 && started?events+"\n"+PRIOR:events;
            if(cmd.equals(EdenExit.SAVES)){
                snapshots++;
                return unreadable?"error":(writing && snapshots>1?"1":"0").repeat(64)+"  -";
            }
            if(cmd.equals(EdenExit.DIRECT.replace("%PID%","18669")+" || echo blocked"))
                return ++probes>1 && replaced?"blocked":mode;
            if(cmd.endsWith(" || echo busy")){guarded++;return "busy";}
            throw new AssertionError(cmd);
        }
    }
    @Test public void staleWindowDoesNotBlockLibrary()throws Exception{
        Device d=new Device();d.events=PRIOR;
        assertEquals("direct",d.runSwitch());
        assertEquals(0,d.guarded);assertEquals(2,d.snapshots);assertEquals(2,d.probes);
        assertTrue(EdenExit.canLaunch("direct"));assertFalse(EdenExit.cleared("direct"));
    }
    @Test public void secondReturnMatchesOneSnapshot()throws Exception{
        Device d=new Device();d.exitAtLatestReturn();
        assertEquals("direct",d.runSwitch());
        assertEquals(1,d.guarded);assertEquals(2,d.reads);assertEquals(2,d.snapshots);
    }
    @Test public void detachedFinishedRecordOnly()throws Exception{
        Device d=new Device();d.exitAtLatestReturn();d.mode="detached";
        assertEquals("direct",d.runSwitch());assertEquals(2,d.probes);
    }
    @Test public void idleProcessAfterStaleSession()throws Exception{
        Device d=new Device();d.mode="idle";
        assertEquals("direct",d.runSwitch());assertEquals(2,d.snapshots);
    }
    @Test public void busyWithoutRecognizedWindowStaysBlocked()throws Exception{
        Device d=new Device();d.exitAtLatestReturn();d.mode="idle";
        assertEquals("busy",d.runSwitch());assertEquals(0,d.snapshots);
    }
    @Test public void activeOrPaused()throws Exception{
        Device d=new Device();d.mode="blocked";
        assertEquals("no-normal-exit",d.runSwitch());assertEquals(0,d.snapshots);
    }
    @Test public void serviceRequiresPreviousGameInDifferentProcess()throws Exception{
        Device d=new Device();d.mode="service";
        for(String e:new String[]{"","error",PRIOR.replace("16687","18669"),PRIOR+"\ntruncated"}){
            d.events=e;assertEquals("no-normal-exit",d.runSwitch());
        }
        assertEquals(0,d.snapshots);
        d.events=PRIOR;assertEquals("direct",d.runSwitch());assertEquals(2,d.snapshots);
    }
    @Test public void malformedPidNeverLaunches()throws Exception{
        Device d=new Device();d.ids="18669 18670 : 2826";
        assertEquals("absent",d.runSwitch());assertEquals(0,d.reads);
    }
    @Test public void writingSaveBlocksDirectLaunch()throws Exception{
        Device d=new Device();d.writing=true;
        assertEquals("save-changed",d.runSwitch());assertEquals(2,d.snapshots);
    }
    @Test public void inaccessibleSaves()throws Exception{
        Device d=new Device();d.unreadable=true;
        assertEquals("unknown-save",d.runSwitch());assertEquals(1,d.snapshots);
    }
    @Test public void newGameDuringCheck()throws Exception{
        Device d=new Device();d.started=true;
        assertEquals("cancelled",d.runSwitch());
    }
    @Test public void activityOrPidChanged()throws Exception{
        Device d=new Device();d.replaced=true;
        assertEquals("cancelled",d.runSwitch());assertEquals(2,d.probes);
    }
    @Test public void invalidOrObsoleteRequestDoesNoWork()throws Exception{
        Device d=new Device();
        assertEquals("cancelled",EdenExit.prepareSwitch(3,2,1,d,()->true));
        assertEquals("cancelled",EdenExit.prepareSwitch(1,2,3,d,()->false));
        assertEquals(0,d.probes);assertEquals(0,d.reads);assertEquals(0,d.snapshots);
    }
}
