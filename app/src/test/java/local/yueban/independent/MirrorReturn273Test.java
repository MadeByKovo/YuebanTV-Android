package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=RemoteInput.class,qualifiers="w540dp-h960dp-port-mdpi",
        shadows={MirrorReturn273Test.Commands.class,MirrorReturn273Test.Transport.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class MirrorReturn273Test {
    private final RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private final Display source=dm.getDisplay(0);
    private final SharedPreferences records=app.getSharedPreferences("home_wired_rotation",0);
    private final String key="0:"+source.getName();
    private final HomeRotation lease=new HomeRotation(app,true);
    private static final List<String> writes=new CopyOnWriteArrayList<>();
    private static CountDownLatch wrote;
    private static String lock;

    @Implements(value=MirrorSettings.class,isInAndroidSdk=false)
    public static class Transport {
        @Implementation protected static String execute(Context context,MirrorSettings.Operation operation)throws Exception{
            return operation.run(context,new WirelessAdbClient(context,true),12345);
        }
    }
    @Implements(value=WirelessAdbClient.class,isInAndroidSdk=false)
    public static class Commands {
        @Implementation protected void __constructor__(Context context,boolean existingOnly){}
        @Implementation protected static boolean hasSavedIdentity(Context context){return true;}
        @Implementation protected void runDisplayOperation(int port,WirelessAdbClient.DisplayOperation op)throws Exception{
            op.run(command->{
                String prefix="wm user-rotation -d 0";
                if(command.equals(prefix))return lock;
                assertTrue(command.startsWith(prefix+" "));
                lock=command.substring(prefix.length()+1);
                writes.add(lock);
                wrote.countDown();
                return "";
            });
        }
    }
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void advance(int ms){shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private void drain()throws Exception{
        ExecutorService worker=getStaticField(HomeRotation.class,"queue");
        worker.submit(()->{}).get(8,TimeUnit.SECONDS);
        idle();
    }
    private void concurrent(){
        CoverSession session=callConstructor(CoverSession.class,from(RemoteInput.class,app),from(DisplayManager.class,dm));
        ((Handler)getField(session,"main")).removeCallbacksAndMessages(null);
        setField(session,"current",12);
        setStaticField(CoverSession.class,"instance",session);
    }
    @Before public void setup()throws Exception{
        wrote=new CountDownLatch(1);
        // Let the unrelated initial restore-after-process-restart finish before
        // creating this live session and its existing landscape record.
        idle();
        drain();
        writes.clear();
        lock="lock 1";
        shadowOf(source).setState(Display.STATE_ON);
        assertFalse(HomeRotation.matches(source,1));
        new HomeStore(app).reduceMotion(true);
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
    }
    @After public void close()throws Exception{
        setStaticField(CoverSession.class,"instance",null);
        lease.release();
        drain();
    }
    private void existingLock(){
        concurrent();
        records.edit().putString(key,"lock 0|lock 1").commit();
        setField(lease,"target",source);
        setField(lease,"requested",1);
    }
    @Test public void portraitPlayerDoesNotConsumeTheNextReturn()throws Exception{
        existingLock();
        lease.deferInner(true);
        lease.update(source,1);
        lease.recheckInner(source,1);
        advance(2000);
        drain();
        assertTrue(writes.isEmpty());
        assertFalse((boolean)getField(lease,"corrected"));
        lease.deferInner(false);
        lease.recheckInner(source,1);
        assertTrue((boolean)getField(lease,"corrected"));
        int first=getField(lease,"pending");
        assertTrue(first>=0);
        lease.deferInner(false);
        lease.recheckInner(source,1);
        assertEquals(first,(int)getField(lease,"pending"));
        lease.deferInner(true);
        advance(300);
        drain();
        assertTrue(writes.isEmpty());
        lease.deferInner(false);
        lease.recheckInner(source,1);
        assertTrue((int)getField(lease,"pending")>first);
        assertEquals("lock 0|lock 1",records.getString(key,""));
    }
    @Test public void playerTakesOverDuringPhysicalSizeCheck()throws Exception{
        existingLock();
        lease.recheckInner(source,1);
        advance(260);
        assertTrue(wrote.await(4,TimeUnit.SECONDS));
        lease.deferInner(true);
        drain();
        assertEquals(List.of("lock 1"),writes);
        assertEquals("lock 0|lock 1",records.getString(key,""));
        assertFalse((boolean)getField(lease,"corrected"));
        lease.release();
        drain();
        assertEquals(List.of("lock 1","lock 0"),writes);
        assertFalse(records.contains(key));
    }
    @Test public void viewportTimeoutCannotUndoAnExistingLandscapeLock()throws Exception{
        existingLock();
        lease.recheckInner(source,1);
        advance(260);
        drain();
        assertEquals(List.of("lock 1"),writes);
        assertEquals("lock 0|lock 1",records.getString(key,""));
        lease.recheckInner(source,1);
        assertEquals(-1,(int)getField(lease,"pending"));
        lock="free";
        lease.release();
        drain();
        assertEquals("free",lock);
        assertFalse(records.contains(key));
    }
    private void visible(HomeActivity home){
        View decor=home.getWindow().getDecorView();
        setField(getField(decor,"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
    }
    @Test public void onlyResumedFocusedHomeOwnsTheMirroredRotation(){
        try(var desktop=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
            HomeActivity home=desktop.get();
            visible(home);
            assertTrue(WiredHomeRotation.innerHomeFocused());
            concurrent();
            WiredHomeRotation w=getField(app,"wiredRotation");
            HomeRotation held=getField(w,"rotation");
            desktop.windowFocusChanged(false).pause();
            assertFalse(WiredHomeRotation.innerHomeFocused());
            assertTrue((boolean)getField(held,"deferred"));
            desktop.resume();
            assertFalse(WiredHomeRotation.innerHomeFocused());
            visible(home);
            desktop.windowFocusChanged(true);
            assertTrue(WiredHomeRotation.innerHomeFocused());
            assertFalse((boolean)getField(held,"deferred"));
        }
    }
    // The default ShadowActivity only returns a test field in touch mode.
    // Use the framework's window lookup so the first key sees the actual item.
    @Implements(android.app.Activity.class)
    public static class WindowFocus extends org.robolectric.shadows.ShadowActivity {
        @RealObject android.app.Activity activity;
        @Override @Implementation protected View getCurrentFocus(){
            return activity.getWindow()==null?null:activity.getWindow().getCurrentFocus();
        }
    }
    @Test @Config(shadows={VisiblePosterDesktop.class,WindowFocus.class})
    public void returnInTouchModeRestoresAnEnabledItemAndTakesFirstDirection(){
        restoreFocus(AppleTvStyle.POSTER);
    }
    @Test @Config(shadows={WindowFocus.class})
    public void minimalDesktopAlsoRestoresFocusBeforeTheFirstKey(){
        restoreFocus(AppleTvStyle.TELEVISION);
    }
    private void restoreFocus(int style){
        AppleTvStyle.choose(app,style);
        try(var desktop=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true)){
            HomeActivity home=desktop.get();
            idle();
            concurrent();
            desktop.windowFocusChanged(false).pause();
            desktop.resume().windowFocusChanged(true);
            idle();
            View decor=home.getWindow().getDecorView();
            visible(home);
            View tab=decor.findViewWithTag("nav:home");
            assertNotNull(tab);
            assertTrue(tab.requestFocusFromTouch());
            desktop.windowFocusChanged(false);
            Object root=callInstanceMethod(decor,"getViewRootImpl");
            callInstanceMethod(root,"ensureTouchModeLocally",from(boolean.class,true));
            assertTrue(decor.isInTouchMode());
            assertNull(home.getCurrentFocus());
            desktop.windowFocusChanged(true);
            idle();
            assertTrue(home.hasWindowFocus());
            assertTrue(CoverSession.active());
            assertTrue((boolean)callInstanceMethod(home,"mirroredDesktop"));
            assertFalse((boolean)getField(home,"rebuilding"));
            assertTrue(tab.isShown());
            assertTrue(tab.isLaidOut());
            assertTrue(tab.getGlobalVisibleRect(new android.graphics.Rect()));
            assertSame(tab,home.getCurrentFocus());
            assertSame(tab,decor.findFocus());
            assertFalse((boolean)callInstanceMethod(root,"ensureTouchModeLocally",from(boolean.class,false)));
            assertSame(tab,decor.findFocus());
            KeyEvent down=new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT);
            home.dispatchKeyEvent(down);
            home.dispatchKeyEvent(KeyEvent.changeAction(down,KeyEvent.ACTION_UP));
            idle();
            assertNotNull(home.getCurrentFocus());
            assertNotSame(tab,home.getCurrentFocus());
            assertTrue(home.getCurrentFocus().isEnabled());
        }
    }
}
