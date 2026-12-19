package local.yueban.independent;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.junit.Assert.*;
import static local.yueban.independent.FeatureRuntime.Feature.GAME_ART_CACHE;
import static local.yueban.independent.FeatureRuntime.Mode.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=RemoteInput.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class GraphicsLifetimeTest {
    private final Context app=RuntimeEnvironment.getApplication();
    private final FeatureRuntime runtime=FeatureRuntime.get(app);
    private final AtomicInteger generation=new AtomicInteger();
    private final Activity host=Robolectric.buildActivity(Activity.class).setup().get();
    private final HomeImageLoader loader=new HomeImageLoader(host,Runnable::run,generation::get,()->true);
    private final ExecutorService job=Executors.newSingleThreadExecutor();
    private GameImageLoader images;
    private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    @Before public void setup(){
        runtime.setMode(GAME_ART_CACHE,ON_DEMAND);
        GameImageLoader.clearCache();
        images=new GameImageLoader(app);
    }
    @After public void finish(){
        images.close();
        job.shutdownNow();
        idle();
        GameImageLoader.clearCache();
    }
    private Bitmap image(int width){
        Bitmap b=Bitmap.createBitmap(width,128,Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.rgb(26,88,130));
        return b;
    }
    private File file()throws Exception{
        File folder=new File(host.getFilesDir(),"backgrounds");
        folder.mkdirs();
        File dest=new File(folder,UUID.randomUUID()+".jpg");
        write(dest,256);
        return dest;
    }
    private void write(File f,int width)throws Exception{
        try(FileOutputStream out=new FileOutputStream(f)){
            assertTrue(image(width).compress(Bitmap.CompressFormat.JPEG,91,out));
        }
    }
    private Bitmap load(File f){
        ImageView v=new ImageView(host);
        loader.load(f.getAbsolutePath(),v,null);
        idle();
        return v.getDrawable()==null?null:((BitmapDrawable)v.getDrawable()).getBitmap();
    }
    @Test public void consecutiveRendersBorrowOneUnscaledStill()throws Exception{
        File f=file();
        Bitmap a=load(f);
        assertEquals(256,a.getWidth());
        assertEquals(128,a.getHeight());
        for(int i=0;i<10;i++){
            generation.incrementAndGet();
            assertSame(a,load(f));
        }
        assertTrue(a.sameAs(BitmapFactory.decodeFile(f.getPath())));
    }
    @Test public void paletteGetsLivePixelsOnReuse()throws Exception{
        File f=file();Bitmap first=load(f);Bitmap[] capture={null};
        loader.load(f.getAbsolutePath(),new ImageView(host),b->capture[0]=b);
        idle();assertSame(first,capture[0]);assertFalse(first.isRecycled());
    }
    @Test public void deletionAndReplacementAreNotCacheHits()throws Exception{
        File f=file();Bitmap first=load(f);write(f,768);
        assertEquals(768,load(f).getWidth());
        assertTrue(f.delete());assertNull(load(f));assertFalse(first.isRecycled());
    }
    @Test public void staleCallbackDoesNotRecycleDisplayedWallpaper()throws Exception{
        File f=file();Bitmap first=load(f);
        ImageView target=new ImageView(host);
        job.submit(()->loader.load(f.getAbsolutePath(),target,b->fail())).get(5,TimeUnit.SECONDS);
        generation.incrementAndGet();idle();
        assertNull(target.getDrawable());assertFalse(first.isRecycled());
    }
    @Test public void pressureReleasesOnlyReuseHint()throws Exception{
        File f=file();Bitmap first=load(f);
        loader.forgetStill();
        Bitmap second=load(f);
        assertNotSame(first,second);assertTrue(first.sameAs(second));
    }
    @Test public void wallpaperPressurePreservesActivePalette(){
        HomeActivity home=Robolectric.buildActivity(HomeActivity.class).get();
        LruCache<String,AmbientControlGlass.Wallpaper> cache=ReflectionHelpers.getField(home,"controlWallpapers");
        AmbientControlGlass.Wallpaper current=new AmbientControlGlass.Wallpaper(image(256),true);
        cache.put("current",current);
        cache.put("old",new AmbientControlGlass.Wallpaper(image(512),true));
        ReflectionHelpers.setField(home,"controlWallpaperKey","current");
        home.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        assertEquals(1,cache.size());assertSame(current,home.controlWallpaper());
    }
    @Test public void sharedBudgetSeparatesHeroAndThumb()throws Exception{
        GameImageLoader.RetroRequest r=images.retroRequest();
        Bitmap hero=r.read("1/hero/u",()->image(800));
        Bitmap thumb=r.read("1/thumb/u",()->image(200));idle();
        assertSame(hero,r.read("1/hero/u",()->null));assertSame(thumb,r.read("1/thumb/u",()->null));
        assertNull(r.read("2/hero/u",()->null));assertTrue(GameImageLoader.hasCache());
    }
    @Test public void offClearsBothWithoutRecyclingBoundArt()throws Exception{
        GameImageLoader.RetroRequest r=images.retroRequest();
        Bitmap live=r.read("1/hero/u",()->image(800));
        r.read("1/thumb/u",()->image(200));idle();
        assertTrue(GameImageLoader.hasCache());runtime.setMode(GAME_ART_CACHE,OFF);
        assertNull(images.retroRequest());assertNull(GameImageLoader.directRetro(app));
        assertFalse(GameImageLoader.hasCache());assertFalse(live.isRecycled());
    }
    @Test public void captureWorkerHasNoCacheAccess()throws Exception{
        assertNull(job.submit(()->GameImageLoader.directRetro(app)).get(5,TimeUnit.SECONDS));
    }
    @Test public void disableAndReenableRejectsLateCommit()throws Exception{
        GameImageLoader.RetroRequest r=images.retroRequest();
        Bitmap live=job.submit(()->r.read("1/hero/u",()->image(640))).get(5,TimeUnit.SECONDS);
        runtime.setMode(GAME_ART_CACHE,OFF);runtime.setMode(GAME_ART_CACHE,ON_DEMAND);
        idle();assertFalse(GameImageLoader.hasCache());assertFalse(live.isRecycled());
    }
    @Test public void detachedPageRejectsLateCommit()throws Exception{
        images.retroRequest().read("1/thumb/u",()->image(200));images.detachViews();idle();
        assertFalse(GameImageLoader.hasCache());
    }
    @Test public void combinedBudgetShrinksWithoutRecycling()throws Exception{
        GameImageLoader.RetroRequest r=images.retroRequest();
        Bitmap first=null;
        for(int i=0;i<28;i++){
            Bitmap b=r.read("1/hero/"+i,()->image(2048));idle();
            if(i==0)first=b;
        }
        LruCache<String,Bitmap> cache=ReflectionHelpers.getStaticField(GameImageLoader.class,"MEMORY");
        assertEquals(24*1024*1024,cache.size());
        GameImageLoader.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        assertEquals(6*1024*1024,cache.size());assertFalse(first.isRecycled());
        GameImageLoader.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
        assertFalse(GameImageLoader.hasCache());
    }
    @Test public void classicCacheRespondsToSwitch(){
        LruCache<String,Bitmap> art=new LruCache<>(4);
        int epoch=GameImageLoader.shelfRequest(art);
        Bitmap b=image(64);art.put("classic",b);
        assertTrue(GameImageLoader.hasCache());runtime.setMode(GAME_ART_CACHE,OFF);
        assertFalse(GameImageLoader.currentCache(epoch));assertEquals(0,art.size());assertFalse(b.isRecycled());
    }
    @Test public void invisibleBannerDoesNotRasterizeUntilDrawn(){
        HomeActivity owner=Robolectric.buildActivity(HomeActivity.class).get();
        AtomicInteger count=new AtomicInteger();
        Drawable icon=new ColorDrawable(Color.WHITE){
            @Override public int getIntrinsicWidth(){return 96;}
            @Override public int getIntrinsicHeight(){return 96;}
            @Override public void draw(Canvas c){count.incrementAndGet();super.draw(c);}
        };
        AppCatalog.Entry entry=new AppCatalog.Entry(new ComponentName("example","app"),"app",icon,null);
        Drawable banner=ReflectionHelpers.callInstanceMethod(owner,"coverBanner",from(AppCatalog.Entry.class,entry));
        assertEquals(0,count.get());
        banner.setBounds(0,0,192,108);
        Bitmap b=image(192);banner.draw(new Canvas(b));int n=count.get();
        assertEquals(Color.WHITE,b.getPixel(40,40));
        banner.draw(new Canvas(b));assertEquals(4,n);assertEquals(7,count.get());
        assertEquals(new Rect(),icon.getBounds());
    }
}
