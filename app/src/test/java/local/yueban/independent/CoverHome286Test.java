package local.yueban.independent;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowPowerManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

/** Drive the actual receiver and session callbacks. Keep power and broadcasts
 * independently controllable and stop every request before any transport. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},application=RemoteInput.class,shadows={PanelInventory298.class,CoverBackTest.Peer.class,
        CoverBackTest.Policy.class,CoverHome286Test.Task.class,CoverHome286Test.Power.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverHome286Test {
    @Implements(Activity.class)
    public static class Task extends ShadowActivity {
        @Implementation public int getTaskId(){return 57;}
    }
    @Implements(PowerManager.class)
    public static class Power extends ShadowPowerManager {
        static boolean interactive;
        @Implementation public boolean isInteractive(){return interactive;}
    }
    private final HomeHandoff284Test base=new HomeHandoff284Test();
    private CoverSession session;
    private CoverRemoteActivity panel;
    private HomeActivity home;
    private RemoteInput app;
    private DisplayManager dm;
    private Queue<Runnable> queue;
    private int tv;
    private void advance(long ms){shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private void broadcast(String action){app.sendBroadcast(new Intent(action));advance(0);}
    private void display(int id,boolean on){
        shadowOf(dm.getDisplay(id)).setState(on?Display.STATE_ON:Display.STATE_OFF);
        session.onDisplayChanged(id);
    }
    @Before public void start(){
        Power.interactive=true;
        base.setup();
        callInstanceMethod(base,"plug");
        advance(300);
        app=getField(base,"app");
        home=getField(base,"home");
        dm=getField(base,"dm");
        tv=getField(base,"tv");
        queue=getField(base,"queue");
        session=getField(base,"session");
        panel=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        setField(panel,"mBase",panel.getBaseContext().createDisplayContext(dm.getDisplay(1)));
        display(1,true);
        setField(session,"current",tv);
        setField(session,"panel",panel);
        setField(session,"sinkDigest","b".repeat(64));
        setField(session,"token","a".repeat(64));
        assertEquals(57,home.getTaskId());
        assertTrue(CoverSession.controls(panel,tv));
        CoverSession.homeResumed(home);
        CoverSession.rememberForeground(CoverSession.receiptLease(tv),tv,null,"t57}");
        assertTrue(queue.isEmpty());
    }
    @After public void stop(){Power.interactive=true;base.stop();}
    private void off(){
        Power.interactive=false;
        broadcast(Intent.ACTION_SCREEN_OFF);
    }
    private void wake(int count){
        assertTrue(queue.isEmpty());
        display(0,false);
        display(1,true);
        Power.interactive=true;
        var lock=shadowOf(app.getSystemService(KeyguardManager.class));
        lock.setKeyguardLocked(true);
        broadcast(Intent.ACTION_SCREEN_ON);
        advance(500);
        assertTrue(queue.isEmpty());
        lock.setKeyguardLocked(false);
        broadcast(Intent.ACTION_USER_PRESENT);
        advance(800);
        broadcast(Intent.ACTION_USER_PRESENT);
        advance(800);
        assertEquals(count,queue.size());
        if(count>0)assertTrue((boolean)getField(session,"waking"));
    }
    @Test public void offThenPause(){
        off();
        CoverSession.homePaused(home);
        advance(300);
        wake(1);
    }
    @Test public void pauseWhileInteractiveThenOff(){
        CoverSession.homePaused(home);
        assertFalse(((CoverWake)getField(session,"wake")).pending());
        advance(240);
        off();
        wake(1);
    }
    @Test public void offBroadcastLeadsPowerSample(){
        CoverSession.homePaused(home);
        broadcast(Intent.ACTION_SCREEN_OFF);
        advance(180);
        Power.interactive=false;
        advance(500);
        wake(1);
    }
    @Test public void offWithoutPowerTransitionIsInsufficient(){
        CoverSession.homePaused(home);
        broadcast(Intent.ACTION_SCREEN_OFF);
        advance(550);
        wake(0);
    }
    @Test public void controllerStopsBeforeBroadcast(){
        CoverSession.homePaused(home);
        Power.interactive=false;
        CoverSession.closed(panel);
        advance(240);
        broadcast(Intent.ACTION_SCREEN_OFF);
        wake(1);
    }
    @Test public void ordinaryPauseAndOnAreInsufficient(){
        CoverSession.homePaused(home);
        broadcast(Intent.ACTION_SCREEN_ON);
        broadcast(Intent.ACTION_USER_PRESENT);
        advance(600);
        assertTrue(queue.isEmpty());
        assertTrue(CoverSession.active());
    }
    @Test public void pauseGraceEndsAtThreeSeconds(){
        CoverSession.homePaused(home);
        advance(3000);
        off();
        wake(0);
    }
    @Test public void pauseNearLimitDoesNotResetTheOffDeadline(){
        CoverSession.homePaused(home);
        advance(2800);
        Power.interactive=false;
        CoverSession.closed(panel);
        advance(210);
        broadcast(Intent.ACTION_SCREEN_OFF);
        wake(0);
    }
    @Test public void offPowerInversionDoesNotExtendThirtySeconds(){
        CoverSession.homePaused(home);
        broadcast(Intent.ACTION_SCREEN_OFF);
        advance(1800);
        Power.interactive=false;
        advance(28200);
        wake(0);
    }
    @Test public void confirmedPlayerRevokesPausedHome(){
        CoverSession.homePaused(home);
        CoverSession.rememberForeground(CoverSession.receiptLease(tv),tv,"org.example.player","t93}");
        off();
        wake(0);
    }
    @Test public void userExitRevokesPausedHome(){
        CoverSession.homePaused(home);
        CoverSession.closed(panel,true);
        off();
        wake(0);
    }
    @Test public void offThenDisconnectIsNotACableWait(){
        CoverSession.homePaused(home);
        off();
        session.onDisplayRemoved(tv);
        assertEquals("",getField(session,"resume"));
        wake(0);
    }
    @Test public void changingLauncherBeforeUnlockRevokesWake(){
        CoverSession.homePaused(home);
        off();
        ResolveInfo other=new ResolveInfo();
        other.activityInfo=new ActivityInfo();
        other.activityInfo.packageName="org.example.other";
        other.activityInfo.name="org.example.other.Launcher";
        other.activityInfo.exported=true;
        other.isDefault=true;other.priority=200;
        shadowOf(app.getPackageManager()).setResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),List.of(other));
        wake(0);
    }
}
