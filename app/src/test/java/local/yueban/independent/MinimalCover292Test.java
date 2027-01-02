package local.yueban.independent;

import android.content.ComponentName;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import java.io.File;
import java.io.FileOutputStream;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDisplayManager;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

/** Render the real minimal desktop through HomeActivity and its original navigation.
 * Only device state, installed apps, local forecast and insets are fixtures. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class MinimalCover292Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    private final List<String> pins=new ArrayList<>();
    private int status, bottom, edge;
    private String profile;

    @After public void close(){ f.close(); }

    private Drawable icon(int i){
        int[] ink={0xff1bb95d,0xff3378f3,0xff363e57,0xffea566f,0xfff5942d,0xff586780,
                0xff5c5ce6,0xff17ab9d,0xffef6d49,0xff5b99d4,0xff7f5fce,0xff298bb8};
        int[] stock={android.R.drawable.ic_menu_call,android.R.drawable.ic_dialog_email,
                android.R.drawable.ic_menu_camera,android.R.drawable.ic_menu_gallery,
                android.R.drawable.ic_media_play};
        String[] symbols={"settings","games","network","appearance","pcstream","audio","storage",
                "system","remote","quick","classic","bluetooth","qr"};
        Bitmap image=Bitmap.createBitmap(144,144,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        int color=ink[i%ink.length];
        paint.setColor(color);
        canvas.drawRoundRect(1,1,143,143,40,40,paint);
        paint.setShader(new LinearGradient(0,0,0,144,0x32ffffff,0x14000000,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(1,1,143,143,40,40,paint);
        Drawable symbol;
        if(i<stock.length){
            symbol=f.activity.getDrawable(stock[i]).mutate();
            symbol.setTint(Color.WHITE);
        }else symbol=new MaterialSymbol(symbols[i-stock.length],Color.WHITE,color,color,false);
        symbol.setBounds(20,20,124,124);
        symbol.draw(canvas);
        return new BitmapDrawable(f.activity.getResources(),image);
    }

    private void prepare(String model,String name,int w,int h,int top,int base,int side)throws Exception{
        profile=name;status=top;bottom=base;edge=side;
        f.start(model,w,h,h-base);
        HomeActivity a=f.activity;
        shadowOf(a.getSystemService(DisplayManager.class).getDisplay(1)).setFlags(
                Display.FLAG_PRESENTATION|Display.FLAG_SECURE|Display.FLAG_SUPPORTS_PROTECTED_BUFFERS);
        assertTrue(AppleTvStyle.classic(a));
        assertFalse(MinimalCover.active(a));
        SystemClock.setCurrentTimeMillis(new GregorianCalendar(2026,Calendar.DECEMBER,29,Calendar.getInstance().get(Calendar.HOUR_OF_DAY),37).getTimeInMillis());
        a.getSharedPreferences("overview_info",0).edit().putBoolean("weather",true)
                .putString("city","石家庄市").putString("coords","38.04,114.51")
                .putString("forecast","☀ 晴  石家庄市 -6°C · 最高 6° / 最低 -6°")
                .putLong("fetched",System.currentTimeMillis()).commit();
        AppleTvStyle.choose(a,AppleTvStyle.TELEVISION);
        if(!"short".equals(name))new TvDesktop(a).shape(2);
        new NavigationPreferences(a).replace(Arrays.asList("home","library","pcstream"),"home");
        String[] labels={"电话","邮件","相机","相册","视频","设置","游戏","网络","画板","显示器","音乐","文件",
                "系统","遥控器","控制中心","街机","蓝牙","扫一扫"};
        if("names".equals(name))labels[0]="手机浏览器";
        f.apps.clear();
        for(int i=0;i<labels.length;i++){
            String pkg="sample.minimal.app"+i;
            AppCatalog.Entry app=new AppCatalog.Entry(new ComponentName(pkg,pkg+".Main"),labels[i],icon(i),null);
            f.apps.add(app);
            if(i<6)pins.add(app.id());
        }
        HomeCatalogController catalog=getField(a,"catalog");
        setField(catalog,"apps",f.apps);
        setField(catalog,"catalogLoaded",true);
        setField(catalog,"catalogLoading",false);
        new HomeStore(a).pins(pins);
        callInstanceMethod(a,"render");
        assertTrue(MinimalCover.active(a));
        settle();
    }

    private ViewGroup root(){return getField(f.activity,"root");}

    private void settle()throws Exception{
        ExecutorService worker=getField(f.activity,"worker");
        WindowInsets safe=new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,status,0,0))
                .setInsets(WindowInsets.Type.systemGestures(),Insets.of(edge,0,edge,Math.min(32,bottom)))
                .setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,bottom))
                .build();
        for(int n=0;n<3;n++){
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(5,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            ViewGroup root=root();
            root.dispatchApplyWindowInsets(safe);
            root.measure(View.MeasureSpec.makeMeasureSpec(f.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(f.height,View.MeasureSpec.EXACTLY));
            root.layout(0,0,f.width,f.height);
        }
    }

    private View tag(String name){
        View v=root().findViewWithTag(name);
        assertNotNull(name,v);
        return v;
    }

    private void target(String name){
        View v=tag(name);
        Rect r=new Rect(0,0,v.getWidth(),v.getHeight());
        root().offsetDescendantRectToMyCoords(v,r);
        assertTrue(name+" "+r,v.isEnabled() && v.isClickable() && v.isShown() && !r.isEmpty());
        assertTrue(profile+" "+name+" "+r,r.top>=status && r.bottom<=f.height-bottom
                && r.left>=0 && r.right<=f.width);
    }

    private int count(View view,String prefix){
        int matches=String.valueOf(view.getTag()).startsWith(prefix)?1:0;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)matches+=count(group.getChildAt(i),prefix);
        }
        return matches;
    }

    private void shot(String page)throws Exception{
        assertEquals(page,(String)getField(f.activity,"page"));
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir!=null && !dir.isEmpty()){
            File out=new File(dir,"minimal292-"+profile+"-"+page+".png");
            Bitmap bitmap=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
            try(FileOutputStream stream=new FileOutputStream(out)){
                root().draw(new Canvas(bitmap));
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));
            }finally{bitmap.recycle();}
        }
        for(String id:new String[]{"home","library","pcstream","settings"})target("nav:"+id);
    }

    private void browse()throws Exception{
        shot("home");
        assertEquals(6,count(tag("home:shortcuts"),"apps:pin:"));
        for(String pin:pins){
            String key="apps:pin:"+pin;
            target(key);
            ViewGroup tile=(ViewGroup)tag(key);
            android.widget.TextView caption=(android.widget.TextView)tile.getChildAt(1);
            assertTrue(key,caption.isShown() && caption.getLayout().getEllipsisCount(0)==0);
            assertTrue(key+" "+tile.getWidth()+"x"+tile.getHeight(),tile.getWidth()>=96 && tile.getHeight()>=96);
            assertTrue(tile.isLongClickable());
        }
        assertTrue(tag("nav:library").performClick());
        settle();
        shot("library");
        assertEquals(18,count(root(),"library:all:"));
        MinimalGrid grid=(MinimalGrid)tag("browse:viewport");
        // 294 keeps the four-column grid and includes the common shelf in its scroll range.
        assertSame(tag("minimal:shelf"),grid.grid.getChildAt(0));
        assertEquals(4,((ViewGroup)grid.grid.getChildAt(1)).getChildCount());
        assertEquals(3,count(tag("minimal:shelf"),"apps:pin:"));
        target("apps:open");
        if("731B".equals(profile)){
            assertTrue(grid.grid.getChildAt(2).getBottom()<=grid.getHeight());
            assertTrue(grid.grid.getChildAt(3).getTop()>=grid.getHeight()-2);
        }
        assertTrue(tag("nav:pcstream").performClick());
        settle();
        shot("pcstream");
        assertTrue(tag("nav:home").performClick());
        settle();
        assertNotNull(tag("home:shortcuts"));
        assertEquals(pins,new HomeStore(f.activity).pins());
    }

    private void drag(int x,int y,int dx,int dy,int duration)throws Exception{
        long t=SystemClock.uptimeMillis();
        for(int i=0;i<=8;i++){
            MotionEvent e=MotionEvent.obtain(t,t+i*duration/8,i==0?MotionEvent.ACTION_DOWN:i==8?
                    MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,x+i*dx/8,y+i*dy/8,0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{f.activity.dispatchTouchEvent(e);}finally{e.recycle();}
        }
        settle();
    }
    @Test public void touchDirectionAndDrawer()throws Exception{
        prepare("SM-F731B","touch",748,720,0,96,60);
        drag(550,300,-250,15,220);
        assertEquals("library",getField(f.activity,"page"));
        drag(360,510,10,-195,215);
        assertEquals("library",getField(f.activity,"page"));
        MinimalGrid scroll=(MinimalGrid)tag("browse:viewport");
        assertTrue(scroll.getScrollY()>0);
        drag(380,380,270,4,600);
        assertEquals("library",getField(f.activity,"page"));
        drag(23,300,230,2,180);
        assertEquals("library",getField(f.activity,"page"));
        tag("apps:open").performClick();settle();
        target("apps:close");target("apps:customize");target("apps:all:"+pins.get(0));
        drag(590,300,-280,6,215);
        assertEquals("library",getField(f.activity,"page"));
        assertTrue((boolean)getField(f.activity,"appsExpanded"));
        tag("apps:close").performClick();settle();
        assertFalse((boolean)getField(f.activity,"appsExpanded"));
        drag(380,380,270,4,210);
        assertEquals("home",getField(f.activity,"page"));
        assertTrue(tag("nav:settings").getContentDescription().toString().contains("快捷控制"));
    }
    @Test public void captionRestoresWithSpace()throws Exception{
        prepare("SM-F741B","names",748,720,0,96,48);
        ViewGroup tile=(ViewGroup)tag("apps:pin:"+pins.get(0));
        android.widget.TextView caption=(android.widget.TextView)tile.getChildAt(1);
        assertEquals("手机浏览器",caption.getText().toString());
        assertFalse(caption.isShown());
        assertTrue(tile.isClickable() && tile.isLongClickable());
        assertTrue(((ViewGroup)tag("apps:pin:"+pins.get(1))).getChildAt(1).isShown());
        // Keep the same live views, remeasure as usable width increases then returns.
        int w=f.width;
        f.width=1100;
        settle();
        assertSame(tile,tag("apps:pin:"+pins.get(0)));
        assertTrue("label="+caption.getText()+" px="+caption.getTextSize()+" in "+tile.getWidth(),caption.isShown());
        assertEquals(0,caption.getLayout().getEllipsisCount(0));
        f.width=w;
        settle();
        assertFalse(caption.isShown());
        AppleTvStyle.choose(f.activity,AppleTvStyle.CLASSIC);
        callInstanceMethod(f.activity,"render");settle();
        assertFalse(MinimalCover.active(f.activity));
        assertFalse(getField(f.activity,"body") instanceof MinimalCover);
        assertNotNull(tag("material:container"));
    }
    private void sample294()throws Exception{
        prepare("SM-F731B","294",748,720,0,96,20);
        HomeActivity a=f.activity;
        new NavigationPreferences(a).replace(Arrays.asList("home","games","pcstream","library"),"home");
        new TvDesktop(a).shape(0);
        a.getSharedPreferences("overview_info",0).edit().putBoolean("weather",false).apply();
        callInstanceMethod(a,"render");settle();
    }

    private void capture294(String name)throws Exception{
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir==null || dir.isEmpty())return;
        Bitmap bitmap=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(new File(dir,"minimal294-"+name+".png"))){
            root().draw(new Canvas(bitmap));
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }

    @Test public void horizontalDockMoveCancelThenSave294()throws Exception{
        sample294();
        TvDesktop desktop=new TvDesktop(f.activity);
        String key="apps:pin:"+pins.get(0);
        capture294("home");
        target("nav:games");
        View face=((ViewGroup)tag(key)).getChildAt(0);
        assertEquals(face.getWidth()*9f/16f,face.getHeight(),1);
        for(boolean save:new boolean[]{false,true}){
            assertTrue(tag(key).performLongClick());settle();
            capture294("edit");
            target("row:调整首页位置");
            assertTrue(tag("row:调整首页位置").performClick());settle();
            int initial=tag(key).getLeft();
            target("minimal:move:right");target("minimal:move:save");
            assertTrue(tag("minimal:move:right").performClick());settle();
            assertTrue(tag(key).getLeft()>initial);
            assertFalse(desktop.locked());
            capture294("move");
            if(save)tag("minimal:move:save").performClick();else f.activity.onBackPressed();
            settle();
            assertEquals(save,desktop.locked());
        }
        assertEquals(pins.get(0),desktop.slots().get(1));
        assertEquals(pins,new HomeStore(f.activity).pins());
    }

    @Test public void appShelfScrollSearchAndReturn294()throws Exception{
        sample294();
        tag("nav:library").performClick();settle();
        capture294("library");
        MinimalGrid library=(MinimalGrid)tag("browse:viewport");
        library.scrollTo(0,180);settle();
        int y=library.getScrollY();assertTrue(y>0);
        assertTrue(tag("library:all:"+pins.get(1)).performLongClick());settle();
        f.activity.onBackPressed();settle();
        library=(MinimalGrid)tag("browse:viewport");
        assertEquals(y,library.getScrollY());
        library.scrollTo(0,0);settle();
        tag("apps:open").performClick();settle();
        capture294("drawer");
        android.widget.EditText query=(android.widget.EditText)tag("minimal:search");
        query.setText("相机");settle();
        assertEquals(1,count(root(),"apps:all:"));
        target("apps:all:"+pins.get(2));
        query.setText("无匹配结果");settle();
        assertEquals(0,count(root(),"apps:all:"));
        query.setText("");settle();
        assertEquals(18,count(root(),"apps:all:"));
        tag("apps:close").performClick();settle();
        tag("nav:settings").performClick();settle();
        capture294("settings");
        assertEquals("settings",getField(f.activity,"page"));
        target("button:‹ 返回");
        tag("button:‹ 返回").performClick();settle();
        assertEquals("library",getField(f.activity,"page"));
    }

    @Test public void folded731B()throws Exception{
        prepare("SM-F731B","731B",748,720,0,96,0);
        browse();
    }

    @Test public void shortWindow()throws Exception{
        prepare("SM-F731B","short",822,566,12,44,14);
        browse();
    }

    @Test @Config(qualifiers="zh-rCN-w391dp-h442dp-port-xhdpi")
    public void tallWindow()throws Exception{
        prepare("SM-F766B","tall",782,884,24,68,16);
        browse();
    }

    @Test public void innerAndWiredRoutesRemainOutsideTheMinimalCover()throws Exception{
        prepare("SM-F731B","route",748,720,0,96,0);
        HomeActivity a=f.activity;
        DisplayManager dm=a.getSystemService(DisplayManager.class);
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_ON);
        assertFalse(MinimalCover.active(a));
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_OFF);
        assertTrue(MinimalCover.active(a));
        int hdmi=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        try{
            Display output=dm.getDisplay(hdmi);
            shadowOf(output).setName("HDMI");
            shadowOf(output).setFlags(Display.FLAG_PRESENTATION);
            for(int state:new int[]{Display.STATE_ON,Display.STATE_OFF}){
                shadowOf(output).setState(state);
                assertTrue(CoverExtension.wired(a));
                assertFalse(MinimalCover.active(a));
            }
        }finally{ShadowDisplayManager.removeDisplay(hdmi);}
        assertTrue(MinimalCover.active(a));
        android.content.Context base=a.getBaseContext();
        try{
            setField(a,"mBase",base.createDisplayContext(dm.getDisplay(0)));
            assertEquals(0,ScreenRoute.target(a));
            assertFalse(MinimalCover.active(a));
        }finally{setField(a,"mBase",base);}
    }
}
