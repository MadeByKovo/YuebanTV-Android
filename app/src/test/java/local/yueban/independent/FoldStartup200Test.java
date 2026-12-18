package local.yueban.independent;

import android.app.Dialog;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

/** Concurrent cover remote with the TV mirroring display zero, not a Presentation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w960dp-h540dp-land-mdpi",application=RemoteInput.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class FoldStartup200Test {
    private final RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
    private final DisplayManager displays=app.getSystemService(DisplayManager.class);
    private void concurrent(){
        CoverSession session=ReflectionHelpers.callConstructor(CoverSession.class,
                from(RemoteInput.class,app),from(DisplayManager.class,displays));
        Handler handler=ReflectionHelpers.getField(session,"main");
        handler.removeCallbacksAndMessages(null);
        ReflectionHelpers.setField(session,"current",12);
        ReflectionHelpers.setStaticField(CoverSession.class,"instance",session);
        assertTrue(CoverSession.active());
    }
    @After public void disconnect(){ReflectionHelpers.setStaticField(CoverSession.class,"instance",null);}
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void dismiss(boolean dual,boolean touch,boolean leave) throws Exception {
        AppleTvStyle.select(app,true);
        new HomeStore(app).reduceMotion(true);
        var controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        HomeActivity home=controller.get();
        idle();
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        idle();
        if(dual)concurrent();
        View decor=home.getWindow().getDecorView();
        View gear=decor.findViewWithTag("nav:settings");
        assertNotNull(gear);
        assertTrue(gear.isShown());
        assertTrue(decor.findViewWithTag("nav:home").requestFocusFromTouch());
        ReflectionHelpers.callInstanceMethod(home,"showQuickPanel");
        idle();
        Dialog quick=ShadowDialog.getLatestDialog();
        assertTrue(quick.isShowing());
        if(touch){
            Object root=ReflectionHelpers.callInstanceMethod(decor,"getViewRootImpl");
            ReflectionHelpers.callInstanceMethod(root,"ensureTouchModeLocally",from(boolean.class,true));
            assertTrue(gear.isInTouchMode());
            assertFalse(gear.isFocused());
        }
        if(leave)ReflectionHelpers.setField(home,"page","settings");
        quick.dismiss();
        idle();
        assertFalse(quick.isShowing());
        if((dual || !touch) && !leave){assertTrue(gear.isFocused());assertSame(gear,decor.findFocus());}
        else assertFalse(gear.isFocused());
        controller.pause().stop().destroy();
    }
    @Test public void posterCoverBackRestoresGearWithoutExtraKey()throws Exception{dismiss(true,true,false);}
    @Test public void phoneTouchDoesNotTakeFocus()throws Exception{dismiss(false,true,false);}
    @Test public void posterHardwareBackRetainsGear()throws Exception{dismiss(true,false,false);}
    @Test public void leavingHomeDoesNotTakeFocus()throws Exception{dismiss(true,true,true);}

    private void settle(boolean poster,String event) throws Exception {
        AppleTvStyle.select(app,poster);
        new HomeStore(app).homeOrientation(1);
        Display source=displays.getDisplay(Display.DEFAULT_DISPLAY);
        shadowOf(source).setState(Display.STATE_ON);
        assertEquals("matched".equals(event),HomeRotation.matches(source,1));
        concurrent();
        HomeRotation rotation=new HomeRotation(app,true);
        // No controller identity in this sandbox. The first command finishes
        // without rotating the simulated source or talking to a device.
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        rotation.update(source,1);
        rotation.recheckInner(source,1);
        assertFalse((boolean)ReflectionHelpers.getField(rotation,"corrected"));
        shadowOf(Looper.getMainLooper()).idleFor(660,TimeUnit.MILLISECONDS);
        ExecutorService queue=ReflectionHelpers.getStaticField(HomeRotation.class,"queue");
        queue.submit(()->{}).get(5,TimeUnit.SECONDS);
        idle();
        assertEquals(-1,(int)ReflectionHelpers.getField(rotation,"pending"));
        if("release".equals(event))rotation.release();
        if("disconnect".equals(event))disconnect();
        if("manual".equals(event))app.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",true).commit();
        shadowOf(Looper.getMainLooper()).idleFor(610,TimeUnit.MILLISECONDS);
        assertEquals("portrait".equals(event),(boolean)ReflectionHelpers.getField(rotation,"corrected"));
        assertEquals("portrait".equals(event),(int)ReflectionHelpers.getField(rotation,"pending")>=0);
        rotation.release();
    }
    @Config(qualifiers="w540dp-h960dp-port-mdpi") @Test public void posterRetriesPortrait()throws Exception{settle(true,"portrait");}
    @Config(qualifiers="w540dp-h960dp-port-mdpi") @Test public void classicRetriesPortrait()throws Exception{settle(false,"portrait");}
    @Test public void landscapeNeedsNoRetry()throws Exception{settle(true,"matched");}
    @Config(qualifiers="w540dp-h960dp-port-mdpi") @Test public void releaseCancelsRetry()throws Exception{settle(false,"release");}
    @Config(qualifiers="w540dp-h960dp-port-mdpi") @Test public void disconnectCancelsRetry()throws Exception{settle(false,"disconnect");}
    @Config(qualifiers="w540dp-h960dp-port-mdpi") @Test public void manualCancelsRetry()throws Exception{settle(true,"manual");}
}
