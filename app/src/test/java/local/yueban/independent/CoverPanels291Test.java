package local.yueban.independent;
import android.app.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverPanels291Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    private int bottom,top,cut;
    @After public void close(){f.close();}
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void size(View v,int w,int h){
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
    }
    private FrameLayout base(){
        idle();
        FrameLayout root=getField(f.activity,"root");
        root.dispatchApplyWindowInsets(new WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,top,0,0))
            .setInsets(WindowInsets.Type.systemGestures(),Insets.of(60,0,60,bottom))
            .setInsets(WindowInsets.Type.displayCutout(),Insets.of(0,0,0,cut)).build());
        size(root,f.width,f.height);idle();size(root,f.width,f.height);
        return root;
    }
    private void start(String code,int w,int h,int limit,int bar,int low,int camera)throws Exception{
        f.start(code,w,h,limit);bottom=low;top=bar;cut=camera;
        f.safe=camera>0?h-Math.max(low,camera):Math.min(limit,h-low);
        HomeCatalogController catalog=getField(f.activity,"catalog");
        setField(catalog,"apps",f.apps);setField(catalog,"catalogLoaded",true);
        callInstanceMethod(f.activity,"render");
        f.home=base().findViewWithTag("material:container");
        assertNotNull(f.home.cover);
        assertEquals(f.safe,h-f.home.getPaddingBottom());
    }
    private Dialog dialog(){
        idle();
        Dialog d=ShadowDialog.getLatestDialog();
        assertTrue("visible panel",d!=null && d.isShowing());
        WindowManager.LayoutParams lp=d.getWindow().getAttributes();
        String msg="window "+lp.width+"x"+lp.height+" at "+lp.x+","+lp.y+" safe="+f.safe;
        assertTrue(msg,lp.width>=f.width-f.min/2 && lp.width+lp.x<=f.width);
        assertTrue(msg,lp.y>=top && lp.height>=f.min && lp.y+lp.height<=f.safe);
        View decor=d.getWindow().getDecorView();
        size(decor,lp.width,lp.height);idle();size(decor,lp.width,lp.height);
        return d;
    }
    private View root(Dialog d){return d.getWindow().getDecorView();}
    private View tag(View base,String id){
        View view=base.findViewWithTag(id);
        assertNotNull(id,view);return view;
    }
    private void target(View v){
        assertNotNull(v);
        String id=String.valueOf(v.getTag());
        assertTrue(id+" "+v.getWidth()+"x"+v.getHeight(),v.getWidth()>=f.min && v.getHeight()>=f.min);
        Rect visible=new Rect();assertTrue(id,v.getLocalVisibleRect(visible));
        assertEquals(id,v.getHeight(),visible.height());assertEquals(id,v.getWidth(),visible.width());
        if(v instanceof TextView)assertTrue(id,((TextView)v).getTextSize()>=f.min*.24f);
    }
    private void tap(View root,View target){
        target(target);
        Rect bounds=new Rect(0,0,target.getWidth(),target.getHeight());
        ((ViewGroup)root).offsetDescendantRectToMyCoords(target,bounds);
        float x=bounds.left+bounds.width()*.57f,y=bounds.top+bounds.height()*.56f;
        long now=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(now,now+65*action,action,x,y,0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{assertTrue("tap "+target.getClass().getSimpleName()+" "+target.getTag()+" "+x+","+y+" action="+action+" enabled="+target.isEnabled()+" parent="+target.getParent().getClass().getSimpleName(),root.dispatchTouchEvent(e));}finally{e.recycle();}
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(action==0?65:140));
        }
        idle();
    }
    private void shot(String name,View v)throws Exception{
        String dir=System.getenv("YUEBAN_C4_CAPTURES");if(dir==null)return;
        Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try(FileOutputStream out=new FileOutputStream(new File(dir,"panel291-"+name+".png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{b.recycle();}
    }
    private Dialog quick(){
        View base=base();tap(base,tag(base,"material:quick"));
        Dialog d=dialog();
        assertSame(d,getField(f.activity,"materialQuick"));
        return d;
    }
    private void check(String name)throws Exception{
        Dialog q=quick();View content=root(q);
        View close=tag(content,"material:quick:关闭");
        target(close);
        ViewGroup keys=(ViewGroup)tag(content,"material:quick-panel");
        assertTrue(keys.getChildCount()>=13);
        for(int i=0;i<keys.getChildCount();i++){
            TextView v=(TextView)keys.getChildAt(i);
            assertTrue(v.getWidth()>=f.min && v.getHeight()>=f.min);
            assertTrue(v.getTextSize()>=f.min*.25f);
        }
        target(tag(content,"material:quick:首页外观"));
        shot(name+"-quick",content);
        ScrollView scroll=(ScrollView)tag(content,"material:quick-scroll");
        scroll.scrollTo(0,keys.getHeight());idle();target(close);
        View about=tag(content,"material:quick:关于悦伴");
        target(about);shot(name+"-bottom",content);
        tap(content,about);
        AlertDialog info=(AlertDialog)dialog();
        for(int key:new int[]{-1,-2,-3})target(info.getButton(key));
        shot(name+"-about",root(info));
        tap(root(info),info.getButton(-1));assertFalse(info.isShowing());
        callInstanceMethod(f.activity,"materialTheme");
        AlertDialog theme=(AlertDialog)dialog();
        ListView list=theme.getListView();
        shot(name+"-theme",root(theme));target(list.getChildAt(0));
        assertEquals(2,list.getCheckedItemPosition());
        if("flip5".equals(name)){
            assertEquals(4,list.getChildCount());
            target(list.getChildAt(3));
        }
        for(int i=0;i<list.getChildCount();i++){
            CheckedTextView row=(CheckedTextView)list.getChildAt(i);
            assertEquals(i+list.getFirstVisiblePosition()==2,row.isChecked());
        }
        target(theme.getButton(-2));
        tap(root(theme),theme.getButton(-2));
        assertFalse(theme.isShowing());
        q=quick();tap(root(q),tag(root(q),"material:quick:关闭"));assertFalse(q.isShowing());
    }
    @Test public void flip5()throws Exception{
        start("SM-F731B",748,720,654,0,96,0);check("flip5");
    }
    @Test @Config(qualifiers="zh-rCN-w360dp-h374dp-port-xhdpi")
    public void flip6()throws Exception{
        start("SM-F741B",720,748,654,12,96,0);check("flip6");
    }
    @Test @Config(qualifiers="zh-rCN-w474dp-h524dp-port-xhdpi")
    public void flip7()throws Exception{
        start("SM-F766B",948,1048,754,14,72,218);check("flip7");
    }
    @Test @Config(qualifiers="zh-rCN-w524dp-h474dp-land-xhdpi")
    public void flip8()throws Exception{
        start("SM-F776B",1048,948,682,10,80,204);check("flip8");
    }
    @Test @Config(qualifiers="zh-rCN-w330dp-h400dp-port-xhdpi")
    public void narrow()throws Exception{
        start("SM-F731N",660,800,699,10,106,0);check("narrow");
    }
    @Test @Config(qualifiers="zh-rCN-w432dp-h348dp-land-xhdpi")
    public void shortScreen()throws Exception{
        start("SM-F741N",864,696,632,16,126,0);check("short");
    }
    @Test public void nestedMediaPanel()throws Exception{
        start("SM-F731B",748,720,654,0,96,0);
        Dialog q=quick();View pane=root(q);
        View volume=tag(pane,"material:quick:媒体音量");
        volume.requestRectangleOnScreen(new Rect(0,0,volume.getWidth(),volume.getHeight()),true);
        tap(pane,volume);
        Dialog audio=dialog();
        target(tag(root(audio),"cover:volume"));
        shot("flip5-volume",root(audio));
        tap(root(audio),tag(root(audio),"cover:volume-close"));
        assertFalse(audio.isShowing());assertTrue(q.isShowing());
        tap(root(q),tag(root(q),"material:quick:关闭"));
    }
    @Test public void wallpaperAndReturn()throws Exception{
        start("SM-F731B",748,720,654,0,96,0);
        Dialog q=quick();View content=root(q);
        View button=tag(content,"material:quick:壁纸与屏保");
        button.requestRectangleOnScreen(new Rect(0,0,button.getWidth(),button.getHeight()),true);
        tap(content,button);
        AlertDialog panel=(AlertDialog)dialog();
        target(panel.getButton(-2));
        ListView list=panel.getListView();
        shot("flip5-wallpaper",root(panel));
        tap(root(panel),list.getChildAt(1));assertFalse(panel.isShowing());
        View v=base();
        target(tag(v,"button:‹ 返回"));
        ScrollView rows=(ScrollView)tag(v,"cover:detail-scroll");
        shot("flip5-background",v);
        rows.scrollTo(0,rows.getChildAt(0).getHeight());idle();
        assertTrue(rows.getScrollY()>0);target(tag(v,"button:‹ 返回"));
        tap(v,tag(v,"button:‹ 返回"));assertNotNull(base().findViewWithTag("material:container"));
    }
    @Test @Config(qualifiers="zh-rCN-w330dp-h400dp-port-xhdpi")
    public void largerLabels()throws Exception{
        start("SM-F731N",660,800,699,10,106,0);
        android.content.res.Configuration config=f.activity.getResources().getConfiguration();
        float old=config.fontScale;
        try{
            config.fontScale=1.6f;
            Dialog q=quick();View content=root(q);
            ViewGroup keys=(ViewGroup)tag(content,"material:quick-panel");
            assertEquals(keys.getWidth(),keys.getChildAt(0).getWidth());
            for(int i=0;i<keys.getChildCount();i++){
                TextView tile=(TextView)keys.getChildAt(i);
                assertTrue(tile.getHeight()>=f.min && tile.getTextSize()>=44);
                assertTrue(tile.getLayout().getHeight()<=tile.getHeight());
            }
            shot("narrow-largetext",content);
            tap(content,tag(content,"material:quick:关闭"));assertFalse(q.isShowing());
        }finally{config.fontScale=old;}
    }
    @Test public void installCode()throws Exception{
        start("SM-F731B",748,720,654,0,96,0);
        new InstallCodeDialog(f.activity,tag(base(),"material:quick")).show();
        AlertDialog code=(AlertDialog)dialog();View content=root(code);
        target(code.getButton(-2));
        target(tag(content,"code:confirm"));target(tag(content,"code:erase"));
        shot("flip5-code",content);
        tap(content,tag(content,"code:1"));
        assertTrue(((TextView)tag(content,"code:value")).getText().toString().contains("1"));
        tap(content,code.getButton(-2));assertFalse(code.isShowing());
    }
    @Test public void applicationsAndBack()throws Exception{
        start("SM-F731B",748,720,654,0,96,0);
        callInstanceMethod(f.activity,"editDrawerApps");
        AlertDialog choice=(AlertDialog)dialog();
        ListView list=choice.getListView();
        boolean checked=list.isItemChecked(0);
        shot("flip5-filter",root(choice));
        tap(root(choice),list.getChildAt(0));assertNotEquals(checked,list.isItemChecked(0));
        target(choice.getButton(-3));tap(root(choice),choice.getButton(-2));
        String id=f.apps.get(0).id();
        callInstanceMethod(f.activity,"go",ClassParameter.from(String.class,"edit:"+id));
        View v=base();View rows=tag(v,"cover:detail-scroll");
        assertTrue(rows.getWidth()>f.width-60);
        target(tag(v,"button:‹ 返回"));
        shot("flip5-edit",v);
        f.activity.onBackPressed();base();
        callInstanceMethod(f.activity,"go",ClassParameter.from(String.class,"choose:add"));
        v=base();target(tag(v,"picker:back"));target(tag(v,"picker:search"));
        target(tag(v,"picker:previous"));target(tag(v,"picker:next"));
        shot("flip5-picker",v);
        tap(v,tag(v,"picker:next"));v=base();
        assertTrue(tag(v,"picker:previous").isEnabled());
        tap(v,tag(v,"picker:previous"));v=base();
        tap(v,tag(v,"picker:search"));AlertDialog search=(AlertDialog)dialog();
        target(search.getButton(-1));target(search.getButton(-2));
        shot("flip5-search",root(search));
        tap(root(search),search.getButton(-2));assertFalse(search.isShowing());
        f.activity.onBackPressed();assertNotNull(base().findViewWithTag("material:container"));
    }
}

