package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

public class EdenExitTest {
    private static final String ACT="org.yuzu.yuzu_emu.activities.EmulationActivity";
    private static final String END="2417 5948 I wm_finish_activity: [0,2980672,2595,dev.eden.eden_emulator/"+ACT+",app-request]";
    private static final String DONE="14802 14802 I wm_on_destroy_called: [2980672,"+ACT+",performDestroy,7]";
    private static final String RESUME="14802 14802 I wm_on_resume_called: [2980672,"+ACT+",RESUME_ACTIVITY,22]";
    private static final String EVENTS="         1797573176.167 "+RESUME+"\n         1797573281.701 "+END+"\n         1797573282.847 "+DONE;
    private boolean ok(String e){return EdenExit.normal(e,1797573175000L,1797573282152L,14802,2417);}
    @Test public void observedNormalReturn(){assertTrue(ok(EVENTS));assertTrue(ok(EVENTS.replace("\n","\r\n")));}
    @Test public void homeOrRecents(){assertFalse(ok("1797573176.167 "+RESUME));assertFalse(ok(""));}
    @Test public void rotationOrCrash(){assertFalse(ok("1797573282.847 "+DONE));assertFalse(ok(EVENTS.replace("app-request","crashed")));}
    @Test public void noDestroy(){assertFalse(ok(EVENTS.substring(0,EVENTS.lastIndexOf('\n'))));}
    @Test public void differentTask(){assertFalse(ok(EVENTS.replace("[2980672,","[1007517,")));}
    @Test public void differentProcess(){assertFalse(ok(EVENTS.replace("14802 14802","22627 22627")));}
    @Test public void differentUser(){assertFalse(ok(EVENTS.replace("[0,","[10,")));}
    @Test public void wrongSender(){assertFalse(ok(EVENTS.replace("2417 5948","9999 9999")));}
    @Test public void otherPackageOrActivity(){
        assertFalse(ok(EVENTS.replace("dev.eden.eden_emulator","other")));
        assertFalse(ok(EVENTS.replace("EmulationActivity","MainActivity")));
    }
    @Test public void newGameCancels(){
        assertFalse(ok(EVENTS+"\n1797573284.123 "+RESUME));
        assertFalse(ok(EVENTS+"\n1797573284.123 2417 2417 I wm_new_intent: [0,123,12,"+ACT+"]"));
    }
    @Test public void oldEventAndClockSkew(){
        assertFalse(EdenExit.normal(EVENTS,1797573175000L,1797573382152L,14802,2417));
        assertFalse(EdenExit.normal(EVENTS,1797573282000L,1797573282152L,14802,2417));
        assertFalse(ok(EVENTS.replace("3282.847","3281.000")));
    }
    @Test public void truncatedOrUnsupported(){
        assertFalse(ok(EVENTS+"\nerror"));assertFalse(ok(EVENTS.replace("performDestroy","relaunch")));
    }
    private static final class Device implements WirelessAdbClient.DisplayCommand {
        long back=System.currentTimeMillis()-14000;
        String ids="14802 : 2417", state="ready";
        boolean change, restart, paused;
        String gone="gone", remaining="";
        int saves, reads, kills, samples;
        public String run(String cmd){
            assertFalse(cmd.contains("force-stop")||cmd.contains("pm clear")||cmd.contains("rm "));
            if(cmd.equals(EdenExit.IDS))return ids;
            if(cmd.equals(EdenExit.GONE))return gone;
            if(cmd.equals(EdenExit.EVENTS)){
                reads++;
                return paused || restart && reads>1?"":EVENTS.replace("1797573281.701",epoch(back-451)).replace("1797573282.847",epoch(back+695)).replace("1797573176.167",epoch(back-105985));
            }
            if(cmd.equals(EdenExit.SAVES)){
                samples++;
                return (change&&saves++>0?"1":"0").repeat(64)+"  -";
            }
            assertTrue(cmd.startsWith(EdenExit.GUARD.replace("%PID%","14802")
                    .replace("%MIN%",Long.toString((back-8000)/1000))
                    .replace("%MAX%",Long.toString((back+6000)/1000))));
            if(!cmd.contains("cmd activity kill"))return state;
            assertTrue(cmd.contains("&& cmd activity kill --user 0 dev.eden.eden_emulator &&"));
            kills++;
            return "ready\nremaining="+remaining;
        }
        String epoch(long time){String ms=Long.toString(time);return ms.substring(0,10)+"."+ms.substring(10);}
        String runCheck()throws Exception{
            return EdenExit.check(back-107152,back,this,()->true);
        }
    }
    @Test public void rejectsUnconfirmedProcess()throws Exception{
        Device d=new Device();d.ids="14802 14803 : 2417";assertEquals("absent",d.runCheck());assertEquals(0,d.kills);
    }
    @Test public void noTeardownOrStillActive()throws Exception{
        Device d=new Device();d.state="";assertEquals("busy",d.runCheck());assertEquals(0,d.kills);
    }
    @Test public void saveModified()throws Exception{
        Device d=new Device();d.change=true;assertEquals("save-changed",d.runCheck());assertEquals(0,d.kills);
    }
    @Test public void restartedDuringCheck()throws Exception{
        Device d=new Device();d.restart=true;assertEquals("cancelled",d.runCheck());assertEquals(0,d.kills);
    }
    @Test public void releaseOnlyOnce()throws Exception{
        Device d=new Device();assertEquals("released",d.runCheck());assertEquals(1,d.kills);assertEquals(2,d.reads);
    }
    @Test public void canceledOrTooEarly()throws Exception{
        Device d=new Device();long t=System.currentTimeMillis();
        assertEquals("cancelled",EdenExit.check(t-60000,t-13000,d,()->false));
        assertEquals("cancelled",EdenExit.check(t-60000,t,d,()->true));
        assertEquals("cancelled",EdenExit.check(t-60000,t-35000,d,()->true));
        assertEquals(0,d.kills);assertEquals(0,d.reads);
    }

