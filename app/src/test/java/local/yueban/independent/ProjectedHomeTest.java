package local.yueban.independent;

import android.app.Dialog;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

/** The activity and the displayed home occupy different windows in cover fallback. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w854dp-h822dp-land-mdpi",application=RemoteInput.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ProjectedHomeTest {
    private int cover,id;
    private HomeActivity home;
    private ActivityController<HomeActivity> controller;
    private CoverTv tv;
    private ViewGroup screen;
    private String initial;
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void settle() throws Exception {
        idle();
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        idle();
    }
    private void layout(View v,int w,int h){
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
        idle();
    }
    // Robolectric does not deliver WindowManager's visibility update for a
    // secondary Presentation. Model that callback before sending hardware keys.
    private void visibility(View decor,int value){
        ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",value);
        decor.dispatchWindowVisibilityChanged(value);
        idle();
    }
    private void start(boolean poster) throws Exception {
        var ctx=RuntimeEnvironment.getApplication();
        AppleTvStyle.select(ctx,poster);
        initial=poster?"nav:home":"material:nav-home";
        startProjection();
        assertEquals(initial,screen.findFocus().getTag());
    }
    private void startProjection() throws Exception {
        new HomeStore(RuntimeEnvironment.getApplication()).reduceMotion(true);
        cover=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1);
        id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=controller.get();
        settle();
        Display d=home.getSystemService(DisplayManager.class).getDisplay(id);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setName("HDMI");
        controller.windowFocusChanged(false);
        tv=new CoverTv(home,d);
        tv.show();
        screen=(ViewGroup)tv.getWindow().getDecorView();
        home.project(tv);
        settle();
        layout(screen,1920,1080);
        visibility(screen,View.VISIBLE);
        assertFalse(home.hasWindowFocus());
        assertEquals(id,screen.getDisplay().getDisplayId());
    }
    @After public void close(){
        if(controller!=null){
            if(home!=null && home.projected!=null)home.project(null);
            if(tv!=null)tv.dismiss();
            controller.close();
        }
        if(id>0)ShadowDisplayManager.removeDisplay(id);
        if(cover>0)ShadowDisplayManager.removeDisplay(cover);
    }
    // Simulate focus loss during a fold without allowing Android to immediately
    // select another child. No navigation key or manual recovery call follows.
    private void lose(){
        int saved=screen.getDescendantFocusability();
        screen.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        screen.findFocus().clearFocus();
        screen.setDescendantFocusability(saved);
        assertNull(screen.findFocus());
        idle();
    }
    private void wake(boolean poster) throws Exception {
        start(poster);
        visibility(screen,View.GONE);
        lose();
        assertNull(screen.findFocus());
        visibility(screen,View.VISIBLE);
        assertSame(screen.findViewWithTag(initial),screen.findFocus());
        View origin=screen.findFocus();
        Dialog dialog=open(poster);
        home.coverHome();
        settle();
        layout(screen,1920,1080);
        assertFalse(dialog.isShowing());
        assertNotSame(origin,screen.findFocus());
        assertEquals(initial,screen.findFocus().getTag());
    }
    private void recover(boolean poster) throws Exception {
        start(poster);
        lose();
        assertSame(screen.findViewWithTag(initial),screen.findFocus());
        ShadowViewRootImpl vr=org.robolectric.shadow.api.Shadow.extract(
                ReflectionHelpers.callInstanceMethod(screen,"getViewRootImpl"));
        vr.callWindowFocusChanged(true);
        idle();
        assertTrue(screen.hasWindowFocus());
        assertFalse(home.hasWindowFocus());
        lose();
        assertSame(screen.findViewWithTag(initial),screen.findFocus());
        View next=screen.findViewWithTag(poster?"nav:settings":"material:quick");
        assertTrue(next.requestFocus());
        vr.callWindowFocusChanged(false);
        vr.callWindowFocusChanged(true);
        idle();
        assertSame(next,screen.findFocus());
        lose();
        assertSame(next,screen.findFocus());
    }
    private View target(){
        return ReflectionHelpers.callStaticMethod(PhoneRemoteInput.class,"presentationWindow",
                from(HomeActivity.class,home),from(View.class,screen),from(int.class,id));
    }
    private void press(int code){
        KeyEvent down=new KeyEvent(KeyEvent.ACTION_DOWN,code);
        boolean handled=tv.dispatchKeyEvent(down);
        handled|=tv.dispatchKeyEvent(KeyEvent.changeAction(down,KeyEvent.ACTION_UP));
        assertTrue(handled);
        idle();
    }
    private Dialog open(boolean poster){
        if(poster)press(KeyEvent.KEYCODE_MENU);
        else{
            if(!"material:quick".equals(screen.findFocus().getTag()))press(KeyEvent.KEYCODE_DPAD_UP);
            assertEquals("material:quick",screen.findFocus().getTag());
            press(KeyEvent.KEYCODE_DPAD_CENTER);
        }
        Dialog dialog=ShadowDialog.getLatestDialog();
        assertNotSame(tv,dialog);
        View panel=dialog.getWindow().getDecorView();
        assertEquals(id,panel.getDisplay().getDisplayId());
        assertNotEquals(home.getWindow().getDecorView().getDisplay().getDisplayId(),id);
        var params=dialog.getWindow().getAttributes();
        assertTrue(params.width>0 && params.width+params.x<=1920);
        assertTrue(params.height>0 && params.height+params.y<=1080);
        layout(panel,params.width,params.height);
        visibility(panel,View.VISIBLE);
        assertEquals("首页外观",((TextView)panel.findFocus()).getText().toString().trim());
        assertSame(panel,target());
        return dialog;
    }
    private void panel(boolean poster) throws Exception {
        start(poster);
        Dialog dialog=open(poster);
        View origin=screen.findFocus();
        View panel=target();
        // Forwarding keys directly bypasses the normal exit from touch mode.
        ReflectionHelpers.callInstanceMethod(ReflectionHelpers.callInstanceMethod(panel,"getViewRootImpl"),
                "ensureTouchModeLocally",from(boolean.class,true));
        assertTrue(panel.isInTouchMode());
        assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_DPAD_RIGHT));
        idle();
        assertEquals("手机扫码遥控",((TextView)panel.findFocus()).getText().toString().trim());
        assertSame(origin,screen.findFocus());
        assertTrue(PhoneRemoteInput.press(panel,KeyEvent.KEYCODE_BACK));
        idle();
        assertFalse(dialog.isShowing());
        assertSame(screen,target());
        assertSame(origin,screen.findFocus());
        dialog=open(poster);
        lose();
        assertNull(screen.findFocus());
        assertSame(dialog.getWindow().getDecorView(),target());
        dialog.dismiss();
        idle();
        assertSame(origin,screen.findFocus());
    }
    private void detach(boolean poster)throws Exception {
        start(poster);
        Dialog panel=open(poster);
        home.project(null);
        tv.dismiss();
        controller.windowFocusChanged(true);
        settle();
        assertFalse(panel.isShowing());
        assertNull(home.projected);
        ReflectionHelpers.callInstanceMethod(home,"showQuickPanel");
        idle();
        Dialog local=ShadowDialog.getLatestDialog();
        assertNotSame(panel,local);
        assertEquals(home.getWindow().getDecorView().getDisplay().getDisplayId(),local.getWindow().getDecorView().getDisplay().getDisplayId());
        local.dismiss();
    }
    @Test public void minimalQuickAboutStaysOnPresentationAndReturnsHome() throws Exception {
        var ctx=RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
        UpdateCenter.prefs(ctx).edit().putBoolean("auto",false).commit();
        startProjection();
        assertTrue(AppleTvStyle.television(home));
        press(KeyEvent.KEYCODE_MENU);
        View panel=tv.quickRoot();
        assertNotNull(panel);
        assertEquals(id,panel.getDisplay().getDisplayId());
        visibility(panel,View.VISIBLE);
        View about=panel.findViewWithTag("tv:quick:关于悦伴");
        assertNotNull(about);
        Dialog previousAlert=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(about.performClick());
        settle();
        layout(screen,1920,1080);
        assertNull(tv.quickRoot());
        assertSame(previousAlert,ShadowAlertDialog.getLatestAlertDialog());
        assertEquals("about",ReflectionHelpers.getField(home,"page"));
        for(String tag:new String[]{"setting:check-update","setting:support"}){
            View row=screen.findViewWithTag(tag);
            assertNotNull(tag,row);
            assertEquals(id,row.getDisplay().getDisplayId());
            assertTrue(tag,row.isShown() && row.isEnabled() && row.isClickable());
        }
        press(KeyEvent.KEYCODE_BACK);
        settle();
        layout(screen,1920,1080);
        assertEquals("home",ReflectionHelpers.getField(home,"page"));
        assertNotNull(screen.findViewWithTag("nav:settings"));
        assertNull(screen.findViewWithTag("setting:check-update"));
        assertSame(screen,target());
    }
    @Test public void classicWakeAndHome()throws Exception{wake(false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterWakeAndHome()throws Exception{wake(true);}
    @Test public void classicAutoRecovery()throws Exception{recover(false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterAutoRecovery()throws Exception{recover(true);}
    @Test public void classicDialogAndKeys()throws Exception{panel(false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterDialogAndKeys()throws Exception{panel(true);}
    @Test public void classicDetachToLocal()throws Exception{detach(false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterDetachToLocal()throws Exception{detach(true);}
}
