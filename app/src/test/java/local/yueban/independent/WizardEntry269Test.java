package local.yueban.independent;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import static android.view.KeyEvent.*;
import static org.junit.Assert.*;

/** Test the original settings hosts, including focus after their views are rebuilt. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=35,qualifiers="zh-rCN-w1920dp-h1080dp-land-mdpi-notouch-dpad",
        shadows=TvPoster227Test.WindowFocusShadow.class)
public class WizardEntry269Test {
    private ActivityController<Activity> controller;
    private Activity host;
    private LinearLayout root;
    private final Bundle state=new Bundle();
    private final List<String> routes=new ArrayList<>();
    private int width,height;

    @Before public void start(){
        controller=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true);
        host=controller.get();
        width=host.getResources().getConfiguration().screenWidthDp;
        height=host.getResources().getConfiguration().screenHeightDp;
    }
    @After public void stop(){controller.pause().stop().destroy();}
    private void layout(){
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
    }
    private void show(DesktopSettings hub){
        root=new LinearLayout(host);
        hub.build(root);
        host.setContentView(root);
        layout();
        hub.restore();
        layout();
    }
    private TvPosterSettings minimal(){
        TvPosterSettings hub=new TvPosterSettings(host,state,id->"",routes::add);
        show(hub);
        return hub;
    }
    private void focus(String tag){
        View v=root.findFocus();
        assertNotNull(tag,v);
        assertEquals(tag,v.getTag());
        assertTrue(v.isShown());
    }
    private void capture(String name)throws Exception{
        if(System.getenv("YUEBAN_C1_CAPTURES")==null)return;
        Bitmap screenshot=AmbientFoundationTest.draw(root,width,height);
        try{AmbientFoundationTest.capture(screenshot,"269-settings-"+name);}
        finally{screenshot.recycle();}
    }
    private void rows(List<View> items,String... ids){
        assertEquals(ids.length,items.size());
        for(int i=0;i<ids.length;i++)assertEquals("setting:"+ids[i],items.get(i).getTag());
    }

    @Test public void shortcutPreservesTheFirstCategoryAndSevenRows()throws Exception{
        TvPosterSettings hub=minimal();
        assertTrue(hub.wide);
        assertEquals(7,hub.tabs.size());
        focus("settings:category:0");
        assertTrue(hub.key(KEYCODE_DPAD_UP));
        focus("setting:setup-wizard");
        assertEquals("设置向导",((TextView)root.findFocus()).getText().toString());
        assertTrue(hub.key(KEYCODE_DPAD_RIGHT));
        focus("setting:setup-wizard");
        assertTrue(root.findFocus().performClick());
        capture("header");
        hub=minimal();
        focus("setting:setup-wizard");
        assertTrue(hub.key(KEYCODE_DPAD_DOWN));
        focus("settings:category:0");
        assertTrue(hub.key(KEYCODE_DPAD_UP));
        assertTrue(root.findFocus().performClick());
        TvPosterSettings.beginFromHome(state);
        minimal();
        focus("settings:category:0");
        assertEquals(Arrays.asList("setup-wizard","setup-wizard"),routes);
    }

    @Test public void wideContentRestoreDoesNotStealTheNextDpadSelection(){
        state.putInt("hub.group",0);
        state.putString("hub.item.0","interface-style");
        state.putInt("hub.item.0.offset",9999);
        state.putBoolean("hub.content",true);
        TvPosterSettings hub=new TvPosterSettings(host,state,id->"",routes::add);
        assertTrue(hub.wide);
        root=new LinearLayout(host);
        host.setContentView(root);
        hub.build(root);
        hub.restore();
        layout();
        focus("setting:interface-style");
        assertSame(root.findFocus(),host.getCurrentFocus());

        // Move before the next frame, while deferred restoration may still be pending.
        assertTrue(hub.key(KEYCODE_DPAD_DOWN));
        focus("setting:apps");
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(32,TimeUnit.MILLISECONDS);
        layout();
        focus("setting:apps");
        assertEquals("apps",state.getString("hub.item.0"));

        hub.restore();
        assertTrue(hub.back());
        assertTrue(hub.key(KEYCODE_DPAD_UP));
        focus("setting:setup-wizard");
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(250,TimeUnit.MILLISECONDS);
        layout();
        focus("setting:setup-wizard");
        assertFalse(state.getBoolean("hub.content"));
        assertTrue(routes.isEmpty());
    }

    @Test public void systemCheckIsLastAndRestoresItsOwnRow()throws Exception{
        TvPosterSettings hub=minimal();
        for(int i=0;i<6;i++)assertTrue(hub.key(KEYCODE_DPAD_DOWN));
        focus("settings:category:6");
        assertTrue(hub.key(KEYCODE_DPAD_RIGHT));
        layout();
        assertFalse(root.findViewWithTag("setting:setup-wizard").isShown());
        rows(hub.items,"feature-management","storage","system","check-update","support","system-check");
        for(int i=1;i<hub.items.size();i++)assertTrue(hub.key(KEYCODE_DPAD_DOWN));
        focus("setting:system-check");
        assertTrue(root.findFocus().performClick());
        hub=minimal();
        focus("setting:system-check");
        assertTrue(hub.refreshValues());
        capture("diagnostics");
        assertTrue(hub.back());
        focus("settings:category:6");
        assertTrue(root.findViewWithTag("setting:setup-wizard").isShown());
        assertEquals(Arrays.asList("system-check"),routes);
    }

    @Test @Config(qualifiers="zh-rCN-w390dp-h844dp-port-mdpi-finger")
    public void portraitTouchOpensBothWithoutASecondShortcut()throws Exception{
        TvPosterSettings hub=minimal();
        assertFalse(hub.wide);
        View button=root.findViewWithTag("setting:setup-wizard");
        assertTrue(button.isShown());
        assertTrue(button.getHeight()>=48);
        assertTrue(button.performClick());
        focus("setting:setup-wizard");
        capture("portrait");
        assertTrue(hub.tabs.get(6).performClick());
        layout();
        assertFalse(button.isShown());
        View check=root.findViewWithTag("setting:system-check");
        assertTrue(check.isShown());
        assertTrue(check.performClick());
        focus("setting:system-check");
        minimal();
        focus("setting:system-check");
        capture("portrait-diagnostics");
        assertEquals(Arrays.asList("setup-wizard","system-check"),routes);
    }

    private void verifyHub(MaterialStyle palette,String name)throws Exception{
        PosterSettingsHub hub=new PosterSettingsHub(host,state,id->"",routes::add,palette);
        show(hub);
        assertTrue(hub.tabs.get(6).performClick());
        layout();
        rows(hub.items,"storage","system","check-update","feature-management","setup-wizard","system-check");
        for(String id:Arrays.asList("setup-wizard","system-check")){
            assertTrue(root.findViewWithTag("setting:"+id).performClick());
            focus("setting:"+id);
            hub=new PosterSettingsHub(host,state,key->"",routes::add,palette);
            show(hub);
            focus("setting:"+id);
            assertTrue(hub.refreshValues());
        }
        assertEquals(Arrays.asList("setup-wizard","system-check"),routes);
        capture(name);
    }
    @Test public void materialKeepsExistingRowsAndBothActions()throws Exception{
        verifyHub(new MaterialStyle(host,1),"material");
    }
    @Test @Config(qualifiers="zh-rCN-w390dp-h844dp-port-mdpi-finger")
    public void posterKeepsExistingRowsAndBothActions()throws Exception{
        verifyHub(null,"poster-portrait");
    }
}
