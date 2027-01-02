package local.yueban.independent;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import android.widget.ListView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static android.view.MotionEvent.*;

/** Exercise the activity and real platform dialogs with the Flip5 cover fixture. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class MinimalPanels294Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    private HomeActivity a;
    private ViewGroup root(){return getField(a,"root");}
    private String page(){return getField(a,"page");}
    private View tag(View root,String key){
        View item=root.findViewWithTag(key);
        assertNotNull(key,item);return item;
    }
    private void layout(View view)throws Exception{
        WindowInsets in=new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,96)).build();
        ExecutorService worker=getField(a,"worker");
        for(int i=0;i<3;i++){
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(5,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            view.dispatchApplyWindowInsets(in);
            view.measure(View.MeasureSpec.makeMeasureSpec(f.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(f.height,View.MeasureSpec.EXACTLY));
            view.layout(0,0,f.width,f.height);
        }
    }
    private View quick()throws Exception{
        Dialog dialog=getField(a,"trafficQuick");assertNotNull(dialog);assertTrue(dialog.isShowing());
        View overlay=dialog.getWindow().getDecorView();layout(overlay);
        assertTrue(tag(overlay,"minimal:quick").getHeight()>0);
        return overlay;
    }
    private void capture(String name,View overlay)throws Exception{
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir==null||dir.isEmpty())return;
        Bitmap image=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(new File(dir,"minimal294-"+f.width+"-"+name+".png"))){
            Canvas canvas=new Canvas(image);root().draw(canvas);
            if(overlay!=null)overlay.draw(canvas);
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{image.recycle();}
    }
    @Before public void open()throws Exception{
        f.start("SM-F731B",748,720,624);a=f.activity;
        shadowOf(a.getSystemService(DisplayManager.class).getDisplay(1)).setFlags(
                Display.FLAG_PRESENTATION|Display.FLAG_SECURE|Display.FLAG_SUPPORTS_PROTECTED_BUFFERS);
        assertFalse(a.minimalPanelsActive());
        HomeCatalogController apps=getField(a,"catalog");
        setField(apps,"apps",f.apps);setField(apps,"catalogLoaded",true);setField(apps,"catalogLoading",false);
        AppleTvStyle.choose(a,AppleTvStyle.TELEVISION);
        new NavigationPreferences(a).replace(Arrays.asList("home","games","pcstream","library"),"home");
        callInstanceMethod(a,"render");layout(root());assertTrue(a.localMinimalShown());
        assertTrue(tag(root(),"nav:settings").performClick());
    }
    @After public void close(){
        if(a!=null){
            Dialog d=getField(a,"trafficQuick");if(d!=null)d.dismiss();
        }
        f.close();
    }
    @Test public void settingsFromQuickReturnsThroughEachLevelAndRestoresQuick()throws Exception{
        View overlay=quick();
        assertEquals(2,((ViewGroup)tag(overlay,"minimal:quick")).getChildCount());
        capture("quick",overlay);
        assertTrue(tag(overlay,"row:悦伴设置").performClick());layout(root());assertEquals("settings",page());
        assertTrue(tag(root(),"setting:group0").performClick());layout(root());capture("general",null);
        assertTrue(tag(root(),"setting:dock").performClick());layout(root());capture("dock-options",null);
        assertTrue(tag(root(),"setting:labels").performClick());
        assertFalse(a.getSharedPreferences("minimal_cover",0).getBoolean("labels",true));
        assertTrue(tag(root(),"setting:count").performClick());
        AlertDialog count=(AlertDialog)ShadowDialog.getLatestDialog();
        View choice=count.getWindow().getDecorView();layout(choice);tag(choice,"minimal:sheet");
        capture("choice",choice);
        ListView list=count.getListView();assertEquals(5,list.getCount());
        assertEquals(new TvDesktop(a).count()-4,list.getCheckedItemPosition());
        list.performItemClick(list.getChildAt(1),1,list.getItemIdAtPosition(1));
        assertEquals(5,new TvDesktop(a).count());assertFalse(count.isShowing());
        assertTrue(tag(root(),"button:‹ 返回").performClick());layout(root());tag(root(),"setting:dock");
        a.onBackPressed();layout(root());tag(root(),"setting:group0");
        a.onBackPressed();layout(root());assertEquals("home",page());
        assertTrue(tag(quick(),"minimal:close").performClick());layout(root());
        assertNull(getField(a,"trafficQuick"));
    }
    @Test public void longPressSwapAndBackReopenTheReorderedQuickPanel()throws Exception{
        assertTrue(tag(quick(),"row:网络").performLongClick());layout(root());
        assertEquals("controls",page());capture("quick-edit",null);
        assertTrue(tag(root(),"row:网络").performClick());
        assertTrue(tag(root(),"row:蓝牙").performClick());layout(root());
        assertEquals(TvDesktop.Action.BT,new TvDesktop(a).controls().get(0));
        a.onBackPressed();layout(root());assertEquals("home",page());
        View overlay=quick();assertTrue(tag(overlay,"row:蓝牙").getLeft()<tag(overlay,"row:网络").getLeft());
    }
    private void event(View handle,int action,int y){
        long now=SystemClock.uptimeMillis();
        MotionEvent e=MotionEvent.obtain(now,now,action,180,y,0);
        try{assertTrue(handle.dispatchTouchEvent(e));}finally{e.recycle();}
    }
    @Test public void dragTracksFingerCancelsAndCloses()throws Exception{
        View overlay=quick(),handle=tag(overlay,"minimal:handle"),card=tag(overlay,"minimal:sheet");
        Dialog panel=getField(a,"trafficQuick");
        event(handle,ACTION_DOWN,25);event(handle,ACTION_MOVE,115);
        assertEquals(90,card.getTranslationY(),.1f);
        event(handle,ACTION_CANCEL,115);assertEquals(0,card.getTranslationY(),.1f);assertTrue(panel.isShowing());
        event(handle,ACTION_DOWN,25);event(handle,ACTION_MOVE,225);event(handle,ACTION_UP,225);
        assertFalse(panel.isShowing());assertEquals("home",page());
    }
}
