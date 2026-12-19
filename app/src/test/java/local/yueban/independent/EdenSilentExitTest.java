package local.yueban.independent;
import org.junit.Test;
import static org.junit.Assert.*;

public class EdenSilentExitTest {
    private static final String GAME="org.yuzu.yuzu_emu.activities.EmulationActivity";
    private static final String TRACE="1797672418.402 28929 28929 I wm_on_resume_called: [116914356,"+GAME+",RESUME_ACTIVITY,23]\n"
        +"1797672424.332 2881 6437 I wm_finish_activity: [0,116914356,2879,dev.eden.eden_emulator/"+GAME+",app-request]\n"
        +"1797672425.266 28929 28929 I wm_on_destroy_called: [116914356,"+GAME+",performDestroy,20]";
    private static final String STOP="1797672425.235 28929 28929 I wm_on_stop_called: [116914356,"+GAME+",LIFECYCLER_STOP_ACTIVITY,1]";
    private static final long START=1797672416550L, BACK=1797672424549L;
    private long finish(String stop){return EdenExit.stoppedFinish(TRACE,stop,START,28929);}
    @Test public void exactHandsetTrace(){
        assertTrue(EdenExit.normal(TRACE,START,BACK,28929,2881));
        assertEquals(1797672424L,finish(STOP));
    }
    @Test public void missingOrMalformedStop(){
        for(String bad:new String[]{"",STOP+"\n"+STOP,"null",STOP.replace("wm_on_stop_called","wm_on_resume_called"),
                STOP.replace("LIFECYCLER_STOP_ACTIVITY","RELAUNCH_ACTIVITY")})assertEquals(0,finish(bad));
    }
    @Test public void differentStopOwner(){
        assertEquals(0,finish(STOP.replace("28929","28930")));
        assertEquals(0,finish(STOP.replace("116914356","11691435")));
        assertEquals(0,finish(STOP.replace(GAME,"MainActivity")));
    }
    @Test public void stopMustBeInsideExit(){
        assertEquals(0,finish(STOP.replace("2425.235","2424.331")));
        assertEquals(0,finish(STOP.replace("2425.235","2425.267")));
    }
    @Test public void noMatchingResume(){
        assertEquals(0,EdenExit.stoppedFinish(TRACE.substring(TRACE.indexOf('\n')+1),STOP,START,28929));
        assertEquals(0,EdenExit.stoppedFinish(TRACE,STOP,START+5000,28929));
    }
    private static final class Check implements WirelessAdbClient.DisplayCommand {
        int reads,samples,requests;
        String stop=STOP;
        boolean change,restart,thaw;
        @Override public String run(String cmd){
            if(cmd.equals(EdenExit.IDS))return "28929 : 2881";
            if(cmd.equals(EdenExit.EVENTS))return ++reads==2 && restart ? TRACE+"\n"+STOP : TRACE;
            if(cmd.equals(EdenExit.STOP))return stop;
            if(cmd.equals(EdenExit.SAVES))return (++samples==2 && change?"a":"b").repeat(64)+"  -";
            if(cmd.equals(EdenExit.GONE))return "gone";
            if(cmd.contains("silentFinish=0")){
                assertFalse(cmd.contains("cmd activity kill"));
                return "verify-stop\r\nbusy";
            }
            assertTrue(cmd.contains("silentFinish=1797672424"));
            if(thaw)return "busy";
            if(!cmd.contains("cmd activity kill"))return "ready";
            assertEquals(2,samples);
            assertEquals(2,reads);
            requests++;
            return "ready\nremaining=";
        }
        String run()throws Exception{return EdenExit.check(START,BACK,this,()->true,true);}
    }
    @Test public void stableManualRetry()throws Exception{
        Check c=new Check();assertEquals("released",c.run());assertEquals(1,c.requests);
    }
    @Test public void missingStopCannotTouchSaves()throws Exception{
        Check c=new Check();c.stop="";assertEquals("busy",c.run());assertEquals(0,c.samples);
    }
    @Test public void thawRefusesReclaim()throws Exception{
        Check c=new Check();c.thaw=true;assertEquals("busy",c.run());assertEquals(0,c.samples);
    }
    @Test public void newWriteBlocksReclaim()throws Exception{
        Check c=new Check();c.change=true;assertEquals("save-changed",c.run());assertEquals(0,c.requests);
    }
    @Test public void laterEventBlocksReclaim()throws Exception{
        Check c=new Check();c.restart=true;assertEquals("cancelled",c.run());assertEquals(0,c.requests);
    }
}
