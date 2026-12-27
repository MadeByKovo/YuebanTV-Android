package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi",shadows={Stream196Test.Arm.class,TvNavigationRecoveryTest.WindowFocusShadow.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class Stream196Test {
    @Implements(android.os.Process.class)
    public static class Arm extends org.robolectric.shadows.ShadowProcess {
        @Implementation public static boolean is64Bit(){return true;}
    }
    private final Context context=RuntimeEnvironment.getApplication();
    private ActivityController<HomeActivity> controller;
    private HomeActivity home;
    private View decor;
    private String prefix;
    private StreamPane pane;
    private void settle()throws Exception{
        shadowOf(Looper.getMainLooper()).idle();
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        int w=home.getResources().getDisplayMetrics().widthPixels,h=home.getResources().getDisplayMetrics().heightPixels;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,w,h);
        shadowOf(Looper.getMainLooper()).idle();
    }
    private void start(boolean poster)throws Exception{
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        AppleTvStyle.select(context,poster);
        new HomeStore(context).reduceMotion(true);
        if(poster)AmbientStyle.select(context,2);
        new NavigationPreferences(context).startup("pcstream");
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=controller.get();decor=home.getWindow().getDecorView();settle();
        prefix=poster?"pcstream:":"material:";
        pane=decor.findViewWithTag(poster?"pcstream:page":"material:page-pcstream");
        assertNotNull(pane);assertTrue(pane.isShown());
        assertNotNull(decor.findViewWithTag(poster?"nav:pcstream":"material:nav-pcstream"));
        assertNotNull(ReflectionHelpers.getField(pane,"connection"));
    }
    @After public void close(){
        if(controller!=null)controller.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idle();
    }
    private TextView button(String key){
        TextView v=pane.findViewWithTag(prefix+"stream-"+key);
        assertNotNull(key,v);assertTrue(key,v.isShown());return v;
    }
    private void capture(String name)throws Exception{
        settle();
        String path=System.getenv("YUEBAN_C4_CAPTURES");
        if(path==null)return;
        Bitmap b=Bitmap.createBitmap(decor.getWidth(),decor.getHeight(),Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(b));
        try(FileOutputStream f=new FileOutputStream(new File(path,name+".png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,f));
        }finally{b.recycle();}
    }
    private ComputerDetails pc(String uuid,PairState paired){
        ComputerDetails pc=new ComputerDetails();
        pc.name=uuid;pc.uuid=uuid;pc.state=ComputerDetails.State.ONLINE;pc.pairState=paired;
        return pc;
    }
    @Test public void defaultUpgradeAndHideAreStable(){
        context.getSharedPreferences(NavigationPreferences.STORE,0).edit().clear()
                .putString("pages","home,games,classic,library").putString("startup","games").commit();
        NavigationPreferences n=new NavigationPreferences(context);
        assertEquals(Arrays.asList("home","games","pcstream","library"),n.pages());
        assertEquals("games",n.startup());
        n.remove("pcstream");
        assertFalse(NavigationPreferences.material(context).pages().contains("pcstream"));
        n.add("pcstream");n.rename("pcstream","书房");n.startup("pcstream");
        assertEquals("书房",NavigationPreferences.material(context).displayName("pcstream"));
        assertEquals("pcstream",new NavigationPreferences(context,true).startup());
    }
    @Test public void newInstallAndBothDefaults(){
        for(String pages:new String[]{null,"home,games,library"}){
            context.getSharedPreferences(NavigationPreferences.STORE,0).edit().clear().putString("pages",pages).commit();
            assertEquals(Arrays.asList("home","games","pcstream","library"),new NavigationPreferences(context).pages());
        }
    }
    @Test public void unavailableAbiDoesNotBind()throws Exception{
        start(false);
        pane.setVisibility(View.GONE);
        ShadowBuild.setSupportedAbis(new String[]{"x86_64"});
        pane.setVisibility(View.VISIBLE);
        assertNull(ReflectionHelpers.getField(pane,"connection"));
        assertFalse(button("add").isEnabled());
        assertTrue(button("help").isEnabled());
        assertTrue(button("controller").isEnabled());
    }
    @Test public void customOrderPreserved(){
        context.getSharedPreferences(NavigationPreferences.STORE,0).edit().clear().putString("pages","games,home").commit();
        NavigationPreferences n=new NavigationPreferences(context);
        assertEquals(Arrays.asList("games","home"),n.pages());assertTrue(n.options().contains("pcstream"));
    }
    @Test public void classic()throws Exception{exercise(false,"classic");}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void poster()throws Exception{exercise(true,"poster");}
    @Test @Config(qualifiers="w400dp-h840dp-port-xhdpi") public void narrowClassic()throws Exception{exercise(false,"classic-phone");}
    @Test @Config(qualifiers="w400dp-h840dp-port-xhdpi",shadows=VisiblePosterDesktop.class) public void narrowPoster()throws Exception{exercise(true,"poster-phone");}
    private void exercise(boolean poster,String name)throws Exception{
        start(poster);
        assertTrue(button("retry").requestFocusFromTouch());
        capture(name+"-empty");
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(button("add"),decor.findFocus());
        ComputerDetails first=pc("Studio Mac",PairState.PAIRED);
        pane.update(first);pane.update(first);pane.update(pc("客厅电脑",PairState.NOT_PAIRED));
        assertEquals(3,pane.rows.get(1).size());
        assertEquals(button("add"),pane.rows.get(1).get(2));
        button("pc-客厅电脑").requestFocusFromTouch();
        assertEquals("开始配对",button("open").getText().toString());
        button("pc-Studio Mac").requestFocusFromTouch();
        assertEquals("进入电脑",button("open").getText().toString());
        capture(name+"-hosts");
        View card=button("pc-Studio Mac");
        assertTrue(card.getBottom()<=((View)card.getParent()).getHeight());
        assertEquals(card,((android.view.ViewGroup)card.getParent()).getChildAt(0));
        first.state=ComputerDetails.State.OFFLINE;pane.update(first);
        assertEquals("重新连接",button("open").getText().toString());
        first.state=ComputerDetails.State.ONLINE;pane.update(first);
        button("open").performClick();
        Intent i=shadowOf(home).getNextStartedActivity();
        assertEquals(com.limelight.PcView.class.getName(),i.getComponent().getClassName());
        assertEquals(first.uuid,i.getStringExtra("material_host"));
        assertTrue(i.getBooleanExtra("material_direct_open",false));
        assertNull(ReflectionHelpers.getField(pane,"connection"));
    }
    @Test @Config(shadows=VisiblePosterDesktop.class) public void manageAndManualAdd()throws Exception{
        start(true);pane.update(pc("PC",PairState.PAIRED));
        button("manage").performClick();
        Intent i=shadowOf(home).getNextStartedActivity();
        assertTrue(i.getBooleanExtra("material_manage",false));assertFalse(i.getBooleanExtra("material_direct_open",true));
        button("add").performClick();
        i=shadowOf(home).getNextStartedActivity();
        assertTrue(i.getBooleanExtra("material_stream",false));
        assertEquals(com.limelight.preferences.AddComputerManually.class.getName(),i.getComponent().getClassName());
    }
    @Test public void visibilityAndSettings()throws Exception{
        start(false);
        pane.setVisibility(View.GONE);assertNull(ReflectionHelpers.getField(pane,"connection"));
        pane.setVisibility(View.VISIBLE);assertNotNull(ReflectionHelpers.getField(pane,"connection"));
        button("settings").performClick();
        Intent i=shadowOf(home).getNextStartedActivity();
        assertTrue(i.getBooleanExtra("material_stream",false));
        assertEquals(com.limelight.preferences.StreamSettings.class.getName(),i.getComponent().getClassName());
    }
}
