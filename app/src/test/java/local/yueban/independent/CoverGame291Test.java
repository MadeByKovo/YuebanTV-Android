package local.yueban.independent;

import android.app.Dialog;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverGame291Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    @After public void close(){f.close();}

    private View panel(String tag,String capture)throws Exception{
        shadowOf(Looper.getMainLooper()).idle();
        Dialog d=ShadowDialog.getLatestDialog();
        assertNotNull(d);assertTrue(d.isShowing());
        View decor=d.getWindow().getDecorView();
        WindowManager.LayoutParams p=d.getWindow().getAttributes();
        assertTrue(p.width>=f.width-f.min/2 && p.width+p.x<=f.width);
        assertTrue(p.y>=0 && p.height>f.min && p.y+p.height<=f.safe);
        decor.measure(View.MeasureSpec.makeMeasureSpec(p.width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(p.height,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,p.width,p.height);
        TextView heading=decor.findViewWithTag("game:panel:title");
        assertTrue(heading.getTextSize()>=f.min*.30f);
        assertAction(decor.findViewWithTag("game:panel:back"));
        View target=decor.findViewWithTag(tag);
        assertNotNull(tag,target);
        String folder=System.getenv("YUEBAN_C4_CAPTURES");
        if(folder!=null && capture!=null){
            Bitmap b=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(b);f.home.draw(c);
            c.drawColor(Color.argb(Math.round(p.dimAmount*255),0,0,0));
            c.translate(p.x,p.y);decor.draw(c);
            try(FileOutputStream out=new FileOutputStream(new File(folder,"game291-"+capture+".png"))){
                assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
            }finally{b.recycle();}
        }
        return target;
    }
    private void assertAction(View v){
        assertNotNull(v);assertTrue(v.isClickable());
        assertTrue(v.getWidth()>=f.min && v.getHeight()>=f.min);
        if(v instanceof TextView)assertTrue(((TextView)v).getTextSize()>=f.min*.25f);
    }
    private void closePanel(){
        Dialog d=ShadowDialog.getLatestDialog();
        assertTrue(d.getWindow().getDecorView().findViewWithTag("game:panel:back").performClick());
        f.lay();assertFalse(d.isShowing());assertEquals("games",f.home.position.section);
    }
    private void check(String name,int bottom)throws Exception{
        f.create(true,2);
        f.home.setTag("material:container");
        f.home.cover.updateInsets(new WindowInsets.Builder().setInsets(
                WindowInsets.Type.systemGestures(),Insets.of(60,0,60,bottom)).build());
        f.safe=Math.min(f.safe,f.height-bottom);
        f.lay();f.open("games");
        f.tap("game:configuration");
        ScrollView list=(ScrollView)panel("game:panel:scroll",name+"-manage");
        LinearLayout content=(LinearLayout)list.getChildAt(0);
        assertTrue(content.getChildCount()>4);
        for(int i=0;i<content.getChildCount();i++)assertAction(content.getChildAt(i));
        list.scrollTo(0,content.getHeight());
        assertTrue(list.getScrollY()>0);
        View last=content.getChildAt(content.getChildCount()-1);
        assertTrue(last.getBottom()-list.getScrollY()<=list.getHeight());
        closePanel();
        f.tap("game:category:all");
        assertAction(panel("game:category:all",name+"-category"));
        closePanel();
        f.tap("game:search");
        assertAction(panel("game:collection:submit",name+"-search"));
        assertAction(panel("game:collection:query",null));
        closePanel();
        assertTrue(f.tag("game:card:app:sample.eden").performLongClick());
        ScrollView actions=(ScrollView)panel("game:panel:scroll",name+"-actions");
        assertAction(((ViewGroup)actions.getChildAt(0)).getChildAt(0));
        closePanel();
        GameCenterUi ui=new GameCenterUi(f.activity);
        boolean[] opened={false};
        GameCenterUi.Search search=ui.new Search("","游戏或模拟器名称",q->{},q->List.of(
                new GameCenterUi.Entry("示例游戏","本机游戏",null,()->opened[0]=true,null)));
        search.textResults();search.open();search.query.setText("示例");
        GridView grid=(GridView)panel("game:collection:grid",name+"-results");
        assertEquals(1,grid.getNumColumns());
        View item=grid.getChildAt(0);assertNotNull(item);assertTrue(item.getHeight()>=f.min);
        assertTrue(item.getWidth()>=f.width-f.min*2);
        assertTrue(grid.performItemClick(item,0,0));assertTrue(opened[0]);assertFalse(search.panel.isShowing());
    }
    @Test public void foldedSmall()throws Exception{
        f.start("SM-F731B",748,720,654);check("flip5",96);
    }
    @Test @Config(qualifiers="zh-rCN-w474dp-h524dp-port-xhdpi")
    public void foldedLarge()throws Exception{
        f.start("SM-F766B",948,1048,754);check("flip7",96);
    }
}