    private static String fast(Device d)throws Exception{
        d.back=System.currentTimeMillis()-2300;
        return EdenExit.check(d.back-107152,d.back,d,()->true,true);
    }
    @Test public void immediateSwitchOnlyAfterVerifiedRelease()throws Exception{
        Device d=new Device();assertTrue(EdenExit.cleared(fast(d)));assertEquals(1,d.kills);assertEquals(2,d.reads);
    }
    @Test public void temporaryHomeBlocksSwitch()throws Exception{
        Device d=new Device();d.paused=true;assertEquals("no-normal-exit",fast(d));assertEquals(0,d.kills);
    }
    @Test public void immediateSwitchRefusesBusy()throws Exception{
        Device d=new Device();d.state="busy";assertEquals("busy",fast(d));assertEquals(0,d.kills);
    }
    @Test public void saveChangeStopsImmediateSwitch()throws Exception{
        Device d=new Device();d.change=true;assertEquals("save-changed",fast(d));assertEquals(0,d.kills);
    }
    @Test public void pidStillPresentBlocksNewTitle()throws Exception{
        Device d=new Device();d.remaining="14802";assertEquals("unconfirmed",fast(d));assertEquals(1,d.kills);
    }
    @Test public void failedReadbackBlocksNewTitle()throws Exception{
        Device d=new Device();d.gone="unknown";assertFalse(EdenExit.cleared(fast(d)));assertEquals(1,d.kills);
    }
    @Test public void requireIndependentAbsenceProof()throws Exception{
        Device d=new Device();d.ids=": 2417";d.gone="unknown";
        assertFalse(EdenExit.cleared(fast(d)));d.gone="gone";
        assertEquals("already-gone",fast(d));assertEquals(0,d.kills);
    }
    @Test public void invalidPidNeverMeansGone()throws Exception{
        Device d=new Device();
        for(String bad:new String[]{"","error",":","14802 14803 : 2417","0 : 2417"}){
            d.ids=bad;assertFalse(EdenExit.cleared(fast(d)));
        }
        assertEquals(0,d.kills);
    }
    @Test public void earlyClickWaitsForDestroy()throws Exception{
        Device d=new Device();long now=System.currentTimeMillis();
        assertEquals("cancelled",EdenExit.check(now-5000,now,d,()->true,true));assertEquals(0,d.kills);
    }
    @Test public void joiningBackgroundCheckNeverLaunchesTwice(){
        EdenExit.Visit v=new EdenExit.Visit(null,1,2);int[] runs={0};
        assertTrue(v.begin(false));assertTrue(v.queue(x->runs[0]++));
        assertFalse(v.queue(x->runs[0]++));assertFalse(v.begin(true));assertEquals(0,runs[0]);
        v.complete("released");assertEquals(1,runs[0]);assertFalse(v.begin(true));
    }
    @Test public void delayedCheckCannotRaceEarlyCheck(){
        EdenExit.Visit v=new EdenExit.Visit(null,1,2);
        assertTrue(v.queue(x->assertEquals("released",x)));assertTrue(v.begin(true));
        assertFalse(v.begin(false));v.complete("released");assertNull(v.next);
    }
    @Test public void retryOnlyForIncompleteTeardownOrSave(){
        assertTrue(EdenExit.retryAtBackground("busy",4000));
        assertTrue(EdenExit.retryAtBackground("save-changed",7000));
        assertFalse(EdenExit.retryAtBackground("no-normal-exit",2500));
        assertFalse(EdenExit.retryAtBackground("busy",12000));
        for(String s:new String[]{"absent","unconfirmed","save-changed","unknown-save","no-normal-exit","cancelled","busy","unavailable"})
            assertFalse(EdenExit.cleared(s));
    }

