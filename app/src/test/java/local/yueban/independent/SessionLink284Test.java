package local.yueban.independent;

import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.Display;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Exercise production display callbacks and check() on a paused main looper.
 * Pause the IO queue at the boundary before any actual transport. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},application=RemoteInput.class,shadows={PanelInventory298.class,CoverBackTest.Peer.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class SessionLink284Test {
    private RemoteInput app;
    private DisplayManager dm;
    private CoverSession session;
    private int tv;
    private final Queue<Runnable> queue=new ArrayDeque<>();
    private final String match="a".repeat(64);
    private void ms(int ms){shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private void state(int id,boolean on){shadowOf(dm.getDisplay(id)).setState(on?Display.STATE_ON:Display.STATE_OFF);}
    private void fold(){state(0,false);state(1,true);session.onDisplayChanged(0);session.onDisplayChanged(1);}
    private void unfold(){state(0,true);state(1,false);session.onDisplayChanged(0);session.onDisplayChanged(1);}
    private void plug(){
        tv=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(dm.getDisplay(tv)).setName("HDMI");
        state(tv,true);
        shadowOf(dm.getDisplay(tv)).setFlags(Display.FLAG_PRESENTATION);
        assertEquals(tv,CoverHost.outputId(app));
    }
    @Before public void setup(){
        app=(RemoteInput)RuntimeEnvironment.getApplication();
        dm=app.getSystemService(DisplayManager.class);
        assertEquals(1,ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1));
        state(0,true);state(1,false);
        ShadowBuild.setModel("SM-F731B");
        PackageInfo p=new PackageInfo();
        p.packageName=CoverExtension.PKG;
        p.setLongVersionCode(2);
        p.applicationInfo=new ApplicationInfo(app.getApplicationInfo());
        p.applicationInfo.packageName=p.packageName;
        p.applicationInfo.metaData=new Bundle();
        p.applicationInfo.metaData.putInt(CoverV2.UI,2);
        p.applicationInfo.metaData.putInt(CoverHost.LAYOUT,0x7f030000);
        shadowOf(app.getPackageManager()).installPackage(p);
        ResolveInfo r=new ResolveInfo();
        r.activityInfo=new ActivityInfo();
        r.activityInfo.packageName=app.getPackageName();
        r.activityInfo.name=HomeActivity.class.getName();
        r.activityInfo.exported=true;
        r.isDefault=true;r.priority=100;
        shadowOf(app.getPackageManager()).setResolveInfosForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),List.of(r));
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        ms(20);
        session=callConstructor(CoverSession.class,from(RemoteInput.class,app),from(DisplayManager.class,dm));
        setStaticField(CoverSession.class,"instance",session);
        setField(session,"io",new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new LinkedBlockingQueue<>()){
            @Override public void execute(Runnable r){queue.add(r);}
        });
        ms(350);
        assertFalse(CoverSession.active());
        assertEquals(0,queue.size());
    }
    @After public void stop(){
        if(session!=null){
            ((Handler)getField(session,"main")).removeCallbacksAndMessages(null);
            dm.unregisterDisplayListener(session);
            app.unregisterReceiver(getField(session,"unlock"));
        }
        setStaticField(CoverSession.class,"instance",null);
    }
    @Test public void stableCableFoldRequestsOnlyOneHandoff(){
        plug();ms(250);fold();ms(400);
        assertEquals(1,queue.size());
        for(int i=0;i<30;i++){session.onDisplayChanged(tv);ms(150);}
        assertEquals(1,queue.size());
        assertTrue(CoverSession.mirroring());
    }
    @Test public void foldWithin100msOfAddComparedWithSettledCable(){
        plug();ms(100);fold();ms(1500);
        int fast=queue.size();
        unfold();ms(400);fold();ms(1500);
        System.out.println("SCENARIO fastFoldRequests="+fast+" secondFoldRequests="+(queue.size()-fast));
        assertEquals(1,queue.size()-fast);
        assertEquals("fold 100 ms after HDMI add should also offer automatic handoff",1,fast);
    }
    @Test public void timingSweepWhileCableAndFoldRace(){
        List<Integer> missed=new ArrayList<>();
        for(int gap:new int[]{0,50,100,150,199,200,201,250,500,1000}){
            unfold();ms(400);
            int before=queue.size();
            plug();ms(gap);fold();ms(2000);
            int starts=queue.size()-before;
            System.out.println("SCENARIO HDMI add -> "+gap+" ms -> fold -> 2000 ms -> "+starts+" request(s)");
            if(starts==0)missed.add(gap);
            assertTrue(starts<=1);
            ShadowDisplayManager.removeDisplay(tv);
            ms(500);
            assertFalse(CoverSession.mirroring());
        }
        System.out.println("METRIC no automatic requests at "+missed);
        assertTrue("missed HDMI-to-fold intervals in ms: "+missed,missed.isEmpty());
    }
    @Test public void alreadyFoldedColdPlugDoesNotImpersonateEarlierSession(){
        fold();ms(400);plug();ms(3000);
        System.out.println("SCENARIO folded before fresh HDMI attach -> 3000 ms -> "+queue.size()+" request(s)");
        assertEquals("",getField(session,"resume"));
        assertFalse(CoverSession.active());
        assertTrue(queue.isEmpty());
        unfold();ms(400);fold();ms(500);
        assertEquals(1,queue.size());
    }
    @Test public void unplugWhileStartingRejectsDelayedSuccessThenRearms(){
        plug();ms(250);fold();ms(400);
        assertEquals(1,queue.size());
        long ticket=getField(session,"serial");
        int old=tv;
        ShadowDisplayManager.removeDisplay(old);
        session.onDisplayRemoved(old);
        ms(400);unfold();ms(300);plug();ms(400);fold();ms(400);
        assertEquals(2,queue.size());
        long current=getField(session,"serial");
        assertTrue(current>ticket);
        callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,old),
                from(String.class,"OK "+match),from(int.class,0));
        assertEquals(current,(long)getField(session,"serial"));
        assertEquals(tv,(int)getField(session,"armed"));
        assertTrue(CoverSession.mirroring());
        assertFalse(CoverSession.active());
    }
    @Test public void lockedThenUnlockedDoesNotDoubleStart(){
        plug();ms(250);
        KeyguardManager key=app.getSystemService(KeyguardManager.class);
        shadowOf(key).setKeyguardLocked(true);
        fold();ms(5000);
        assertTrue(queue.isEmpty());
        shadowOf(key).setKeyguardLocked(false);
        app.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));ms(1000);
        assertEquals(1,queue.size());
    }
    @Test public void rapidReconnectPreservesReceiptButInvalidatesPanel(){
        plug();ms(250);state(1,true);
        CoverRemoteActivity panel=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        setField(session,"panel",panel);setField(session,"current",tv);setField(session,"token",match);
        ShadowDisplayManager.removeDisplay(tv);session.onDisplayRemoved(tv);
        assertFalse(CoverSession.active());
        assertEquals(match,getField(session,"resume"));
        assertNull(getField(session,"panel"));
        fold();plug();ms(1100);
        assertEquals(1,queue.size());
        assertEquals("",getField(session,"resume"));
        assertFalse(CoverSession.active());
        CoverSession.closed(panel,true);
        assertTrue(CoverSession.mirroring());
    }
    @Test public void explicitExitBlocksSameFoldButAllowsNextRealFold(){
        plug();ms(250);state(1,true);
        CoverRemoteActivity panel=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        setField(session,"panel",panel);setField(session,"current",tv);setField(session,"token",match);
        CoverSession.closed(panel,true);
        fold();ms(700);
        assertTrue(queue.isEmpty());
        assertFalse(CoverSession.mirroring());
        unfold();ms(400);fold();ms(500);
        assertEquals(1,queue.size());
    }

    private long interruptMirror(){
        plug();ms(300);state(1,true);
        setField(session,"panel",Robolectric.buildActivity(CoverRemoteActivity.class).get());
        setField(session,"current",tv);
        setField(session,"token",match);
        unplugAgain();fold();ms(200);
        assertEquals(match,getField(session,"resume"));
        return getField(session,"resumeUntil");
    }
    private void unplugAgain(){
        int old=tv;
        ShadowDisplayManager.removeDisplay(old);
        session.onDisplayRemoved(old);
    }
    private void answer(long ticket,int output,String result){
        callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,output),
                from(String.class,result),from(int.class,0));
    }
    @Test public void repeatedFlapsKeepFirstBudgetAndIgnoreOldResponses(){
        long until=interruptMirror();
        for(int count=1;count<=3;count++){
            plug();ms(600);
            assertEquals(count,queue.size());
            assertEquals("",getField(session,"resume"));
            long old=getField(session,"serial");
            int id=tv;
            unplugAgain();ms(250);
            answer(old,id,"OK "+match);
            assertFalse(CoverSession.active());
            assertEquals(match,getField(session,"resume"));
            assertEquals(until,(long)getField(session,"resumeUntil"));
        }
        ms((int)(until-SystemClock.elapsedRealtime())+1);
        plug();ms(900);
        assertEquals("",getField(session,"resume"));
        assertEquals(3,queue.size());
    }
    @Test public void lossBetweenLaunchAndWindowDoesNotMintAnotherBudget(){
        long until=interruptMirror();plug();ms(620);
        state(0,true);
        answer(getField(session,"serial"),tv,"OK "+"d".repeat(64));
        assertTrue(CoverSession.active());
        unplugAgain();fold();ms(300);
        assertEquals(match,getField(session,"resume"));
        assertEquals(until,(long)getField(session,"resumeUntil"));
        plug();ms(650);
        assertEquals(2,queue.size());
    }
    @Test public void sleepWithoutKeyguardWaitsForInteractiveScreen(){
        long until=interruptMirror();
        PowerManager pm=app.getSystemService(PowerManager.class);
        shadowOf(pm).setIsInteractive(false);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        plug();ms(1000);
        assertFalse(CoverExtension.locked(app));
        assertTrue(queue.isEmpty());
        assertEquals(until,(long)getField(session,"resumeUntil"));
        shadowOf(pm).setIsInteractive(true);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));ms(900);
        assertEquals(1,queue.size());
        shadowOf(pm).setIsInteractive(false);
        assertFalse((boolean)callInstanceMethod(session,"live",from(long.class,(long)getField(session,"serial")),
                from(int.class,tv),from(int.class,0),from(long.class,(long)getField(session,"deadline"))));
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));ms(300);
        assertEquals(until,(long)getField(session,"resumeUntil"));
    }
    @Test public void failedDispatchAloneNeverStartsSecondOpen(){
        interruptMirror();plug();ms(610);
        answer(getField(session,"serial"),tv,"");ms(9500);
        assertEquals(1,queue.size());
        assertFalse(CoverSession.mirroring());
        unplugAgain();plug();ms(600);
        assertEquals(1,queue.size());
    }

    private CoverRemoteActivity remote(long ticket){
        var a=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        setField(a,"mBase",a.getBaseContext().createDisplayContext(dm.getDisplay(1)));
        a.setIntent(new Intent().putExtra(CoverSession.REQUEST,ticket));
        return a;
    }
    @Test public void oldControllerCannotAttachOrConsumeReceiptOnNewOutput(){
        long until=interruptMirror();plug();ms(620);
        long old=getField(session,"serial");unplugAgain();ms(200);
        plug();ms(600);state(0,true);
        long current=getField(session,"serial");
        String fresh="d".repeat(64);
        answer(current,tv,"OK "+fresh);
        CoverRemoteActivity stale=remote(old),actual=remote(current);
        assertFalse(CoverSession.attach(stale));
        assertTrue(CoverSession.attach(actual));
        assertFalse(CoverSession.panelReady(stale));
        CoverSession.closed(stale,true);
        assertNotNull(getField(session,"restoring"));
        assertTrue(CoverSession.panelReady(actual));
        assertNull(getField(session,"restoring"));
        unplugAgain();
        assertEquals(fresh,getField(session,"resume"));
        assertTrue((long)getField(session,"resumeUntil")>until);
    }
    @Test public void sentOpenWithoutReplyCannotRetryOnSleep(){
        interruptMirror();plug();ms(620);
        long ticket=getField(session,"serial");
        boolean[] before={true};
        assertTrue((boolean)callInstanceMethod(session,"claimOpen",from(long.class,ticket),from(int.class,tv),
                from(long.class,(long)getField(session,"deadline")),from(boolean[].class,before)));
        assertFalse(before[0]);
        PowerManager pm=app.getSystemService(PowerManager.class);
        shadowOf(pm).setIsInteractive(false);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));ms(300);
        shadowOf(pm).setIsInteractive(true);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));ms(3500);
        assertEquals("",getField(session,"resume"));
        assertEquals(1,queue.size());
        assertFalse(CoverSession.mirroring());
    }

    @Test public void submittedOpenNeedsPhysicalLossBeforeAnotherCheck(){
        long until=interruptMirror();plug();ms(600);
        long ticket=getField(session,"serial");
        int id=tv;
        boolean[] before={true};
        assertTrue((boolean)callInstanceMethod(session,"claimOpen",from(long.class,ticket),from(int.class,id),
                from(long.class,(long)getField(session,"deadline")),from(boolean[].class,before)));
        for(int i=0;i<4;i++){session.onDisplayChanged(id);ms(150);}
        assertEquals(1,queue.size());
        unplugAgain();ms(100);
        assertEquals(until,(long)getField(session,"resumeUntil"));
        plug();ms(600);answer(ticket,id,"OK "+match);
        assertFalse(CoverSession.active());
        assertEquals(2,queue.size());
        assertEquals(tv,(int)getField(session,"armed"));
    }
    @Test public void confirmedMismatchAndUnfoldCannotRecycleAnOldRequest(){
        interruptMirror();plug();ms(600);
        long ticket=getField(session,"serial");
        setField(getField(session,"restoring"),"rejected",true);
        unplugAgain();ms(300);plug();ms(600);
        assertEquals("",getField(session,"resume"));
        assertFalse(CoverSession.mirroring());
        assertEquals(1,queue.size());
        unfold();ms(350);fold();ms(500);
        assertEquals(2,queue.size());
        answer(ticket,tv,"OK "+match);
        assertFalse(CoverSession.active());
    }
    @Test public void inactiveSystemDoesNotGrantQueuedPlayerKeys(){
        plug();ms(300);state(1,true);
        setField(session,"current",tv);
        assertFalse(CoverSession.controlsOutput(tv));
        setField(session,"panel",Robolectric.buildActivity(CoverRemoteActivity.class).get());
        long lease=CoverSession.outputLease(tv);
        assertTrue(CoverSession.controlsOutput(tv));
        assertTrue(CoverSession.controlsOutput(tv,lease));
        setField(session,"serial",lease+1);
        assertFalse(CoverSession.controlsOutput(tv,lease));
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
        assertFalse(CoverSession.controlsOutput(tv));
    }

    private void sleepBeforeWindow(boolean pauseFirst,boolean ready){
        CoverHome286Test.Power.interactive=true;
        interruptMirror();plug();ms(600);
        long ticket=getField(session,"serial");
        assertTrue((boolean)callInstanceMethod(session,"claimOpen",from(long.class,ticket),from(int.class,tv),
                from(long.class,(long)getField(session,"deadline")),from(boolean[].class,new boolean[]{true})));
        state(0,true);
        answer(ticket,tv,"OK "+match+" "+"b".repeat(64));
        CoverRemoteActivity actual=remote(ticket);
        assertTrue(CoverSession.attach(actual));
        if(ready)assertTrue(CoverSession.panelReady(actual));
        HomeActivity home=Robolectric.buildActivity(HomeActivity.class).get();
        CoverSession.homeResumed(home);
        assertEquals(57,(int)getField(session,"homeTask"));
        CoverHome286Test.Power.interactive=false;
        if(pauseFirst)CoverSession.homePaused(home);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));ms(250);
        if(!pauseFirst)CoverSession.homePaused(home);
        assertEquals(ready,((CoverWake)getField(session,"wake")).pending());
        assertEquals("",getField(session,"resume"));
        assertFalse(CoverSession.panelReady(actual));
        fold();
        CoverHome286Test.Power.interactive=true;
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));ms(800);
        assertEquals(ready?2:1,queue.size());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverHome286Test.Task.class,CoverHome286Test.Power.class})
    @Test public void pauseBeforeRestoredWindowDoesNotCreateHomeWake(){sleepBeforeWindow(true,false);}
    @Config(shadows={CoverBackTest.Peer.class,CoverHome286Test.Task.class,CoverHome286Test.Power.class})
    @Test public void offBeforeRestoredWindowDoesNotCreateHomeWake(){sleepBeforeWindow(false,false);}
    @Config(shadows={CoverBackTest.Peer.class,CoverHome286Test.Task.class,CoverHome286Test.Power.class})
    @Test public void confirmedRestoredWindowStillAllowsHomeWake(){sleepBeforeWindow(true,true);}

    @Config(shadows={CoverBackTest.Peer.class,CoverHome286Test.Power.class})
    @Test public void sleepingDisplaysCannotImpersonateAnUnfoldOrExtendWait(){
        CoverHome286Test.Power.interactive=true;
        long until=interruptMirror();
        CoverHome286Test.Power.interactive=false;
        unfold();plug();ms(1000);
        assertTrue(queue.isEmpty());
        assertEquals(until,(long)getField(session,"resumeUntil"));
        fold();
        CoverHome286Test.Power.interactive=true;
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));ms(600);
        assertEquals(1,queue.size());
        CoverHome286Test.Power.interactive=false;
        unfold();app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));ms(500);
        assertEquals(until,(long)getField(session,"resumeUntil"));
        CoverHome286Test.Power.interactive=true;
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));ms(600);
        assertEquals("",getField(session,"resume"));
        assertEquals(1,queue.size());
    }
}
