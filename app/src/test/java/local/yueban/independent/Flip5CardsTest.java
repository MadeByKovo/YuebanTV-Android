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
public class Flip5CardsTest {
    private ActivityController<HomeActivity> controller;
    private HomeActivity activity;
    private DisplayManager manager;
    private MaterialHome home;
    private final List<AppCatalog.Entry> apps=new ArrayList<>();
    private final List<String> actions=new ArrayList<>();
    private int height=720;
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private void lay(){
        for(int n=0;n<2;n++){
            idle();
            home.measure(View.MeasureSpec.makeMeasureSpec(748,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            home.layout(0,0,748,height);
        }
    }
    @Before public void setUp()throws Exception{
        Context app=RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        new HomeStore(app).reduceMotion(true);
        ShadowBuild.setModel("SM-F731B");
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible();
        activity=controller.get();
        ExecutorService worker=getField(activity,"worker");
        for(int n=0;n<3;n++){idle();worker.submit(()->{}).get(5,TimeUnit.SECONDS);idle();}
        manager=app.getSystemService(DisplayManager.class);
        assertEquals(1,ShadowDisplayManager.addDisplay("w374dp-h360dp-land-xhdpi",1));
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
    private void create(boolean populate,int theme){
        List<AppCatalog.Entry> items=populate?apps:Collections.emptyList();
        if(populate){
            HongguoWatchStore.enable(activity,true);
            HongguoWatchStore.save(activity,new HongguoWatchStore.Entry("大乾第一疯子",51,1234));
        }
        home=new MaterialHome(activity,new MaterialStyle(activity,theme),new MaterialHome.Position(),false,"正在使用 Wi-Fi",
            populate?apps.subList(0,4):items,populate?Arrays.asList(apps.get(3),apps.get(1)):items,items,
            actions::add,id->actions.add("launch:"+id),()->actions.add("quick"),parent->{throw new AssertionError();});
        activity.setContentView(home);
        lay();
        assertNotNull(home.cover);
        assertEquals(120,home.findViewWithTag("material:rail").getWidth());
    }
    private View tag(String id){
        View v=home.findViewWithTag("material:"+id);
        assertNotNull(id,v);
        return v;
    }
    private Rect bounds(View v){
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
        Bitmap b=Bitmap.createBitmap(748,654,Bitmap.Config.ARGB_8888);
        home.draw(new Canvas(b));
        try(FileOutputStream out=new FileOutputStream(new File(directory,"flip5-"+name+".png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{b.recycle();}
    }
    @Test public void coverFitsFourTwoTwoAndResumeWithoutEnteringTheCameraStrip()throws Exception{
        create(true,2);
        capture("cards");
        int left=-1;
        for(int i=0;i<4;i++){
            View box=tag("pin-"+apps.get(i).id());
            Rect r=bounds(box);
            assertTrue(r.toString(),r.left>left && r.right<=748 && r.width()>=125 && r.height()>=130);
            left=r.left;
        }
        Rect recent=bounds(tag("recent-"+apps.get(3).id())), game=bounds(tag("game-"+apps.get(4).id()));
        assertTrue(recent.right<=game.left);
        assertEquals(recent.centerY(),game.centerY());
        for(String key:new String[]{"nav-home","nav-games","nav-pcstream","nav-library","nav-settings","quick","hongguo-history","hongguo-resume"}){
            View v=tag(key);
            Rect r=bounds(v);
            assertTrue(key+r,r.width()>=100 && r.height()>=100 && r.left>=0 && r.top>=0 && r.right<=748 && r.bottom<=654);
            assertTrue(v.isClickable());
        }
        assertEquals(66,home.getPaddingBottom());
        height=654;lay();
        assertEquals(0,home.getPaddingBottom());
        assertTrue(bounds(tag("hongguo-resume")).bottom<=654);
        assertFalse(home.needsWindowUpdate(activity));
    }
    @Test public void tapsLaunchEachActualComponentAndKeepLongPressEdit(){
        create(true,1);
        for(int i=0;i<apps.size();i++){
            String id=apps.get(i).id();
            View v=tag((i<4?"pin-":"game-")+id);
            assertFalse(v.isFocusableInTouchMode());
            assertTrue(v.performClick());
            assertTrue(v.performLongClick());
            assertEquals(Arrays.asList("launch:"+id,"edit:"+id),actions);
            actions.clear();
        }
        tag("recent-"+apps.get(1).id()).performClick();
        tag("quick").performClick();
        assertEquals(Arrays.asList("launch:"+apps.get(1).id(),"quick"),actions);
    }
    @Test public void emptyLibraryAndNoHistoryExposeNoInventedTargets()throws Exception{
        create(false,0);
        assertNull(home.findViewWithTag("material:hongguo-resume"));
        assertNull(home.findViewWithTag("material:pin-"+apps.get(0).id()));
        assertNotNull(tag("games"));
        capture("empty");
        tag("nav-library").performClick();lay();
        assertEquals("library",home.position.section);
        tag("nav-home").performClick();lay();
        assertEquals("home",home.position.section);
        assertTrue(tag("nav-home").isSelected());
    }
    @Test public void hiddenGamesAndCustomNavigationSurvive(){
        activity.getSharedPreferences(NavigationPreferences.STORE,0).edit().putString("pages","library,home")
            .putString("startup","home").putString("name.home","我的总览").commit();
        create(true,1);
        assertNull(home.findViewWithTag("material:games"));
        assertNull(home.findViewWithTag("material:nav-games"));
        assertEquals("我的总览",tag("nav-home").getContentDescription().toString());
        assertNotNull(tag("hongguo-resume"));
    }
    @Test public void episodeUpdatesAndHistoryRemainReachable(){
        create(true,2);
        assertTrue(tag("hongguo-resume").getContentDescription().toString().contains("51"));
        HongguoWatchStore.save(activity,new HongguoWatchStore.Entry("同一部剧名字特别长时请保留下方集数",125,1235));
        lay();
        assertTrue(tag("hongguo-resume").getContentDescription().toString().contains("125"));
        assertTrue(tag("hongguo-history").isClickable());
        assertTrue(tag("hongguo-resume").isLongClickable());
        HongguoWatchStore.remove(activity,null);lay();
        assertTrue(tag("hongguo-empty").isClickable());
        assertNull(home.findViewWithTag("material:hongguo-resume"));
    }
    @Test public void forcedInnerOrientationDoesNotRotateTheCoverWithoutAnExtension(){
        assertFalse(CoverExtension.enabled(activity));
        HomeStore store=new HomeStore(activity);
        for(int mode:new int[]{1,2}){
            store.homeOrientation(mode);
            callInstanceMethod(activity,"applyHomeOrientation");
            assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER,activity.getRequestedOrientation());
            assertEquals(mode,store.homeOrientation());
        }
        shadowOf(manager.getDisplay(0)).setState(Display.STATE_ON);
        shadowOf(manager.getDisplay(1)).setState(Display.STATE_OFF);
        setField(activity,"mBase",activity.getBaseContext().createDisplayContext(manager.getDisplay(0)));
        callInstanceMethod(activity,"applyHomeOrientation");
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,activity.getRequestedOrientation());
        assertEquals(2,store.homeOrientation());
    }
    @Test public void nativeHomeInflatesItsCoverAndNeverWritesTheInnerTheme(){
        SharedPreferences prefs=activity.getSharedPreferences("material_home",0);
        prefs.edit().remove("theme").commit();
        callInstanceMethod(activity,"render");
        home=activity.getWindow().getDecorView().findViewWithTag("material:container");
        assertNotNull(home);
        assertNotNull(home.cover);
        lay();
        assertEquals(0xfff3eee7,home.style.page);
        assertFalse(prefs.contains("theme"));
        prefs.edit().putInt("theme",0).commit();
        callInstanceMethod(activity,"render");
        home=activity.getWindow().getDecorView().findViewWithTag("material:container");
        assertNotNull(home.cover);
        assertEquals(0xff222425,home.style.page);
        shadowOf(manager.getDisplay(0)).setState(Display.STATE_ON);
        shadowOf(manager.getDisplay(1)).setState(Display.STATE_OFF);
        setField(activity,"mBase",activity.getBaseContext().createDisplayContext(manager.getDisplay(0)));
        callInstanceMethod(activity,"render");
        home=activity.getWindow().getDecorView().findViewWithTag("material:container");
        assertNull(home.cover);
        assertEquals(0xff222425,home.style.page);
        assertEquals(0,prefs.getInt("theme",-1));
    }
    @Test public void padAndTouchUseTheSameTilesAndFocusReturnsToTheOriginalColumn(){
        create(true,2);
        View a=tag("pin-"+apps.get(0).id());
        assertTrue(a.requestFocusFromTouch());
        lay();
        assertTrue(home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
        assertSame(tag("recent-"+apps.get(3).id()),home.findFocus());
        assertTrue(home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP)));
        assertSame(a,home.findFocus());
        Rect r=bounds(a);
        long start=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(start,start+action*55,action,r.centerX(),r.centerY(),0);
            try{assertTrue(home.dispatchTouchEvent(event));}finally{event.recycle();}
        }
        idle();
        assertEquals(Collections.singletonList("launch:"+apps.get(0).id()),actions);
    }
    @Test public void gameHeadingPrecedesIconsAndDoesNotInterruptTheRecentColumn(){
        create(true,2);
        View pin=tag("pin-"+apps.get(2).id());
        assertTrue(pin.requestFocusFromTouch());
        lay();
        int y=bounds(pin).centerY();
        for(int i=0;i<3;i++){
            assertTrue(home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
            View next=home.findFocus();
            assertTrue(bounds(next).centerY()>y);
            y=bounds(next).centerY();
            if(i==0)assertSame(tag("games"),next);
            else if(i==1)assertTrue(next.getTag().toString().startsWith("material:game-"));
            else assertTrue(next.getTag().toString().startsWith("material:hongguo-"));
        }
        assertTrue(tag("recent-"+apps.get(1).id()).requestFocusFromTouch());
        assertTrue(home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP)));
        assertSame(tag("pin-"+apps.get(1).id()),home.findFocus());
    }
    @Test public void unfoldAndWireInvalidateOnlyCoverComposition(){
        create(true,2);
        shadowOf(manager.getDisplay(0)).setState(Display.STATE_ON);
        assertTrue(home.needsWindowUpdate(activity));
        shadowOf(manager.getDisplay(0)).setState(Display.STATE_OFF);
        assertFalse(home.needsWindowUpdate(activity));
        int sink=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        try{
            // Robolectric's flag override belongs to each per-context Display shadow.
            DisplayManager local=activity.getSystemService(DisplayManager.class);
            shadowOf(local.getDisplay(sink)).setName("HDMI");
            shadowOf(local.getDisplay(sink)).setFlags(Display.FLAG_PRESENTATION);
            shadowOf(local.getDisplay(sink)).setState(Display.STATE_ON);
            idle();
            assertEquals(sink,CoverHost.outputId(activity));
            assertTrue(home.needsWindowUpdate(activity));
        }finally{ShadowDisplayManager.removeDisplay(sink);}
    }
}
