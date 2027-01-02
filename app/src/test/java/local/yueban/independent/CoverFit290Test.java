package local.yueban.independent;

import android.content.*;
import android.content.pm.ApplicationInfo;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverFit290Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    @After public void close(){f.close();}
    private void capture(String name)throws Exception{
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir==null)return;
        Bitmap screen=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
        f.home.draw(new Canvas(screen));
        // The full frame, including the cutout / system gesture area, must be painted.
        int middle=screen.getPixel(f.width/2,f.height-1);
        assertEquals("bottom full-bleed",f.home.style.page,middle);
        assertEquals("rail full-bleed",f.home.style.nav,screen.getPixel(10,f.height-1));
        assertEquals("left full-bleed",f.home.style.nav,screen.getPixel(2,Math.min(f.safe-20,150)));
        assertEquals("right full-bleed",f.home.style.page,screen.getPixel(f.width-2,Math.min(f.safe-20,150)));
        try(FileOutputStream out=new FileOutputStream(new File(dir,"fit290-"+name+".png"))){
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{screen.recycle();}
    }
    private Rect visible(String id){
        Rect r=f.target(id);
        View v=f.tag(id);
        Rect local=new Rect();
        assertTrue(id+" invisible",v.getLocalVisibleRect(local));
        // The visible rectangle is in scrolled content coordinates, including TextView alignment.
        local.offset(-v.getScrollX(),-v.getScrollY());
        assertEquals(id+" clipped "+local+" expected "+r,new Rect(0,0,r.width(),r.height()),local);
        assertEquals(id,1f,v.getScaleX(),.0001f);
        assertEquals(id,1f,v.getScaleY(),.0001f);
        return r;
    }
    private void inset(int edge,int top,int bottom,int cutout){
        WindowInsets in=new WindowInsets.Builder()
            .setInsets(WindowInsets.Type.systemGestures(),Insets.of(edge,0,edge,bottom))
            .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,top,0,0))
            .setInsets(WindowInsets.Type.displayCutout(),Insets.of(0,0,0,cutout))
            .build();
        f.home.cover.updateInsets(in);f.lay();
        f.safe=f.height-Math.max(cutout,bottom);
        assertEquals(0,f.home.getPaddingLeft());assertEquals(0,f.home.getPaddingRight());
        assertEquals(top,f.home.getPaddingTop());assertEquals(f.safe,f.height-f.home.getPaddingBottom());
    }
    private void checkPages(String name,boolean ample)throws Exception{
        for(String id:new String[]{"nav-home","nav-games","nav-pcstream","nav-library","nav-settings","quick"})visible(id);
        for(int i=0;i<4;i++){
            String id="pin-"+f.apps.get(i).id();
            visible(id);
            View icon=((ViewGroup)f.tag(id)).getChildAt(0);
            assertEquals(icon.getWidth(),icon.getHeight());
            assertEquals(1f,icon.getScaleX(),.0001f);
        }
        visible("hongguo-history");visible("hongguo-resume");
        visible("recent-"+f.apps.get(3).id());visible("game-"+f.apps.get(4).id());
        capture(name+"-home");
        f.open("games");
        for(String id:new String[]{"game:category:all","game:search","game:configuration","game:view"})visible(id);
        capture(name+"-games");
        f.open("pcstream");
        visible("stream-retry");visible("stream-add");
        if(ample)for(String id:new String[]{"stream-settings","stream-controller","stream-help"})visible(id);
        capture(name+"-pcstream");
        f.open("library");
        for(String id:new String[]{"filter-0","filter-1","filter-2","manage-menu"})visible(id);
        if(ample)for(AppCatalog.Entry a:f.apps)visible("installed-"+a.id());
        capture(name+"-library");
        f.open("settings");
        visible("settings:category:0");visible("settings:category:1");
        if(ample)visible("settings:category:4");
        capture(name+"-settings");
        f.tap("settings:category:0");visible("settings:back");f.tap("settings:back");
        LinearLayout list=(LinearLayout)f.tag("settings:category:0").getParent();
        ScrollView scroller=(ScrollView)list.getParent();
        scroller.scrollTo(0,list.getHeight());f.lay();
        assertTrue(scroller.getScrollY()>0);
        View last=list.getChildAt(list.getChildCount()-1);
        Rect lastBounds=f.bounds(last);
        assertTrue("last setting "+lastBounds,lastBounds.bottom<=f.safe && lastBounds.top>=0);
        assertTrue(last.getHeight()>=f.min && last.isClickable());
        f.open("home");visible("nav-home");
    }
    @Test public void realFlip5Geometry()throws Exception{
        f.start("SM-F731B",748,720,654);
        f.apps.remove(5);
        f.create(true,2);inset(60,0,96,0);
        checkPages("flip5",true);
        // Re-measure exactly the same instance. Bars can change without rotation.
        inset(36,14,72,0);visible("nav-settings");visible("hongguo-history");
        inset(60,0,96,0);visible("nav-settings");visible("hongguo-history");
    }
    @Test @Config(qualifiers="zh-rCN-w360dp-h374dp-port-xhdpi")
    public void flip6Portrait()throws Exception{
        f.start("SM-F741B",720,748,654);f.create(true,2);inset(54,12,96,0);
        checkPages("flip6",true);
    }
    @Test @Config(qualifiers="zh-rCN-w474dp-h524dp-port-xhdpi")
    public void flip7Tall()throws Exception{
        f.start("SM-F766B",948,1048,754);f.create(true,2);inset(72,14,72,218);
        checkPages("flip7",true);
    }
    @Test @Config(qualifiers="zh-rCN-w524dp-h474dp-land-xhdpi")
    public void flip8Wide()throws Exception{
        f.start("SM-F776B",1048,948,682);f.create(true,2);inset(64,10,80,204);
        checkPages("flip8",true);
    }
    @Test @Config(qualifiers="zh-rCN-w330dp-h400dp-port-xhdpi")
    public void narrowerThanStock()throws Exception{
        f.start("SM-F731N",660,800,699);f.create(true,2);inset(40,10,106,0);
        checkPages("narrow",true);
        f.home.cover.updateInsets(new WindowInsets.Builder()
            .setInsets(WindowInsets.Type.displayCutout(),Insets.of(96,0,0,106)).build());
        f.lay();assertEquals(96,f.home.getPaddingLeft());
        visible("game-"+f.apps.get(4).id());visible("recent-"+f.apps.get(3).id());
        visible("hongguo-resume");
        assertTrue(visible("nav-games").left>=96);
        f.open("library");visible("filter-0");visible("manage-menu");
        f.tap("manage-menu");visible("customize");f.tap("done");
        f.open("home");inset(40,10,106,0);visible("hongguo-history");
    }
    @Test @Config(qualifiers="zh-rCN-w432dp-h348dp-land-xhdpi")
    public void shorterThanStock()throws Exception{
        f.start("SM-F741N",864,696,632);f.create(true,2);inset(42,16,126,0);
        checkPages("short",false);
    }
    @Test public void realActivityAppliesInsetsOnlyOnce()throws Exception{
        f.start("SM-F731B",748,720,654);
        callInstanceMethod(f.activity,"render");shadowOf(Looper.getMainLooper()).idle();
        FrameLayout root=getField(f.activity,"root");
        LinearLayout body=getField(f.activity,"body");
        MaterialHome home=root.findViewWithTag("material:container");
        assertNotNull(home.cover);
        for(int side:new int[]{0,34}){
            root.dispatchApplyWindowInsets(new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.systemGestures(),Insets.of(60,0,60,96))
                .setInsets(WindowInsets.Type.displayCutout(),Insets.of(side,0,0,0))
                .build());
            root.measure(View.MeasureSpec.makeMeasureSpec(748,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));root.layout(0,0,748,720);
            assertEquals(748,body.getWidth());assertEquals(720,body.getHeight());
            assertEquals(748,home.getWidth());assertEquals(720,home.getHeight());
            assertEquals(side,home.getPaddingLeft());assertEquals(0,home.getPaddingRight());
            assertEquals(96,home.getPaddingBottom());
            View last=home.findViewWithTag("material:nav-settings");
            Rect rect=new Rect();assertTrue(last.getGlobalVisibleRect(rect));assertTrue(rect.toString(),rect.bottom<=624 && rect.height()>=100 && rect.left>=side);
        }
    }
}
