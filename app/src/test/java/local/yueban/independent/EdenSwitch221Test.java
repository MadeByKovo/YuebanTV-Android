package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

/** 731N: EmulationActivity was destroyed but the cached process never logged its audio teardown. */
public class EdenSwitch221Test {
    private static final String GAME="org.yuzu.yuzu_emu.activities.EmulationActivity";
    private static final class Device implements WirelessAdbClient.DisplayCommand {
        long back=System.currentTimeMillis()-3500;
        String pid="18669", token="220873303", mode="idle";
        boolean writing, changed, restarted, unreadable;
        int samples, probes, events, guards;
        String check()throws Exception{
            return EdenExit.prepareSwitch(back-12770,back,back,this,()->true);
        }
        String history(){
            String sec=Long.toString(back/1000);
            return (back/1000-12)+".424 "+pid+" 18669 I wm_on_resume_called: ["+token+","+GAME+",RESUME_ACTIVITY,5]\n"
                 +sec+".607 2826 4266 I wm_finish_activity: [0,220873303,3011,dev.eden.eden_emulator/"+GAME+",app-request]\n"
                 +(back/1000+1)+".412 18669 18669 I wm_on_destroy_called: [220873303,"+GAME+",performDestroy,6]";
        }
        public String run(String cmd){
            assertFalse(cmd.contains("kill") || cmd.contains("force-stop"));
            if(cmd.equals(EdenExit.IDS))return "18669 : 2826";
            if(cmd.equals(EdenExit.EVENTS))return ++events>1 && restarted?"":history();
            if(cmd.endsWith(" || echo busy")){guards++;return "busy";}
            if(cmd.equals(EdenExit.DIRECT.replace("%PID%","18669")+" || echo blocked"))
                return ++probes>1 && changed?"blocked":mode;
            if(cmd.equals(EdenExit.SAVES)){
                samples++;
                return unreadable?"":(writing && samples==2?"a":"b").repeat(64)+"  -";
            }
            throw new AssertionError("Unexpected command "+cmd);
        }
    }
    @Test public void cachedAfterFirstGameGoesDirect()throws Exception{
        Device d=new Device();
        assertEquals("direct",d.check());assertEquals(1,d.guards);
        assertEquals(2,d.samples);assertEquals(2,d.probes);assertEquals(2,d.events);
    }
    @Test public void lateClickStillWorks()throws Exception{
        Device d=new Device();d.back-=90000;
        assertEquals("direct",d.check());assertEquals(2,d.samples);
    }
    @Test public void resumeBelongsToOtherPid()throws Exception{
        Device d=new Device();d.pid="16687";
        assertEquals("busy",d.check());assertEquals(0,d.samples);
    }
    @Test public void resumeBelongsToOtherActivity()throws Exception{
        Device d=new Device();d.token="79827331";
        assertEquals("busy",d.check());assertEquals(0,d.samples);
    }
    @Test public void activeWindowOrServiceCannotUseIdleRule()throws Exception{
        for(String mode:new String[]{"blocked","service","unknown","", "idle\nother"}){
            Device d=new Device();d.mode=mode;assertEquals("busy",d.check());assertEquals(0,d.samples);
        }
    }
    @Test public void saveUpdatePreventsLaunch()throws Exception{
        Device d=new Device();d.writing=true;
        assertEquals("save-changed",d.check());assertEquals(2,d.samples);
    }
    @Test public void unknownSavePreventsLaunch()throws Exception{
        Device d=new Device();d.unreadable=true;
        assertEquals("unknown-save",d.check());assertEquals(1,d.samples);
    }
    @Test public void newTaskPreventsLaunch()throws Exception{
        Device d=new Device();d.changed=true;assertEquals("cancelled",d.check());
    }
    @Test public void newEventsPreventLaunch()throws Exception{
        Device d=new Device();d.restarted=true;assertEquals("cancelled",d.check());
    }
}
