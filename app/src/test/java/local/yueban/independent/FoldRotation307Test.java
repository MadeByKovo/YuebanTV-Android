package local.yueban.independent;

import android.app.Activity;
import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import java.util.List;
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

/** The launcher already shows a landscape activity, but the user's lock
 * is still portrait. Exercise the real wired watcher, queue and restore. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="w960dp-h540dp-land-mdpi",
        shadows={FoldRotation307Test.Inventory.class,FoldRotation307Test.Foreground.class,
                HomeHandoff284Test.Focused.class,MirrorReturn273Test.Transport.class,
                FoldRotation307Test.Commands.class, FoldRotation307Test.Owner.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class FoldRotation307Test {
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private final Display source=dm.getDisplay(0);
    private final SharedPreferences records=app.getSharedPreferences("home_wired_rotation",0);
    private final String key="0:"+source.getName();
    private static final List<String> writes=new CopyOnWriteArrayList<>();
    private static volatile String lock;
    private static volatile Runnable beforeWrite;
    private static int reads;
    private static boolean hidden,paired,attached;
    private static long serial;
    private static HomeActivity foreground;
    private WiredHomeRotation watcher;
    private static int output;
    private long connection;

    @Implements(value=CoverSession.class,isInAndroidSdk=false)
    public static class Owner {
        @Implementation protected static boolean active(){return attached;}
        @Implementation protected static boolean mirroring(){return attached;}
        @Implementation protected static boolean controlsOutput(int id){return attached && id==output;}
        @Implementation protected static boolean controlsOutput(int id,long token){return token==serial && controlsOutput(id);}
        @Implementation protected static long outputLease(int id){return controlsOutput(id)?serial:-1;}
    }

    @Implements(value=DisplayInventory.class,isInAndroidSdk=false)
    public static class Inventory {
        @Implementation protected static Display[] visible(Context context){
            return hidden?SamsungMirrorFit300Test.Hidden.visible(context)
                    :context.getSystemService(DisplayManager.class).getDisplays();
        }
        @Implementation protected static String type(String info,String name){
            return SamsungReconnect300Test.Evidence.type(info,name);
        }
        @Implementation protected static int connection(Display display){
            return SamsungReconnect300Test.Evidence.connection(display);
        }
    }
    @Implements(value=PhoneRemoteInput.class,isInAndroidSdk=false)
    public static class Foreground {
        @Implementation protected static Activity televisionActivity(int id,boolean homeOnly){
            return id==0?foreground:null;
        }
    }
    @Implements(value=WirelessAdbClient.class,isInAndroidSdk=false)
    public static class Commands {
        @Implementation protected void __constructor__(Context context,boolean existingOnly){}
        @Implementation protected static boolean hasSavedIdentity(Context context){return paired;}
        @Implementation protected void runDisplayOperation(int port,WirelessAdbClient.DisplayOperation operation)throws Exception{
            // Let discovery of the write transport finish after the user
            // changes preferences. The read transport has already closed.
            if(reads>0 && beforeWrite!=null){
                beforeWrite.run();
                beforeWrite=null;
            }
            operation.run(command->{
                String prefix="wm user-rotation -d 0";
                if(command.equals(prefix)){reads++;return lock;}
                assertTrue(command,command.startsWith(prefix+" "));
                lock=command.substring(prefix.length()+1);
                writes.add(lock);
                return "";
            });
        }
    }

    private void defaultHome(String name){
        ResolveInfo r=new ResolveInfo();
        r.activityInfo=new ActivityInfo();
        r.activityInfo.packageName=app.getPackageName();
        r.activityInfo.name=name;
        r.activityInfo.exported=true;
        r.isDefault=true;
        r.priority=100;
        shadowOf(app.getPackageManager()).setResolveInfosForIntent(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),List.of(r));
    }
    private void drain()throws Exception{
        shadowOf(Looper.getMainLooper()).idleFor(1000,TimeUnit.MILLISECONDS);
        ExecutorService queue=getStaticField(HomeRotation.class,"queue");
        queue.submit(()->{}).get(8,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }
    private int add(String name,int type,int state){
        int id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",type);
        Display display=dm.getDisplay(id);
        shadowOf(display).setName(name);
        shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(display).setState(state);
        return id;
    }
    private HomeActivity home;
    private SharedPreferences window;
    @Before public void setup()throws Exception{
        hidden=false;
        paired=true;
        attached=true;
        serial=17;
        writes.clear();
        reads=0;
        beforeWrite=null;
        lock="lock 0";
        setStaticField(SamsungCoverHardware.class,"applied",null);
        ShadowBuild.setManufacturer("samsung");
        ShadowBuild.setModel("SM-F731B");
        shadowOf(source).setState(Display.STATE_ON);
        shadowOf(source).setRotation(1);
        assertTrue(HomeRotation.matches(source,1));
        assertEquals(1,add("panel",1,Display.STATE_ON));
        output=add("direct",2,Display.STATE_ON);
        ShadowDisplayManager.setSupportedModes(output,Display.Mode.class
                .getConstructor(int.class,int.class,int.class,float.class).newInstance(0,1920,1080,60f));
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        new HomeStore(app).homeOrientation(1);
        defaultHome(HomeActivity.class.getName());
        window=app.getSharedPreferences("home_display_rotation",0);
        foreground=home=Robolectric.buildActivity(HomeActivity.class).get();
        assertTrue(WiredHomeRotation.innerHomeFocused());
        connection=DisplaySession.connection(app);
        DisplayRoute route=DisplayRoute.read(app);
        assertFalse(route.confirmed());
        assertTrue(SamsungMirrorFit.product(route,output));
        assertTrue(SamsungMirrorFit.COVER.live(app,output,serial));
        watcher=WiredHomeRotation.install(app);
    }
    @After public void cleanup()throws Exception{
        foreground=null;
        if(watcher!=null){
            dm.unregisterDisplayListener(watcher);
            ((HomeRotation)getField(watcher,"rotation")).release();
            drain();
        }
        attached=false;
        setStaticField(SamsungCoverHardware.class,"applied",null);
    }
    private void refresh()throws Exception{watcher.schedule();drain();}
    private void oldWindow(){
        HomeRotation temp=getField(home,"homeRotation");
        setField(temp,"target",source);
        setField(temp,"requested",1);
        lock="lock 1";
        window.edit().putString(key,"lock 0|lock 1").commit();
    }
    private void settings()throws Exception{
        foreground=null;
        watcher.windowChanged();
        home.releaseForWiredRotation(); // onPause releases only the Activity lock
        watcher.onDisplayChanged(0);
        drain();
        System.out.println("SETTINGS lock="+lock+" writes="+writes+" restore="+records.getString(key,"none"));
        assertEquals("lock 1",lock);
        assertTrue(watcher.holds(source));
        assertFalse(window.contains(key));
    }
    private void disconnect()throws Exception{
        ShadowDisplayManager.removeDisplay(output);
        drain();
        assertFalse(DisplaySession.sameConnection(connection));
        assertFalse(watcher.holds(source));
        assertFalse(records.contains(key));
        System.out.println("UNPLUG lock="+lock+" writes="+writes);
    }
    @Test public void settingsKeepsLandscapeInsteadOfReleasingTheHomeWindowLock()throws Exception{
        oldWindow();
        refresh();
        settings();
        assertEquals("lock 0|lock 1",records.getString(key,null));
        disconnect();
        assertEquals("lock 0",lock);
    }
    @Test public void confirmedOutputHandsOffAnExistingTemporaryLockToo()throws Exception{
        shadowOf(dm.getDisplay(output)).setName("confirmed");
        oldWindow();
        refresh();
        settings();
        assertEquals("lock 0|lock 1",records.getString(key,null));
        disconnect();
        assertEquals("lock 0",lock);
    }
    @Test public void connectedAdapterWithSleepingLogicalOutputRestoresAuto()throws Exception{
        shadowOf(dm.getDisplay(output)).setName("adapter");
        shadowOf(dm.getDisplay(output)).setState(Display.STATE_OFF);
        lock="free";
        refresh();
        settings();
        disconnect();
        assertEquals(List.of("lock 1","free"),writes);
    }
    @Test public void settingsWithin650msDoesNotCancelInitialRequest()throws Exception{
        shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
        assertTrue(writes.isEmpty());
        settings();
        disconnect();
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
    @Test public void changingAppsDoesNotReapplyAfterUserTurnsOnAuto()throws Exception{
        refresh();
        settings();
        lock="free";
        foreground=home;
        watcher.windowChanged();
        drain();
        foreground=null;
        watcher.windowChanged();
        drain();
        disconnect();
        assertEquals("free",lock);
        assertEquals(List.of("lock 1"),writes);
    }
    @Test public void existingReverseLandscapeIsRespected()throws Exception{
        lock="lock 3";
        refresh();
        assertTrue(watcher.holds(source));
        assertEquals("lock 3",lock);
        disconnect();
        assertEquals("lock 3",lock);
        assertFalse(writes.contains("lock 1"));
    }
    @Test public void openThenFoldOnSameCableKeepsOriginalAndDoesNotPulsePortrait()throws Exception{
        shadowOf(dm.getDisplay(1)).setState(Display.STATE_OFF);
        attached=false;
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.OPEN);
        refresh();
        assertEquals("lock 1",lock);
        assertTrue(watcher.holds(source));
        attached=true;
        shadowOf(dm.getDisplay(1)).setState(Display.STATE_ON);
        refresh();
        assertEquals(connection,DisplaySession.observedConnection());
        settings();
        assertEquals(List.of("lock 1"),writes);
        disconnect();
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
    @Test public void initialBackgroundDoesNotBorrowButReturningHomeCanAcquire()throws Exception{
        foreground=null;
        refresh();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
        foreground=home;
        watcher.windowChanged();
        drain();
        settings();
        disconnect();
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
    @Test public void reuseOfDisplayNumberCannotKeepOrReborrowTheLockBehindAnotherApp()throws Exception{
        refresh();
        settings();
        DisplaySession session=getStaticField(DisplaySession.class,"current");
        session.onDisplayRemoved(output);
        watcher.onDisplayRemoved(output);
        drain();
        assertFalse(DisplaySession.sameConnection(connection));
        assertFalse(watcher.holds(source));
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
    @Test public void replacedPanelCannotInheritPendingCommand()throws Exception{
        shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
        serial++;
        drain();
        assertTrue(writes.isEmpty());
        assertFalse(records.contains(key));
    }
    @Test public void manualOverrideDuringDiscoveryDoesNotChangeLock()throws Exception{
        beforeWrite=()->app.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",true).commit();
        refresh();
        assertNull(beforeWrite);
        assertTrue(writes.isEmpty());
        assertFalse(records.contains(key));
    }
    @Test public void leaseLostDuringDiscoveryNeverWrites()throws Exception{
        beforeWrite=()->attached=false;
        refresh();
        assertNull(beforeWrite);
        assertTrue(writes.isEmpty());
        assertFalse(records.contains(key));
    }
    @Test public void detachedCoverReleasesWhileSettingsIsInFront()throws Exception{
        refresh();
        settings();
        attached=false;
        refresh();
        assertEquals(List.of("lock 1","lock 0"),writes);
        assertFalse(records.contains(key));
    }
    @Test public void unplugBeforeFirstWriteNeverAltersRotation()throws Exception{
        shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
        disconnect();
        assertTrue(writes.isEmpty());
    }
    private void untouched()throws Exception{
        refresh();
        assertFalse(watcher.holds(source));
        assertFalse(records.contains(key));
        assertTrue(writes.isEmpty());
    }
    @Test public void labelAloneIsInsufficient()throws Exception{
        shadowOf(dm.getDisplay(output)).setName("HDMI");
        untouched();
    }
    @Test public void unrelatedModelCannotUseProductOnlyEvidence()throws Exception{
        ShadowBuild.setModel("SM-F9460");
        untouched();
    }
    // 308: the launcher already owns a temporary 90 degree lock at HDMI attach.
    // The wired session must adopt it before onPause restores the original lock.
    @Test public void koreanFlipHandsOffWindowLockAndRestoresOnUnplug()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        settingsKeepsLandscapeInsteadOfReleasingTheHomeWindowLock();
    }
    @Test public void koreanFlipConfirmedOutputKeepsLockOutsideHome()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        confirmedOutputHandsOffAnExistingTemporaryLockToo();
    }
    @Test public void koreanFlipRapidExitKeepsPendingRotation()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        settingsWithin650msDoesNotCancelInitialRequest();
    }
    @Test public void koreanFlipSameCablePostureChange()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        openThenFoldOnSameCableKeepsOriginalAndDoesNotPulsePortrait();
    }
    @Test public void koreanFlipRespectsManualAndSystemMode()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        systemModeNoPairingManualRotationAndOtherHomeAreProtected();
    }
    @Test public void koreanFlipRevokesOnControllerLoss()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        detachedCoverReleasesWhileSettingsIsInFront();
    }
    @Test public void koreanFlipRestoresAutoThroughAdapter()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        connectedAdapterWithSleepingLogicalOutputRestoresAuto();
    }
    @Test public void anotherRegionUsesSameHandoff()throws Exception{
        ShadowBuild.setModel("SM-F7310");
        settingsKeepsLandscapeInsteadOfReleasingTheHomeWindowLock();
    }
    @Test public void longSuffixNeedsDeviceEvidence()throws Exception{
        ShadowBuild.setModel("SM-F731U1");
        ShadowBuild.setDevice("other");
        untouched();
        ShadowBuild.setDevice("b5q");
        settingsKeepsLandscapeInsteadOfReleasingTheHomeWindowLock();
    }
    @Test public void unrelatedProductsNeverQualifyByPrefixAlone()throws Exception{
        for(String model:new String[]{"SM-F731","SM-F731B2","SM-F731N-extra","SM-F731B/DS","SM-F741B"}){
            ShadowBuild.setModel(model);
            untouched();
        }
        ShadowBuild.setModel("SM-F731N");
        ShadowBuild.setManufacturer("other");
        untouched();
    }
    @Test public void secondaryCableBlocksOwnership()throws Exception{
        add("adapter",2,Display.STATE_ON);
        untouched();
    }
    @Test public void coverMustBeAttached()throws Exception{
        attached=false;
        untouched();
    }
    @Test public void systemModeNoPairingManualRotationAndOtherHomeAreProtected()throws Exception{
        String preference=MirrorSettings.key(dm.getDisplay(output));
        SharedPreferences outputPrefs=app.getSharedPreferences("mirror_output",0);
        outputPrefs.edit().putString(preference,"system").commit();
        untouched();
        outputPrefs.edit().remove(preference).commit();
        paired=false;
        untouched();
        paired=true;
        new HomeStore(app).homeOrientation(0);
        untouched();
        new HomeStore(app).homeOrientation(1);
        app.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",true).commit();
        untouched();
        app.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",false).commit();
        defaultHome(SplitHomeActivity.class.getName());
        untouched();
    }
}
