package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import com.limelight.Game;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.video.CrashListener;
import com.limelight.binding.video.MediaCodecDecoderRenderer;
import com.limelight.binding.video.PerfOverlayListener;
import com.limelight.nvstream.ConnectionContext;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.GameGestures;
import com.limelight.utils.UiHelper;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, shadows={StreamCancellation264Test.Server.class, StreamCancellation264Test.Native.class,
        StreamCancellation264Test.Video.class, StreamCancellation264Test.Input.class,
        StreamCancellation264Test.Status.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class StreamCancellation264Test {
    // Keep the real connection thread, stream negotiation, semaphore and Activity callbacks.
    // Replace the host transport, ARM library and hardware. No network requests are made.
    private static class Run {
        final List<String> calls=new CopyOnWriteArrayList<>();
        final CountDownLatch entered=new CountDownLatch(1), proceed=new CountDownLatch(1);
        String block;
        int nativeResult;
        void record(String phase) {
            calls.add(phase);
            if (!phase.equals(block)) return;
            entered.countDown();
            // Even if interrupted, return a late success to exercise the cancellation guards.
            for (;;) {
                try {
                    if (!proceed.await(8,TimeUnit.SECONDS)) calls.add("timeout");
                    return;
                } catch (InterruptedException ignored) {}
            }
        }
        void awaitBlocked() throws InterruptedException {
            assertTrue(calls.toString(),entered.await(6,TimeUnit.SECONDS));
        }
        int count(String event) { return Collections.frequency(calls,event); }
    }
    private static Run run;

    @Implements(NvHTTP.class)
    public static class Server {
        @Implementation protected String getServerInfo(boolean likelyOnline) {
            run.record("info");
            return "<root status_code=\"200\"><uniqueid>pc-a</uniqueid><appversion>7.1.0.0</appversion>"+
                    "<PairStatus>1</PairStatus><currentgame>7</currentgame>"+
                    "<state>SUNSHINE_SERVER_BUSY</state><HttpsPort>47984</HttpsPort></root>";
        }
        @Implementation protected boolean launchApp(ConnectionContext c,String verb,int id,boolean hdr) {
            run.record(verb);
            return true;
        }
        @Implementation protected boolean quitApp() { run.record("quit"); return true; }
        @Implementation protected void cancelPendingRequests() { run.record("cancel"); }
    }
    @Implements(MoonBridge.class)
    public static class Native {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static int startConnection(String address,String app,String gfe,String rtsp,
                int codec,int width,int height,int fps,int bitrate,int packet,int remote,int audio,int formats,
                int refresh,byte[] key,byte[] iv,int caps,int space,int range) {
            run.record("native");
            return run.nativeResult;
        }
        @Implementation protected static void interruptConnection() {
            run.record("interrupt");
            run.proceed.countDown();
        }
        @Implementation protected static void stopConnection() { run.record("stop"); }
        @Implementation protected static void cleanupBridge() { run.record("cleanup"); }
    }
    @Implements(MediaCodecDecoderRenderer.class)
    public static class Video {
        @Implementation protected void __constructor__(Activity a,PreferenceConfiguration prefs,
                CrashListener listener,int count,boolean metered,boolean hdr,String gl,PerfOverlayListener perf) {}
        @Implementation protected int getCapabilities() { return 0; }
        @Implementation protected void prepareForStop() { run.record("videoStop"); }
    }
    @Implements(ControllerHandler.class)
    public static class Input {
        @Implementation protected void __constructor__(Activity a,NvConnection c,GameGestures g,PreferenceConfiguration p) {}
        @Implementation protected void stop() { run.record("inputStop"); }
    }
    @Implements(UiHelper.class)
    public static class Status {
        @Implementation protected static void setGameModeStatus(Context c,boolean streaming,boolean interruptible) {
            run.record(!streaming?"ended":interruptible?"connecting":"connected");
        }
    }

    private final List<NvConnection> attempts=new ArrayList<>();
    private AndroidCryptoProvider crypto;
    private Semaphore gate;
    private MediaCodecDecoderRenderer video;

    @Before public void setUp() {
        run=new Run();
        gate=ReflectionHelpers.getStaticField(NvConnection.class,"connectionAllowed");
        assertEquals(1,gate.availablePermits());
        crypto=new AndroidCryptoProvider(RuntimeEnvironment.getApplication());
        video=new MediaCodecDecoderRenderer(null,null,null,0,false,false,null,null);
    }
    @After public void tearDown() throws Exception {
        run.proceed.countDown();
        for (NvConnection c:attempts) { c.stop(); join(c); }
        assertEquals(run.calls.toString(),1,gate.availablePermits());
        assertFalse(run.calls.contains("timeout"));
        assertFalse(run.calls.contains("quit"));
        assertFalse(run.calls.contains("launch"));
        assertFalse(run.calls.contains("stageFailed"));
    }
    private NvConnection attempt(boolean resume) {
        StreamConfiguration config=new StreamConfiguration.Builder()
                .setApp(new NvApp("串流",resume?7:8,false))
                .setAudioConfiguration(new MoonBridge.AudioConfiguration(2,3))
                .setRemoteConfiguration(StreamConfiguration.STREAM_CFG_LOCAL).build();
        NvConnection c=new NvConnection(RuntimeEnvironment.getApplication(),
                new ComputerDetails.AddressTuple("192.0.2.8",47989),47984,"test-client",config,
                crypto,crypto.getClientCertificate(),resume?"pc-a":null);
        attempts.add(c);
        return c;
    }
    private void start(NvConnection c) {
        c.start(null,video,(NvConnectionListener) Proxy.newProxyInstance(
                NvConnectionListener.class.getClassLoader(),new Class<?>[]{NvConnectionListener.class},
                (proxy,method,args)->{run.record(method.getName()); return null;}));
    }
    private static void join(NvConnection c) throws Exception {
        Thread t=ReflectionHelpers.getField(c,"starter");
        if (t!=null) { t.join(6000); assertFalse("Connection worker still alive",t.isAlive()); }
    }

    @Test public void stopBeforeStartForbidsASecondAttempt() throws Exception {
        NvConnection c=attempt(true);
        c.stop(); c.stop(); start(c); join(c);
        assertTrue(run.calls.toString(),run.calls.isEmpty());
    }
    private void cancelDuring(String phase,boolean resume) throws Exception {
        run.block=phase;
        NvConnection c=attempt(resume);
        start(c);
        run.awaitBlocked();
        c.cancelPending();
        assertEquals(1,run.count("cancel"));
        run.proceed.countDown();
        join(c);
        c.stop(); c.stop();
        assertEquals(1,run.count("cancel"));
        assertEquals("resume".equals(phase)?1:0,run.count("resume"));
        assertEquals(0,run.count("stageComplete"));
        assertEquals(0,run.count("native"));
        assertEquals(0,run.count("interrupt"));
    }
    @Test public void lateInfoCannotResume() throws Exception { cancelDuring("info",true); }
    @Test public void lateInfoCannotReplaceExistingGame() throws Exception { cancelDuring("info",false); }
    @Test public void lateResumeResponseCannotStartNative() throws Exception { cancelDuring("resume",true); }

    @Test public void cancelledWaiterCannotStopOwnerOrReleaseItsPermit() throws Exception {
        NvConnection owner=attempt(true),waiter=attempt(true);
        start(owner); join(owner);
        assertEquals(run.calls.toString(),0,gate.availablePermits());
        start(waiter);
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        while (!gate.hasQueuedThreads() && System.nanoTime()<deadline) Thread.sleep(5);
        assertTrue(gate.hasQueuedThreads());
        waiter.stop(); join(waiter);
        assertEquals(0,gate.availablePermits());
        assertEquals(0,run.count("interrupt"));
        assertEquals(0,run.count("stop"));
        owner.stop(); owner.stop(); waiter.stop();
        assertEquals(1,run.count("native"));
        assertEquals(1,run.count("interrupt"));
        assertEquals(1,run.count("stop"));
        assertEquals(1,run.count("cleanup"));
    }
    @Test public void failedStartReleasesExactlyOnce() throws Exception {
        run.nativeResult=-1;
        NvConnection c=attempt(true);
        start(c); join(c); c.stop(); c.stop();
        assertEquals(1,run.count("cleanup"));
        assertEquals(0,run.count("interrupt"));
        assertEquals(0,run.count("stop"));
    }
    private void stopDuringNative(int result) throws Exception {
        run.block="native"; run.nativeResult=result;
        NvConnection c=attempt(true);
        start(c); run.awaitBlocked();
        c.stop(); join(c); c.stop();
        assertEquals(1,run.count("interrupt"));
        assertEquals(1,run.count("cleanup"));
        assertEquals(result==0?1:0,run.count("stop"));
    }
    @Test public void interruptedNativeFailureReleasesExactlyOnce() throws Exception { stopDuringNative(-1); }
    @Test public void interruptedNativeSuccessGetsStopped() throws Exception { stopDuringNative(0); }

    private Game player(NvConnection c) {
        Game game=Robolectric.buildActivity(Game.class).get();
        PreferenceConfiguration prefs=new PreferenceConfiguration();
        ReflectionHelpers.setField(game,"conn",c);
        ReflectionHelpers.setField(game,"prefConfig",prefs);
        ReflectionHelpers.setField(game,"decoderRenderer",video);
        ReflectionHelpers.setField(game,"controllerHandler",new ControllerHandler(game,c,game,prefs));
        ReflectionHelpers.setField(game,"surfaceCreated",true);
        return game;
    }
    @Test public void finishDuringInfoCancelsBeforePauseAndIsSafeBeforeSetup() throws Exception {
        Game empty=Robolectric.buildActivity(Game.class).get();
        empty.finish();
        empty.surfaceChanged(null,0,0,0);
        run.block="info";
        NvConnection c=attempt(true);
        Game game=player(c);
        game.surfaceChanged(null,0,0,0);
        run.awaitBlocked();
        game.finish();
        assertEquals(1,run.count("cancel"));
        run.proceed.countDown();
        join(c);
        assertEquals(0,run.count("resume"));
        assertEquals(0,run.count("native"));
        game.surfaceDestroyed(null);
        assertEquals(1,run.count("ended"));
    }
    @Test public void surfaceLossWhileConnectingCancelsAndIgnoresLateCallbacks() throws Exception {
        run.block="resume";
        NvConnection c=attempt(true);
        Game game=player(c);
        game.surfaceChanged(null,0,0,0);
        run.awaitBlocked();
        assertTrue(ReflectionHelpers.<Boolean>getField(game,"connecting"));
        game.surfaceDestroyed(null);
        assertEquals(1,run.count("cancel"));
        run.proceed.countDown();
        join(c);
        game.connectionStarted();
        game.connectionTerminated(-1);
        game.stageFailed("video",0,0);
        game.surfaceChanged(null,0,0,0);
        game.connectionStatusUpdate(1);
        game.displayMessage("late");
        game.rumble((short)0,(short)0,(short)0);
        shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.SECONDS);
        assertFalse(ReflectionHelpers.<Boolean>getField(game,"connecting"));
        assertFalse(ReflectionHelpers.<Boolean>getField(game,"connected"));
        assertEquals(0,run.count("native"));
        assertEquals(1,run.count("connecting"));
        assertEquals(1,run.count("ended"));
        assertEquals(1,run.count("inputStop"));
        assertEquals(1,run.count("videoStop"));
        assertEquals(0,run.count("connected"));
    }
}