    @Test public void mixedReturnKeepsOriginalAnchor(){
        long back=EdenExit.exitAnchor(0,1797665489646L);
        String trace="1797665443.879 24685 24685 I wm_on_resume_called: [183473202,"+ACT+",RESUME_ACTIVITY,23]\n"
            +"1797665489.533 2881 5755 I wm_finish_activity: [0,183473202,2824,dev.eden.eden_emulator/"+ACT+",app-request]\n"
            +"1797665490.319 24685 24685 I wm_on_destroy_called: [183473202,"+ACT+",performDestroy,7]";
        for(long now:new long[]{1797665509694L,1797665923971L,1797666099767L}){
            assertFalse(EdenExit.normal(trace,1797665380368L,now,24685,2881));
            back=EdenExit.exitAnchor(back,now);
            assertTrue(EdenExit.normal(trace,1797665380368L,back,24685,2881));
            assertTrue(EdenExit.sameGame(trace,1797665380368L,24685));
        }
    }
    // 731N / 216: Eden finished at 20:07:30.053, RetroArch finished at
    // 20:08:00.406. The second home visit was checked at 20:08:13.508.
    @Test public void oldEdenExitOnRetroArchReturnWaitsForExplicitCheck()throws Exception{
        Device d=new Device();
        long latest=System.currentTimeMillis()-13102;
        d.back=latest-30353+451; // Device reports finish 451 ms before Eden return.
        String result=EdenExit.check(d.back-107152,latest,d,()->true);
        assertEquals("deferred",result);
        assertFalse(EdenExit.cleared(result));
        assertEquals(1,d.reads);
        assertEquals(0,d.samples);
        assertEquals(0,d.kills);
    }

    private String visit(Device d,EdenExit.Visit v,boolean explicit){
        return EdenExit.checkReturn(v,explicit,System.currentTimeMillis(),back->{
            try{return EdenExit.check(v.start,back,d,()->true,explicit);}
            catch(Exception e){throw new AssertionError(e);}
        });
    }

