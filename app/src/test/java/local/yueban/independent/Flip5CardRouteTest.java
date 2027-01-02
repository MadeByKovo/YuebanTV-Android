package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import java.lang.ref.WeakReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

/** Run the actual home and extension routing gates with a folded internal panel.
 * Only companion discovery, its signed view skeleton and window state are faked.
 * Keep the looper paused so no display handoff or transport runs in the background. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35}, application=RemoteInput.class,
        shadows={PanelInventory298.class,CoverBackTest.Peer.class, CoverBackTest.Template.class, Flip5CardRouteTest.WindowState.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class Flip5CardRouteTest {
    @Implements(Activity.class)
    public static class WindowState extends ShadowActivity {
        boolean split;
        @Implementation public boolean hasWindowFocus(){return true;}
        @Implementation public boolean isInMultiWindowMode(){return split;}
    }

    private RemoteInput app;
    private DisplayManager displays;
    private HomeActivity cover;
    private CoverSession previous;
    private int hdmi=-1;

    private void power(int id,int state){
        shadowOf(displays.getDisplay(id)).setState(state);
    }

    private <T extends HomeActivity> T home(Class<T> type,int display){
        T a=Robolectric.buildActivity(type).get();
        if(display!=Display.DEFAULT_DISPLAY)
            setField(a,"mBase",a.getBaseContext().createDisplayContext(displays.getDisplay(display)));
        a.coverStartup.created(display,null);
        assertEquals(display,ScreenRoute.target(a));
        return a;
    }

    @Before public void folded(){
        app=(RemoteInput)RuntimeEnvironment.getApplication();
        previous=getStaticField(CoverSession.class,"instance");
        setStaticField(CoverSession.class,"instance",null);
        ShadowBuild.setModel("SM-F731N");
        displays=app.getSystemService(DisplayManager.class);
        assertEquals(1,ShadowDisplayManager.addDisplay("w374dp-h360dp-land-xhdpi",1));
        shadowOf(displays.getDisplay(1)).setName("内置屏幕");
        shadowOf(displays.getDisplay(1)).setFlags(Display.FLAG_PRESENTATION);
        power(0,Display.STATE_OFF);
        power(1,Display.STATE_ON);
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        cover=home(HomeActivity.class,1);
        assertNotNull(CoverExtension.panel(cover));
        assertFalse(CoverExtension.wired(cover));
        assertFalse(CoverExtension.locked(cover));
    }

    private void enablePeer(){
        PackageInfo p=new PackageInfo();
        p.packageName=CoverExtension.PKG;
        p.setLongVersionCode(2);
        p.applicationInfo=new ApplicationInfo(app.getApplicationInfo());
        p.applicationInfo.packageName=p.packageName;
        p.applicationInfo.metaData=new Bundle();
        p.applicationInfo.metaData.putInt(CoverV2.UI,2);
        p.applicationInfo.metaData.putInt(CoverHost.LAYOUT,0x7f030000);
        shadowOf(app.getPackageManager()).installPackage(p);
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        assertTrue(CoverHost.hasLayout(CoverExtension.installed(cover)));
    }

    private CoverHost attachedHost(){
        WeakReference<CoverHost> current=getStaticField(CoverHost.class,"current");
        CoverHost host=current.get();
        assertNotNull(host);
        Dialog dialog=getField(host,"window");
        shadowOf(Looper.getMainLooper()).idle();
        // As in CoverPadFocusTest, Robolectric needs the physical window display
        // bound explicitly, even after the activity's display context was set.
        Object attach=getField(dialog.getWindow().getDecorView(),"mAttachInfo");
        setField(attach,"mDisplay",displays.getDisplay(1));
        assertTrue(host.valid());
        callInstanceMethod(host,"refresh");
        return host;
    }

    @After public void reset(){
        CoverHost.reset();
        setStaticField(CoverSession.class,"instance",previous);
        if(hdmi>1)ShadowDisplayManager.removeDisplay(hdmi);
        power(0,Display.STATE_ON);
        ShadowDisplayManager.removeDisplay(1);
    }

    @Test public void localCardsWorkWithoutACompanionAndStayLocalWhenItIsEnabled(){
        assertFalse(CoverExtension.enabled(cover));
        assertTrue(Flip5Cards.active(cover));
        enablePeer();
        assertTrue(Flip5Cards.active(cover));
        for(int i=0;i<3;i++){
            assertFalse(CoverExtension.route(cover));
            assertFalse(CoverHost.showing());
            assertFalse(CoverHost.suppressed(cover));
        }
        assertTrue(CoverExtension.enabled(cover));
        assertTrue(AppleTvStyle.classic(cover));
        assertFalse(cover.isFinishing());
        assertNull(shadowOf(cover).getNextStartedActivity());
        CoverExtension.prefs(app).edit().putBoolean("enabled",false).commit();
        assertTrue(Flip5Cards.active(cover));
    }

    @Test public void cardsStillAllowAnExplicitOpenOfTheCompanion(){
        enablePeer();
        assertFalse(CoverExtension.route(cover));
        assertFalse(CoverHost.showing());
        assertNull(CoverExtension.launch(cover));
        CoverHost host=attachedHost();
        assertTrue(CoverHost.showing());
        assertEquals(Display.INVALID_DISPLAY,host.output());
        assertFalse(((CoverV2)getField(host,"ui")).remoteVisible());
        assertTrue(AppleTvStyle.classic(cover));
    }

    @Test public void otherDesktopRetainsAutomaticCompanionAndItsOwnSelection(){
        enablePeer();
        AppleTvStyle.choose(app,AppleTvStyle.TELEVISION);
        assertFalse(Flip5Cards.active(cover));
        CoverExtension.route(cover);
        assertTrue(CoverHost.showing());
        assertTrue(AppleTvStyle.television(cover));
        CoverHost.reset();
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        assertTrue(Flip5Cards.active(cover));
        CoverExtension.route(cover);
        assertFalse(CoverHost.showing());
    }

    @Test public void wiredOutputTakesPriorityEvenWhenOneUiMarksTheSinkOff(){
        enablePeer();
        assertTrue(Flip5Cards.active(cover));
        hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(displays.getDisplay(hdmi)).setName("HDMI");
        shadowOf(displays.getDisplay(hdmi)).setFlags(Display.FLAG_PRESENTATION);
        power(hdmi,Display.STATE_ON);
        assertEquals(hdmi,CoverHost.outputId(cover));
        assertFalse(Flip5Cards.active(cover));
        // A logical OFF sink still mirrors the handset, but cannot host a new
        // presentation. This exercises routing without starting a real TV task.
        power(hdmi,Display.STATE_OFF);
        assertTrue(CoverExtension.wired(cover));
        assertFalse(Flip5Cards.active(cover));
        CoverExtension.route(cover);
        assertFalse(CoverHost.showing());
        assertFalse(cover.isFinishing());
        assertNull(CoverExtension.launch(cover)); // Explicit extension remains available.
        CoverHost host=attachedHost();
        assertTrue(CoverHost.showing());
        assertEquals(hdmi,host.output());
        assertTrue(((CoverV2)getField(host,"ui")).remoteVisible());
        int removed=hdmi;
        ShadowDisplayManager.removeDisplay(hdmi);
        hdmi=-1;
        host.onDisplayRemoved(removed);
        callInstanceMethod(host,"refresh");
        assertFalse(CoverExtension.wired(cover));
        assertTrue(Flip5Cards.active(cover));
        assertFalse(CoverHost.showing());
        assertFalse(CoverHost.suppressed(cover));
        CoverExtension.route(cover);
        assertFalse(CoverHost.showing());
    }

    @Test public void cableOnColdFoldDoesNotReplaceTheOnlyUsableDesktop(){
        enablePeer();
        hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(displays.getDisplay(hdmi)).setName("HDMI");
        shadowOf(displays.getDisplay(hdmi)).setFlags(Display.FLAG_PRESENTATION);
        power(hdmi,Display.STATE_ON);
        for(int i=0;i<3;i++){
            assertFalse(CoverExtension.route(cover));
            assertFalse(CoverHost.showing());
            assertFalse(cover.isFinishing());
            assertNull(shadowOf(cover).getNextStartedActivity());
        }
    }

    @Test public void onlyTheFinishedOwnerCanReleaseItsConfirmedTelevision(){
        hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(displays.getDisplay(hdmi)).setName("HDMI");
        shadowOf(displays.getDisplay(hdmi)).setFlags(Display.FLAG_PRESENTATION);
        power(hdmi,Display.STATE_ON);
        HomeActivity tv=home(HomeActivity.class,hdmi);
        HomeActivity stale=home(HomeActivity.class,hdmi);
        DisplaySession.connection(app);
        DisplaySession session=getStaticField(DisplaySession.class,"current");
        setField(session,"confirmedOwner",new WeakReference<>(tv));
        setField(session,"existing",true);
        setField(session,"ticket","owner");
        stale.finish();
        DisplaySession.finished(stale);
        DisplaySession.finished(tv);
        assertEquals("owner",getField(session,"ticket"));
        tv.finish();
        DisplaySession.finished(tv);
        assertNull(getField(session,"ticket"));
        assertFalse((Boolean)getField(session,"existing"));
        assertTrue((Boolean)getField(session,"exited"));
        assertTrue(DisplaySession.blocked(app,hdmi));
    }

    @Test public void displayAndPowerStateMustDescribeAFoldedPhone(){
        assertTrue(Flip5Cards.active(cover));
        assertFalse(Flip5Cards.active(home(HomeActivity.class,0)));
        power(0,Display.STATE_ON);
        assertFalse(Flip5Cards.active(cover));
        power(1,Display.STATE_OFF);
        assertFalse(Flip5Cards.active(cover));
        power(0,Display.STATE_OFF);
        assertFalse(Flip5Cards.active(cover));
        power(1,Display.STATE_DOZE);
        assertFalse(Flip5Cards.active(cover));
        power(1,Display.STATE_ON);
        assertTrue(Flip5Cards.active(cover));
    }

    @Test public void modelAndBothLockStatesAreRecheckedBeforeShowingCards(){
        enablePeer();
        ShadowBuild.setModel("SM-F741B");
        assertTrue(Flip5Cards.active(cover));
        ShadowBuild.setModel("SM-F721B");
        assertTrue(Flip5Cards.active(cover));
        power(1,Display.STATE_OFF);
        assertFalse(Flip5Cards.active(cover));
        power(1,Display.STATE_ON);
        ShadowBuild.setModel("SM-F731B");
        assertTrue(Flip5Cards.active(cover));
        KeyguardManager key=cover.getSystemService(KeyguardManager.class);
        shadowOf(key).setKeyguardLocked(true);
        assertFalse(Flip5Cards.active(cover));
        CoverExtension.route(cover);
        assertFalse(CoverHost.showing());
        shadowOf(key).setKeyguardLocked(false);
        shadowOf(key).setIsDeviceLocked(true);
        assertFalse(Flip5Cards.active(cover));
        CoverExtension.route(cover);
        assertFalse(CoverHost.showing());
        shadowOf(key).setIsDeviceLocked(false);
        assertTrue(Flip5Cards.active(cover));
    }

    @Test public void splitTaskMultiWindowAndProjectionCannotUseTheLocalLayout(){
        assertFalse(Flip5Cards.active(home(SplitHomeActivity.class,1)));
        WindowState state=Shadow.extract(cover);
        state.split=true;
        assertFalse(Flip5Cards.active(cover));
        state.split=false;
        assertTrue(Flip5Cards.active(cover));
        // Leave the presentation unshown so the activity stays on the cover.
        cover.projected=new CoverTv(cover,displays.getDisplay(1));
        try{assertFalse(Flip5Cards.active(cover));}
        finally{cover.projected=null;}
        assertTrue(Flip5Cards.active(cover));
    }

    @Test public void neitherPendingNorLiveMirrorCanBeReplacedByLocalCards(){
        // Keep the session lease after a cable loss, without opening a transport.
        CoverSession session=callConstructor(CoverSession.class,ClassParameter.from(RemoteInput.class,app),
                ClassParameter.from(DisplayManager.class,displays));
        ((Handler)getField(session,"main")).removeCallbacksAndMessages(null);
        displays.unregisterDisplayListener(session);
        app.unregisterReceiver(getField(session,"unlock"));
        CoverExtension.prefs(app).unregisterOnSharedPreferenceChangeListener(getField(session,"prefs"));
        setStaticField(CoverSession.class,"instance",session);
        setField(session,"current",-1);
        setField(session,"starting",true);
        assertTrue(CoverSession.mirroring());
        assertFalse(Flip5Cards.active(cover));
        setField(session,"starting",false);
        setField(session,"current",2);
        assertTrue(CoverSession.mirroring());
        assertFalse(Flip5Cards.active(cover));
        setField(session,"current",-1);
        assertTrue(Flip5Cards.active(cover));
    }
}
