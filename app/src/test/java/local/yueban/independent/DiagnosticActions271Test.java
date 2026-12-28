package local.yueban.independent;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Looper;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.util.ReflectionHelpers;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.*;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static local.yueban.independent.TvDiagnostics.Action.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Manual diagnostic actions must remain actionable after cancellation and re-reading. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad",
        application=RemoteInput.class,shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class DiagnosticActions271Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private static final String REQUEST="ordinary.setup.request";

    @Before public void configure(){
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
    }
    private OrdinaryChecks sample(){
        OrdinaryChecks s=new OrdinaryChecks();
        s.lan=s.paired=s.remoteEnabled=s.listening=s.accessEnabled=s.bound=true;
        s.lanId="fixture";s.pairGeneration=1;
        s.wirelessSupported=s.coverSupported=true;
        s.developer=s.wirelessOn=true;
        s.wireless="unpaired";s.identity=s.wirelessPaired=false;
        s.home=s.wired=s.external=s.coverInstalled=s.coverEnabled=false;
        return s;
    }
    private void inspect(OrdinarySetupFlow f,Id id){
        assertEquals(CHECKS,f.screen);
        f.inspect(f.report.items.indexOf(f.report.find(id)));
        assertEquals(STEP,f.screen);
        assertEquals(id,f.current);
        assertEquals(id,f.report.selected);
    }
    private OrdinarySetupFlow visit(OrdinaryChecks s,Id id){
        OrdinarySetupFlow f=new OrdinarySetupFlow(true);
        f.update(s);
        inspect(f,id);
        return f;
    }
    private OrdinarySetupFlow recreate(OrdinarySetupFlow prior,OrdinaryChecks s){
        Bundle saved=new Bundle();
        prior.save(saved);
        OrdinarySetupFlow f=new OrdinarySetupFlow(true);
        f.restore(saved);
        f.update(s);
        return f;
    }
    @Test public void everyRowCanRecheckInPlaceAndReturnToItsOwnSelection(){
        for(Id id:Id.values()){
            OrdinarySetupFlow f=visit(sample(),id);
            assertNotNull(id.name(),f.action(0));
            assertEquals(f.action(0).label,f.page().first);
            assertEquals("返回检测",f.page().second);
            assertNull(f.action(1));
            if(f.action(2)!=null)assertEquals(f.action(2).label,f.page().shortcut);
            String before=f.report.before.value;
            f.update(sample());
            f.afterAction(RESCAN);
            assertEquals(STEP,f.screen);
            assertEquals(id,f.current);
            assertTrue(f.report.reviewed);
            assertTrue(f.back());
            assertEquals(CHECKS,f.screen);
            assertEquals(before,f.report.before.value);
            assertEquals(id,f.report.items.get(f.report.index()).id);
            assertFalse(f.back());
        }
    }
    @Test public void declinedPermissionIsRetryableAndGrantOffersPhoneTest(){
        OrdinaryChecks s=sample();
        s.accessEnabled=s.bound=false;
        OrdinarySetupFlow f=visit(s,ACCESS);
        assertEquals(PERMISSION,f.action(0));
        assertEquals(DETAILS,f.action(2));
        f.afterAction(PERMISSION);
        assertEquals(STEP,f.screen);
        assertEquals(PERMISSION,f.action(0));
        s.accessEnabled=true;
        f.update(s);
        f.afterAction(DETAILS);
        assertEquals(Tone.ISSUE,f.report.find(ACCESS).tone);
        assertEquals(PERMISSION,f.action(0));
        f.update(sample());
        assertEquals(TEST_PHONE,f.action(0));
        assertEquals("未开启",f.report.before.value);
        assertNull(f.cross);
    }
    @Test public void returnKeyTestRequiresRealDirectionAndExplicitAnswer(){
        OrdinarySetupFlow f=visit(sample(),ACCESS);
        assertTrue(f.openChild(f.action(0)));
        assertEquals(PHONE,f.current);
        assertFalse(f.receiveDirection(false));
        assertTrue(f.receiveDirection(true));
        assertNull(f.action(0));
        assertEquals("返回跨应用",f.page().first);
        assertEquals(STEP,f.screen);
        assertTrue(f.back());
        assertEquals(ACCESS,f.current);
        assertEquals(CROSS,f.action(0));
        f.afterAction(CROSS);
        assertEquals(CONFIRM,f.screen);
        assertTrue(f.back());
        assertNull(f.cross);
        f.afterAction(CROSS);
        f.answer(false);
        assertEquals(CHECKS,f.screen);
        assertEquals(Tone.ISSUE,f.report.find(ACCESS).tone);
        inspect(f,ACCESS);
        assertEquals(PERMISSION,f.action(0));
        assertEquals(CROSS,f.action(2));
        f.afterAction(f.action(2));
        f.answer(true);
        assertEquals(CHECKS,f.screen);
        assertEquals(Boolean.TRUE,f.cross);
        assertEquals("已确认返回",f.report.find(ACCESS).value);
    }
    @Test public void independentDisplayAndLostSessionInvalidatePendingConfirmation(){
        for(boolean separate:new boolean[]{true,false}){
            OrdinarySetupFlow f=visit(sample(),ACCESS);
            assertTrue(f.openChild(TEST_PHONE));
            assertTrue(f.receiveDirection(true));
            assertTrue(f.back());
            f.afterAction(CROSS);
            OrdinaryChecks next=sample();
            if(separate)next.separateScreen=true;
            else next.pairGeneration++;
            f.update(next);
            f.answer(true);
            assertNull(f.cross);
            assertEquals(STEP,f.screen);
            assertEquals(separate?RESCAN:TEST_PHONE,f.action(0));
            assertNotEquals(CROSS,f.action(2));
        }
    }
    @Test public void phonePrerequisiteSurvivesSettingsAndRecreationWithoutGrantingProof(){
        OrdinaryChecks s=sample();
        s.lan=s.paired=false;
        OrdinarySetupFlow f=visit(s,ACCESS);
        assertTrue(f.openChild(TEST_PHONE));
        assertEquals(WIFI,f.action(0));
        assertFalse(f.receiveDirection(true));
        s.lan=true;
        f.update(s);
        f.afterAction(WIFI);
        assertEquals(QR,f.action(0));
        f.update(sample());
        f.afterAction(QR);
        assertTrue(f.receiveDirection(true));
        f=recreate(f,sample());
        assertFalse(f.direction);
        assertEquals(PHONE,f.current);
        assertEquals(MANAGE,f.action(0));
        assertTrue(f.back());
        assertEquals(ACCESS,f.current);
        assertEquals(TEST_PHONE,f.action(0));
        assertTrue(f.back());
        assertEquals(ACCESS,f.report.selected);
    }
    @Test public void failedListenerCanReachPairingSettingsAndLocalInputThenUnwindOneLevelAtATime(){
        OrdinaryChecks s=sample();
        OrdinarySetupFlow f=visit(s,PANEL);
        assertEquals(PAIRING,f.action(0));
        assertTrue(f.openChild(f.action(0)));
        assertEquals(DEBUG,f.action(0));
        assertEquals(CODE,f.action(2));
        s.identity=true;
        s.wireless="disconnected";
        f.update(s);
        f.afterAction(CODE);
        assertEquals(PAIR,f.current);
        assertEquals(PROBE,f.action(0));
        assertEquals(REPAIR,f.action(2));
        assertTrue(f.openChild(f.action(2)));
        assertFalse(f.openChild(REPAIR));
        assertEquals(DEBUG,f.action(0));
        assertEquals(CODE,f.action(2));
        f.focus=2;
        f=recreate(f,s);
        assertEquals(2,f.focus);
        assertEquals(CODE,f.action(2));
        assertEquals("返回配对",f.page().second);
        assertTrue(f.back());
        assertEquals(PROBE,f.action(0));
        assertEquals("返回监听",f.page().second);
        assertTrue(f.back());
        assertEquals(PANEL,f.current);
        assertNotEquals(START,f.action(0));
        s.wirelessPaired=true;
        s.wireless="paired";
        f.update(s);
        assertEquals(START,f.action(0));
        assertEquals(PAIRING,f.action(2));
        assertTrue(f.back());
        assertEquals(CHECKS,f.screen);
        assertEquals(PANEL,f.report.selected);
    }
    @Test public void onlyConfirmedListenerIsReadyAndTransientStatesDoNotStartAgain(){
        OrdinaryChecks s=sample();
        s.identity=s.wirelessPaired=true;
        s.wireless="paired";
        OrdinarySetupFlow f=visit(s,PANEL);
        for(String value:new String[]{"no-port","failed","unconfirmed"}){
            s.panel=value;
            f.update(s);
            f.afterAction(START);
            assertEquals(STEP,f.screen);
            assertEquals(Tone.ISSUE,f.report.find(PANEL).tone);
            assertEquals(START,f.action(0));
            assertEquals(PAIRING,f.action(2));
        }
        for(String value:new String[]{"starting","busy","ready"}){
            s.panel=value;
            f.update(s);
            assertEquals(RESCAN,f.action(0));
            assertEquals("ready".equals(value),f.report.find(PANEL).tone==Tone.OK);
        }
        s.panel="previous-ready";
        f.update(s);
        assertEquals(START,f.action(0));
        assertNotEquals(Tone.OK,f.report.find(PANEL).tone);
        s.wirelessOn=false;
        f.update(s);
        assertEquals(DEBUG,f.action(0));
        s.developer=false;
        f.update(s);
        assertEquals(ABOUT,f.action(0));
    }
    @Test public void successfulProbeDoesNotAdvanceOrPreventRepair(){
        OrdinaryChecks s=sample();
        s.identity=s.wirelessPaired=true;
        s.wireless="disconnected";
        OrdinarySetupFlow f=visit(s,PAIR);
        s.wireless="connected";
        f.update(s);
        f.afterAction(PROBE);
        assertEquals(STEP,f.screen);
        assertEquals(PROBE,f.action(0));
        assertTrue(f.openChild(f.action(2)));
        assertEquals(DEBUG,f.action(0));
        s.wirelessOn=false;
        f.update(s);
        assertEquals(RESCAN,f.action(2));
        assertTrue(f.back());
        assertTrue(f.back());
        assertEquals(CHECKS,f.screen);
        assertEquals("本次未连通",f.report.before.value);
        assertEquals("调试未开启",f.report.find(PAIR).value);
    }
    @Test public void displayAndCoverUseOnlyApplicableSettings(){
        OrdinaryChecks s=sample();
        OrdinarySetupFlow f=visit(s,HDMI);
        assertEquals(RESCAN,f.action(0));
        assertEquals(SYSTEM_DISPLAY,f.action(2));
        s.external=true;
        f.update(s);
        assertEquals(SYSTEM_DISPLAY,f.action(0));
        s.wired=true;
        f.update(s);
        assertEquals(DISPLAY,f.action(0));
        assertTrue(f.back());
        inspect(f,COVER);
        assertEquals(UPDATE,f.action(0));
        s.coverInstalled=true;
        f.update(s);
        f.afterAction(UPDATE);
        assertEquals(MANAGE_COVER,f.action(0));
        s.coverEnabled=true;
        f.update(s);
        f.afterAction(MANAGE_COVER);
        assertEquals(STEP,f.screen);
        assertEquals(Tone.OK,f.report.find(COVER).tone);
    }
    @Test public void tourKeepsOptionalPrerequisiteSeparateFromNormalContinuation(){
        OrdinarySetupFlow f=new OrdinarySetupFlow(false);
        f.update(sample());
        f.advance();
        f.advance();
        assertEquals(ACCESS,f.current);
        assertNull(f.action(0));
        assertEquals(TEST_PHONE,f.action(1));
        assertTrue(f.openChild(f.action(1)));
        assertTrue(f.receiveDirection(true));
        f.advance();
        assertEquals(ACCESS,f.current);
        assertEquals(CROSS,f.action(f.focus));
        f.advance();
        assertEquals(HOME,f.current);
        assertFalse(f.targeted);
    }
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void settle(PhonePairActivity page)throws Exception{
        ExecutorService worker=ReflectionHelpers.getField(page.setup,"worker");
        for(int i=0;i<2;i++){
            idle();
            worker.submit(()->{}).get(6,TimeUnit.SECONDS);
            idle();
        }
    }
    private void visible(Activity activity){
        View decor=activity.getWindow().getDecorView();
        ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
        decor.dispatchWindowVisibilityChanged(View.VISIBLE);
        assertTrue(decor.isShown());
    }
    private Intent checks(){
        return new Intent(app,PhonePairActivity.class).putExtra(OrdinarySetup.MODE,"system-check");
    }
    @Test public void offlineHandsetArrowCanSelectReturnAndReadDoesNotSwallowNavigation()throws Exception{
        try(var controller=Robolectric.buildActivity(PhonePairActivity.class,checks()).setup().windowFocusChanged(true)){
            PhonePairActivity page=controller.get();
            visible(page);
            settle(page);
            OrdinarySetupFlow f=page.setup.flow;
            OrdinaryChecks s=sample();
            s.lan=false;
            f.update(s);
            inspect(f,PHONE);
            ReflectionHelpers.callInstanceMethod(page.setup,"render");
            PhoneRemoteInput.execute(app,new JSONObject().put("action","right"));
            assertFalse(f.direction);
            assertEquals(1,f.focus);
            ReflectionHelpers.setField(page.setup,"reading",true);
            assertTrue(page.setup.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT)));
            assertEquals(0,f.focus);
            ReflectionHelpers.setField(page.setup,"probing",true);
            page.setup.back();
            assertEquals(STEP,f.screen);
            assertEquals(PHONE,f.current);
            page.setup.back();
            assertEquals(CHECKS,f.screen);
            assertNull(shadowOf(page).getNextStartedActivity());
        }
    }
    @Test public void acceptedRemoteRestoresOnlyOnMatchingIntentAndStillChecksOutputAndLock()throws Exception{
        int id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display wired=app.getSystemService(DisplayManager.class).getDisplay(id);
        shadowOf(wired).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(wired).setName("HDMI");
        shadowOf(wired).setState(Display.STATE_OFF);
        ExecutorService caller=Executors.newSingleThreadExecutor();
        try(var owner=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true)){
            idle();
            visible(owner.get());
            Future<Void> request=caller.submit(()->{
                RemoteSetup.open(app,"system-check",()->true);
                return null;
            });
            Intent original=null;
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while(original==null && System.nanoTime()<until){
                idle();
                original=shadowOf(owner.get()).getNextStartedActivity();
                if(original==null)Thread.sleep(4);
            }
            assertNotNull(original);
            String accepted=original.getStringExtra(REQUEST);
            assertNotNull(accepted);
            owner.windowFocusChanged(false).pause();
            Bundle saved=new Bundle();
            try(var first=Robolectric.buildActivity(PhonePairActivity.class,new Intent(original)).setup()){
                visible(first.get());
                first.windowFocusChanged(true);
                request.get(2,TimeUnit.SECONDS);
                settle(first.get());
                assertEquals(accepted,first.get().acceptedSetupRequest);
                inspect(first.get().setup.flow,HOME);
                first.windowFocusChanged(false).pause().saveInstanceState(saved);
            }
            assertEquals(accepted,saved.getString(REQUEST));
            try(var next=Robolectric.buildActivity(PhonePairActivity.class,new Intent(original)).setup(new Bundle(saved))){
                visible(next.get());
                next.windowFocusChanged(true);
                settle(next.get());
                assertFalse(next.get().isFinishing());
                assertFalse(next.get().getIntent().hasExtra(REQUEST));
                assertEquals(accepted,next.get().acceptedSetupRequest);
                assertEquals(HOME,next.get().setup.flow.current);
                assertEquals(STEP,next.get().setup.flow.screen);
                assertNull(shadowOf(next.get()).getNextStartedActivity());
                next.get().getWindow().getDecorView().setVisibility(View.INVISIBLE);
                assertFalse(RemoteSetup.accept(next.get(),true));
            }
            for(Intent mismatch:new Intent[]{
                    new Intent(original).putExtra(REQUEST,"new-request"),
                    new Intent(original).putExtra(OrdinarySetup.MODE,"setup-wizard"),
                    new Intent(original).putExtra("ordinary.setup.screen",id)}){
                rejectRestore(mismatch,saved);
            }
            var lock=shadowOf(app.getSystemService(KeyguardManager.class));
            lock.setIsDeviceLocked(true);
            try{rejectRestore(new Intent(original),saved);}
            finally{lock.setIsDeviceLocked(false);}
            ShadowDisplayManager.removeDisplay(id);
            idle();
            rejectRestore(new Intent(original),saved);
        }finally{
            caller.shutdownNow();
            if(app.getSystemService(DisplayManager.class).getDisplay(id)!=null)ShadowDisplayManager.removeDisplay(id);
        }
    }
    private void rejectRestore(Intent replay,Bundle saved){
        try(var page=Robolectric.buildActivity(PhonePairActivity.class,replay).create(new Bundle(saved)).start().resume()){
            assertTrue(page.get().isFinishing());
            assertNull(shadowOf(page.get()).getNextStartedActivity());
        }
    }
}
