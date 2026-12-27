package local.yueban.independent;

import android.app.*;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowViewRootImpl;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Replay the two activity orders without starting Samsung's physical fold session. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="w1920dp-h1080dp-land-mdpi", application=RemoteInput.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class RemoteRouting264Test {
    private Application app;
    private int cover, hdmi;
    private CoverRemoteActivity controller;

    @Before public void setup() {
        app=RuntimeEnvironment.getApplication();
        cover=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1);
        hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        assertEquals(CoverExtension.COVER,cover);
        controller=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        onDisplay(controller,cover);
    }
    @After public void cleanup(){
        ShadowDisplayManager.removeDisplay(hdmi);
        ShadowDisplayManager.removeDisplay(cover);
    }
    // A simulated controller has no external companion. Send its actual lifecycle
    // callbacks to the Application without creating a real controller window.
    private void lifecycle(Activity activity,String action){
        ReflectionHelpers.callInstanceMethod(Application.class,app,"dispatchActivity"+action,
                from(Activity.class,activity));
    }
    private void onDisplay(Activity activity,int id){
        Display d=app.getSystemService(DisplayManager.class).getDisplay(id);
        WindowManager wm=app.createDisplayContext(d).getSystemService(WindowManager.class);
        ReflectionHelpers.setField(Activity.class,activity,"mWindowManager",wm);
        assertEquals(id,activity.getWindowManager().getDefaultDisplay().getDisplayId());
    }
    private void send(String key) throws Exception {
        PhoneRemoteInput.execute(app,new JSONObject().put("action",key));
    }
    private int target(){return ReflectionHelpers.getStaticField(PhoneRemoteInput.class,"contentDisplay");}

    @Test public void lastResumedControllerDoesNotStealHomeOrLeaveStaleDisplay() throws Exception {
        AppleTvStyle.choose(app,AppleTvStyle.TELEVISION);
        new HomeStore(app).reduceMotion(true);
        try(var home=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(home.get().hasWindowFocus());
            lifecycle(controller,"Resumed");
            send("right");
            assertSame(home.get(),PhoneRemoteInput.hdmiOwner());
            assertEquals(Display.DEFAULT_DISPLAY,target());
            lifecycle(controller,"Paused");
            send("left");
            lifecycle(controller,"Resumed");
            home.pause().resume().windowFocusChanged(true);
            send("right");
            lifecycle(controller,"Paused");
            lifecycle(controller,"Destroyed");
            assertSame(home.get(),PhoneRemoteInput.hdmiOwner());
            send("left");
        }
    }

    @Test public void pointerAndHomeLaunchStayOnTheMirroredDisplay() throws Exception {
        try(var host=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            lifecycle(controller,"Resumed");
            PhoneRemoteInput.execute(app,new JSONObject().put("action","pointer").put("x",.5).put("y",.5));
            assertSame(host.get().getWindow().getDecorView(),
                    ReflectionHelpers.getStaticField(PhoneRemoteInput.class,"pointerRoot"));
            send("home");
            var launch=shadowOf(host.get()).getNextStartedActivityForResult();
            assertNotNull(launch);
            assertEquals(HomeActivity.class.getName(),launch.intent.getComponent().getClassName());
            ActivityOptions options=ReflectionHelpers.callStaticMethod(ActivityOptions.class,"fromBundle",
                    from(android.os.Bundle.class,launch.options));
            assertEquals(Display.DEFAULT_DISPLAY,options.getLaunchDisplayId());
        }
    }

    @Test public void phoneUsesFocusedDialogEvenWithAccessibilityConnected() throws Exception {
        try(var home=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(false)){
            var accessibility=Robolectric.buildService(PhoneRemoteAccessibility.class).create();
            PhoneRemoteAccessibility.connected=accessibility.get();
            Dialog dialog=new Dialog(home.get());
            int[] received={0};
            dialog.setOnKeyListener((d,key,event)->{
                if(key!=KeyEvent.KEYCODE_BACK)return false;
                if(event.getAction()==KeyEvent.ACTION_UP)received[0]++;
                return true;
            });
            try{
                dialog.setContentView(new View(home.get()));
                dialog.show();
                shadowOf(Looper.getMainLooper()).idle();
                View panel=dialog.getWindow().getDecorView();
                ShadowViewRootImpl root=org.robolectric.shadow.api.Shadow.extract(
                        ReflectionHelpers.callInstanceMethod(panel,"getViewRootImpl"));
                root.callWindowFocusChanged(true);
                shadowOf(Looper.getMainLooper()).idle();
                assertTrue(panel.hasWindowFocus());
                lifecycle(controller,"Resumed");
                send("back");
                assertEquals(1,received[0]);
            }finally{
                PhoneRemoteAccessibility.connected=null;
                accessibility.destroy();
                dialog.dismiss();
            }
        }
    }

    @Test public void controllerAloneDoesNotTakeKeysFromExternalApp() {
        try(var host=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            host.pause();
            lifecycle(controller,"Resumed");
            assertNull(PhoneRemoteInput.hdmiOwner());
            assertEquals(Display.DEFAULT_DISPLAY,target());
            assertThrows(PhoneRemoteInput.AccessibilityRequired.class,()->send("right"));
        }
    }

    @Test public void manualCoverHandoffRecoversResumedMirrorAndNotAPausedActivity() {
        try(var host=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            View decor=host.get().getWindow().getDecorView();
            ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
            decor.dispatchWindowVisibilityChanged(View.VISIBLE);
            Activity manual=Robolectric.buildActivity(HomeActivity.class).get();
            onDisplay(manual,cover);
            lifecycle(manual,"Resumed");
            lifecycle(manual,"Paused");
            lifecycle(controller,"Resumed");
            assertSame(host.get(),PhoneRemoteInput.hdmiOwner());
            assertEquals(Display.DEFAULT_DISPLAY,target());
            lifecycle(controller,"Paused");
            host.pause();
            lifecycle(manual,"Resumed");
            lifecycle(manual,"Paused");
            lifecycle(controller,"Resumed");
            assertNull(PhoneRemoteInput.hdmiOwner());
            assertEquals(Display.DEFAULT_DISPLAY,target());
        }
    }

    @Test public void lockAndRevokedSessionStillBlockCommands() {
        try(var home=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true)){
            lifecycle(controller,"Resumed");
            assertThrows(SecurityException.class,()->PhoneRemoteInput.execute(app,
                    new JSONObject().put("action","home"),()->false));
            var lock=shadowOf(app.getSystemService(KeyguardManager.class));
            lock.setIsDeviceLocked(true);
            try {
                assertEquals("请先解锁主机",assertThrows(PhoneSetupConfig.InputError.class,
                        ()->send("home")).getMessage());
            }finally{lock.setIsDeviceLocked(false);}
        }
    }

    @Test public void independentActivitiesAreNotFilteredByNumericDisplayId() {
        for(int id:new int[]{cover,hdmi}){
            Activity content=Robolectric.buildActivity(Activity.class).get();
            onDisplay(content,id);
            lifecycle(content,"Resumed");
            assertSame(content,PhoneRemoteInput.hdmiOwner());
            assertEquals(id,target());
            lifecycle(content,"Paused");
            lifecycle(content,"Destroyed");
        }
    }
}
