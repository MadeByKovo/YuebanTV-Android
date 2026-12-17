package local.yueban.independent;

import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w960dp-h540dp-land-xhdpi",shadows=TvNavigationRecoveryTest.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ClassicReturn188Test {
    private ActivityController<HomeActivity> controller;
    private HomeActivity activity;
    private int output=Display.INVALID_DISPLAY;
    private void waitMs(int n){Shadows.shadowOf(Looper.getMainLooper()).idleFor(n,TimeUnit.MILLISECONDS);}
    private void start(boolean hdmi){
        ShadowBuild.setModel("SM-F731B");
        var app=RuntimeEnvironment.getApplication();
        AppleTvStyle.select(app,false);
        new HomeStore(app).reduceMotion(true);
        if(hdmi){
            output=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
            Display tv=app.getSystemService(DisplayManager.class).getDisplay(output);
            Shadows.shadowOf(tv).setFlags(Display.FLAG_PRESENTATION);
            Shadows.shadowOf(tv).setName("HDMI");
            Shadows.shadowOf(tv).setState(Display.STATE_ON);
        }
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        activity=controller.get();
        waitMs(400);
        assertEquals(hdmi,(boolean)ReflectionHelpers.getField(activity,"renderedMonitor"));
    }
    @After public void close(){
        if(controller!=null)controller.pause().stop().destroy();
        if(output!=Display.INVALID_DISPLAY)ShadowDisplayManager.removeDisplay(output);
        waitMs(0);
    }
    private MaterialHome desktop(){
        MaterialHome m=activity.getWindow().getDecorView().findViewWithTag("material:container");
        assertNotNull(m);
        return m;
    }
    private void frame(int w,int h){
        View decor=activity.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                      View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,w,h);
    }
    private static View title(View v,String s){
        if(v instanceof TextView && s.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View found=title(g.getChildAt(i),s);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void check(boolean portrait){
        MaterialHome m=desktop();
        View rail=m.findViewWithTag("material:rail");
        View content=m.findViewWithTag("material:content");
        assertEquals("navigation axis",portrait?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL,m.getOrientation());
        assertTrue(portrait?rail.getBottom()<=content.getTop():rail.getRight()<=content.getLeft());
        View pins=title(m,"常用应用"),recent=title(m,"最近使用");
        assertNotNull(pins);
        assertNotNull(recent);
        int[] a=new int[2],b=new int[2];
        pins.getLocationInWindow(a);
        recent.getLocationInWindow(b);
        if(portrait)assertTrue(b[1]>a[1]);
        else{
            assertEquals(a[1],b[1]);
            assertTrue(b[0]>a[0]);
            assertEquals(1.5f,m.unit,.001f);
        }
        assertTrue(rail.getWidth()>0 && rail.getHeight()>0);
    }
    @Test public void portraitResourcesOnReturnToWideHdmi(){
        start(true);
        frame(1920,1080);
        check(false);
        controller.windowFocusChanged(false).pause();
        activity.getResources().getConfiguration().orientation=Configuration.ORIENTATION_PORTRAIT;
        activity.getResources().getDisplayMetrics().widthPixels=1080;
        activity.getResources().getDisplayMetrics().heightPixels=1920;
        controller.resume().windowFocusChanged(true);
        frame(1920,1080);
        waitMs(350);
        frame(1920,1080);
        check(false);
    }
    @Test public void lateLandscapeLayoutAfterResumeWithoutConfigurationCallback(){
        start(true);
        controller.windowFocusChanged(false).pause();
        activity.getResources().getConfiguration().orientation=Configuration.ORIENTATION_PORTRAIT;
        frame(1080,1920);
        controller.resume().windowFocusChanged(true);
        frame(1080,1920);
        waitMs(879);
        desktop().findViewWithTag("material:nav-home").requestFocusFromTouch();
        frame(1920,1080);
        waitMs(400);
        frame(1920,1080);
        check(false);
        assertEquals("material:nav-home",activity.getCurrentFocus().getTag());
        MaterialHome stable=desktop();
        waitMs(800);
        assertSame("stable layout must not continually rebuild",stable,desktop());
    }
    @Test public void firstLayoutAfterRebuildCanAlreadyBeWide(){
        start(true);
        waitMs(500);
        activity.getResources().getConfiguration().orientation=Configuration.ORIENTATION_PORTRAIT;
        frame(1080,1920);
        ReflectionHelpers.callInstanceMethod(activity,"render");
        frame(1920,1080);
        waitMs(400);
        frame(1920,1080);
        check(false);
    }
    @Test @Config(qualifiers="w540dp-h960dp-port-xhdpi") public void truePortraitKeepsTopNavigation(){
        start(false);
        frame(1080,1920);
        check(true);
        activity.getResources().getConfiguration().orientation=Configuration.ORIENTATION_LANDSCAPE;
        ReflectionHelpers.callInstanceMethod(activity,"render");
        frame(1080,1920);
        waitMs(400);
        frame(1080,1920);
        check(true);
    }
}
