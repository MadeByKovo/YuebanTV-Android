package local.yueban.independent;

import android.content.Context;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import java.util.Arrays;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class GameCoverCaptureTest {
    private final String first="local-"+"a".repeat(64), second="local-"+"b".repeat(64);
    Context app;
    GameLibrary library;
    GameLibrary.Game game;
    @Before public void setup(){
        app=RuntimeEnvironment.getApplication();
        app.getSharedPreferences("game_library",0).edit().clear().commit();
        library=new GameLibrary(app);
        game=GameLibrary.find("odyssey");
        library.remember(game);
    }
    @After public void close(){
        GameCoverCapture.stop();
        PhoneRemoteAccessibility.connected=null;
    }
    @Test public void skipFlatAndPeripheralControls(){
        int[] pixels=new int[64*36];
        for(int fill:new int[]{0,0xffdddddd,0xffff0000}){
            Arrays.fill(pixels,fill);
            assertEquals(-1,GameFrameScore.rank(pixels,true));
            for(int y=0;y<36;y++)for(int x=0;x<8;x++)pixels[y*64+x]=y%2==0?-1:0;
            assertEquals(-1,GameFrameScore.rank(pixels,false));
        }
    }
    @Test public void manualCanChooseSparseArt(){
        int[] pixels=new int[64*36];
        for(int i=0;i<100;i++)pixels[64*(10+i/10)+24+i%10]=-1;
        assertEquals(-1,GameFrameScore.rank(pixels,false));
        assertTrue(GameFrameScore.rank(pixels,true)>=0);
        for(int i=0;i<pixels.length;i++)pixels[i]=i%2==0?0xffeeca20:0xff2055be;
        assertTrue(GameFrameScore.rank(pixels,false)>=300);
    }
    @Test public void protectsUserArtworkAndDescription()throws Exception{
        library.editText(game,"自选名称","原有介绍");
        library.localArt(game,first);
        assertFalse(library.capturedArt(game,second,false,()->true));
        assertEquals(first,library.lookup(game.id).artKey);
        assertTrue(library.capturedArt(game,second,true,()->true));
        assertEquals(second,library.lookup(game.id).artKey);
        assertEquals("自选名称",library.lookup(game.id).title);
        assertEquals("原有介绍",library.overview(game));
    }
    @Test public void automaticIsOneShotAndKeepsMatching()throws Exception{
        assertTrue(library.capturedArt(game,first,false,()->true));
        assertTrue(library.lookup(game.id).art);
        assertFalse(library.capturedArt(game,second,false,()->true));
        assertFalse(library.details(game).optBoolean("manual"));
        library.metadata(game,"0100000000010000",new org.json.JSONObject().put("overview","说明"),false);
        assertEquals(first,library.lookup(game.id).artKey);
        assertEquals("说明",library.overview(game));
    }
    @Test public void revokedAndMalformedKeepOldData()throws Exception{
        assertFalse(library.capturedArt(game,first,true,()->false));
        assertFalse(library.details(game).has("localArt"));
        android.content.SharedPreferences prefs=app.getSharedPreferences("game_library",0);
        prefs.edit().putString("metadata:"+game.id,"broken").commit();
        try{library.capturedArt(game,second,true,()->true);fail();}catch(org.json.JSONException expected){}
        assertEquals("broken",prefs.getString("metadata:"+game.id,""));
    }
    @Test public void requiresServiceAndSession(){
        PhoneRemoteAccessibility.connected=null;
        GameCoverCapture.begin(game,0,"content://game",SystemClock.uptimeMillis());
        assertEquals("",GameCoverCapture.remoteToken());
        try{GameCoverCapture.manual("wrong",0,()->true);fail();}catch(PhoneSetupConfig.InputError expected){}
    }
    private void window(String pkg,String activity,long when,int display,int id){
        AccessibilityEvent e=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        e.setPackageName(pkg);e.setClassName(activity);e.setEventTime(when);
        ReflectionHelpers.callInstanceMethod(e,"setDisplayId",ReflectionHelpers.ClassParameter.from(int.class,display));
        ReflectionHelpers.callInstanceMethod(e,"setWindowId",ReflectionHelpers.ClassParameter.from(int.class,id));
        GameCoverCapture.event(e);
    }
    @Test public void windowDisplayAndLaunchMustMatch()throws Exception{
        PhoneRemoteAccessibility.connected=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        assertTrue(GameCoverCapture.enabled(app));
        GameCoverCapture.enabled(app,false);
        assertFalse(GameCoverCapture.enabled(app));
        long t=SystemClock.uptimeMillis();
        GameCoverCapture.begin(game,0,"content://game",t);
        String pkg=EmulatorCompatibility.EDEN, act=GameCoverCapture.EDEN_ACTIVITY;
        window(pkg,act,t-1,0,9);
        window(pkg,act,t,1,9);
        window(pkg,"MainActivity",t,0,9);
        assertEquals("",GameCoverCapture.remoteToken());
        window(pkg,act,t,0,9);
        String session=GameCoverCapture.remoteToken();
        assertFalse(session.isEmpty());
        window("another.app","AnotherActivity",t,1,3);
        assertEquals(session,GameCoverCapture.remoteToken());
        window("another.app","AnotherActivity",t,0,3);
        assertEquals("",GameCoverCapture.remoteToken());
        GameCoverCapture.begin(game,0,"content://game",t);
        window(pkg,act,t,0,9);
        assertNotEquals(session,GameCoverCapture.remoteToken());
        try{GameCoverCapture.manual(session,0,()->true);fail();}catch(PhoneSetupConfig.InputError expected){}
        GameCoverCapture.stop();
        assertEquals("",GameCoverCapture.remoteToken());
    }
    @Test @Config(sdk=28) public void oldAndroidSkipsWindowCapture(){
        PhoneRemoteAccessibility.connected=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        GameCoverCapture.begin(game,0,"content://game",SystemClock.uptimeMillis());
        assertEquals("",GameCoverCapture.remoteToken());
    }
    @Test public void retroWindowOnlyAndRevoke(){
        PhoneRemoteAccessibility.connected=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        GameCoverCapture.enabled(app,false);
        GameLibrary.Game retro=new GameLibrary.Game("retro-"+"b".repeat(36),"示例","","SFC","RetroArch",false);
        long t=SystemClock.uptimeMillis();
        GameCoverCapture.begin(retro,2,"content://sfc",t);
        window(RetroGames.PACKAGE,"MainActivity",t,2,7);
        assertEquals("",GameCoverCapture.remoteToken());
        window(RetroGames.PACKAGE,RetroGames.ACTIVITY,t,2,9);
        assertFalse(GameCoverCapture.remoteToken().isEmpty());
        window(RetroGames.PACKAGE,RetroGames.ACTIVITY,t,2,11);
        assertEquals("",GameCoverCapture.remoteToken());
    }
    @Test public void editorToggleAppliesGlobally(){
        android.content.Intent i=new android.content.Intent(app,GameMetadataEditorActivity.class).putExtra("id",game.id);
        try(var controller=Robolectric.buildActivity(GameMetadataEditorActivity.class,i).setup()){
            android.widget.TextView toggle=controller.get().getWindow().getDecorView().findViewWithTag("game-editor:autocover");
            assertNotNull(toggle);
            assertTrue(toggle.performClick());
            assertFalse(GameCoverCapture.enabled(app));
            assertTrue(toggle.getText().toString().contains("已关闭"));
            assertTrue(toggle.performClick());
            assertTrue(GameCoverCapture.enabled(app));
        }
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void jpegRoundTripCoverAndHero()throws Exception{
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(1920,1080,android.graphics.Bitmap.Config.ARGB_8888);
        assertNull(GameCoverCapture.encode(bitmap,false));
        int[] row=new int[1920];
        for(int x=0;x<row.length;x++)row[x]=(x/30)%2==0?0xffeeca20:0xff2055be;
        for(int y=0;y<1080;y++)bitmap.setPixels(row,0,1920,0,y,1920,1);
        GameCoverCapture.Score score=GameCoverCapture.encode(bitmap,false);
        assertNotNull(score);
        GameCoverCapture.Auto plan=new GameCoverCapture.Auto(0,false);
        plan.published(first,score.value);
        assertNull(GameCoverCapture.encode(bitmap,false,false,plan));
        String key=GameMetadata.importImage(app,new java.io.ByteArrayInputStream(score.jpeg));
        assertTrue(library.capturedArt(game,key,false,()->true));
        for(String suffix:new String[]{"-hero","-cover"}){
            try(java.io.InputStream in=GameImageLoader.openLocal(app,library.lookup(game.id).artKey+suffix)){
                assertArrayEquals(score.jpeg,in.readAllBytes());
            }
        }
        android.graphics.Bitmap decoded=android.graphics.BitmapFactory.decodeByteArray(score.jpeg,0,score.jpeg.length);
        assertEquals(1280,decoded.getWidth());
        assertEquals(720,decoded.getHeight());
    }
    @Test public void samplingAnchoredToWindowForOneMinute(){
        GameCoverCapture.Auto a=new GameCoverCapture.Auto(2300,false);
        long now=2300;
        for(int i=1;i<=12;i++){
            long due=a.nextAt(now);
            assertEquals(2300+5000*i,due);
            now=due+3500;
        }
        assertEquals(-1,a.nextAt(62300));
        assertEquals(-1,a.nextAt(now));
    }
    @Test public void slowWorkSkipsTicksWithoutBacklog(){
        GameCoverCapture.Auto a=new GameCoverCapture.Auto(100,true);
        assertEquals(15100,a.nextAt(12400));
        assertEquals(60100,a.nextAt(60099));
        assertEquals(-1,a.nextAt(60101));
    }
    @Test public void onlySuccessfulWritesAdvanceScore(){
        GameCoverCapture.Auto a=new GameCoverCapture.Auto(0,false);
        assertFalse(a.improves(-1));
        assertTrue(a.improves(860));
        assertEquals(10000,a.nextAt(5250));
        assertTrue(a.improves(315));
        a.published(first,315);
        assertFalse(a.improves(375));
        assertTrue(a.improves(376));
        a.published(second,749);
        assertTrue(a.improves(750));
        a.published(first,750);
        assertEquals(-1,a.nextAt(17500));
    }
    @Test public void retroKeepsFlatFrameFilterButAcceptsPixelArt(){
        int[] pixels=new int[64*36];
        assertEquals(-1,GameFrameScore.rank(pixels,false,true));
        for(int y=0;y<36;y++)for(int x=0;x<64;x++)pixels[y*64+x]=x%6==0?-1:0;
        // Thin stripes still fail the dominant-color guard, regardless of the rank threshold.
        assertEquals(-1,GameFrameScore.rank(pixels,false,true));
        for(int y=0;y<36;y++)for(int x=0;x<64;x++)pixels[y*64+x]=x%11<3?-1:0;
        int score=GameFrameScore.rank(pixels,false,true);
        assertEquals(265,score);
        assertEquals(-1,GameFrameScore.rank(pixels,false,false));
        GameCoverCapture.Auto a=new GameCoverCapture.Auto(0,true);
        a.published(first,score);
        assertEquals(10000,a.nextAt(5200));
        a.published(second,550);
        assertEquals(-1,a.nextAt(10200));
    }
    @Test public void sameLaunchMayUpgradeAndNextLaunchMustPreserve()throws Exception{
        assertTrue(library.capturedArt(game,first,false,null,()->true));
        assertFalse(library.capturedArt(game,second,false,first,()->false));
        assertEquals(first,library.lookup(game.id).artKey);
        assertTrue(library.capturedArt(game,second,false,first,()->true));
        assertFalse(library.capturedArt(game,first,false,null,()->true));
        assertEquals(second,library.lookup(game.id).artKey);
    }
    @Test public void manualChangeWinsBetweenEligibilityAndWrite()throws Exception{
        assertTrue(library.capturedArt(game,first,false,null,()->true));
        library.localArt(game,second);
        assertFalse(library.capturedArt(game,"local-"+"c".repeat(64),false,first,()->true));
        assertEquals(second,library.lookup(game.id).artKey);
    }
    private GameCoverCapture startWindow(){
        PhoneRemoteAccessibility.connected=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        library.bind(game,android.net.Uri.parse("content://game"));
        long t=SystemClock.uptimeMillis();
        GameCoverCapture.begin(game,0,"content://game",t);
        window(EmulatorCompatibility.EDEN,GameCoverCapture.EDEN_ACTIVITY,t,0,9);
        return ReflectionHelpers.getStaticField(GameCoverCapture.class,"current");
    }
    private void flushWorker()throws Exception{
        java.util.concurrent.ExecutorService io=ReflectionHelpers.getStaticField(GameCoverCapture.class,"IO");
        io.submit(()->{}).get(5,java.util.concurrent.TimeUnit.SECONDS);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    @Test public void existingCoverSkipsAutoAndStillAllowsRemoteSession()throws Exception{
        library.localArt(game,first);
        startWindow();
        flushWorker();
        String token=GameCoverCapture.remoteToken();
        assertFalse(token.isEmpty());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(65));
        assertEquals(token,GameCoverCapture.remoteToken());
        assertEquals(first,library.lookup(game.id).artKey);
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void earlyExitKeepsFirstSuccessfulJpeg()throws Exception{
        GameCoverCapture session=startWindow();
        flushWorker();
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(640,360,android.graphics.Bitmap.Config.ARGB_8888);
        image.eraseColor(0xff556677);
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,out));
        image.recycle();
        GameCoverCapture.Score frame=new GameCoverCapture.Score(out.toByteArray(),360);
        ReflectionHelpers.callInstanceMethod(session,"save",ReflectionHelpers.ClassParameter.from(int.class,0),
                ReflectionHelpers.ClassParameter.from(GameCoverCapture.Score.class,frame),
                ReflectionHelpers.ClassParameter.from(java.util.function.BooleanSupplier.class,null));
        flushWorker();
        GameCoverCapture.Auto plan=ReflectionHelpers.getField(session,"auto");
        assertEquals(360,plan.score);
        assertNotNull(plan.key);
        GameCoverCapture.stop();
        assertEquals(plan.key,new GameLibrary(app).lookup(game.id).artKey);
        try(java.io.InputStream in=GameImageLoader.openLocal(app,plan.key+"-cover")){
            assertArrayEquals(frame.jpeg,in.readAllBytes());
        }
    }
}
