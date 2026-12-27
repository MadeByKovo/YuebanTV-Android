package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static local.yueban.independent.FeatureRuntime.Feature.*;
import static local.yueban.independent.FeatureRuntime.Mode.*;
import static local.yueban.independent.FeatureRuntime.State.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=RemoteInput.class,qualifiers="w1920dp-h1080dp-land-mdpi",
        shadows=PosterHubTest.WindowFocusShadow.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class FeatureManagementTest {
    private final Context app=RuntimeEnvironment.getApplication();
    private final SharedPreferences info=app.getSharedPreferences("overview_info",0);
    private final FeatureRuntime runtime=FeatureRuntime.get(app);
    private ActivityController<HomeActivity> controller;
    private HomeActivity home;
    private AlertDialog sheet;
    private View origin;
    private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    @Before public void setup(){
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class,"instance",null);
        GameImageLoader.clearCache();
    }
    @After public void finish(){
        if(sheet!=null && sheet.isShowing())sheet.dismiss();
        if(controller!=null)controller.pause().stop().destroy();
        idle();
        GameImageLoader.clearCache();
    }
    private void settle()throws Exception{
        idle();
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        idle();
    }
    private View find(String tag){
        View v=home.getWindow().getDecorView().findViewWithTag(tag);
        assertNotNull(tag,v);return v;
    }
    private void open(boolean poster)throws Exception{
        AppleTvStyle.select(app,poster);
        new HomeStore(app).reduceMotion(true);
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=controller.get();settle();
        if(poster)ReflectionHelpers.callInstanceMethod(home,"go",ReflectionHelpers.ClassParameter.from(String.class,"settings"));
        else assertTrue(find("material:nav-settings").performClick());
        settle();
        assertTrue(find("settings:category:6").performClick());settle();
        origin=find("setting:feature-management");
        assertTrue(origin.requestFocusFromTouch());
        openSheet();
    }
    private void openSheet()throws Exception{
        assertTrue(origin.performClick());settle();
        sheet=(AlertDialog)ShadowDialog.getLatestDialog();
        assertTrue(sheet.isShowing());
        assertTrue(row(STREAM_DISCOVERY).hasFocus());
    }
    private TextView row(FeatureRuntime.Feature f){
        TextView v=sheet.getWindow().getDecorView().findViewWithTag("feature:"+f.key);
        assertNotNull(f.key,v);return v;
    }
    private void press(FeatureRuntime.Feature f){
        TextView v=row(f);assertTrue(v.requestFocusFromTouch());assertTrue(v.performClick());idle();
    }
    private void exercise(boolean poster)throws Exception{
        HomeWeatherController.saveCity(info,"城市甲",30,120,false);
        open(poster);
        View decor=sheet.getWindow().getDecorView();
        assertTrue(decor.getWidth()>0 && decor.getHeight()>0);
        Bitmap b=AmbientFoundationTest.draw(decor,decor.getWidth(),decor.getHeight());
        try{AmbientFoundationTest.capture(b,(poster?"poster":"classic")+"-features-"+app.getResources().getConfiguration().screenWidthDp);}
        finally{b.recycle();}
        assertEquals(5,FeatureRuntime.Feature.values().length);
        assertFalse(PhoneRemoteHost.networkRequested());
        for(FeatureRuntime.Feature f:FeatureRuntime.Feature.values()){
            assertTrue(row(f).isShown());
            if(f==PHONE_REMOTE)continue;
            FeatureRuntime.Mode before=runtime.mode(f);
            press(f);
            assertTrue(row(f).hasFocus());
            assertNotEquals(before,runtime.mode(f));
            assertEquals(runtime.mode(f),new FeatureRuntime(app).mode(f));
            if(f==WEATHER)assertTrue(home.enabledInfo("weather"));
            if(f==PET)assertFalse(new PetSettingsRepository(app).enabled());
            if(f==STREAM_DISCOVERY)assertEquals(DISABLED,runtime.state(f));
            press(f);
            assertEquals(before,runtime.mode(f));
        }
        assertEquals("城市甲",info.getString("city",""));
        assertFalse(home.enabledInfo("weather"));
        sheet.cancel();settle();assertTrue(origin.hasFocus());
        openSheet();
        assertFalse(PhoneRemoteHost.networkRequested());
        press(PHONE_REMOTE);
        Intent intent=Shadows.shadowOf(home).getNextStartedActivity();
        assertEquals(PhonePairActivity.class.getName(),intent.getComponent().getClassName());
        assertEquals(ON_DEMAND,runtime.mode(PHONE_REMOTE));
    }
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterTogglesAndReturn()throws Exception{exercise(true);}
    @Test public void classicTogglesAndReturn()throws Exception{exercise(false);}
    @Test @Config(qualifiers="w390dp-h800dp-port-mdpi",shadows=VisiblePosterDesktop.class)
    public void portraitTogglesAndReturn()throws Exception{exercise(true);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void cancelRemotePauseKeepsPairing()throws Exception{
        open(true);
        SharedPreferences p=app.getSharedPreferences("phone_remote_pairing",0);
        p.edit().putString("controller","known").commit();
        press(PHONE_REMOTE);
        AlertDialog confirm=(AlertDialog)ShadowDialog.getLatestDialog();
        assertNotSame(sheet,confirm);
        confirm.getButton(-2).performClick();idle();
        assertEquals(BACKGROUND,runtime.mode(PHONE_REMOTE));
        press(PHONE_REMOTE);
        ((AlertDialog)ShadowDialog.getLatestDialog()).getButton(-1).performClick();idle();
        assertEquals(OFF,runtime.mode(PHONE_REMOTE));
        assertFalse(PhoneRemoteHost.networkRequested());
        assertEquals("known",p.getString("controller",""));
        press(PHONE_REMOTE);assertEquals(BACKGROUND,runtime.mode(PHONE_REMOTE));
        runtime.setMode(PHONE_REMOTE,OFF);
    }
    @Test @Config(shadows=VisiblePosterDesktop.class) public void noCityCancelKeepsWeatherOff()throws Exception{
        open(true);press(WEATHER);
        assertFalse(sheet.isShowing());
        AlertDialog prompt=(AlertDialog)ShadowDialog.getLatestDialog();
        assertTrue(prompt.isShowing());prompt.cancel();idle();
        assertEquals(OFF,runtime.mode(WEATHER));assertFalse(info.contains("coords"));
    }
    @Test public void petOffReleasesRendererAndCallbacks(){
        ActivityController<Activity> host=Robolectric.buildActivity(Activity.class).setup();
        try{
            FrameLayout root=new FrameLayout(host.get());
            View area=new View(host.get());area.setTag("flippet:safe-area");root.addView(area);
            host.get().setContentView(root);
            FlipPetController pet=new FlipPetController(host.get());
            pet.attach(root,true);assertTrue(pet.running);assertEquals(IN_USE,runtime.state(PET));
            runtime.setMode(PET,OFF);
            assertFalse(pet.running);assertNull(pet.renderer);assertNull(pet.root);
            assertEquals(1,root.getChildCount());
            pet.attach(root,true);assertFalse(pet.running);
            runtime.setMode(PET,ON_DEMAND);assertFalse(pet.running);
            pet.attach(root,true);assertTrue(pet.running);
            pet.detach();assertEquals(IDLE,runtime.state(PET));
        }finally{host.pause().stop().destroy();}
    }
    @Implements(OverviewWeather.class)
    public static class Forecast {
        static CountDownLatch entered,finished;
        @Implementation protected static String forecast(String coords,String name,OverviewWeather.Request r){
            entered.countDown();
            try{new CountDownLatch(1).await(4,TimeUnit.SECONDS);}
            catch(InterruptedException expected){Thread.currentThread().interrupt();}
            finally{finished.countDown();}
            return "过期回调";
        }
    }
    @Test @Config(shadows=Forecast.class)
    public void offCancelsWeatherAndRejectsLateResult()throws Exception{
        Forecast.entered=new CountDownLatch(1);Forecast.finished=new CountDownLatch(1);
        HomeWeatherController.saveCity(info,"城市乙",30,120,true);
        AtomicInteger renders=new AtomicInteger();
        HomeWeatherController weather=new HomeWeatherController(runtime,info,new Handler(Looper.getMainLooper()),renders::incrementAndGet);
        try{
            weather.text();assertTrue(Forecast.entered.await(2,TimeUnit.SECONDS));
            assertEquals(IN_USE,runtime.state(WEATHER));
            runtime.setMode(WEATHER,OFF);
            assertTrue(Forecast.finished.await(2,TimeUnit.SECONDS));idle();
            assertEquals("",weather.text());assertEquals(0,renders.get());
            assertFalse(info.contains("forecast"));assertTrue(info.contains("coords"));
            assertNull(ReflectionHelpers.getField(weather,"forecastWorker"));
        }finally{weather.close();}
    }
    @Test @Config(shadows=Forecast.class)
    public void remoteCityChangeRetiresPreviousOwner()throws Exception{
        Forecast.entered=new CountDownLatch(1);Forecast.finished=new CountDownLatch(1);
        HomeWeatherController.saveCity(info,"城市甲",30,120,true);
        HomeWeatherController weather=new HomeWeatherController(runtime,info,new Handler(Looper.getMainLooper()),()->fail("late refresh"));
        try{
            weather.text();assertTrue(Forecast.entered.await(2,TimeUnit.SECONDS));
            ExecutorService first=ReflectionHelpers.getField(weather,"forecastWorker");
            HomeWeatherController.saveCity(info,"城市乙",31,121,true);
            info.edit().putString("forecast","预报乙").putLong("fetched",System.currentTimeMillis()).apply();
            assertEquals("预报乙",weather.text());
            assertTrue(first.awaitTermination(2,TimeUnit.SECONDS));idle();
            assertEquals(IDLE,runtime.state(WEATHER));
            assertEquals("预报乙",info.getString("forecast",""));
        }finally{weather.close();}
    }
    @Test public void hiddenOverviewReadsManualCacheWithoutStartingWork(){
        HomeWeatherController.saveCity(info,"杭州",30,120,true);
        info.edit().putString("forecast","晴").putLong("fetched",System.currentTimeMillis()-3600000L).apply();
        HomeWeatherController weather=new HomeWeatherController(runtime,info,new Handler(Looper.getMainLooper()),()->fail("hidden"));
        try{
            assertEquals("晴（上次更新）",weather.text(false));
            assertNull(ReflectionHelpers.getField(weather,"forecastWorker"));
            assertEquals(IDLE,runtime.state(WEATHER));
        }finally{weather.close();}
    }
    @Test public void localCitySearchEndsWithNoIdleWorker()throws Exception{
        AtomicInteger matches=new AtomicInteger();
        HomeWeatherController weather=new HomeWeatherController(runtime,info,new Handler(Looper.getMainLooper()),()->{});
        try{
            weather.search("许昌",m->matches.addAndGet(m.labels.length),()->fail("offline city"));
            ExecutorService search=ReflectionHelpers.getField(weather,"searchWorker");
            assertTrue(search.awaitTermination(3,TimeUnit.SECONDS));idle();
            assertEquals(1,matches.get());assertEquals(OFF,runtime.mode(WEATHER));
        }finally{weather.close();}
    }
    @Test public void gameCacheOffPreservesFilesAndRejectsPendingWrites()throws Exception{
        File folder=new File(app.getFilesDir(),"game-metadata-v1");folder.mkdirs();
        String key="auto-010123456789ABCD-cover";
        File image=new File(folder,key+".jpg");
        Bitmap sample=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(image)){assertTrue(sample.compress(Bitmap.CompressFormat.JPEG,90,out));}
        try(GameImageLoader loader=new GameImageLoader(app)){
            ImageView v=new ImageView(app);
            ThreadPoolExecutor pool=ReflectionHelpers.getField(loader,"local");
            assertTrue(pool.allowsCoreThreadTimeOut());
            for(int size:new int[]{48,64,80,96,112}){
                loader.load(v,key,size);
                long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
                while(pool.getCompletedTaskCount()<size/16-2 && System.nanoTime()<end)Thread.sleep(10);
                assertEquals(size/16-2,pool.getCompletedTaskCount());
                if(size==64){runtime.setMode(GAME_ART_CACHE,OFF);assertFalse(GameImageLoader.hasCache());}
                if(size==96)runtime.setMode(GAME_ART_CACHE,ON_DEMAND);
                idle();assertNotNull(v.getDrawable());assertTrue(image.isFile());
                assertEquals(size==48 || size==112,GameImageLoader.hasCache());
            }
        }finally{image.delete();sample.recycle();}
    }
    @Test public void unsupportedBackgroundModesNeverChangePreferences(){
        for(FeatureRuntime.Feature f:FeatureRuntime.Feature.values())if(f!=PHONE_REMOTE){
            FeatureRuntime.Mode old=runtime.mode(f);
            assertThrows(IllegalArgumentException.class,()->runtime.setMode(f,BACKGROUND));
            assertEquals(old,runtime.mode(f));
        }
    }
}
