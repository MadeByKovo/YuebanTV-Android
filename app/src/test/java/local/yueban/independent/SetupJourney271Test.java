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
import local.yueban.independent.TvDiagnostics.Id;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowBuild;
import android.view.Display;
import android.hardware.display.DisplayManager;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.Id.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w540dp-h960dp-port-mdpi-notouch-dpad",
        application=RemoteInput.class,shadows={TvPoster227Test.WindowFocusShadow.class,PanelInventory298.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class SetupJourney271Test {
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

    private int hdmi;
    @Test public void backKeepsPassiveRefreshWithoutNewProbe()throws Exception{
        start("system-check");
        click(host,"diagnosis:PAIR");
        host.setup.displayChanged();
        android.os.Handler main=ReflectionHelpers.getField(host.setup,"main");
        Runnable changed=ReflectionHelpers.getField(host.setup,"changed");
        press(KEYCODE_BACK);
        assertTrue(main.hasCallbacks(changed));
        assertEquals(CHECKS,flow.screen);
        controller.windowFocusChanged(false).pause();
        assertFalse(main.hasCallbacks(changed));
    }
    private int panel;
    @Before public void foldedModel(){
        ShadowBuild.setModel("SM-F731B");
        panel=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1);
        hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display output=app.getSystemService(DisplayManager.class).getDisplay(hdmi);
        shadowOf(output).setName("HDMI");
        shadowOf(output).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(output).setState(Display.STATE_ON);
        Settings.Global.putInt(app.getContentResolver(),"development_settings_enabled",1);
        Settings.Global.putInt(app.getContentResolver(),"adb_wifi_enabled",1);
    }
    @After public void unplug(){
        ShadowDisplayManager.removeDisplay(hdmi);
        ShadowDisplayManager.removeDisplay(panel);
    }
    private void next(){
        assertEquals(STEP,flow.screen);
        int n=flow.action(0)==null?0:1;
        assertNull(flow.action(n));
        click(host,"wizard:"+n);
    }
    @Test public void completeTourAndInspectEveryRowWithoutChangingPermissions()throws Exception{
        start("setup-wizard");
        assertEquals(WELCOME,flow.screen);
        click(host,"wizard:0");
        Id[] steps={PHONE,ACCESS,HOME,WIRELESS,PAIR,PANEL,HDMI};
        for(Id id:steps){
            assertEquals(id,flow.current);
            next();
        }
        assertEquals(RESULTS,flow.screen);
        click(host,"wizard:1");
        waitFor(host.setup);
        assertEquals(CHECKS,flow.screen);
        assertEquals(9,flow.report.items.size());
        for(Id id:Id.values()){
            click(host,"diagnosis:"+id);
            assertEquals(STEP,flow.screen);
            assertEquals(id,flow.current);
            assertNotNull(id.name(),flow.action(0));
            assertNull(flow.action(1));
            assertTrue(host.findViewById(android.R.id.content).findViewWithTag("wizard:0").isShown());
            click(host,"wizard:1");
            assertEquals(CHECKS,flow.screen);
            assertEquals(id,flow.report.selected);
            assertEquals("diagnosis:"+id,host.getCurrentFocus().getTag());
        }
        click(host,"diagnosis:refresh");
        waitFor(host.setup);
        assertEquals(COVER,flow.report.selected);
        press(KEYCODE_BACK);
        assertEquals(RESULTS,flow.screen);
        for(int i=steps.length-1;i>=0;i--){
            press(KEYCODE_BACK);
            assertEquals(steps[i],flow.current);
            assertEquals(STEP,flow.screen);
        }
        assertFalse(flow.direction);
        assertFalse(host.isFinishing());
        assertNull(shadowOf(host).getNextStartedActivity());
    }
    @Test public void settingsRoundTripsKeepSelectionAndReleaseScreen()throws Exception{
        start("system-check");
        for(Id id:new Id[]{LAN,ACCESS,HOME,WIRELESS,PAIR,COVER}){
            click(host,"diagnosis:"+id);
            click(host,"wizard:0");
            Intent intent=shadowOf(host).getNextStartedActivity();
            assertNotNull(id.name(),intent);
            switch(id){
                case LAN:assertEquals(Settings.ACTION_WIFI_SETTINGS,intent.getAction());break;
                case ACCESS:assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS,intent.getAction());break;
                case HOME:assertEquals(Settings.ACTION_HOME_SETTINGS,intent.getAction());break;
                case PAIR:case WIRELESS:assertEquals("android.settings.WIRELESS_DEBUGGING_SETTINGS",intent.getAction());break;
                case COVER:assertEquals(UpdateActivity.class.getName(),intent.getComponent().getClassName());break;
                default:fail();
            }
            if(id==ACCESS||id==WIRELESS||id==PAIR)
                assertEquals(Boolean.TRUE,ReflectionHelpers.getField(host.setup,"panelRequested"));
            controller.windowFocusChanged(false).pause();
            controller.resume().windowFocusChanged(true);
            waitFor(host.setup);
            assertEquals(Boolean.FALSE,ReflectionHelpers.getField(host.setup,"panelRequested"));
            assertEquals(STEP,flow.screen);
            assertEquals(id,flow.current);
            assertTrue(flow.report.reviewed);
            press(KEYCODE_BACK);
            assertEquals(CHECKS,flow.screen);
            assertEquals("diagnosis:"+id,host.getCurrentFocus().getTag());
        }
    }
}
