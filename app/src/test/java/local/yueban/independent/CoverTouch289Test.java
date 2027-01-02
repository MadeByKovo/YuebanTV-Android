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
public class CoverTouch289Test {
    private ActivityController<HomeActivity> controller;
    HomeActivity activity;
    private DisplayManager manager;
    MaterialHome home;
    final List<AppCatalog.Entry> apps=new ArrayList<>();
    private final List<String> actions=new ArrayList<>();
    int height,width,safe,min;
    private String model;
    private int taps;
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    void lay(){
        for(int n=0;n<2;n++){
            idle();
            home.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            home.layout(0,0,width,height);
        }
    }
    void start(String code,int w,int h,int limit)throws Exception{
        width=w;height=h;safe=limit;model=code;
        min=Flip5Cards.large(code)?112:100;
        Context app=RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        new HomeStore(app).reduceMotion(true);
        ShadowBuild.setModel(model);
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible();
        activity=controller.get();
        ExecutorService worker=getField(activity,"worker");
        for(int n=0;n<3;n++){idle();worker.submit(()->{}).get(5,TimeUnit.SECONDS);idle();}
        manager=app.getSystemService(DisplayManager.class);
        assertEquals(1,ShadowDisplayManager.addDisplay("w"+(width/2)+"dp-h"+(height/2)+"dp-"+(height>width?"port":"land")+"-xhdpi",1));
        Display cover=manager.getDisplay(1);
        shadowOf(cover).setName("内置屏幕");
        shadowOf(cover).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(cover).setState(Display.STATE_ON);
        shadowOf(manager.getDisplay(0)).setState(Display.STATE_OFF);
        setField(activity,"mBase",activity.getBaseContext().createDisplayContext(cover));
        assertTrue(Flip5Cards.active(activity));
        shadowOf(activity.getSystemService(BatteryManager.class)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY,81);
        SystemClock.setCurrentTimeMillis(1767267720000L);
        String[] names={"红果免费短剧","抖音","安健","相册","Eden","RetroArch"};
        String[] packages={HongguoWatch.PKG,"com.ss.android.ugc.aweme","sample.fitness","sample.gallery","sample.eden","com.retroarch"};
        // Optional local UI fixture. No external artwork is shipped in the application or tests.
        String fixture=System.getenv("YUEBAN_203_CARD_REFERENCE");
        Bitmap source=fixture==null?null:BitmapFactory.decodeFile(fixture);
        int[][] rects={{367,278,94},{621,278,94},{876,278,94},{1130,278,94},{725,678,67},{911,678,67}};
        for(int i=0;i<names.length;i++){
            int[] r=rects[i];
            Drawable icon=source==null?activity.getDrawable(android.R.drawable.sym_def_app_icon):
                new BitmapDrawable(activity.getResources(),Bitmap.createBitmap(source,r[0],r[1],r[2],r[2]));
            apps.add(new AppCatalog.Entry(new ComponentName(packages[i],packages[i]+".Main"),names[i],icon,null,icon,
                    i>=4?ApplicationInfo.CATEGORY_GAME:ApplicationInfo.CATEGORY_UNDEFINED));
        }
    }
    @After public void close(){
        if(controller!=null)controller.close();
        if(manager!=null){shadowOf(manager.getDisplay(0)).setState(Display.STATE_ON);ShadowDisplayManager.removeDisplay(1);}
    }
    void create(boolean populate,int theme){
        List<AppCatalog.Entry> items=populate?apps:Collections.emptyList();
        if(populate){
            HongguoWatchStore.enable(activity,true);
            HongguoWatchStore.save(activity,new HongguoWatchStore.Entry("大乾第一疯子",51,1234));
        }
        HomeCatalogController cat=getField(activity,"catalog");
        setField(cat,"apps",items);setField(cat,"catalogLoaded",true);setField(cat,"catalogLoading",false);
        home=new MaterialHome(activity,new MaterialStyle(activity,theme),new MaterialHome.Position(),false,"正在使用 Wi-Fi",
            populate?apps.subList(0,4):items,populate?Arrays.asList(apps.get(3),apps.get(1)):items,items,
            actions::add,id->actions.add("launch:"+id),()->actions.add("quick"),parent->callInstanceMethod(activity,"materialSettings",ClassParameter.from(LinearLayout.class,parent),ClassParameter.from(MaterialStyle.class,new MaterialStyle(activity,theme))));
        activity.setContentView(home);
        lay();
        assertNotNull(home.cover);
        assertEquals(home.cover.px(120),home.findViewWithTag("material:rail").getWidth());
        assertEquals("usable "+model,safe,height-home.getPaddingBottom());
    }
    View tag(String id){
        View v=home.findViewWithTag(id.contains(":")?id:"material:"+id);
        assertNotNull(id,v);
        return v;
    }
    Rect bounds(View v){
        // Use the bounds of the control, not the text layout's internal scroll offset.
        int[] at=new int[2], origin=new int[2];
        v.getLocationInWindow(at);
        home.getLocationInWindow(origin);
        int x=at[0]-origin[0],y=at[1]-origin[1];
        return new Rect(x,y,x+v.getWidth(),y+v.getHeight());
    }
    private void capture(String name)throws Exception{
        String directory=System.getenv("YUEBAN_C4_CAPTURES");
        if(directory==null)return;
        System.out.println("VIEW "+model+" "+name+" "+width+"x"+safe+" target="+min);
        Bitmap b=Bitmap.createBitmap(width,safe,Bitmap.Config.ARGB_8888);
        home.draw(new Canvas(b));
        try(FileOutputStream out=new FileOutputStream(new File(directory,model+"-"+name+".png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{b.recycle();}
    }


    Rect target(String id){
        View v=tag(id);Rect r=bounds(v);
        assertTrue(id+" visible",v.isShown() && v.isEnabled() && v.isClickable());
        assertTrue(id+" target "+r+" min="+min,r.width()>=min && r.height()>=min);
        assertTrue(id+" safe "+r,r.left>=0 && r.right<=width && r.top>=0 && r.bottom<=safe);
        return r;
    }
    void tap(String id){
        Rect r=target(id);
        long now=SystemClock.uptimeMillis();
        for(int a:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent ev=MotionEvent.obtain(now,now+55*a,a,r.centerX(),r.centerY(),0);
            ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{assertTrue(id+" dispatch "+a,home.dispatchTouchEvent(ev));}finally{ev.recycle();}
        }
        taps++; lay();
    }
    void open(String page){
        tap("nav-"+page);
        assertEquals(page,home.position.section);
        assertTrue(tag("nav-"+page).isSelected());
    }
    private void profiles()throws Exception{
        create(true,2);
        capture("home");
        for(String id:new String[]{"nav-home","nav-games","nav-library","nav-pcstream","nav-settings",
                "quick","games","hongguo-history","hongguo-resume"})target(id);
        for(int i=0;i<4;i++)target("pin-"+apps.get(i).id());
        tap("pin-"+apps.get(0).id());
        assertEquals("launch:"+apps.get(0).id(),actions.remove(0));
        tap("quick");assertEquals("quick",actions.remove(0));
        open("games");capture("games");
        target("game:category:all");target("game:search");target("game:configuration");
        View card=tag("game:card:app:sample.eden");
        assertTrue(card.isLongClickable());
        target("game:card:app:sample.eden");
        tap("game:view");assertEquals("网格",((TextView)tag("game:view")).getText().toString());
        capture("list");
        tap("game:view");assertEquals("列表",((TextView)tag("game:view")).getText().toString());
        open("pcstream");
        StreamPane pane=home.findViewWithTag("material:page-pcstream");
        assertNotNull(getField(pane,"connection"));
        capture("search");
        com.limelight.nvstream.http.ComputerDetails pc=new com.limelight.nvstream.http.ComputerDetails();
        pc.name="书房电脑";pc.uuid="fixture-only";
        pc.state=com.limelight.nvstream.http.ComputerDetails.State.ONLINE;
        pc.pairState=com.limelight.nvstream.http.PairingManager.PairState.PAIRED;
        pane.update(pc);lay();capture("pcstream");
        target("stream-open");target("stream-manage");target("stream-add");target("stream-pc-fixture-only");
        open("library");capture("library");
        tap("filter-2");assertEquals(2,home.position.filter);
        tap("filter-1");assertEquals(1,home.position.filter);
        tap("filter-0");assertEquals(0,home.position.filter);
        tap("manage-menu");target("manage");target("choose");target("customize");capture("manage");
        tap("done");target("filter-0");
        String first=apps.get(0).id();
        tap("installed-"+first);
        assertEquals("launch:"+first,actions.remove(0));
        assertTrue(tag("installed-"+first).performLongClick());
        assertEquals("edit:"+first,actions.remove(0));
        open("settings");capture("settings");
        tap("settings:category:0");capture("detail");target("settings:back");
        tap("settings:back");target("settings:category:0");
        open("home");
        System.out.println("TAPS "+model+" "+taps);
    }
    @Test public void bigTextAndScrolling()throws Exception{
        start("SM-F731N",748,720,654);
        android.content.res.Configuration config=activity.getResources().getConfiguration();
        float original=config.fontScale;
        config.fontScale=1.3f;
        try{
            for(int i=0;i<19;i++)apps.add(new AppCatalog.Entry(
                new ComponentName("com.example.test"+i,"com.example.test"+i+".Main"),
                "测试应用"+i,apps.get(1).icon,null,apps.get(1).icon,ApplicationInfo.CATEGORY_UNDEFINED));
            create(true,2);
            open("library"); capture("large-text");
            View tile=tag("installed-"+apps.get(0).id());
            assertTrue(tile.getWidth()>170);
            TextView caption=(TextView)((ViewGroup)tile).getChildAt(1);
            assertTrue(caption.getTextSize()>=24 && caption.getLayout().getEllipsisCount(0)==0);
            assertTrue(caption.getLayout().getHeight()<=caption.getHeight()-caption.getPaddingTop());
            ScrollView scroller=getField(home,"libraryViewport");
            assertEquals(0,scroller.getScrollY());
            long t=SystemClock.uptimeMillis();
            for(int i=0;i<=8;i++){
                MotionEvent ev=MotionEvent.obtain(t,t+i*36,i==0?MotionEvent.ACTION_DOWN:i==8?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,250,594-i*39,0);
                ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                try{assertTrue(home.dispatchTouchEvent(ev));}finally{ev.recycle();}
            }
            lay();assertTrue(scroller.getScrollY()>0);assertTrue(actions.isEmpty());
            target("filter-0");
            // Stop the fling before the next tap. An immediate touch aborts inertia by design.
            for(int n=0;n<60;n++){
                shadowOf(Looper.getMainLooper()).idleFor(40,TimeUnit.MILLISECONDS);
                scroller.computeScroll();
            }
            scroller.scrollTo(0,scroller.getChildAt(0).getHeight());lay();
            String last=apps.get(apps.size()-1).id();
            tap("installed-"+last);assertEquals(Collections.singletonList("launch:"+last),actions);
            target("manage-menu");
        }finally{config.fontScale=original;}
    }
    @Test public void gameActionsAndBack()throws Exception{
        start("SM-F731N",748,720,654);create(true,2);
        open("library");tap("manage-menu");
        assertTrue(home.back());lay();target("filter-0");
        tap("manage-menu");open("home");open("library");target("filter-0");
        open("games");
        for(String id:new String[]{"favorites","all"}){
            tap("game:category:all");
            android.app.Dialog d=ShadowDialog.getLatestDialog();
            assertTrue(d.isShowing());
            View action=d.getWindow().getDecorView().findViewWithTag("game:category:"+id);
            assertTrue(((TextView)action).getMinHeight()>=min);
            assertTrue(action.performClick());lay();
            assertEquals(id.equals("all"),home.findViewWithTag("game:card:app:sample.eden")!=null);
        }
        for(String id:new String[]{"game:search","game:configuration","game:card:app:sample.eden"}){
            if(id.contains("card:"))assertTrue(tag(id).performLongClick());
            else tap(id);
            idle();
            android.app.Dialog dialog=ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());dialog.dismiss();lay();
        }
    }
    @Test @Config(qualifiers="zh-rCN-w360dp-h374dp-port-xhdpi")
    public void portraitSmall()throws Exception{start("SM-F741U",720,748,654);profiles();}
    @Test public void flip5()throws Exception{start("SM-F731B",748,720,654);profiles();}
    @Test public void flip6()throws Exception{start("SM-F741B",748,720,654);profiles();}
    @Test @Config(qualifiers="zh-rCN-w474dp-h524dp-port-xhdpi")
    public void flip7()throws Exception{start("SM-F766B",948,1048,754);profiles();}
    @Test @Config(qualifiers="zh-rCN-w474dp-h524dp-port-xhdpi")
    public void flip8()throws Exception{start("SM-F776B",948,1048,754);profiles();}
    @Test @Config(qualifiers="zh-rCN-w524dp-h474dp-land-xhdpi")
    public void wideRotation()throws Exception{
        start("SM-F776U",1048,948,682);profiles();
    }
}
