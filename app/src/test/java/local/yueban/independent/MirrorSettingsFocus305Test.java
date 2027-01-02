package local.yueban.independent;

import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

import static android.view.KeyEvent.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Mirror on display zero with the controller on the sleeping phone's other panel.
 * A cover tap can put the display group in touch mode before each injected key.
 * Only deliver the key to the Activity if leaving touch mode did not consume it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi",application=RemoteInput.class,
        shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class MirrorSettingsFocus305Test {
    private static final String FIRST="settings:category:0", WIZARD="setting:setup-wizard";
    private final RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
    private ActivityController<HomeActivity> activity;
    private HomeActivity home;
    private View decor;
    private Object root;

    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void connect(){
        CoverSession session=callConstructor(CoverSession.class,from(RemoteInput.class,app),
                from(DisplayManager.class,app.getSystemService(DisplayManager.class)));
        Handler handler=getField(session,"main");
        handler.removeCallbacksAndMessages(null);
        setField(session,"current",9);
        setStaticField(CoverSession.class,"instance",session);
        assertTrue(CoverSession.active());
    }
    private void disconnect(){setStaticField(CoverSession.class,"instance",null);}
    @Before public void setup()throws Exception{
        AppleTvStyle.choose(app,AppleTvStyle.TELEVISION);
        new HomeStore(app).reduceMotion(true);
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
        activity=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=activity.get();
        idle();
        ExecutorService worker=getField(home,"worker");
        worker.submit(()->{}).get(8,TimeUnit.SECONDS);
        idle();
        callInstanceMethod(home,"go",from(String.class,"settings"));
        idle();
        decor=home.getWindow().getDecorView();
        root=callInstanceMethod(decor,"getViewRootImpl");
        TvPosterSettings hub=getField(home,"settingsHub");
        assertTrue(hub.wide);
        assertEquals(7,hub.tabs.size());
        assertTrue(home.hasWindowFocus());
        focus(FIRST);
    }
    @After public void finish(){
        disconnect();
        if(activity!=null)activity.close();
    }
    private String tag(){
        View v=decor.findFocus();
        return v==null?"none":String.valueOf(v.getTag());
    }
    private void focus(String expected){
        assertEquals(expected,tag());
        assertSame(home.getCurrentFocus(),decor.findFocus());
        assertTrue(decor.findFocus().isShown());
    }
    private boolean touch(boolean enabled){
        return callInstanceMethod(root,"ensureTouchModeLocally",from(boolean.class,enabled));
    }
    private void deliver(int key){
        KeyEvent down=new KeyEvent(ACTION_DOWN,key);
        home.dispatchKeyEvent(down);
        home.dispatchKeyEvent(KeyEvent.changeAction(down,ACTION_UP));
        idle();
    }
    private void cover(int key,String expected){
        View before=decor.findFocus();
        String start=tag();
        touch(true);
        assertTrue(decor.isInTouchMode());
        String tapped=tag();
        boolean consumed=touch(false);
        String restored=tag();
        if(!consumed)deliver(key);
        System.out.println("DPAD "+key+" start="+start+" touch="+tapped+" exit="+restored+
                " consumed="+consumed+" end="+tag());
        focus(expected);
        assertEquals(start,tapped);
        assertEquals(start,restored);
        assertFalse(consumed);
        assertFalse(before.isFocusableInTouchMode());
    }
    @Test public void wizardDownReturnsToFirstCategoryOnFirstTap(){
        deliver(KEYCODE_DPAD_UP);
        focus(WIZARD);
        connect();
        cover(KEYCODE_DPAD_DOWN,FIRST);
        cover(KEYCODE_DPAD_DOWN,"settings:category:1");
        cover(KEYCODE_DPAD_UP,FIRST);
        cover(KEYCODE_DPAD_UP,WIZARD);
        cover(KEYCODE_DPAD_DOWN,FIRST);
    }
    @Test public void allSevenCategoriesCanBeTraversedInBothDirections(){
        connect();
        int[] ids={0,1,4,8,3,2,6};
        for(int i=1;i<ids.length;i++)cover(KEYCODE_DPAD_DOWN,"settings:category:"+ids[i]);
        cover(KEYCODE_DPAD_DOWN,"settings:category:6");
        for(int i=ids.length-2;i>=0;i--)cover(KEYCODE_DPAD_UP,"settings:category:"+ids[i]);
        cover(KEYCODE_DPAD_UP,WIZARD);
        cover(KEYCODE_DPAD_UP,WIZARD);
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void childRowsAndReturnKeepTheirOwnPosition(){
        deliver(KEYCODE_DPAD_RIGHT);
        focus("setting:interface-style");
        connect();
        cover(KEYCODE_DPAD_DOWN,"setting:apps");
        cover(KEYCODE_DPAD_UP,"setting:interface-style");
        cover(KEYCODE_DPAD_LEFT,FIRST);
        cover(KEYCODE_DPAD_RIGHT,"setting:interface-style");
        cover(KEYCODE_DPAD_DOWN,"setting:apps");
        cover(KEYCODE_DPAD_LEFT,FIRST);
    }
    @Test public void disconnectedTouchDoesNotPinSettingsRows(){
        connect();
        View item=decor.findFocus();
        disconnect();
        touch(true);
        assertFalse(item.isFocusableInTouchMode());
        assertFalse(item.hasFocus());
    }
    @Test public void ordinaryKeysKeepExistingWizardAndCategoryBehavior(){
        deliver(KEYCODE_DPAD_UP);
        focus(WIZARD);
        deliver(KEYCODE_DPAD_DOWN);
        focus(FIRST);
        deliver(KEYCODE_DPAD_DOWN);
        focus("settings:category:1");
    }
}
