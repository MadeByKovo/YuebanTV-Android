package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import static local.yueban.independent.FeatureRuntime.Mode.*;
import static local.yueban.independent.FeatureRuntime.State.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=RemoteInput.class,qualifiers="w1920dp-h1080dp-land-mdpi",
        shadows=PosterHubTest.WindowFocusShadow.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class FeatureExtensionTest {
    private final Context app=RuntimeEnvironment.getApplication();
    private final FeatureRuntime runtime=FeatureRuntime.get(app);
    private final SharedPreferences prefs=app.getSharedPreferences("feature_modes_v1",0);
    private final AtomicInteger starts=new AtomicInteger(),stops=new AtomicInteger();
    private PageExtensions.Scope active;
    private final PageExtensions.Definition<Object> item=definition("fixture.local",(context,scope)->{
        assertSame(app,context);
        active=scope;
        starts.incrementAndGet();
        scope.onClose(stops::incrementAndGet);
        return new Object();
    });
    private final PageExtensions registry=new PageExtensions(app,item);
    private ActivityController<HomeActivity> controller;
    private HomeActivity home;
    private static PageExtensions.Definition<Object> definition(String id,PageExtensions.Start<Object> factory){
        return new PageExtensions.Definition<>(id,"模拟扩展","仅测试页面使用",factory);
    }
    private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    @After public void cleanup(){
        if(controller!=null)controller.pause().stop().destroy();
        registry.setMode(item,OFF);
        idle();
    }

    @Test public void catalogIsPassiveAndDefaultsOff(){
        assertTrue(runtime.extensions().definitions().isEmpty());
        assertEquals(5,FeatureRuntime.Feature.values().length);
        assertTrue(prefs.getAll().isEmpty());
        assertEquals(DISABLED,registry.state(item));
        assertNull(registry.acquire(item));
        assertTrue(prefs.getAll().isEmpty());
        registry.setMode(item,ON_DEMAND);
        assertEquals(IDLE,new PageExtensions(app,item).state(item));
        assertEquals(0,starts.get());assertEquals(0,stops.get());
        assertEquals(ON_DEMAND,runtime.mode(FeatureRuntime.Feature.STREAM_DISCOVERY));
        assertFalse(PhoneRemoteHost.networkRequested());
    }

    @Test public void unknownOrBackgroundPolicyCannotActivate(){
        for(String bad:new String[]{"BACKGROUND","enabled","ON_DEMAND ",""}){
            prefs.edit().putString(item.key(),bad).commit();
            assertNull(registry.acquire(item));assertEquals(DISABLED,registry.state(item));
        }
        prefs.edit().putInt(item.key(),1).commit();
        assertEquals(OFF,registry.mode(item));
        assertThrows(IllegalArgumentException.class,()->registry.setMode(item,BACKGROUND));
        assertEquals(0,starts.get());
    }

    @Test public void catalogRejectsDuplicateUnknownAndBuiltinKeys(){
        PageExtensions.Definition<Object> copy=definition(item.id,(c,s)->new Object());
        assertThrows(IllegalArgumentException.class,()->new PageExtensions(app,item,copy));
        assertThrows(IllegalArgumentException.class,()->new PageExtensions(app,definition("weather",(c,s)->new Object())));
        assertThrows(IllegalArgumentException.class,()->definition("../path",(c,s)->new Object()));
        assertThrows(UnsupportedOperationException.class,()->registry.definitions().clear());
        registry.setMode(item,ON_DEMAND);
        assertThrows(IllegalArgumentException.class,()->registry.acquire(copy));
        assertThrows(IllegalArgumentException.class,()->registry.setMode(copy,OFF));
        assertEquals(IDLE,registry.state(item));
    }

    @Test public void lastOwnerStopsOnceAndRevokedLeasesCannotCloseNewSession(){
        registry.setMode(item,ON_DEMAND);
        PageExtensions.Lease<Object> a=registry.acquire(item),b=registry.acquire(item);
        assertSame(a.value(),b.value());assertEquals(1,starts.get());
        a.close();a.close();assertNull(a.value());assertNotNull(b.value());
        assertEquals(0,stops.get());assertEquals(IN_USE,registry.state(item));
        registry.setMode(item,OFF);registry.setMode(item,OFF);
        assertEquals(1,stops.get());assertNull(b.value());
        registry.setMode(item,ON_DEMAND);
        PageExtensions.Lease<Object> fresh=registry.acquire(item);
        b.close();assertNotNull(fresh.value());assertEquals(1,stops.get());
        fresh.close();assertEquals(2,stops.get());assertEquals(IDLE,registry.state(item));
    }

    @Test public void failedStartupUnwindsInReverseAndCanRetry(){
        List<Integer> order=new ArrayList<>();
        PageExtensions.Definition<Object> broken=definition("fixture.broken",(c,s)->{
            s.onClose(()->{assertFalse(s.active());order.add(1);});
            s.onClose(()->{order.add(2);throw new IllegalStateException("test");});
            s.onClose(()->order.add(3));
            if(starts.incrementAndGet()==1)throw new java.io.IOException("test");
            return new Object();
        });
        PageExtensions ext=new PageExtensions(app,broken);
        ext.setMode(broken,ON_DEMAND);
        assertNull(ext.acquire(broken));assertEquals(IDLE,ext.state(broken));
        assertEquals(Arrays.asList(3,2,1),order);
        PageExtensions.Lease<Object> next=ext.acquire(broken);
        assertNotNull(next.value());next.close();
        assertEquals(Arrays.asList(3,2,1,3,2,1),order);
    }

    @Test public void queuedCallbacksAndLateWorkersCannotPublishAfterClose()throws Exception{
        AtomicInteger calls=new AtomicInteger();
        registry.setMode(item,ON_DEMAND);
        PageExtensions.Lease<Object> old=registry.acquire(item);
        PageExtensions.Scope stale=active;
        Thread worker=new Thread(()->stale.post(calls::incrementAndGet));
        worker.start();worker.join(3000);assertFalse(worker.isAlive());
        old.close();assertFalse(stale.active());
        assertFalse(stale.post(calls::incrementAndGet));idle();assertEquals(0,calls.get());
        PageExtensions.Lease<Object> current=registry.acquire(item);
        assertTrue(active.post(calls::incrementAndGet));idle();assertEquals(1,calls.get());
        current.close();
    }

    @Test public void startupCanRevokeItselfAndCloseLateResources(){
        PageExtensions.Definition<Object> self=definition("fixture.revoke",(context,scope)->{
            PageExtensions ext=runtime.extensions();
            PageExtensions.Definition<?> first=ext.definitions().get(0);
            assertNull(ext.acquire(first));
            scope.onClose(stops::incrementAndGet);
            ext.setMode(first,OFF);
            scope.onClose(stops::incrementAndGet);
            return new Object();
        });
        PageExtensions ext=new PageExtensions(app,self);
        ReflectionHelpers.setField(runtime,"extensions",ext);
        ext.setMode(self,ON_DEMAND);assertNull(ext.acquire(self));
        assertEquals(DISABLED,ext.state(self));assertEquals(2,stops.get());
    }

    @Test public void turningOffOneExtensionLeavesOtherAndBuiltinsAlone(){
        PageExtensions.Definition<Object> other=definition("fixture.other",(c,s)->new Object());
        PageExtensions ext=new PageExtensions(app,item,other);
        ext.setMode(item,ON_DEMAND);ext.setMode(other,ON_DEMAND);
        PageExtensions.Lease<Object> x=ext.acquire(item),y=ext.acquire(other);
        FeatureRuntime.Use discovery=runtime.acquire(FeatureRuntime.Feature.STREAM_DISCOVERY,()->{});
        ext.setMode(item,OFF);
        assertNull(x.value());assertNotNull(y.value());assertTrue(discovery.active());
        assertEquals(IN_USE,ext.state(other));assertEquals(1,stops.get());
        x.close();y.close();discovery.close();
    }

    @Test public void backgroundThreadCannotAcquireOrChangePolicy()throws Exception{
        AtomicInteger refused=new AtomicInteger();
        Thread worker=new Thread(()->{
            try{registry.setMode(item,ON_DEMAND);}catch(IllegalStateException e){refused.incrementAndGet();}
            try{registry.acquire(item);}catch(IllegalStateException e){refused.incrementAndGet();}
        });
        worker.start();worker.join(3000);
        assertEquals(2,refused.get());assertEquals(DISABLED,registry.state(item));
    }

    private void startHome(boolean poster)throws Exception{
        ReflectionHelpers.setField(runtime,"extensions",registry);
        AppleTvStyle.select(app,poster);
        new HomeStore(app).reduceMotion(true);
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=controller.get();settle();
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
    private void settings(boolean poster)throws Exception{
        startHome(poster);
        if(poster)ReflectionHelpers.callInstanceMethod(home,"go",ReflectionHelpers.ClassParameter.from(String.class,"settings"));
        else assertTrue(find("material:nav-settings").performClick());
        settle();assertTrue(find("settings:category:6").performClick());settle();
        View origin=find("setting:feature-management");assertTrue(origin.requestFocusFromTouch());
        assertEquals("6 项",ReflectionHelpers.callInstanceMethod(home,"hubValue",
                ReflectionHelpers.ClassParameter.from(String.class,"feature-management")));
        assertTrue(origin.performClick());settle();
        AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
        TextView row=dialog.getWindow().getDecorView().findViewWithTag("feature:"+item.key());
        assertNotNull(row);assertTrue(row.getText().toString().contains("已关闭"));
        assertTrue(row.requestFocusFromTouch());assertTrue(row.performClick());idle();
        assertEquals(IDLE,registry.state(item));assertTrue(row.hasFocus());
        assertTrue(row.getText().toString().contains("按需开启"));assertEquals(0,starts.get());
        assertTrue(row.performClick());idle();assertEquals(DISABLED,registry.state(item));
        dialog.cancel();settle();assertTrue(origin.hasFocus());
    }
    @Test public void classicSettingsAreMetadataOnly()throws Exception{settings(false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterSettingsAreMetadataOnly()throws Exception{settings(true);}

    @Test @Config(shadows=VisiblePosterDesktop.class) public void hiddenParentAndDetachReleaseAcrossTenRoundTrips()throws Exception{
        startHome(true);
        FrameLayout content=home.findViewById(android.R.id.content);
        FrameLayout parent=new FrameLayout(home);
        ExtensionPage<Object> page=new ExtensionPage<>(home,item);
        parent.addView(page);content.addView(parent);idle();
        assertNull(page.resource());assertEquals(0,starts.get());
        registry.setMode(item,ON_DEMAND);idle();assertEquals(0,starts.get());
        for(int i=1;i<=10;i++){
            parent.setVisibility(View.GONE);idle();
            assertNull(page.resource());assertEquals(i-1,stops.get());
            parent.setVisibility(View.VISIBLE);idle();
            assertNotNull(page.resource());assertEquals(i,starts.get());
        }
        content.removeView(parent);idle();assertNull(page.resource());
        assertEquals(10,stops.get());assertEquals(IDLE,registry.state(item));
        assertNull(ReflectionHelpers.getField(home,"extensionPages"));
    }

    @Test public void pauseAndResumeShareOneResourcePerVisibleSession()throws Exception{
        startHome(false);
        registry.setMode(item,ON_DEMAND);
        // HomeActivity replaces android.R.id.content on resume. This fixture mounts
        // on the stable decor to cover a retained page independently of re-creation.
        FrameLayout content=(FrameLayout)home.getWindow().getDecorView();
        ExtensionPage<Object> x=new ExtensionPage<>(home,item),y=new ExtensionPage<>(home,item);
        content.addView(x);content.addView(y);idle();
        assertNotNull(x.resource());assertSame(x.resource(),y.resource());
        assertEquals(1,starts.get());controller.pause();idle();
        assertNull(x.resource());assertNull(y.resource());assertEquals(1,stops.get());
        controller.resume().visible().windowFocusChanged(true);settle();
        assertNotNull(x.resource());assertSame(x.resource(),y.resource());
        assertEquals(2,starts.get());
        registry.setMode(item,OFF);assertNull(x.resource());assertNull(y.resource());
        assertEquals(2,stops.get());
        content.removeView(x);content.removeView(y);
        assertEquals(2,stops.get());
    }

    @Test public void rebuiltDesktopDoesNotRestartDetachedViews()throws Exception{
        startHome(false);
        registry.setMode(item,ON_DEMAND);
        FrameLayout content=home.findViewById(android.R.id.content);
        ExtensionPage<Object> old=new ExtensionPage<>(home,item);
        content.addView(old);idle();
        assertNotNull(old.resource());assertEquals(1,starts.get());
        controller.pause();idle();
        assertNull(old.resource());assertEquals(1,stops.get());
        controller.resume().visible().windowFocusChanged(true);settle();
        assertFalse(old.isAttachedToWindow());assertNull(old.resource());
        assertEquals(1,starts.get());assertEquals(IDLE,registry.state(item));
        FrameLayout replacement=home.findViewById(android.R.id.content);
        ExtensionPage<Object> fresh=new ExtensionPage<>(home,item);
        replacement.addView(fresh);idle();
        assertNotNull(fresh.resource());assertEquals(2,starts.get());
        replacement.removeView(fresh);assertEquals(2,stops.get());
    }

    @Test public void disablingReleasesRunningWorkerAndListener()throws Exception{
        CountDownLatch started=new CountDownLatch(1),relinquished=new CountDownLatch(1);
        AtomicInteger watchers=new AtomicInteger();
        PageExtensions.Definition<ExecutorService> worker=new PageExtensions.Definition<>(
                "fixture.work","模拟任务","只在前台启动",(context,scope)->{
            watchers.incrementAndGet();
            scope.onClose(watchers::decrementAndGet);
            ExecutorService executor=Executors.newSingleThreadExecutor();
            scope.onClose(executor::shutdownNow);
            executor.execute(()->{
                started.countDown();
                try{new CountDownLatch(1).await(10,TimeUnit.SECONDS);}
                catch(InterruptedException done){Thread.currentThread().interrupt();}
                finally{relinquished.countDown();}
            });
            return executor;
        });
        PageExtensions ext=new PageExtensions(app,worker);
        ext.setMode(worker,ON_DEMAND);assertEquals(0,watchers.get());
        PageExtensions.Lease<ExecutorService> lease=ext.acquire(worker);
        try{
            ExecutorService executor=lease.value();
            assertTrue(started.await(2,TimeUnit.SECONDS));assertEquals(1,watchers.get());
            ext.setMode(worker,OFF);
            assertTrue(relinquished.await(2,TimeUnit.SECONDS));
            assertTrue(executor.awaitTermination(2,TimeUnit.SECONDS));
            assertEquals(0,watchers.get());assertNull(lease.value());
        }finally{lease.close();}
    }
}
