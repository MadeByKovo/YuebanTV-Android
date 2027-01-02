package local.yueban.independent;

import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.Display;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Exercise production display callbacks and check() on a paused main looper.
 * Pause the IO queue at the boundary before any actual transport. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},application=RemoteInput.class,shadows={PanelInventory298.class,CoverBackTest.Peer.class,CoverBackTest.Policy.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeHandoff284Test {
    private HomeActivity home;
    private RemoteInput app;
    private DisplayManager dm;
    private CoverSession session;
    private int tv;
    private final Queue<Runnable> queue=new ArrayDeque<>();
    private final String match="a".repeat(64);
    private void ms(int ms){shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private void state(int id,boolean on){shadowOf(dm.getDisplay(id)).setState(on?Display.STATE_ON:Display.STATE_OFF);}
    private void fold(){state(0,false);state(1,true);session.onDisplayChanged(0);session.onDisplayChanged(1);}
    private void unfold(){state(0,true);state(1,false);session.onDisplayChanged(0);session.onDisplayChanged(1);}
    private void plug(){
        tv=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(dm.getDisplay(tv)).setName("HDMI");
        state(tv,true);
        shadowOf(dm.getDisplay(tv)).setFlags(Display.FLAG_PRESENTATION);
        assertEquals(tv,CoverHost.outputId(app));
    }
    @Before public void setup(){
        app=(RemoteInput)RuntimeEnvironment.getApplication();
        dm=app.getSystemService(DisplayManager.class);
        assertEquals(1,ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1));
        state(0,true);state(1,false);
        ShadowBuild.setModel("SM-F731B");
        PackageInfo p=new PackageInfo();
        p.packageName=CoverExtension.PKG;
        p.setLongVersionCode(2);
        p.applicationInfo=new ApplicationInfo(app.getApplicationInfo());
        p.applicationInfo.packageName=p.packageName;
        p.applicationInfo.metaData=new Bundle();
        p.applicationInfo.metaData.putInt(CoverV2.UI,2);
        p.applicationInfo.metaData.putInt(CoverHost.LAYOUT,0x7f030000);
        shadowOf(app.getPackageManager()).installPackage(p);
        ResolveInfo r=new ResolveInfo();
        r.activityInfo=new ActivityInfo();
        r.activityInfo.packageName=app.getPackageName();
        r.activityInfo.name=HomeActivity.class.getName();
        r.activityInfo.exported=true;
        r.isDefault=true;r.priority=100;
        shadowOf(app.getPackageManager()).setResolveInfosForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),List.of(r));
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        ms(20);
        session=callConstructor(CoverSession.class,from(RemoteInput.class,app),from(DisplayManager.class,dm));
        setStaticField(CoverSession.class,"instance",session);
        setField(session,"io",new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new LinkedBlockingQueue<>()){
            @Override public void execute(Runnable r){queue.add(r);}
        });
        ms(350);
        home=Robolectric.buildActivity(HomeActivity.class).get();
        CoverBackTest.Policy.deny=false;
        assertEquals(0,ScreenRoute.target(home));
        assertNull(shadowOf(home).getNextStartedActivity());
        assertFalse(CoverSession.active());
        assertEquals(0,queue.size());
    }
    @After public void stop(){
        SinkProduct.product=null;
        if(session!=null){
            ((Handler)getField(session,"main")).removeCallbacksAndMessages(null);
            dm.unregisterDisplayListener(session);
            app.unregisterReceiver(getField(session,"unlock"));
        }
        setStaticField(CoverSession.class,"instance",null);
    }

    // Feed the same three state transitions that HomeActivity delivers at
    // focus/pause. Exercise the actual scheduleHandoff() and handoff() calls.
    private void pauseHome(boolean previouslyFocused){
        if(previouslyFocused)home.coverHandoff.focused(ScreenRoute.target(home));
        home.coverHandoff.leavingInner(SystemClock.elapsedRealtime(),CoverHost.outputId(home));
        callInstanceMethod(home,"scheduleHandoff");
    }
    private void openedOnce(){
        var result=shadowOf(home).getNextStartedActivityForResult();
        assertNotNull("expected one Home launch",result);
        assertEquals(HomeActivity.class.getName(),result.intent.getComponent().getClassName());
        assertEquals(1,result.options.getInt("android.activity.launchDisplayId",-1));
        assertEquals(result.intent.getComponent(),shadowOf(home).getNextStartedActivity().getComponent());
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    // 295: exercise the real handoff with a visible HDMI sink. Neither a new
    // activity nor a transport job may be submitted on an ineligible phone.
    private void assertOrdinaryStartup(){
        plug();ms(350);pauseHome(true);fold();ms(3100);
        assertTrue(queue.isEmpty());
        assertFalse(CoverSession.mirroring());
        assertFalse(home.isFinishing());
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void otherModelWithRestoredSettingsCannotSubmitFold(){
        ShadowBuild.setModel("SM-F741B");
        // A restored switch and even a signed companion cannot stand in for
        // the second built-in panel on a different phone.
        ShadowDisplayManager.removeDisplay(1);
        assertEquals(2,ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",4));
        plug();ms(350);pauseHome(true);state(0,false);ms(3100);
        assertTrue(queue.isEmpty());
        assertFalse(CoverSession.mirroring());
        assertFalse(home.isFinishing());
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void identicalFoldEvidenceOnAnotherModelCanRequestOneProbe(){
        ShadowBuild.setModel("SM-F9460");
        plug();ms(350);pauseHome(true);fold();ms(400);
        assertEquals(1,queue.size());
        assertFalse(CoverSession.active());
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void validCompanionWithSwitchOffCannotSubmitFold(){
        CoverExtension.prefs(app).edit().putBoolean("enabled",false).commit();
        assertOrdinaryStartup();
    }
    @Test public void poweredPrivatePanelCannotSubmitFoldOrReconnection(){
        shadowOf(dm.getDisplay(1)).setFlags(Display.FLAG_PRIVATE);
        assertOrdinaryStartup();
        setField(session,"resume",match);
        setField(session,"resumeUntil",SystemClock.elapsedRealtime()+3500L);
        callInstanceMethod(session,"check");
        ms(4100);
        assertTrue(queue.isEmpty());
        assertFalse(CoverSession.mirroring());
    }
    @Test public void missingCompanionWithSwitchOnDoesNotBlockHome(){
        shadowOf(app.getPackageManager()).removePackage(CoverExtension.PKG);
        assertOrdinaryStartup();
    }
    @Test public void slowPanelWithoutChangedNotificationStillDefersOnce(){
        plug();ms(400);
        dm.unregisterDisplayListener(session);
        state(0,false);session.onDisplayChanged(0);
        ms(700);
        assertTrue(queue.isEmpty());
        state(1,true); // no onDisplayChanged(1) from this device
        ms(1600);
        assertEquals(1,queue.size());
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void quickFoldAtForegroundHomeDefersWithoutDuplicateLaunch(){
        plug();ms(100);pauseHome(true);fold();ms(2500);
        assertEquals(1,queue.size());
        assertSame(home,getField(session,"waitingHome"));
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void stableFoldDefersHomeToSession(){
        plug();ms(500);pauseHome(true);fold();ms(2500);
        assertEquals(1,queue.size());
        assertSame(home,getField(session,"waitingHome"));
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void coldFoldWithoutHdmiAtPauseHasNoFallback(){
        pauseHome(true);fold();ms(100);plug();ms(2500);
        assertEquals(0,queue.size());
        assertNull(shadowOf(home).getNextStartedActivity());
        assertFalse(home.coverHandoff.pending(SystemClock.elapsedRealtime()));
    }
    @Test public void quickFoldWithoutFocusedHomeDoesNotUseFallback(){
        plug();ms(100);pauseHome(false);fold();ms(2500);
        assertEquals(1,queue.size());
        assertNull(getField(session,"waitingHome"));
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void lateUnlockDuringThirdCheckDefersOnce(){
        KeyguardManager key=app.getSystemService(KeyguardManager.class);
        plug();ms(100);shadowOf(key).setKeyguardLocked(true);
        pauseHome(true);fold();ms(1000);
        assertNull(shadowOf(home).getNextStartedActivity());
        assertTrue(queue.isEmpty());
        shadowOf(key).setKeyguardLocked(false);ms(1500);
        assertEquals(1,queue.size());
        assertSame(home,getField(session,"waitingHome"));
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    @Test public void unlockBroadcastAfterLastCheckDefersOnlyOnce(){
        KeyguardManager key=app.getSystemService(KeyguardManager.class);
        plug();ms(100);shadowOf(key).setKeyguardLocked(true);
        pauseHome(true);fold();ms(2500);
        assertTrue(queue.isEmpty());
        assertTrue(home.coverHandoff.pending(SystemClock.elapsedRealtime()));
        shadowOf(key).setKeyguardLocked(false);
        app.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));ms(4000);
        assertEquals(1,queue.size());
        assertSame(home,getField(session,"waitingHome"));
        assertFalse(home.coverHandoff.pending(SystemClock.elapsedRealtime()));
        assertNull(shadowOf(home).getNextStartedActivity());
    }
    private void unlockAfterLockWithGuard(int guard){
        KeyguardManager key=app.getSystemService(KeyguardManager.class);
        plug();ms(500);shadowOf(key).setKeyguardLocked(true);
        pauseHome(true);fold();ms(2500);
        assertTrue(queue.isEmpty());
        assertTrue(home.coverHandoff.pending(SystemClock.elapsedRealtime()));
        if(guard==0){
            ResolveInfo other=new ResolveInfo();
            other.activityInfo=new ActivityInfo();
            other.activityInfo.packageName="org.example.other";
            other.activityInfo.name="org.example.other.Launcher";
            other.activityInfo.exported=true;
            other.isDefault=true;other.priority=200;
            shadowOf(app.getPackageManager()).setResolveInfosForIntent(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),List.of(other));
        }else if(guard==1){
            CoverSession.Dismissal closed=getField(session,"dismissal");
            closed.userExit(tv);
        }else{
            ShadowDisplayManager.removeDisplay(tv);
        }
        shadowOf(key).setKeyguardLocked(false);
        app.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));ms(1200);
        assertTrue(queue.isEmpty());
        assertNull(shadowOf(home).getNextStartedActivity());
        assertNull(getField(session,"waitingHome"));
    }
    @Test public void unlockRejectsChangedDefaultHome(){unlockAfterLockWithGuard(0);}
    @Test public void unlockRespectsExplicitExit(){unlockAfterLockWithGuard(1);}
    @Test public void unlockRequiresSameWiredOutput(){unlockAfterLockWithGuard(2);}
    @Test public void failedFastRequestUsesHomeFallbackExactlyOnce(){
        plug();ms(100);pauseHome(true);fold();ms(800);
        assertEquals(1,queue.size());
        assertSame(home,getField(session,"waitingHome"));
        long ticket=getField(session,"serial");
        callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,tv),
                from(String.class,""),from(int.class,0));
        ms(2500);
        openedOnce();
        assertEquals(1,queue.size());
    }
    @Test public void newOutputAfterPauseDiscardsOldFallback(){
        plug();ms(80);pauseHome(true);fold();ms(50);
        int old=tv;
        ShadowDisplayManager.removeDisplay(old);
        plug();
        assertNotEquals(old,tv);
        ms(2500);
        assertNull(shadowOf(home).getNextStartedActivity());
        assertFalse(home.coverHandoff.pending(SystemClock.elapsedRealtime()));
    }

    private void partial(int type,int flags){
        // addDisplay dispatches ADDED synchronously, before setName or setFlags.
        // The shadow omits the display type from toString on both SDKs.
        SinkProduct.product=type==2?"100":null;
        tv=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",type);
        shadowOf(dm.getDisplay(tv)).setName("HDMI");
        shadowOf(dm.getDisplay(tv)).setFlags(flags);
        state(tv,false); // wired mirror can be logically OFF
        ms(1);
        assertEquals(Display.INVALID_DISPLAY,CoverHost.outputId(app));
    }
    private void publish(){
        shadowOf(dm.getDisplay(tv)).setFlags(Display.FLAG_PRESENTATION);
        session.onDisplayChanged(tv);
        ms(3100);
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void publicWiredFlagAfterFoldCapturesOnlyTheOriginalOpenPosture(){
        partial(2,0);fold();ms(30);publish();
        assertEquals(1,queue.size());
        assertNull(getField(session,"waitingHome"));
        assertNull(shadowOf(home).getNextStartedActivity());
        for(int i=0;i<6;i++){session.onDisplayChanged(tv);ms(160);}
        assertEquals(1,queue.size());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void publicFlagJustBeforeFoldStillUsesFastPath(){
        partial(2,0);
        shadowOf(dm.getDisplay(tv)).setFlags(Display.FLAG_PRESENTATION);
        session.onDisplayChanged(tv);fold();ms(400);
        assertEquals(1,queue.size());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void missingOutputAtEarlyPollDoesNotEraseObservation(){
        partial(2,0);fold();ms(998);publish();
        assertEquals(1,queue.size());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void latePublicFlagDoesNotExtendObservation(){
        partial(2,0);fold();ms(1001);publish();
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void lateFlagOnPrivateDisplayDoesNotArm(){
        partial(2,Display.FLAG_PRIVATE);fold();ms(30);publish();
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void lateFlagOnWirelessDisplayNamedHdmiDoesNotArm(){
        partial(3,0);fold();ms(30);publish();
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void lateFlagOnVirtualDisplayNamedHdmiDoesNotArm(){
        partial(5,0);fold();ms(30);publish();
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void partialOutputAfterFoldRemainsManual(){
        fold();ms(240);partial(2,0);ms(30);publish();
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void competingWiresRevokePartialEvenWhenFirstLaterBecomesUnique(){
        partial(2,0);fold();
        int other=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(dm.getDisplay(other)).setName("HDMI");
        shadowOf(dm.getDisplay(other)).setFlags(Display.FLAG_PRESENTATION);
        ms(75);ShadowDisplayManager.removeDisplay(other);ms(75);publish();
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void partialRemovalPreventsReuseOfTheOpenPosture(){
        partial(2,0);fold();ms(30);
        ShadowDisplayManager.removeDisplay(tv);ms(20);plug();ms(2200);
        assertTrue(queue.isEmpty());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void disablingExtensionDuringObservationAbandonsIt(){
        partial(2,0);fold();
        CoverExtension.prefs(app).edit().putBoolean("enabled",false).commit();ms(200);
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();ms(20);publish();
        assertTrue(queue.isEmpty());
    }
    @Test public void nameOnlyWithoutEvidenceOfWiringCannotCapturePosture(){
        partial(2,0);
        // No product shadow here. Deliver a second event with just the display name.
        session.onDisplayAdded(tv);
        fold();ms(30);publish();
        assertTrue(queue.isEmpty());
    }
    private void otherDefault(){
        ResolveInfo other=new ResolveInfo();
        other.activityInfo=new ActivityInfo();
        other.activityInfo.packageName="org.example.other";
        other.activityInfo.name="org.example.other.Launcher";
        other.activityInfo.exported=true;
        other.isDefault=true;other.priority=200;
        shadowOf(app.getPackageManager()).setResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),List.of(other));
    }
    private void loseDefaultDuringLock(int wait){
        KeyguardManager key=app.getSystemService(KeyguardManager.class);
        plug();ms(300);shadowOf(key).setKeyguardLocked(true);
        pauseHome(true);fold();ms(wait);otherDefault();
        shadowOf(key).setKeyguardLocked(false);
        app.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));ms(3100);
        assertTrue(queue.isEmpty());
        assertNull(shadowOf(home).getNextStartedActivity());
        assertFalse(home.coverHandoff.pending(SystemClock.elapsedRealtime()));
    }
    @Test public void changedDefaultBeforeFirstCheckStopsHandoff(){loseDefaultDuringLock(100);}
    @Test public void changedDefaultBeforeSecondCheckStopsHandoff(){loseDefaultDuringLock(800);}
    @Test public void changedDefaultBeforeLastCheckStopsHandoff(){loseDefaultDuringLock(1000);}
    @Test public void changedDefaultAfterLastCheckStopsHandoff(){loseDefaultDuringLock(2500);}
    @Test public void alreadyNonDefaultStillHasCompatibleHome(){
        otherDefault();plug();ms(300);pauseHome(true);fold();ms(2500);
        assertTrue(queue.isEmpty());openedOnce();
    }
    @Test public void userLeavingAfterDeferralRevokesAutomaticFallback(){
        plug();ms(100);pauseHome(true);fold();ms(800);
        assertSame(home,getField(session,"waitingHome"));
        home.coverHandoff.cancel();
        long ticket=getField(session,"serial");
        callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,tv),
                from(String.class,""),from(int.class,0));
        ms(2500);
        assertNull(shadowOf(home).getNextStartedActivity());
    }

    @Implements(Display.class)
    public static class SinkProduct extends org.robolectric.shadows.ShadowDisplay {
        @RealObject private Display display;
        static String product;
        @Implementation(minSdk=31)
        protected android.hardware.display.DeviceProductInfo getDeviceProductInfo(){
            if(display.getDisplayId()<=1 || product==null)return null;
            return new android.hardware.display.DeviceProductInfo("TV","ABC",product,2025,
                    android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_DIRECT);
        }
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,SinkProduct.class})
    @Test public void observedModelReplacementInvalidatesOldRequestEvenOnSameNumber(){
        SinkProduct.product="100";
        try{
            plug();ms(300);pauseHome(true);fold();ms(800);
            long ticket=getField(session,"serial");
            assertTrue(CoverSession.mirroring());
            shadowOf(dm.getDisplay(tv)).setWidth(1280);
            session.onDisplayChanged(tv);ms(200);
            SinkProduct.product=null;session.onDisplayChanged(tv);
            assertEquals(ticket,(long)getField(session,"serial"));
            SinkProduct.product="200";session.onDisplayChanged(tv);
            assertFalse(CoverSession.mirroring());
            assertTrue((long)getField(session,"serial")>ticket);
            callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,tv),
                    from(String.class,"OK "+match),from(int.class,0));
            ms(2500);
            assertFalse(CoverSession.active());
            assertEquals(1,queue.size());
            assertNull(shadowOf(home).getNextStartedActivity());
        }finally{SinkProduct.product=null;}
    }
    @Test public void observedLossBeforeDebounceDropsOldNumber(){
        plug();ms(300);fold();ms(500);
        long ticket=getField(session,"serial");assertTrue(CoverSession.mirroring());
        shadowOf(dm.getDisplay(tv)).setFlags(0);
        session.onDisplayChanged(tv);
        shadowOf(dm.getDisplay(tv)).setFlags(Display.FLAG_PRESENTATION);
        session.onDisplayChanged(tv);ms(400);
        assertFalse(CoverSession.mirroring());
        assertTrue((long)getField(session,"serial")>ticket);
        assertEquals(1,queue.size());
    }

    @Implements(android.app.Activity.class)
    public static class Focused extends org.robolectric.shadows.ShadowActivity {
        @Implementation public boolean hasWindowFocus(){return true;}
    }
    private Intent failedAuto(boolean openSubmitted){
        plug();ms(100);pauseHome(true);fold();ms(800);
        assertEquals(1,queue.size());
        long ticket=getField(session,"serial");
        // The unmodified 284 fixture has no way to distinguish these phases.
        if(openSubmitted && Arrays.stream(CoverSession.class.getDeclaredFields())
                .anyMatch(f->f.getName().equals("openSent")))setField(session,"openSent",ticket);
        callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,tv),
                from(String.class,""),from(int.class,0));
        ms(100);
        Intent i=shadowOf(home).getNextStartedActivity();
        assertNotNull(i);
        assertNull(shadowOf(home).getNextStartedActivity());
        return i;
    }
    private HomeActivity coverRoot(Intent i,Bundle state){
        HomeActivity a=Robolectric.buildActivity(HomeActivity.class,i).get();
        setField(a,"mBase",a.getBaseContext().createDisplayContext(dm.getDisplay(1)));
        assertEquals(1,ScreenRoute.target(a));
        a.coverStartup.created(1,state);
        if(i.hasExtra("local.yueban.android.coverFallback")
                || (state!=null && state.containsKey("local.yueban.android.coverFallback")))
            callInstanceMethod(a.coverStartup,"source",from(Intent.class,i),from(Bundle.class,state));
        return a;
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,Focused.class})
    @Test public void compatibilityOfferIsSingleUseEvenWhenTheRootIsRebound(){
        Intent i=failedAuto(false);
        HomeActivity a=coverRoot(i,null);
        assertTrue(CoverExtension.route(a));
        assertEquals(2,queue.size());
        Bundle save=new Bundle();a.coverStartup.save(save);
        long ticket=getField(session,"serial");
        callInstanceMethod(session,"start",from(long.class,ticket),from(int.class,tv),
                from(String.class,""),from(int.class,0));
        CoverHost.reset();
        HomeActivity again=coverRoot(i,save);
        CoverExtension.route(again);
        assertEquals(2,queue.size());
        assertFalse(CoverSession.mirroring());
        CoverHost.reset();
        HomeActivity user=coverRoot(Intent.makeMainActivity(new ComponentName(app,HomeActivity.class)),null);
        CoverExtension.route(user);
        assertEquals(3,queue.size());
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,CoverBackTest.Template.class,Focused.class})
    @Test public void unconfirmedOpenShowsCompatibilityWithoutRepeatingAnOpen(){
        Intent i=failedAuto(true);
        HomeActivity a=coverRoot(i,null);
        try{
            CoverExtension.route(a);
            assertTrue(CoverHost.showing());
            assertEquals(1,queue.size());
            assertFalse(CoverSession.mirroring());
            CoverExtension.route(a);
            assertEquals(1,queue.size());
        }finally{CoverHost.reset();}
    }
    @Config(shadows={CoverBackTest.Peer.class,CoverBackTest.Policy.class,Focused.class})
    @Test public void lateFallbackDoesNotTakeOverAfterAnotherPlug(){
        Intent i=failedAuto(false);
        ShadowDisplayManager.removeDisplay(tv);ms(100);plug();ms(350);
        HomeActivity a=coverRoot(i,null);
        CoverExtension.route(a);
        assertEquals(1,queue.size());
        assertFalse(CoverSession.mirroring());
        assertFalse(CoverHost.showing());
    }
}
