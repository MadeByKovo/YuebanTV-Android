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
        shadows={OpenRotation304Test.Inventory.class,OpenRotation304Test.Foreground.class,
                HomeHandoff284Test.Focused.class,MirrorReturn273Test.Transport.class,
                OpenRotation304Test.Commands.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class OpenRotation304Test {
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private final Display source=dm.getDisplay(0);
    private final SharedPreferences records=app.getSharedPreferences("home_wired_rotation",0);
    private final String key="0:"+source.getName();
    private static final List<String> writes=new CopyOnWriteArrayList<>();
    private static volatile String lock;
    private static volatile Runnable beforeWrite;
    private static int reads;
    private static boolean hidden,paired;
    private static HomeActivity foreground;
    private WiredHomeRotation watcher;
    private int output;
    private long connection;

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
    @Before public void setup()throws Exception{
        hidden=true;
        paired=true;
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
        assertEquals(1,add("panel",1,Display.STATE_OFF));
        output=add("confirmed",2,Display.STATE_ON);
        ShadowDisplayManager.setSupportedModes(output,Display.Mode.class
                .getConstructor(int.class,int.class,int.class,float.class).newInstance(0,1920,1080,60f));
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        new HomeStore(app).homeOrientation(1);
        defaultHome(HomeActivity.class.getName());
        foreground=Robolectric.buildActivity(HomeActivity.class).get();
        assertTrue(WiredHomeRotation.innerHomeFocused());
        connection=DisplaySession.connection(app);
        watcher=WiredHomeRotation.install(app);
        drain();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
    }
    @After public void cleanup()throws Exception{
        foreground=null;
        if(watcher!=null){
            dm.unregisterDisplayListener(watcher);
            ((HomeRotation)getField(watcher,"rotation")).release();
            drain();
        }
        setStaticField(SamsungCoverHardware.class,"applied",null);
    }
    private void refresh()throws Exception{
        watcher.schedule();
        drain();
    }
    private void verifyOpen()throws Exception{
        DisplayRoute route=DisplayRoute.read(app);
        assertEquals(hidden,route.localDisplay(1)==null);
        assertFalse(route.localPeer(0));
        assertTrue(route.confirmed());
        SamsungMirrorFit fit=SamsungMirrorFit.select(foreground,route,output);
        assertEquals(hidden?SamsungMirrorFit.UNFOLDED:SamsungMirrorFit.OPEN,fit);
        SamsungCoverHardware.remember(output,connection,fit);
        refresh();
        assertTrue(watcher.holds(source));
        assertEquals(List.of("lock 1"),writes);
    }
    private void leaveHome()throws Exception{
        foreground=null;
        watcher.windowChanged();
        watcher.onDisplayChanged(0);
        drain();
        assertFalse(WiredHomeRotation.innerHomeFocused());
        assertTrue(watcher.holds(source));
        assertEquals(List.of("lock 1"),writes);
        assertEquals("lock 1",lock);
    }
    private void unplug()throws Exception{
        ShadowDisplayManager.removeDisplay(output);
        drain();
        assertFalse(DisplaySession.sameConnection(connection));
        assertFalse(records.contains(key));
        assertFalse(watcher.holds(source));
    }
    @Test public void hiddenPanelKeepsLandscapeForSystemSettingsUntilUnplug()throws Exception{
        verifyOpen();
        assertEquals("lock 0|lock 1",records.getString(key,null));
        leaveHome();
        unplug();
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
    @Test public void visibleSleepingPanelKeepsLandscapeForPlayerThenRestoresFree()throws Exception{
        hidden=false;
        lock="free";
        verifyOpen();
        assertEquals("free|lock 1",records.getString(key,null));
        leaveHome();
        unplug();
        assertEquals(List.of("lock 1","free"),writes);
    }
    @Test public void userRotationChangeWinsAtDisconnect()throws Exception{
        verifyOpen();
        leaveHome();
        lock="lock 3";
        refresh();
        unplug();
        assertEquals("lock 3",lock);
        assertEquals(List.of("lock 1"),writes);
    }
    @Test public void sizeOnlyReceiptAndStaleOpenReceiptCannotAcquireRotation()throws Exception{
        SamsungCoverHardware.remember(output,connection);
        refresh();
        assertFalse(watcher.holds(source));
        SamsungCoverHardware.remember(output,connection+1,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
    }
    @Test public void manualRotationAndFollowSystemDoNotBorrowTheLock()throws Exception{
        app.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",true).commit();
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertFalse(watcher.holds(source));
        new HomeStore(app).homeOrientation(0);
        refresh();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
    }
    @Test public void defaultHomeAndPairedControllerAreBothRequired()throws Exception{
        defaultHome(SplitHomeActivity.class.getName());
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertFalse(watcher.holds(source));
        defaultHome(HomeActivity.class.getName());
        paired=false;
        refresh();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
    }
    @Test public void unplugBeforeTheDelayedLockCancelsTheWrite()throws Exception{
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        watcher.schedule();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(watcher.holds(source));
        unplug();
        assertTrue(writes.isEmpty());
    }
    @Test public void lateReceiptWhileHomeIsPausedCannotStartALock()throws Exception{
        foreground=null;
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
    }
    @Test public void systemSizePreferenceCannotBorrowTheLock()throws Exception{
        app.getSharedPreferences("mirror_output",0).edit()
                .putString(MirrorSettings.key(dm.getDisplay(output)),"system").commit();
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertFalse(watcher.holds(source));
        assertTrue(writes.isEmpty());
    }
    @Test public void previousWindowLockIsRestoredBeforeTheSessionSamplesIt()throws Exception{
        HomeRotation temporary=getField(foreground,"homeRotation");
        setField(temporary,"target",source);
        setField(temporary,"requested",1);
        lock="lock 1";
        SharedPreferences previous=app.getSharedPreferences("home_display_rotation",0);
        previous.edit().putString(key,"lock 0|lock 1").commit();
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertFalse(previous.contains(key));
        assertEquals("lock 0|lock 1",records.getString(key,null));
        assertEquals(List.of("lock 0","lock 1"),writes);
        unplug();
        assertEquals(List.of("lock 0","lock 1","lock 0"),writes);
    }
    private void revokedDuringWriteDiscovery(Runnable revoke)throws Exception{
        beforeWrite=()->{
            revoke.run();
            // The user independently selected the exact lock we intended.
            // A prepared record alone cannot authorize undoing that change.
            lock="lock 1";
        };
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertTrue(reads>0);
        assertNull(beforeWrite);
        assertTrue(writes.isEmpty());
        assertFalse(records.contains(key));
        unplug();
        assertEquals("lock 1",lock);
        assertTrue(writes.isEmpty());
    }
    @Test public void switchingToSystemSizeDuringDiscoveryCannotClaimAUserLock()throws Exception{
        String preference=MirrorSettings.key(dm.getDisplay(output));
        revokedDuringWriteDiscovery(()->app.getSharedPreferences("mirror_output",0)
                .edit().putString(preference,"system").commit());
    }
    @Test public void manualRotationDuringDiscoveryCannotClaimAUserLock()throws Exception{
        revokedDuringWriteDiscovery(()->app.getSharedPreferences("manual_rotation",0)
                .edit().putBoolean("enabled",true).commit());
    }
    @Test public void systemSizeDuringDiscoveryCancelsEvenWhenLockItselfIsUnchanged()throws Exception{
        String preference=MirrorSettings.key(dm.getDisplay(output));
        beforeWrite=()->app.getSharedPreferences("mirror_output",0).edit().putString(preference,"system").commit();
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertNull(beforeWrite);
        assertEquals("lock 0",lock);
        assertTrue(writes.isEmpty());
        assertFalse(records.contains(key));
    }
    @Test public void userChangingOnlyTheLockDuringDiscoveryWins()throws Exception{
        beforeWrite=()->lock="free";
        SamsungCoverHardware.remember(output,connection,SamsungMirrorFit.UNFOLDED);
        refresh();
        assertNull(beforeWrite);
        assertTrue(writes.isEmpty());
        assertFalse(records.contains(key));
        unplug();
        assertEquals("free",lock);
    }
    @Test public void multipleFocusChangesNeverReclaimTheUsersNewDirection()throws Exception{
        HomeActivity home=foreground;
        verifyOpen();
        leaveHome();
        lock="free";
        foreground=home;
        watcher.windowChanged();
        drain();
        foreground=null;
        watcher.windowChanged();
        drain();
        unplug();
        assertEquals(List.of("lock 1"),writes);
        assertEquals("free",lock);
    }
    @Test public void litCoverWithoutAControllerEndsTheBackgroundOpenLock()throws Exception{
        verifyOpen();
        leaveHome();
        hidden=false;
        shadowOf(dm.getDisplay(1)).setState(Display.STATE_ON);
        watcher.onDisplayChanged(1);
        drain();
        assertTrue(DisplayRoute.read(app).localPeer(0));
        assertFalse(CoverSession.controlsOutput(output));
        assertFalse(watcher.holds(source));
        assertFalse(records.contains(key));
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
    @Test public void sameNumberReconnectionCannotReuseTheOldOpenReceipt()throws Exception{
        verifyOpen();
        leaveHome();
        // Removal arrives when the new output already occupies the same ID.
        DisplaySession session=getStaticField(DisplaySession.class,"current");
        session.onDisplayRemoved(output);
        watcher.onDisplayRemoved(output);
        drain();
        assertFalse(DisplaySession.sameConnection(connection));
        assertEquals(output,DisplayRoute.read(app).id());
        assertFalse(watcher.holds(source));
        assertFalse(records.contains(key));
        assertEquals(List.of("lock 1","lock 0"),writes);
    }
}
