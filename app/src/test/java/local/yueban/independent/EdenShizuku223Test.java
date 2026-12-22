package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

public class EdenShizuku223Test {
    @Test public void wirelessErrorsNeverLaunch(){
        for(String state:new String[]{"unavailable","no-pairing","no-local-port","no-normal-exit",
                "busy","save-changed","unknown-save","cancelled","unconfirmed"}){
            assertFalse(EdenExit.canLaunch(state));
        }
    }
    static final class Session implements IEdenVisit, WirelessAdbClient.DisplayCommand {
        long resume=System.currentTimeMillis()-4000, back=resume-90000;
        boolean current=true,dead,write,cancel,paused,alreadyGone,busy;
        int calls,saves,events,kills,probes;
        public android.os.IBinder asBinder(){return null;}
        public boolean isCurrent(){
            if(dead)throw new IllegalStateException("client gone");
            return current;
        }
        String check(){
            return DisplayUserService.checkVisit(back-2000,back,resume,this,this);
        }
        public String run(String cmd){
            calls++;
            if(cmd.equals(EdenExit.IDS))return alreadyGone?": 2826":"18669 : 2826";
            if(cmd.equals(EdenExit.GONE))return "gone";
            if(cmd.equals(EdenExit.EVENTS)){
                events++;
                long sec=resume/1000;
                String game="org.yuzu.yuzu_emu.activities.EmulationActivity";
                String start=(sec-12)+".424 18669 18669 I wm_on_resume_called: [220873303,"+game+",RESUME_ACTIVITY,5]";
                if(paused)return start;
                return start+"\n"+sec+".607 2826 4266 I wm_finish_activity: [0,220873303,3011,dev.eden.eden_emulator/"+game+",app-request]\n"
                        +(sec+1)+".412 18669 18669 I wm_on_destroy_called: [220873303,"+game+",performDestroy,6]";
            }
            if(cmd.equals(EdenExit.SAVES)){
                saves++;
                if(cancel)current=false;
                return (write && saves==2?"a":"b").repeat(64)+"  -";
            }
            if(cmd.endsWith(" || echo blocked")){
                probes++;
                return paused?"blocked":"idle";
            }
            if(cmd.endsWith(" || echo busy"))return busy?"busy":"ready";
            if(cmd.contains("cmd activity kill --user 0 dev.eden.eden_emulator")){
                assertTrue(current && !write && !paused && !busy);
                assertEquals(2,saves);assertEquals(2,events);
                kills++;
                return "ready\nremaining=";
            }
            throw new AssertionError(cmd);
        }
    }
    @Test public void noCallbackNoInspection(){
        Session s=new Session();
        assertEquals("cancelled",DisplayUserService.checkVisit(1,2,3,null,s));
        assertEquals(0,s.calls);
    }
    @Test public void clientDisappears(){
        Session s=new Session();s.dead=true;
        assertEquals("cancelled",s.check());assertEquals(0,s.calls);
    }
    @Test public void noPreviousProcess(){
        Session s=new Session();s.alreadyGone=true;
        assertEquals("already-gone",s.check());assertEquals(0,s.saves);
    }
    @Test public void actualResumeSurvivesAnotherApp(){
        Session s=new Session();
        assertEquals("released",s.check());assertEquals(1,s.kills);assertEquals(0,s.probes);
    }
    @Test public void confirmedIdleStillGoesDirect(){
        Session s=new Session();s.busy=true;
        assertEquals("direct",s.check());assertEquals(2,s.saves);assertEquals(0,s.kills);assertEquals(2,s.probes);
    }
    @Test public void pausedNeverReclaimed(){
        Session s=new Session();s.paused=true;
        assertEquals("no-normal-exit",s.check());assertEquals(0,s.kills);assertEquals(0,s.saves);
    }
    @Test public void changedSaveBlocksLaunch(){
        Session s=new Session();s.write=true;
        assertEquals("save-changed",s.check());assertEquals(2,s.saves);assertEquals(0,s.kills);
    }
    @Test public void leaveWhileCheckingStopsReclaim(){
        Session s=new Session();s.cancel=true;
        assertFalse(EdenExit.canLaunch(s.check()));assertEquals(1,s.saves);assertEquals(0,s.kills);
    }
    @Test public void badTimelineCannotInspect(){
        Session s=new Session();s.resume=s.back-10;
        assertEquals("cancelled",s.check());assertEquals(0,s.calls);
    }
}
