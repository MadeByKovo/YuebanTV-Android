package local.yueban.independent;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.*;
import com.limelight.AppView;
import com.limelight.PcView;
import com.limelight.preferences.StreamSettings;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDisplayManager;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi",shadows=StreamHdmi203Test.GameStatus.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class StreamHdmi203Test {
    // Android's GameManager service is unavailable in this JVM. Keep real inset handling.
    @Implements(com.limelight.utils.UiHelper.class)
    public static class GameStatus {
        @Implementation protected static void setGameModeStatus(android.content.Context context,boolean streaming,boolean interruptible){}
    }
    private static void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private static int attach(int type,String name,int state){
        int id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",type);
        Display d=RuntimeEnvironment.getApplication().getSystemService(DisplayManager.class).getDisplay(id);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setName(name);
        shadowOf(d).setState(state);
        idle();
        return id;
    }
    private static void check(Activity owner,ViewGroup root,boolean wired){
        verifyEdges(owner,root,wired,Insets.of(0,60,96,0));
        verifyEdges(owner,root,wired,Insets.of(32,40,0,72));
    }
    private static void verifyEdges(Activity owner,ViewGroup root,boolean wired,Insets edges){
        WindowInsets supplied=new WindowInsets.Builder().setTappableElementInsets(edges)
                .setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,444)).build();
        WindowInsets child=root.dispatchApplyWindowInsets(supplied);
        assertEquals(wired?Insets.NONE:edges,child.getTappableElementInsets());
        assertEquals(444,child.getInsets(WindowInsets.Type.ime()).bottom);
        assertEquals(wired?0:edges.bottom,child.getTappableElementInsets().bottom);
        assertEquals(!wired && edges.bottom!=0,(owner.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)!=0);
        assertEquals(wired,(owner.getWindow().getDecorView().getSystemUiVisibility()&View.SYSTEM_UI_FLAG_FULLSCREEN)!=0);
        View list=new View(owner);
        list.setPadding(7,8,9,10);
        com.limelight.utils.UiHelper.applyStatusBarPadding(list);
        list.dispatchApplyWindowInsets(child);
        assertEquals(wired?0:edges.bottom,list.getPaddingBottom());
        assertEquals(8,list.getPaddingTop());
        int width=owner.getResources().getDisplayMetrics().widthPixels;
        int height=owner.getResources().getDisplayMetrics().heightPixels;
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        View page=root.getChildAt(0);
        assertEquals(wired?0:edges.left,page.getLeft());
        assertEquals(wired?0:edges.top,page.getTop());
        assertEquals(width-(wired?0:edges.right),page.getRight());
        assertEquals(height,page.getBottom());
    }
    private <T extends Activity> void exercise(Class<T> cls,boolean poster,boolean material){
        exercise(cls,poster,material,false);
    }
    private <T extends Activity> void exercise(Class<T> cls,boolean poster,boolean material,boolean direct){
        boolean fullscreen=material && !direct;
        AppleTvStyle.select(RuntimeEnvironment.getApplication(),poster);
        Intent intent=new Intent().putExtra("material_stream",material)
                .putExtra("material_direct_open",direct)
                .putExtra(AppView.NAME_EXTRA,"Computer").putExtra(AppView.UUID_EXTRA,"test-id");
        int cover=attach(1,"内置屏幕",Display.STATE_ON);
        int sink=attach(2,"HDMI",Display.STATE_OFF);
        // Load the production layouts and attach the same content view to a test window.
        // Full startup loads the ARM decoder and starts network discovery on the device.
        try(ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup().visible()){
            ActivityController<T> c=Robolectric.buildActivity(cls,intent);
            T owner=c.get();
            StreamWindow.theme(owner);
            owner.setContentView(cls==PcView.class?com.limelight.R.layout.activity_pc_view:
                    cls==StreamSettings.class?com.limelight.R.layout.material_stream_settings:
                    material?com.limelight.R.layout.material_stream_apps:com.limelight.R.layout.activity_app_view);
            com.limelight.utils.UiHelper.notifyNewRootView(owner);
            StreamWindow.attach(owner);
            ViewGroup root=owner.findViewById(android.R.id.content);
            owner.getWindow().setCallback(null);
            host.get().setContentView(owner.getWindow().getDecorView());
            idle();
            assertEquals(direct?0f:1f,root.getAlpha(),0f);
            check(owner,root,fullscreen);
            if(cls==PcView.class){
                View first=root.getChildAt(0);
                owner.setContentView(com.limelight.R.layout.activity_pc_view);
                idle();
                assertSame(root,owner.findViewById(android.R.id.content));
                assertNotSame(first,root.getChildAt(0));
                assertNotNull(root.findViewById(com.limelight.R.id.pcFragmentContainer));
                check(owner,root,fullscreen);
            }
            ShadowDisplayManager.removeDisplay(sink);sink=-1;idle();
            check(owner,root,false);
            sink=attach(2,"HDMI",Display.STATE_ON);
            check(owner,root,fullscreen);
            ShadowDisplayManager.removeDisplay(sink);sink=-1;idle();
            check(owner,root,false);
        }finally{
            if(sink!=-1 && RuntimeEnvironment.getApplication().getSystemService(DisplayManager.class).getDisplay(sink)!=null)ShadowDisplayManager.removeDisplay(sink);
            ShadowDisplayManager.removeDisplay(cover);
        }
    }
    @Test @Config(qualifiers="w412dp-h915dp-port-mdpi",shadows=VisiblePosterDesktop.class)
    public void portraitLibraryRestoresInsets(){exercise(AppView.class,true,true);}
    @Test public void classicDirectPcStaysTransparent(){exercise(PcView.class,false,true,true);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void unthemedSettingsKeepsDefaults(){exercise(StreamSettings.class,true,false);}
    @Test public void classicSettings(){exercise(StreamSettings.class,false,true);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterSettings(){exercise(StreamSettings.class,true,true);}
    @Test public void classicLibrary(){exercise(AppView.class,false,true);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterLibrary(){exercise(AppView.class,true,true);}
    @Test @Config(qualifiers="w412dp-h915dp-port-mdpi")
    public void portraitPhoneRestoresInsets(){exercise(StreamSettings.class,false,true);}
    @Test public void unthemedLibraryKeepsDefaults(){exercise(AppView.class,false,false);}
    @Test public void classicPc(){exercise(PcView.class,false,true);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterPc(){exercise(PcView.class,true,true);}
    @Test @Config(qualifiers="w412dp-h915dp-port-mdpi",shadows=VisiblePosterDesktop.class)
    public void portraitPcRestoresInsets(){exercise(PcView.class,true,true);}
    @Test public void unthemedPcKeepsDefaults(){exercise(PcView.class,false,false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void directPcStaysTransparent(){exercise(PcView.class,true,true,true);}
}
