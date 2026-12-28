package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.View;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.Id;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Simulate the separate HOME task, the original settings caller and an explicit phone return. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad",
        application=RemoteInput.class,shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SetupReturn271Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private ActivityController<PhonePairActivity> first,second;
    private ActivityController<HomeActivity> desktop;

    @Before public void setup(){
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
        new HomeStore(app).reduceMotion(true);
        chooseHome(false);
    }
    @After public void close(){
        if(second!=null)second.close();
        if(desktop!=null)desktop.close();
        if(first!=null)first.close();
    }
    private static void settle(Object owner)throws Exception{
        ExecutorService worker=ReflectionHelpers.getField(owner,"worker");
        for(int i=0;i<2;i++){
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(8,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private Intent home(){return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);}
    private Intent wizard(){return new Intent(app,PhonePairActivity.class).putExtra(OrdinarySetup.MODE,"setup-wizard");}
    private void chooseHome(boolean ours){
        ResolveInfo r=new ResolveInfo();
        r.activityInfo=new ActivityInfo();
        r.activityInfo.packageName=ours?app.getPackageName():"fixture.other.launcher";
        r.activityInfo.name=HomeActivity.class.getName();
        r.activityInfo.exported=true;
        r.priority=100;
        r.isDefault=true;
        shadowOf(app.getPackageManager()).setResolveInfosForIntent(home(),List.of(r));
    }
    private void start(Intent intent)throws Exception{
        first=Robolectric.buildActivity(PhonePairActivity.class,intent).setup().windowFocusChanged(true);
        settle(first.get().setup);
        assertNull(shadowOf(first.get()).getNextStartedActivity());
    }
    private void click(PhonePairActivity page,String tag){
        View button=page.getWindow().getDecorView().findViewWithTag(tag);
        assertNotNull(tag,button);
        assertTrue(tag,button.isShown());
        assertTrue(tag,button.performClick());
        shadowOf(Looper.getMainLooper()).idle();
    }
    private void step(Id target){
        PhonePairActivity page=first.get();
        OrdinarySetupFlow flow=page.setup.flow;
        click(page,"wizard:0");
        for(int n=0;n<Id.values().length && flow.screen==STEP && flow.current!=target;n++)
            click(page,flow.action(0)==null?"wizard:0":"wizard:1");
        assertEquals(STEP,flow.screen);
        assertEquals(target,flow.current);
        assertNull(shadowOf(page).getNextStartedActivity());
    }
    private void leave(){
        first.windowFocusChanged(false).pause();
    }
    private void selectLauncher(){
        step(HOME);
        PhonePairActivity page=first.get();
        click(page,page.setup.flow.action(0)==null?"wizard:1":"wizard:0");
        assertNotNull(shadowOf(page).getNextStartedActivity());
        leave();
    }
    private Intent launch(Intent intent)throws Exception{
        desktop=Robolectric.buildActivity(HomeActivity.class,intent.setClass(app,HomeActivity.class))
                .setup().windowFocusChanged(true);
        settle(desktop.get());
        return shadowOf(desktop.get()).getNextStartedActivity();
    }
    private void checkStep(PhonePairActivity page,Id id)throws Exception{
        settle(page.setup);
        assertFalse(page.isFinishing());
        assertEquals(STEP,page.setup.flow.screen);
        assertEquals(id,page.setup.flow.current);
        assertEquals("wizard:0",page.getCurrentFocus().getTag());
        assertNull(shadowOf(page).getNextStartedActivity());
    }
    private void move(Intent next,Id id)throws Exception{
        assertNotNull(next);
        assertEquals(PhonePairActivity.class.getName(),next.getComponent().getClassName());
        assertFalse(first.get().isFinishing());
        second=Robolectric.buildActivity(PhonePairActivity.class,next).setup().windowFocusChanged(true);
        checkStep(second.get(),id);
        assertTrue(first.get().isFinishing());
    }

    @Test public void separateHomeTaskContinuesOnlyOnceThenWaitsForUser()throws Exception{
        start(wizard());
        selectLauncher();
        chooseHome(true);
        Intent next=launch(home());
        assertNotNull(next);
        assertEquals("setup-wizard",next.getStringExtra(OrdinarySetup.MODE));
        assertFalse(SetupReturn.resumeHome(desktop.get()));
        move(next,HOME);
        assertEquals(Boolean.TRUE,second.get().setup.flow.state.home);
        assertNull(second.get().setup.flow.action(0));
        click(second.get(),"wizard:0");
        assertNotEquals(HOME,second.get().setup.flow.current);
        second.get().finish();
        assertFalse(SetupReturn.resumeHome(desktop.get()));
        assertFalse(app.getSharedPreferences("welcome",0).getBoolean("pending",true));
    }
    @Test public void firstRunCanReturnViaExistingSingleTopHomeWithoutRearmingWelcome()throws Exception{
        assertNull(launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)));
        desktop.windowFocusChanged(false).pause();
        start(new Intent(app,PhonePairActivity.class).putExtra("welcome",true));
        selectLauncher();
        chooseHome(true);
        desktop.newIntent(home()).resume().windowFocusChanged(true);
        settle(desktop.get());
        Intent next=shadowOf(desktop.get()).getNextStartedActivity();
        assertNotNull(next);
        assertTrue(next.getBooleanExtra("welcome",false));
        move(next,HOME);
        assertFalse(app.getSharedPreferences("welcome",0).getBoolean("pending",true));
    }
    @Test public void normalCallerResumeConsumesReturnBeforeLaterHomePress()throws Exception{
        start(wizard());
        selectLauncher();
        chooseHome(true);
        first.resume().windowFocusChanged(true);
        checkStep(first.get(),HOME);
        assertNull(first.get().setup.flow.action(0));
        leave();
        assertNull(launch(home()));
    }
    @Test public void transientCallerResumeBeforeHomeFocusKeepsTheSameStep()throws Exception{
        start(wizard());
        selectLauncher();
        chooseHome(true);
        first.resume().pause();
        Intent next=launch(home());
        assertNotNull(next);
        Intent original=new Intent(next);
        move(next,HOME);
        Bundle saved=new Bundle();
        second.windowFocusChanged(false).pause().saveInstanceState(saved).stop().destroy();
        second=Robolectric.buildActivity(PhonePairActivity.class,original).setup(saved).windowFocusChanged(true);
        checkStep(second.get(),HOME);
        assertNull(second.get().setup.flow.action(0));
    }
    @Test public void cancelledChooserDoesNotClaimSuccessOrInterceptTheNextHome()throws Exception{
        start(wizard());
        selectLauncher();
        assertNull(launch(home()));
        chooseHome(true);
        assertFalse(SetupReturn.resumeHome(desktop.get()));
        chooseHome(false);
        first.resume().windowFocusChanged(true);
        checkStep(first.get(),HOME);
        assertEquals(TvDiagnostics.Action.HOME_SETTINGS,first.get().setup.flow.action(0));
    }
    @Test public void reopeningAnAlreadyHeldRoleIsNotAChange()throws Exception{
        chooseHome(true);
        start(wizard());
        selectLauncher();
        assertNull(launch(home()));
    }
    @Test public void staleOrFinishedWizardsDoNotRedirect()throws Exception{
        start(wizard());
        selectLauncher();
        chooseHome(true);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(91));
        assertNull(launch(home()));
        first.get().finish();
        Intent next=wizard();
        SetupReturn.resumeRequested(next,Display.DEFAULT_DISPLAY);
        assertEquals(1,next.getExtras().size());
    }
    @Test public void nonHomeLaunchAndExplicitCommandsStayIndependent(){
        assertTrue(SetupReturn.homeIntent(home()));
        assertFalse(SetupReturn.homeIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)));
        assertFalse(SetupReturn.homeIntent(home().putExtra("remote_action","settings")));
        assertFalse(SetupReturn.homeIntent(home().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)));
        assertFalse(SetupReturn.homeIntent(new Intent()));
    }
    @Test public void originalCallerRecreationAfterLauncherChoiceRefreshesWithoutOpeningAnything()throws Exception{
        start(wizard());
        selectLauncher();
        Bundle state=new Bundle();
        first.saveInstanceState(state).stop().destroy();
        chooseHome(true);
        first=Robolectric.buildActivity(PhonePairActivity.class,wizard()).setup(state).windowFocusChanged(true);
        checkStep(first.get(),HOME);
        assertNull(first.get().setup.flow.action(0));
        assertNull(launch(home()));
    }
    @Test public void permissionReturnStaysOnAccessAndNeverTriggersHomeTransfer()throws Exception{
        start(wizard());
        step(ACCESS);
        click(first.get(),"wizard:0");
        assertNotNull(shadowOf(first.get()).getNextStartedActivity());
        leave();
        chooseHome(true);
        assertNull(launch(home()));
        first.resume().windowFocusChanged(true);
        checkStep(first.get(),ACCESS);
    }
    @Test public void wirelessRecreationResetsShortcutFocusWhenOperationSucceeds()throws Exception{
        Settings.Global.putInt(app.getContentResolver(),Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,1);
        Settings.Global.putInt(app.getContentResolver(),SharedHdmiPairing.WIRELESS_SETTING,0);
        start(wizard());
        step(WIRELESS);
        click(first.get(),"wizard:2");
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                shadowOf(first.get()).getNextStartedActivity().getAction());
        leave();
        Bundle state=new Bundle();
        first.saveInstanceState(state).stop().destroy();
        Settings.Global.putInt(app.getContentResolver(),SharedHdmiPairing.WIRELESS_SETTING,1);
        first=Robolectric.buildActivity(PhonePairActivity.class,wizard()).setup(state).windowFocusChanged(true);
        checkStep(first.get(),WIRELESS);
        assertNull(first.get().setup.flow.action(0));
    }
    @Test public void explicitPhoneReturnOnlyUsesLiveWizardOnTheSameDisplay()throws Exception{
        start(new Intent(app,PhonePairActivity.class).putExtra("welcome",true));
        step(PAIR);
        leave(); // The user opened wireless settings from the phone instead of pressing a wizard button.
        Intent other=wizard();
        SetupReturn.resumeRequested(other,91);
        assertEquals(1,other.getExtras().size());
        Intent checks=wizard().putExtra(OrdinarySetup.MODE,"system-check");
        SetupReturn.resumeRequested(checks,Display.DEFAULT_DISPLAY);
        assertEquals(1,checks.getExtras().size());
        Intent requested=wizard();
        SetupReturn.resumeRequested(requested,Display.DEFAULT_DISPLAY);
        assertTrue(requested.getBooleanExtra("welcome",false));
        move(requested,PAIR);
        assertFalse(second.get().setup.flow.direction);
        assertNull(second.get().setup.flow.cross);
    }
    @Test public void diagnosticRowCannotBeConsumedAsAWizard()throws Exception{
        start(wizard().putExtra(OrdinarySetup.MODE,"system-check"));
        click(first.get(),"diagnosis:HOME");
        click(first.get(),"wizard:0");
        assertNotNull(shadowOf(first.get()).getNextStartedActivity());
        leave();
        chooseHome(true);
        Intent next=wizard();
        SetupReturn.resumeRequested(next,Display.DEFAULT_DISPLAY);
        assertEquals(1,next.getExtras().size());
        Intent diagnostic=launch(home());
        assertNotNull(diagnostic);
        assertEquals("system-check",diagnostic.getStringExtra(OrdinarySetup.MODE));
        move(diagnostic,HOME);
        assertTrue(second.get().setup.flow.targeted);
        assertEquals(Boolean.TRUE,second.get().setup.flow.state.home);
        click(second.get(),"wizard:1");
        assertEquals(CHECKS,second.get().setup.flow.screen);
        assertEquals(HOME,second.get().setup.flow.report.selected);
        assertTrue(second.get().setup.flow.report.reviewed);
        assertFalse(SetupReturn.resumeHome(desktop.get()));
    }
}
