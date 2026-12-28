package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.Id.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad",
        application=RemoteInput.class,shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SetupHost269Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private ActivityController<PhonePairActivity> controller;
    private PhonePairActivity host;
    private OrdinarySetupFlow flow;

    @Before public void before(){
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class,"instance",null);
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
    }
    @After public void close(){
        if(controller!=null)controller.close();
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class,"instance",null);
    }
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void waitFor(Object owner)throws Exception{
        ExecutorService worker=ReflectionHelpers.getField(owner,"worker");
        for(int i=0;i<2;i++){
            idle();
            worker.submit(()->{}).get(8,TimeUnit.SECONDS);
            idle();
        }
    }
    private void start(String mode)throws Exception {
        Intent i=new Intent(app,PhonePairActivity.class);
        if("welcome".equals(mode))i.putExtra("welcome",true);
        else i.putExtra(OrdinarySetup.MODE,mode);
        controller=Robolectric.buildActivity(PhonePairActivity.class,i).setup().visible().windowFocusChanged(true);
        host=controller.get();
        assertNotNull(host.setup);
        waitFor(host.setup);
        flow=host.setup.flow;
        assertNotNull(flow.state);
        assertNull(host.findViewById(R.id.pair_scroll));
        assertNull(shadowOf(host).getNextStartedActivity());
        assertFalse(PhoneRemoteHost.networkRequested());
    }
    private void click(Activity owner,String tag){
        View v=owner.getWindow().getDecorView().findViewWithTag(tag);
        assertNotNull(tag,v);
        assertTrue(tag,v.isShown());
        assertTrue(tag,v.performClick());
        idle();
    }
    private void press(int code){
        assertTrue(host.dispatchKeyEvent(new KeyEvent(ACTION_DOWN,code)));
        assertTrue(host.dispatchKeyEvent(new KeyEvent(ACTION_UP,code)));
        idle();
    }

    @Test public void welcomeSkipDoesNotLaunchOrInvite()throws Exception{
        start("welcome");
        assertEquals(WELCOME,flow.screen);
        assertTrue(host.setup.frame.getChildAt(0) instanceof TvWizardView);
        press(KEYCODE_DPAD_RIGHT);
        press(KEYCODE_ENTER);
        assertTrue(host.isFinishing());
        assertNull(shadowOf(host).getNextStartedActivity());
        assertFalse(PhoneRemoteHost.networkRequested());
        assertTrue(app.getSharedPreferences("phone_remote_pairing",0).getAll().isEmpty());
    }
    @Test public void homeRoutesAreSeparateFromTheOriginalQr()throws Exception{
        AppleTvStyle.choose(app,AppleTvStyle.TELEVISION);
        new HomeStore(app).reduceMotion(true);
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
        try(var launcher=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
            HomeActivity home=launcher.get();
            waitFor(home);
            assertNull(shadowOf(home).getNextStartedActivity());
            ReflectionHelpers.callInstanceMethod(home,"go",from(String.class,"settings"));
            waitFor(home);
            click(home,"setting:setup-wizard");
            Intent wizard=shadowOf(home).getNextStartedActivity();
            assertEquals("setup-wizard",wizard.getStringExtra(OrdinarySetup.MODE));
            assertFalse(wizard.hasExtra("welcome"));
            click(home,"settings:category:6");
            click(home,"setting:system-check");
            Intent report=shadowOf(home).getNextStartedActivity();
            assertEquals("system-check",report.getStringExtra(OrdinarySetup.MODE));
            assertEquals(PhonePairActivity.class.getName(),report.getComponent().getClassName());
            ReflectionHelpers.callInstanceMethod(home,"hubAction",from(String.class,"phone-remote"));
            Intent qr=shadowOf(home).getNextStartedActivity();
            assertFalse(qr.hasExtra(OrdinarySetup.MODE));
            assertFalse(qr.hasExtra("welcome"));
            assertEquals(wizard.getComponent(),qr.getComponent());
        }
    }
    @Test public void targetedSystemPageRereadsAndReturnsToItsOwnRow()throws Exception{
        start("system-check");
        assertEquals(CHECKS,flow.screen);
        click(host,"diagnosis:ACCESS");
        assertEquals(ACCESS,flow.current);
        assertEquals(STEP,flow.screen);
        click(host,"wizard:0");
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS,shadowOf(host).getNextStartedActivity().getAction());
        controller.windowFocusChanged(false).pause();
        Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                new android.content.ComponentName(app,PhoneRemoteAccessibility.class).flattenToString());
        controller.resume().windowFocusChanged(true);
        waitFor(host.setup);
        assertEquals(STEP,flow.screen);
        assertEquals(ACCESS,flow.current);
        assertEquals("开启未连接",flow.report.find(ACCESS).value);
        assertEquals(TvDiagnostics.Action.PERMISSION,flow.action(0));
        click(host,"wizard:1");
        assertEquals(CHECKS,flow.screen);
        assertTrue(flow.report.reviewed);
        assertEquals(ACCESS,flow.report.selected);
        assertNotEquals(flow.report.before.value,flow.report.find(ACCESS).value);
        assertEquals("开启未连接",flow.report.find(ACCESS).value);
        assertEquals("diagnosis:ACCESS",host.getCurrentFocus().getTag());
        click(host,"diagnosis:HOME");
        press(KEYCODE_BACK);
        assertEquals(HOME,flow.report.selected);
        assertFalse(flow.report.reviewed);
        press(KEYCODE_BACK);
        assertTrue(host.isFinishing());
    }

    @Test public void actionsRequireSelectionAndReturningDoesNotAdvance()throws Exception{
        start("setup-wizard");
        click(host,"wizard:0");
        assertEquals(PHONE,flow.current);
        assertNull(shadowOf(host).getNextStartedActivity());
        click(host,"wizard:1");
        assertEquals(ACCESS,flow.current);
        click(host,"wizard:2");
        Intent details=shadowOf(host).getNextStartedActivity();
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,details.getAction());
        assertEquals("package:"+app.getPackageName(),details.getDataString());
        controller.pause().resume().windowFocusChanged(true);
        waitFor(host.setup);
        assertEquals(STEP,flow.screen);
        assertEquals(ACCESS,flow.current);
        assertNull(shadowOf(host).getNextStartedActivity());
        press(KEYCODE_BACK);
        assertEquals(PHONE,flow.current);
        press(KEYCODE_BACK);
        assertEquals(WELCOME,flow.screen);
    }
    @Test public void resizeUsesTheSameReviewAndPreservesItsSelection()throws Exception{
        start("system-check");
        click(host,"diagnosis:HOME");
        press(KEYCODE_DPAD_RIGHT);
        host.setup.frame.layout(0,0,400,840);
        assertTrue(host.setup.frame.getChildAt(0) instanceof CompactSetupView);
        assertEquals(1,((CompactSetupView)host.setup.frame.getChildAt(0)).selected());
        host.setup.frame.layout(0,0,1280,720);
        assertEquals(1,((TvWizardView)host.setup.frame.getChildAt(0)).selected());
        assertEquals(HOME,flow.current);
        press(KEYCODE_DPAD_CENTER);
        assertEquals(CHECKS,flow.screen);
        assertEquals(HOME,flow.report.selected);
        assertFalse(flow.report.reviewed);
    }
    @Test public void recheckAndMoreDoNotPairOrAuthorize()throws Exception{
        start("system-check");
        click(host,"diagnosis:refresh");
        waitFor(host.setup);
        assertTrue(flow.report.reviewed);
        press(KEYCODE_MENU);
        waitFor(host.setup);
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        assertFalse(PhoneRemoteHost.networkRequested());
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        assertTrue(app.getSharedPreferences("shared_hdmi_pairing",0).getAll().isEmpty());
        assertNull(shadowOf(host).getNextStartedActivity());
    }

    @Test public void guideExplicitlyOpensQrWithoutLosingItsOwnRoute()throws Exception{
        new OrdinaryChecks269Test().addWifi(100,(Inet4Address)InetAddress.getByName("192.0.2.8"));
        start("welcome");
        click(host,"wizard:0");
        assertEquals(PHONE,flow.current);
        assertNull(shadowOf(host).getNextStartedActivity());
        click(host,"wizard:0");
        Intent qr=shadowOf(host).getNextStartedActivity();
        assertEquals(PhonePairActivity.class.getName(),qr.getComponent().getClassName());
        assertTrue(qr.getBooleanExtra(PhonePairActivity.GUIDE_PAIR,false));
        assertFalse(qr.hasExtra("welcome"));
        assertFalse(qr.hasExtra(OrdinarySetup.MODE));
        controller.pause();
        try(var child=Robolectric.buildActivity(PhonePairActivity.class,qr).create()){
            assertNull(child.get().setup);
            assertNotNull(child.get().findViewById(R.id.pair_scroll));
            int id=PhoneBasicSettingsTest.addPresentation(2);
            try{
                child.get().onDisplayAdded(id);
                assertFalse(child.get().isFinishing());
            }finally{org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
        }
        controller.resume().windowFocusChanged(true);
        waitFor(host.setup);
        assertEquals(STEP,flow.screen);
        assertEquals(PHONE,flow.current);
        assertFalse(flow.direction);
    }

    @Test @Config(shadows=OrdinaryChecks269Test.FakeListener.class)
    public void webDirectionAndGenericInputRemainDistinct()throws Exception{
        start("setup-wizard");
        Inet4Address address=(Inet4Address)InetAddress.getByName("192.0.2.10");
        new OrdinaryChecks269Test().addWifi(101,address);
        click(host,"wizard:0");
        app.getSharedPreferences("phone_remote_pairing",0).edit().putString("controller","fixture").commit();
        PhoneRemoteHost service=PhoneRemoteHost.get(app);
        ReflectionHelpers.setField(service,"server",new PhoneSetupServer(app,address,false,service));
        ReflectionHelpers.setField(service,"address",address);
        host.setup.displayChanged();
        shadowOf(Looper.getMainLooper()).idleFor(500,TimeUnit.MILLISECONDS);
        waitFor(host.setup);
        assertTrue(flow.state.canTestPhone());
        assertTrue(PhoneRemoteInput.press(host.getWindow().getDecorView(),KEYCODE_DPAD_RIGHT));
        assertFalse(flow.direction);
        assertFalse(PhoneRemoteInput.fromHandset());
        PhoneRemoteInput.execute(app,new JSONObject().put("action","left"));
        waitFor(host.setup);
        assertTrue(flow.direction);
        assertFalse(PhoneRemoteInput.fromHandset());
        assertEquals(STEP,flow.screen);
        assertEquals(PHONE,flow.current);
        assertNull(shadowOf(host).getNextStartedActivity());
    }
}