    @Test public void deferredVisitRechecksOriginalGameOnQueuedClick(){
        Device d=new Device();
        long latest=System.currentTimeMillis()-13102;
        d.back=latest-30353+451;
        EdenExit.Visit v=new EdenExit.Visit(null,d.back-107152,d.back,latest);
        assertTrue(v.begin(false));
        int[] deliveries={0};
        assertTrue(v.queue(x->{assertEquals("released",x);deliveries[0]++;}));
        assertFalse(v.queue(x->fail("duplicate")));
        String idle=visit(d,v,false);
        assertEquals("deferred",idle);
        assertTrue(EdenExit.needsExplicitCheck(idle,System.currentTimeMillis()-v.back));
        assertEquals(0,d.kills);assertEquals(0,d.samples);assertEquals(0,deliveries[0]);
        v.running=false;
        assertTrue(v.begin(true));
        v.complete(visit(d,v,true));
        assertEquals(1,deliveries[0]);assertEquals(1,d.kills);assertEquals(2,d.samples);
        assertEquals(d.back,v.back);
    }
    @Test public void deferredThenSaveChangesStillBlocks(){
        Device d=new Device();d.change=true;
        long latest=System.currentTimeMillis()-14000;
        d.back=latest-32000;
        EdenExit.Visit v=new EdenExit.Visit(null,d.back-107152,d.back,latest);
        assertEquals("deferred",visit(d,v,false));
        assertEquals("save-changed",visit(d,v,true));
        assertEquals(2,d.samples);assertEquals(0,d.kills);
    }
    @Test public void realExitAfterResumingEdenStillUsesLatestReturn(){
        Device d=new Device();
        EdenExit.Visit v=new EdenExit.Visit(null,d.back-107152,d.back-40000,d.back);
        assertEquals("released",visit(d,v,false));
        assertEquals(2,d.samples);assertEquals(1,d.kills);
    }
    @Test public void pausedOrWrongOwnerDoesNotBecomePriorExit(){
        Device d=new Device();
        long latest=System.currentTimeMillis()-14000;
        d.back=latest-32000;
        EdenExit.Visit v=new EdenExit.Visit(null,d.back-107152,d.back,latest);
        d.paused=true;
        assertEquals("no-normal-exit",visit(d,v,false));
        assertEquals("no-normal-exit",visit(d,v,true));
        d.paused=false;d.ids="14803 : 2417";
        assertEquals("no-normal-exit",visit(d,v,false));
        assertEquals("no-normal-exit",visit(d,v,true));
        assertEquals(0,d.samples);assertEquals(0,d.kills);
    }
    @Test public void idleDeadlineDoesNotMoveOnMixedReturns(){
        long back=1797573282152L;
        EdenExit.Visit v=new EdenExit.Visit(null,back-107152,back,back+15000);
        assertEquals("busy",EdenExit.checkReturn(v,false,back+30000,x->{assertEquals(back,x);return "busy";}));
        assertEquals("deferred",EdenExit.checkReturn(v,false,back+30001,x->{assertEquals(v.resumed,x);return "deferred";}));
        assertEquals("busy",EdenExit.checkReturn(v,true,back+30001,x->{assertEquals(back,x);return "busy";}));
        assertFalse(EdenExit.cleared("deferred"));
    }

    @Test public void sameBootRestoresOnlyTimes(){
        assertTrue(EdenExit.sameSession(8,8,100,0,125));
        assertTrue(EdenExit.sameSession(8,8,100,105,125));
        assertFalse(EdenExit.sameSession(8,9,100,105,125));
        assertFalse(EdenExit.sameSession(-1,-1,100,105,125));
        assertFalse(EdenExit.sameSession(8,8,0,0,125));
        assertFalse(EdenExit.sameSession(8,8,100,98,125));
        assertFalse(EdenExit.sameSession(8,8,100,105,102));
    }
    @Test public void lateRequiresSameResume(){
        long start=1797573175000L;
        assertTrue(EdenExit.sameGame(EVENTS,start,14802));
        assertFalse(EdenExit.sameGame(EVENTS,start,12345));
        assertFalse(EdenExit.sameGame(EVENTS.replaceFirst("2980672","9988732"),start,14802));
        assertFalse(EdenExit.sameGame(EVENTS,1797573177000L,14802));
        assertFalse(EdenExit.sameGame(EVENTS.substring(EVENTS.indexOf('\n')+1),start,14802));
        assertFalse(EdenExit.sameGame(EVENTS.replace("wm_on_resume_called","wm_new_intent"),start,14802));
    }
    private static String late(Device d)throws Exception{
        d.back=System.currentTimeMillis()-600000;
        return EdenExit.check(d.back-107152,d.back,d,()->true,true);
    }
    @Test public void manualLateRevalidates()throws Exception{
        Device d=new Device();assertEquals("released",late(d));assertEquals(1,d.kills);assertEquals(2,d.reads);
    }
    @Test public void latePauseBlocks()throws Exception{
        Device d=new Device();d.paused=true;assertEquals("no-normal-exit",late(d));assertEquals(0,d.kills);
    }
    @Test public void lateSaveChangeBlocks()throws Exception{
        Device d=new Device();d.change=true;assertEquals("save-changed",late(d));assertEquals(0,d.kills);
    }
    @Test public void lateRestartBlocks()throws Exception{
        Device d=new Device();d.restart=true;assertEquals("cancelled",late(d));assertEquals(0,d.kills);
    }
    @Test public void lateActivityBlocks()throws Exception{
        Device d=new Device();d.state="busy";assertEquals("busy",late(d));assertEquals(0,d.kills);
    }
    @Test public void lateStillRequiresDeath()throws Exception{
        Device d=new Device();d.remaining="14802";assertEquals("unconfirmed",late(d));assertEquals(1,d.kills);
    }

