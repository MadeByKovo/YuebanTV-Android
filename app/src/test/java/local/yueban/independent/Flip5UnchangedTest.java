package local.yueban.independent;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextClock;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Run the identical input on the previous and candidate builds. Capture the real
 * activity or presentation tree; never rescale a screenshot to fit the target. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=RemoteInput.class,shadows=PanelInventory298.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class Flip5UnchangedTest {
    private ActivityController<HomeActivity> controller;
    private CoverTv presentation;
    private int cover=-1, output=-1;
    private final ArrayList<String> ids=new ArrayList<>();

    private void seed(Context app) {
        ShadowBuild.setModel("SM-F731N");
        // Avoid the host calendar date. TextClock uses Robolectric's paused clock.
        assertTrue(SystemClock.setCurrentTimeMillis(1767225600000L));
        app.getSharedPreferences("overview_info",0).edit().putBoolean("date",false).commit();
        app.getSharedPreferences("material_home",0).edit().putInt("theme",2).commit();
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        HomeStore store=new HomeStore(app);
        store.reduceMotion(true);
        String[] labels={"相册","音乐","视频","天气","浏览器","文件","赛车","冒险"};
        for(int i=0;i<labels.length;i++) {
            ResolveInfo r=new ResolveInfo();
            r.nonLocalizedLabel=labels[i];
            ActivityInfo a=r.activityInfo=new ActivityInfo();
            a.packageName="fixture.flip.sample"+i;
            a.name=a.packageName+".Main";
            a.exported=a.enabled=true;
            a.applicationInfo=new ApplicationInfo();
            a.applicationInfo.packageName=a.packageName;
            a.applicationInfo.enabled=true;
            if(i>=6)a.applicationInfo.category=ApplicationInfo.CATEGORY_GAME;
            shadowOf(app.getPackageManager()).addResolveInfoForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),r);
            ids.add(new ComponentName(a.packageName,a.name).flattenToString());
        }
        store.pins(ids.subList(0,4));
        store.recordLaunch(ids.get(4));
        store.recordLaunch(ids.get(5));
    }

    private static void settle(HomeActivity home,View decor,int w,int h) throws Exception {
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        for(int n=0;n<3;n++) {
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(5,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                          View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,w,h);
        }
    }

    private void render(String label,int width,int height,boolean hdmi,boolean project) throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        seed(app);
        cover=ShadowDisplayManager.addDisplay("w374dp-h360dp-land-xhdpi",1);
        Display tv=null;
        if(hdmi) {
            output=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
            tv=app.getSystemService(DisplayManager.class).getDisplay(output);
            shadowOf(tv).setFlags(Display.FLAG_PRESENTATION);
            shadowOf(tv).setName("HDMI");
            shadowOf(tv).setState(Display.STATE_ON);
        }
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        HomeActivity home=controller.get();
        assertEquals(Display.DEFAULT_DISPLAY,ScreenRoute.target(home));
        assertEquals(hdmi,MonitorLayout.materialHdmi(home));
        View decor=home.getWindow().getDecorView();
        if(project) {
            controller.windowFocusChanged(false);
            presentation=new CoverTv(home,tv);
            presentation.show();
            home.project(presentation);
            decor=presentation.getWindow().getDecorView();
            settle(home,decor,width,height);
            // Robolectric does not report secondary window visibility automatically.
            ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
            decor.dispatchWindowVisibilityChanged(View.VISIBLE);
        }
        settle(home,decor,width,height);
        MaterialHome desktop=decor.findViewWithTag("material:container");
        assertNotNull(desktop);
        assertEquals(project?output:Display.DEFAULT_DISPLAY,desktop.getDisplay().getDisplayId());
        assertEquals(width,desktop.getWidth());
        assertEquals(height,desktop.getHeight());
        assertEquals(width<height?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL,desktop.getOrientation());
        assertNotNull(desktop.findViewWithTag("material:rail"));
        assertNotNull(desktop.findViewWithTag("material:nav-home"));
        assertNotNull(desktop.findViewWithTag("material:quick"));
        for(int i=0;i<ids.size();i++){
            String tag="material:"+(i<4?"pin-":i<6?"recent-":"game-")+ids.get(i);
            assertNotNull(tag,desktop.findViewWithTag(tag));
        }
        TextClock clock=ReflectionHelpers.getField(desktop,"clock");
        System.out.println(label+" "+width+"x"+height+" display="+desktop.getDisplay().getDisplayId()
                +" clock="+clock.getText()+" materialHdmi="+hdmi);
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir==null)return;
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(new File(dir,"flip5-guard-"+label+".png"))){
            desktop.draw(new Canvas(bitmap));
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }

    @After public void close(){
        if(presentation!=null){
            controller.get().project(null);
            presentation.dismiss();
        }
        if(controller!=null)controller.close();
        if(output>=0)ShadowDisplayManager.removeDisplay(output);
        if(cover>=0)ShadowDisplayManager.removeDisplay(cover);
    }

    @Test @Config(qualifiers="zh-rCN-w360dp-h880dp-port-xxhdpi")
    public void innerPortrait() throws Exception {render("inner-portrait",1080,2640,false,false);}

    @Test @Config(qualifiers="zh-rCN-w880dp-h360dp-land-xxhdpi")
    public void innerLandscape() throws Exception {render("inner-landscape",2640,1080,false,false);}

    @Test @Config(qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad")
    public void mirroredHdmi() throws Exception {render("hdmi-mirror",1920,1080,true,false);}

    @Test @Config(qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi")
    public void externalPresentation() throws Exception {render("hdmi-projected",1920,1080,true,true);}
}
