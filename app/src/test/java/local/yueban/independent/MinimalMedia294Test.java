package local.yueban.independent;

import android.app.Dialog;
import android.content.*;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows={PanelInventory298.class,Stream196Test.Arm.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class MinimalMedia294Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    private HomeActivity activity;
    private ViewGroup root;
    private static final String CARD="game:card:app:sample.media.";
    @After public void close(){f.close();}

    private void start(int width,int height,int bottom)throws Exception{
        f.start("SM-F731B",width,height,height-bottom);
        activity=f.activity;
        shadowOf(activity.getSystemService(DisplayManager.class).getDisplay(1)).setFlags(
                Display.FLAG_PRESENTATION|Display.FLAG_SECURE|Display.FLAG_SUPPORTS_PROTECTED_BUFFERS);
        AppleTvStyle.choose(activity,AppleTvStyle.TELEVISION);
        new NavigationPreferences(activity).replace(Arrays.asList("home","games","pcstream","library"),"home");
        HomeStore store=new HomeStore(activity);
        f.apps.clear();
        String[] labels={"桌面冰球","星际飞行","果园历险记","节奏派对","山地越野","球场故事"};
        for(int i=0;i<labels.length;i++){
            String pkg="sample.media."+i;
            AppCatalog.Entry app=new AppCatalog.Entry(new ComponentName(pkg,pkg+".Main"),labels[i],
                    activity.getDrawable(android.R.drawable.ic_media_play),null);
            f.apps.add(app);store.game(app.id());
        }
        HomeCatalogController catalog=getField(activity,"catalog");
        setField(catalog,"apps",f.apps);setField(catalog,"catalogLoaded",true);setField(catalog,"catalogLoading",false);
        callInstanceMethod(activity,"render");
        settle();
        assertTrue(activity.localMinimalShown());
    }
    private void settle()throws Exception{
        ExecutorService worker=getField(activity,"worker");
        WindowInsets insets=new WindowInsets.Builder().setInsets(WindowInsets.Type.navigationBars(),
                Insets.of(0,0,0,f.height-f.safe)).build();
        for(int n=0;n<3;n++){
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(5,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            root=getField(activity,"root");
            root.dispatchApplyWindowInsets(insets);
            root.measure(View.MeasureSpec.makeMeasureSpec(f.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(f.height,View.MeasureSpec.EXACTLY));
            root.layout(0,0,f.width,f.height);
        }
    }
    private View tag(String name){
        View v=root.findViewWithTag(name);
        assertNotNull(name,v);
        return v;
    }
    private void capture(String page)throws Exception{
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir==null || dir.isEmpty())return;
        Bitmap image=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
        try(FileOutputStream output=new FileOutputStream(new File(dir,"minimal294-"+f.width+"-"+page+".png"))){
            root.draw(new Canvas(image));
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,output));
        }finally{image.recycle();}
    }
    private void gamePage()throws Exception{
        assertTrue(tag("nav:games").performClick());settle();
        assertTrue(tag("game:shelf") instanceof MinimalGames);
        capture("games");
        View start=tag("game:play"),favorite=tag("game:favorite");
        assertEquals(favorite.getTop(),start.getTop());
        assertTrue(start.getBottom()<=((View)start.getParent()).getHeight());
        for(String id:new String[]{"game:search","game:configuration","game:play","game:favorite",CARD+0}){
            View v=tag(id);
            Rect rect=new Rect(0,0,v.getWidth(),v.getHeight());
            root.offsetDescendantRectToMyCoords(v,rect);
            assertTrue(id+" "+rect,rect.width()>=88 && rect.height()>=88 && rect.bottom<=f.safe && rect.top>=0);
            assertTrue(v.isClickable());assertFalse(v.isFocusableInTouchMode());
        }
    }
    @Test public void detailFavoritesAndLongPress()throws Exception{
        start(748,720,96);
        gamePage();
        assertTrue(tag(CARD+1).performClick());
        Dialog dialog=ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        View back=dialog.getWindow().getDecorView().findViewWithTag("game:panel:back");
        assertTrue(back.performClick());
        assertFalse(dialog.isShowing());
        assertTrue(tag("game:favorite").performClick());
        assertTrue(activity.getSharedPreferences("material_game_favorites",0).getBoolean("sample.media.1",false));
        assertTrue(tag("game:category:favorites").performClick());settle();
        assertNull(root.findViewWithTag(CARD+0));
        assertTrue(tag(CARD+1).performLongClick());
        Dialog menu=ShadowDialog.getLatestDialog();
        assertTrue(menu.isShowing());menu.dismiss();
        assertTrue(tag("game:favorite").performClick());settle();
        assertNull(root.findViewWithTag(CARD+1));
        assertTrue(tag("game:reset").performClick());settle();
        assertTrue(tag(CARD+0).requestFocusFromTouch());
        assertTrue(activity.gameSection().posterMove(tag(CARD+0),KeyEvent.KEYCODE_DPAD_DOWN));
        assertTrue(tag(CARD+1).hasFocus());
    }
    @Test public void shortCover()throws Exception{
        start(712,492,80);
        gamePage();
        assertTrue(tag("nav:pcstream").performClick());settle();
        capture("stream");
        assertTrue(tag("pcstream:stream-settings").isClickable());
    }
    @Test public void previewIsPassiveAndHostIsRealAction()throws Exception{
        start(748,720,96);
        StreamPane preview=(StreamPane)StreamPane.preview(activity);
        preview.onVisibilityAggregated(true);
        assertNull(getField(preview,"connection"));
        assertFalse(preview.rows.get(0).get(0).isClickable());
        assertFalse(MinimalGames.preview(activity).isClickable());
        assertTrue(tag("nav:pcstream").performClick());settle();
        capture("stream");
        StreamPane pane=(StreamPane)tag("pcstream:page");
        View retry=tag("pcstream:stream-retry");
        assertTrue(retry.getWidth()>=88 && retry.getWidth()<pane.getWidth()/2);
        assertFalse(pane.getChildAt(0).isVerticalScrollBarEnabled());
        ComputerDetails pc=new ComputerDetails();
        pc.name="客厅电脑";pc.uuid="demo-host";pc.state=ComputerDetails.State.ONLINE;pc.pairState=PairState.NOT_PAIRED;
        pane.update(pc);settle();
        capture("stream-host");
        View card=tag("pcstream:stream-pc-demo-host");
        assertEquals("开始配对",((TextView)tag("pcstream:stream-open")).getText().toString());
        assertFalse(card.isFocusableInTouchMode());
        assertTrue(card.performLongClick());
        Intent launched=shadowOf(activity).getNextStartedActivity();
        assertEquals("demo-host",launched.getStringExtra("material_host"));
        assertTrue(launched.getBooleanExtra("material_manage",false));
    }
}
