package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Looper;
import android.view.Display;

import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowActivityManager;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Android display inventory and launch options, not a physical HDMI signal. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad",application=RemoteInput.class,
        shadows={RemoteHdmi270Test.Policy.class,TvPoster227Test.WindowFocusShadow.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class RemoteHdmi270Test {
    @Implements(ActivityManager.class)
    public static class Policy extends ShadowActivityManager {
        static boolean allow,homeAllowed;
        static int asked;
        @Implementation protected boolean isActivityStartAllowedOnDisplay(Context context,int id,Intent intent) {
            if(HomeActivity.class.getName().equals(intent.getComponent().getClassName()))return homeAllowed;
            assertEquals(PhonePairActivity.class.getName(),intent.getComponent().getClassName());
            asked=id;
            return allow;
        }
    }
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager displays=app.getSystemService(DisplayManager.class);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private int hdmi;

    @Before public void connect(){
        hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display d=displays.getDisplay(hdmi);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setName("HDMI");
        shadowOf(d).setState(Display.STATE_ON);
        shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS,true);
        Policy.allow=true;
        Policy.homeAllowed=false;
        Policy.asked=-1;
        idle();
    }
    @After public void close(){
        worker.shutdownNow();
        ShadowDisplayManager.removeDisplay(hdmi);
        idle();
    }
    private void idle(){ shadowOf(Looper.getMainLooper()).idle(); }
    private Future<Void> open(){
        return worker.submit(()->{ RemoteSetup.open(app,"system-check",()->true); return null; });
    }
    private ShadowActivity.IntentForResult launch(Activity owner,Future<Void> result)throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while(System.nanoTime()<until){
            idle();
            if(result.isDone())result.get();
            ShadowActivity.IntentForResult start=shadowOf(owner).getNextStartedActivityForResult();
            if(start!=null)return start;
            Thread.sleep(5);
        }
        throw new AssertionError("No HDMI launch");
    }
    private void denied(Future<Void> result) throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while(!result.isDone() && System.nanoTime()<until){idle();Thread.sleep(5);}
        ExecutionException error=assertThrows(ExecutionException.class,()->result.get(100,TimeUnit.MILLISECONDS));
        assertTrue(String.valueOf(error.getCause()),error.getCause() instanceof PhoneSetupConfig.InputError);
        assertTrue(error.getCause().getMessage().contains("HDMI"));
    }

    @Test public void firstExternalIdCanBeAnHdmiWithoutACover()throws Exception {
        assertEquals(1,hdmi);
        assertEquals(hdmi,RemoteSetup.screen(app,RemoteSetup.output(app)));
        shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS,false);
        assertEquals(Display.DEFAULT_DISPLAY,RemoteSetup.screen(app,RemoteSetup.output(app)));
    }

    @Test public void ambiguousOutputsCannotBeSelectedByTheirEnumerationOrder()throws Exception {
        int other=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        try{
            Display d=displays.getDisplay(other);
            shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
            shadowOf(d).setName("HDMI");
            assertThrows(PhoneSetupConfig.InputError.class,()->RemoteSetup.output(app));
        }finally{ShadowDisplayManager.removeDisplay(other);}
    }

    @Test public void independentDisplayReceivesThePageAndMustReportFocus()throws Exception {
        try(var primary=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            Future<Void> result=open();
            var start=launch(primary.get(),result);
            ActivityOptions options=ReflectionHelpers.callStaticMethod(ActivityOptions.class,"fromBundle",from(Bundle.class,start.options));
            assertEquals(hdmi,Policy.asked);
            assertEquals(hdmi,options.getLaunchDisplayId());
            assertTrue((start.intent.getFlags()&Intent.FLAG_ACTIVITY_MULTIPLE_TASK)!=0);
            assertFalse(result.isDone());
            try(var page=Robolectric.buildActivity(PhonePairActivity.class,start.intent,start.options).setup().visible()){
                assertEquals(hdmi,ScreenRoute.target(page.get()));
                // Robolectric applies launch options to the Activity context, while its
                // simulated window manager attaches decor views to the default display.
                android.view.View decor=page.get().getWindow().getDecorView();
                Object attach=ReflectionHelpers.getField(decor,"mAttachInfo");
                ReflectionHelpers.setField(attach,"mDisplay",displays.getDisplay(hdmi));
                ReflectionHelpers.setField(attach,"mWindowVisibility",android.view.View.VISIBLE);
                decor.dispatchWindowVisibilityChanged(android.view.View.VISIBLE);
                assertTrue(decor.isShown());
                assertEquals(hdmi,decor.getDisplay().getDisplayId());
                page.windowFocusChanged(true);
                idle();
                result.get(1,TimeUnit.SECONDS);
                assertEquals(hdmi,ScreenRoute.target(page.get()));
                assertEquals(hdmi,page.get().getWindow().getDecorView().getDisplay().getDisplayId());
                assertSame(page.get(),PhoneRemoteInput.hdmiOwner());
                assertEquals(OrdinarySetupFlow.Screen.CHECKS,page.get().setup.flow.screen);
                assertFalse(page.get().isFinishing());
            }
        }
    }

    @Test public void flip5ActiveMirrorHasNoIndependentActivityRouteAndAcknowledgesPrimaryFocus() throws Exception {
        org.robolectric.shadows.ShadowBuild.setModel("SM-F731B");
        Policy.allow=false;
        assertEquals(hdmi,RemoteSetup.screen(app,RemoteSetup.output(app)));
        try(var primary=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
            android.view.View root=primary.get().getWindow().getDecorView();
            ReflectionHelpers.setField(ReflectionHelpers.getField(root,"mAttachInfo"),"mWindowVisibility",android.view.View.VISIBLE);
            root.dispatchWindowVisibilityChanged(android.view.View.VISIBLE);
            assertSame(primary.get(), PhoneRemoteInput.televisionActivity(Display.DEFAULT_DISPLAY,false));
            // Home startup can issue unrelated setup intents before this request.
            while(shadowOf(primary.get()).getNextStartedActivityForResult()!=null){}
            assertEquals(Display.DEFAULT_DISPLAY,RemoteSetup.screen(app,RemoteSetup.output(app)));
            Future<Void> result=open();
            var start=launch(primary.get(),result);
            ActivityOptions options=ReflectionHelpers.callStaticMethod(ActivityOptions.class,"fromBundle",from(Bundle.class,start.options));
            assertEquals(Display.DEFAULT_DISPLAY,options.getLaunchDisplayId());
            try(var page=Robolectric.buildActivity(PhonePairActivity.class,start.intent).setup().visible()){
                assertFalse(result.isDone());
                android.view.View decor=page.get().getWindow().getDecorView();
                ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",android.view.View.VISIBLE);
                decor.dispatchWindowVisibilityChanged(android.view.View.VISIBLE);
                page.windowFocusChanged(true);
                idle();
                result.get(1,TimeUnit.SECONDS);
                assertFalse(page.get().isFinishing());
                assertEquals(OrdinarySetupFlow.Screen.CHECKS,page.get().setup.flow.screen);
                Policy.homeAllowed=true;
                assertFalse(RemoteSetup.accept(page.get(),true));
            }
        }
    }

    @Test public void flip5WithIndependentDesktopStillRejectsDeniedSetup() throws Exception {
        org.robolectric.shadows.ShadowBuild.setModel("SM-F731B");
        Policy.allow=false;
        Policy.homeAllowed=true;
        try(var primary=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            denied(open());
            assertNull(shadowOf(primary.get()).getNextStartedActivity());
        }
    }

    @Test public void modifiedFirmwareCanKeepAVisibleLocalHomeWhenBothTasksAreDenied() throws Exception {
        org.robolectric.shadows.ShadowBuild.setModel("SM-F9460");
        Policy.allow=false;
        try(var primary=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
            android.view.View root=primary.get().getWindow().getDecorView();
            ReflectionHelpers.setField(ReflectionHelpers.getField(root,"mAttachInfo"),"mWindowVisibility",android.view.View.VISIBLE);
            root.dispatchWindowVisibilityChanged(android.view.View.VISIBLE);
            assertSame(primary.get(),PhoneRemoteInput.hdmiOwner());
            assertEquals(0,RemoteSetup.screen(app,RemoteSetup.output(app)));
            Policy.homeAllowed=true;
            assertEquals(hdmi,RemoteSetup.screen(app,RemoteSetup.output(app)));
        }
    }

    @Test public void secondaryDisplayDenialNeverFallsBackToPhone() throws Exception {
        Policy.allow=false;
        try(var primary=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            denied(open());
            assertEquals(hdmi,Policy.asked);
            assertNull(shadowOf(primary.get()).getNextStartedActivity());
        }
    }

    @Test public void silentRedirectionToPhoneIsRejected() throws Exception {
        try(var primary=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            Future<Void> result=open();
            var start=launch(primary.get(),result);
            try(var wrong=Robolectric.buildActivity(PhonePairActivity.class,start.intent).create().start().resume()){
                denied(result);
                assertTrue(wrong.get().isFinishing());
                assertNull(shadowOf(wrong.get()).getNextStartedActivityForResult());
            }
        }
    }
}