    @Test public void successClosesVisitAndCannotReleaseOrLaunchTwice(){
        for(String outcome:new String[]{"released","already-gone"}){
            EdenExit.Visit v=new EdenExit.Visit(null,1,2);
            int[] launches={0};
            assertTrue(v.queue(x->launches[0]++));
            assertTrue(v.begin(true));
            v.complete(outcome);
            assertFalse(v.begin(false));
            assertFalse(v.queue(x->launches[0]++));
            assertEquals(1,launches[0]);
            assertTrue(new EdenExit.Visit(null,3,4).begin(false));
        }
    }
    @Test public void repeatedCrashClicksCannotLaunchOrExtendCooldown(){
        EdenExit.Visit v=new EdenExit.Visit(null,1,2);
        v.recordCheck("no-normal-exit",100);
        int[] blocked={0};
        for(int i=1;i<=11;i++){
            assertTrue(v.queue(x->{assertFalse(EdenExit.cleared(x));blocked[0]++;}));
            assertTrue(v.begin(true));
            assertTrue(v.throttled(100+i*900));
            v.complete("no-normal-exit");
            assertFalse(v.running);
            assertNull(v.next);
        }
        assertEquals(11,blocked[0]);
        assertFalse(v.throttled(10100));
        assertFalse(new EdenExit.Visit(null,1,2,3).throttled(200));
    }
    @Test public void transientOrChangingSaveStillAllowsFullRecheck(){
        EdenExit.Visit v=new EdenExit.Visit(null,1,2);
        for(String result:new String[]{"busy","save-changed","deferred","cancelled","unavailable","unknown-save"}){
            v.recordCheck(result,300);
            assertFalse(v.throttled(301));
            assertFalse(EdenExit.cleared(result));
        }
    }
    @Test public void quickSwitchReusesOneLinkAndStaleTimerCannotCloseIt(){
        ControlConnection.Lifetime link=new ControlConnection.Lifetime();
        long old=link.arm(0);
        assertFalse(link.expired(15224));
        link.retain();
        assertFalse(link.canClose(old));
        long latest=link.arm(19500);
        assertFalse(link.canClose(old));
        assertTrue(link.canClose(latest));
    }
    @Test public void staleLinkNeverReusedEvenIfTimerDelayed(){
        ControlConnection.Lifetime link=new ControlConnection.Lifetime();
        link.arm(100);
        assertFalse(link.expired(30099));
        assertTrue(link.expired(30100));
    }
    @Test public void launchedGameHoldsLinkUntilReturn(){
        ControlConnection.Lifetime link=new ControlConnection.Lifetime();
        long old=link.arm(100);
        link.game=true;
        link.arm(150);
        assertFalse(link.expired(600000));
        assertFalse(link.canClose(old));
        link.game=false;
        link.arm(610000);
        assertTrue(link.expired(640000));
    }
}
