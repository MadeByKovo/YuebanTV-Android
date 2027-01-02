package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.*;
import android.window.OnBackInvokedCallback;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowActivityManager;
import org.robolectric.shadows.ShadowBuild;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},application=RemoteInput.class,shadows={CoverBackTest.Inventory.class,CoverBackTest.Template.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverBackTest {
    private static KeyEvent down(int code,int device,long time){
        int source=code==KeyEvent.KEYCODE_BUTTON_B ? InputDevice.SOURCE_GAMEPAD :
                code==KeyEvent.KEYCODE_ESCAPE ? InputDevice.SOURCE_KEYBOARD : InputDevice.SOURCE_DPAD;
        return new KeyEvent(time,time,KeyEvent.ACTION_DOWN,code,0,0,device,1,0,source);
    }
    private static KeyEvent up(KeyEvent event){return KeyEvent.changeAction(event,KeyEvent.ACTION_UP);}
    private static final int[] RETURNS={KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_BUTTON_B};

    private int destination=12;
    private Object launch;
    private final List<Integer> sent=new ArrayList<>();
    private CoverV2.Back listener(){return new CoverV2.Back(()->destination,()->launch,sent::add);}

    @Test public void oneActionPerCompletedPhysicalPress(){
        CoverV2.Back back=listener();
        for(int code:RETURNS){
            sent.clear();
            KeyEvent d=down(code,8,20);
            assertTrue(back.key(d));
            assertTrue(back.key(KeyEvent.changeTimeRepeat(d,40,1)));
            assertTrue(back.key(up(down(code,9,20))));
            assertTrue(back.key(up(down(code,8,10))));
            assertTrue(sent.isEmpty());
            assertTrue(back.key(up(d)));
            assertTrue(back.key(up(d)));
            assertEquals(Arrays.asList(12),sent);
        }
        assertFalse(back.key(down(KeyEvent.KEYCODE_DPAD_CENTER,8,25)));
    }

    @Test public void canceledVirtualAndRedispatchedKeysAreConsumedWithoutSending(){
        CoverV2.Back back=listener();
        KeyEvent d=down(KeyEvent.KEYCODE_BACK,8,20);
        assertTrue(back.key(d));
        assertTrue(back.key(KeyEvent.changeFlags(up(d),KeyEvent.FLAG_CANCELED)));
        assertTrue(back.key(up(d)));
        for(int id:new int[]{-1,0}){
            KeyEvent virtual=down(KeyEvent.KEYCODE_BACK,id,25);
            assertTrue(back.key(virtual));
            assertTrue(back.key(up(virtual)));
        }
        setStaticField(PhoneRemoteInput.class,"dispatchingKey",true);
        try{
            assertTrue(back.key(d));
            back.invoke();
        }finally{setStaticField(PhoneRemoteInput.class,"dispatchingKey",false);}
        assertTrue(back.key(up(d)));
        assertTrue(sent.isEmpty());
    }

    @Test public void outputChangeAndPageSwitchDoNotRetargetHeldKeys(){
        CoverV2.Back back=listener();
        KeyEvent d=down(KeyEvent.KEYCODE_BACK,8,20);
        back.key(d);
        destination=13;
        back.key(up(d));
        back.key(d);
        destination=CoverV2.Back.LOCAL;
        back.key(up(d));
        back.key(d);
        back.pageChanged(null);
        back.key(up(d));
        assertTrue(sent.isEmpty());
        back.key(d);
        back.invoke();
        back.key(up(d));
        assertEquals(Arrays.asList(CoverV2.Back.LOCAL),sent);
    }

    @Test public void onlyTheOriginalLaunchCanCompleteAPressAcrossConfirmation(){
        CoverV2.Back back=listener();
        KeyEvent d=down(KeyEvent.KEYCODE_BUTTON_B,8,20);
        destination=CoverV2.Back.PAGE;
        launch=new Object();
        back.key(d);
        launch=null; // timed out while held
        back.key(up(d));
        launch=new Object();
        back.key(d);
        launch=new Object(); // different app
        back.pageChanged(launch);
        destination=12;
        back.key(up(d));
        assertTrue(sent.isEmpty());
        destination=CoverV2.Back.PAGE;
        back.key(d);
        back.pageChanged(launch);
        destination=12;
        launch=null;
        back.key(up(d));
        back.key(up(d));
        assertEquals(Arrays.asList(CoverV2.Back.CONFIRMED),sent);
    }

    // Supply the companion's view tags only. The actual host, panel, key
    // listener, dismissal state and framework Back callback stay in the test.
    @Implements(RemoteViews.class)
    public static class Template {
        @Implementation public View apply(Context c,ViewGroup parent){
            LinearLayout root=new LinearLayout(c);
            for(String tag:"settings status play key1 key2 key3 key4 key5 key6 key7 pad minus plus mode dpad volume".split(" ")){
                TextView key=new TextView(c);key.setTag(tag);root.addView(key);
                if("play".equals(tag))key.setText("播放 / 暂停"); // existing signed companion
            }
            for(String tag:"remote apps more".split(" ")){
                FrameLayout box=new FrameLayout(c);box.setTag(tag);root.addView(box);
            }
            LinearLayout nav=new LinearLayout(c);root.addView(nav);
            for(int i=0;i<3;i++){TextView tab=new TextView(c);tab.setTag("tab"+i);nav.addView(tab);}
            ProgressBar bar=new ProgressBar(c);bar.setTag("bar");root.addView(bar);
            return root;
        }
    }
    private CoverSession session;
    private CoverRemoteActivity activity;
    private CoverHost host;
    private CoverV2 ui;
    private Dialog dialog;
    private int tv;
    private void panel(){
        RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
        DisplayManager dm=app.getSystemService(DisplayManager.class);
        int sub=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1);
        tv=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        assertEquals(1,sub);
        assertTrue(tv>1);
        PackageInfo p=new PackageInfo();
        p.packageName=CoverExtension.PKG;
        p.setLongVersionCode(2);
        p.applicationInfo=new ApplicationInfo(app.getApplicationInfo());
        p.applicationInfo.packageName=p.packageName;
        p.applicationInfo.metaData=new Bundle();
        p.applicationInfo.metaData.putInt(CoverV2.UI,2);
        p.applicationInfo.metaData.putInt(CoverHost.LAYOUT,0x7f030000);
        shadowOf(app.getPackageManager()).installPackage(p);
        activity=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        // Robolectric can reuse an application context between activities.
        // Do not move the TV launcher onto the controller's display.
        setField(activity,"mBase",activity.getBaseContext().createDisplayContext(dm.getDisplay(sub)));
        assertEquals(1,ScreenRoute.target(activity));
        session=callConstructor(CoverSession.class,from(RemoteInput.class,app),from(DisplayManager.class,dm));
        ((Handler)getField(session,"main")).removeCallbacksAndMessages(null);
        setStaticField(CoverSession.class,"instance",session);
        setField(session,"panel",activity);
        setField(session,"current",tv);
        host=callConstructor(CoverHost.class,from(Activity.class,activity),from(Display.class,dm.getDisplay(sub)),from(PackageInfo.class,p));
        setStaticField(CoverHost.class,"current",new WeakReference<>(host));
        setField(host,"output",tv);
        dialog=getField(host,"window");
        ui=getField(host,"ui");
        dialog.show();
        shadowOf(Looper.getMainLooper()).idle();
        Object attach=getField(dialog.getWindow().getDecorView(),"mAttachInfo");
        setField(attach,"mDisplay",dm.getDisplay(sub));
        ui.select(1);
        assertPanelActive();
    }
    private void assertPanelActive(){
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(dialog.isShowing());
        assertTrue(dialog.getWindow().getDecorView().isAttachedToWindow());
        assertFalse((Boolean)getField(host,"userClosed"));
        assertTrue(CoverSession.active());
        assertFalse(((CoverSession.Dismissal)getField(session,"dismissal")).blocks(tv));
    }
    private void press(int code){
        KeyEvent d=down(code,8,20);
        assertTrue(dialog.dispatchKeyEvent(d));
        assertTrue(dialog.dispatchKeyEvent(up(d)));
    }
    @Test public void localPageNavigationSurvivesAndExplicitExitStillCloses(){
        panel();
        CoverPages pages=getField(ui,"pages");
        TextView[] tabs=getField(pages,"tabs");
        tabs[2].performClick();
        press(KeyEvent.KEYCODE_BACK);
        assertTrue(tabs[0].isSelected());
        assertFalse(ui.remoteVisible());
        press(KeyEvent.KEYCODE_BUTTON_B);
        assertTrue(ui.remoteVisible());
        ui.select(2);
        press(KeyEvent.KEYCODE_ESCAPE);
        assertTrue(ui.remoteVisible());
        assertPanelActive();
        host.close();
        assertFalse(dialog.isShowing());
        assertFalse(CoverSession.active());
        assertTrue(((CoverSession.Dismissal)getField(session,"dismissal")).blocks(tv));
    }
    @Test public void afterSwitchToRemoteUnavailableControlCannotCancelSession(){
        panel();
        CoverPages pages=getField(ui,"pages");
        ((Runnable)getField(pages,"toRemote")).run();
        assertTrue(ui.remoteVisible());
        // No signed peer, actual HDMI target or real app is supplied here.
        for(int code:RETURNS){
            press(code);
            assertPanelActive();
            assertTrue(ui.remoteVisible());
        }
    }
    @Test public void frameworkAndActivityBackDoNotDismissCover(){
        panel();
        activity.onBackPressed();
        assertTrue(ui.remoteVisible());
        OnBackInvokedCallback callback=getField(dialog,"mDefaultBackCallback");
        if(callback!=null)callback.onBackInvoked();else dialog.onBackPressed();
        assertPanelActive();
        activity.onBackPressed();
        assertPanelActive();
        KeyEvent d=down(KeyEvent.KEYCODE_BACK,8,20);
        assertTrue(activity.dispatchKeyEvent(d));
        assertTrue(activity.dispatchKeyEvent(up(d)));
        assertPanelActive();
        assertFalse(activity.isFinishing());
    }
    @Test public void routableHdmiCannotReplaceTheSourceDuringMirrorStartupOrUse(){
        panel();
        Display d=activity.getSystemService(DisplayManager.class).getDisplay(tv);
        shadowOf(d).setName("HDMI");
        shadowOf(d).setState(Display.STATE_ON);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        HomeActivity home=Robolectric.buildActivity(HomeActivity.class).get();
        assertEquals(0,ScreenRoute.target(home));
        assertNull(ScreenRoute.television(home));
        assertFalse(ScreenRoute.openTelevisionHome(home,d));
        setField(session,"current",-1);
        setField(session,"starting",true);
        assertNull(ScreenRoute.television(home));
        setField(session,"starting",false);
        assertEquals(tv,ScreenRoute.television(home).getDisplayId());
    }

    // Only replace the optional signed layout lookup, Android launch policy
    // and the two wire transports. The application and activity callbacks are real.
    @Implements(value=CoverExtension.class,isInAndroidSdk=false)
    public static class Peer {
        @Implementation protected static PackageInfo installed(Context context){
            try{return context.getPackageManager().getPackageInfo(CoverExtension.PKG,PackageManager.GET_META_DATA);}
            catch(PackageManager.NameNotFoundException absent){return null;}
        }
    }
    @Implements(ActivityManager.class)
    public static class Policy extends ShadowActivityManager {
        static Context caller;
        static boolean deny;
        @Implementation protected boolean isActivityStartAllowedOnDisplay(Context c,int id,Intent intent){
            caller=c;
            return !deny;
        }
    }
    private static final String VIDEO="org.example.video";
    @Implements(value=CoverTarget.class,isInAndroidSdk=false)
    public static class Wire {
        static final List<String> events=new ArrayList<>();
        static String foreground;
        static java.util.function.Consumer<Boolean> held;
        @Implementation protected void request(int sink,int display,String pkg,int action,java.util.function.Consumer<Boolean> reply){
            events.add(sink+"/"+display+"/"+pkg+"/"+action);
            if(foreground==null)held=reply;
            else reply.accept(foreground.equals(pkg));
        }
    }
    @Implements(value=CoverSession.class,isInAndroidSdk=false)
    public static class HomeWire {
        @Implementation protected static void key(Activity owner,int sink,int action){
            assertTrue(CoverSession.controls(owner,sink));
            Wire.events.add(sink+"/home/"+action);
        }
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class})
    @Test public void videoBackReturnsToTheSamePageAndCoverStillControlsHome() throws Exception {
        videoReturn(false,false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class})
    @Test public void tvReturnsBeforeConfirmationAndLateReplyCannotRebind() throws Exception {
        videoReturn(true,false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class})
    @Test public void backToAnEarlierVideoRequiresANewForegroundCheck() throws Exception {
        videoReturn(false,true);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class})
    @Test public void newHomeTaskRestoresOnlyTheLastTabAndCanReceiveCoverCommands() throws Exception {
        videoReturn(false,false,true,false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class})
    @Test public void delayedWindowRecoveryDropsOldAppKeysWithoutReplayingThem() throws Exception {
        videoReturn(false,false,false,true);
    }
    private void videoReturn(boolean early,boolean stacked) throws Exception {
        videoReturn(early,stacked,false,false);
    }
    private void videoReturn(boolean early,boolean stacked,boolean replacement,boolean late) throws Exception {
        withMirror(early,(desktop,home,player,plainHome)->{
            setField(home,"page",replacement?"library":"settings");
            if(replacement){
                java.util.Map<String,String> focus=getField(home,"focus");
                focus.put("library","nav:library");
            }
            java.util.Deque<String> history=getField(home,"history");
            history.push("library");
            CoverPages pages=getField(ui,"pages");
            AppCatalog.Entry entry=new AppCatalog.Entry(player,"Video",null,null);
            callInstanceMethod(pages,"launch",from(AppCatalog.Entry.class,entry));
            assertTrue(ui.launchPending());
            var start=shadowOf(activity).getNextStartedActivityForResult();
            assertEquals(player,start.intent.getComponent());
            assertEquals(0,start.options.getInt("android.activity.launchDisplayId",-1));
            // The global started-intent queue is separate from the options queue.
            assertEquals(player,shadowOf(activity).getNextStartedActivity().getComponent());
            assertNull(shadowOf(activity).getNextStartedActivity());
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            if(early){
                assertNotNull(Wire.held);
                assertTrue(ui.launchPending());
                press(KeyEvent.KEYCODE_BACK);
            }else{
                assertTrue(ui.remoteVisible());
                assertEquals(VIDEO,getField(host,"launchedPackage"));
                if(stacked){
                    CoverHost.launched(activity,0,"org.example.second");
                    assertEquals("org.example.second",getField(host,"launchedPackage"));
                    callInstanceMethod(host,"checkTarget",from(int.class,0));
                    assertEquals(VIDEO,getField(host,"launchedPackage"));
                    assertEquals(List.of(tv+"/0/"+VIDEO+"/0",tv+"/0/org.example.second/0",tv+"/0/"+VIDEO+"/0"),Wire.events);
                    Wire.events.clear();
                }
                press(KeyEvent.KEYCODE_BACK);
                assertEquals(tv+"/0/"+VIDEO+"/6",Wire.events.get(Wire.events.size()-1));
                assertEquals(stacked?1:2,Wire.events.size());
            }
            KeyEvent held=down(KeyEvent.KEYCODE_BUTTON_B,8,100);
            assertTrue(dialog.dispatchKeyEvent(held));
            int before=Wire.events.size();
            if(replacement){
                assertSame(home,CoverHost.replacementOrigin(home));
                try(var next=Robolectric.buildActivity(HomeActivity.class,plainHome).setup().windowFocusChanged(true)){
                    HomeActivity fresh=next.get();
                    assertNotSame(home,fresh);
                    assertEquals("library",getField(fresh,"page"));
                    java.util.Map<String,String> focus=getField(fresh,"focus");
                    assertEquals("nav:library",focus.get("library"));
                    java.util.Deque<String> trail=getField(fresh,"history");
                    assertEquals(List.of("home"),new ArrayList<>(trail));
                    assertNull(getField(host,"launchedPackage"));
                    assertNull(CoverHost.replacementOrigin(fresh));
                    assertTrue(dialog.dispatchKeyEvent(up(held)));
                    assertEquals(before,Wire.events.size());
                    assertPanelActive();
                    View control=getField(host,"root");
                    control.findViewWithTag("key4").performClick();
                    assertEquals(List.of(tv+"/home/4"),Wire.events.subList(before,Wire.events.size()));
                    fresh.onBackPressed();
                    assertEquals("home",getField(fresh,"page"));
                }
                return;
            }
            if(late){
                setField(session,"panel",null);
                desktop.resume();
                assertEquals(VIDEO,getField(host,"launchedPackage"));
                setField(session,"panel",activity);
                Object info=getField(home.getWindow().getDecorView(),"mAttachInfo");
                setField(info,"mWindowVisibility",View.VISIBLE);
                desktop.windowFocusChanged(true);
                assertNull(getField(host,"launchedPackage"));
                assertTrue(dialog.dispatchKeyEvent(up(held)));
                assertEquals(before,Wire.events.size());
                assertPanelActive();
                View control=getField(host,"root");
                control.findViewWithTag("key1").performClick();
                assertEquals(List.of(tv+"/home/1"),Wire.events.subList(before,Wire.events.size()));
                return;
            }
            desktop.newIntent(plainHome).resume().windowFocusChanged(true);
            if(early)Wire.held.accept(true);
            assertPanelActive();
            assertTrue(ui.remoteVisible());
            assertTrue(dialog.dispatchKeyEvent(up(held)));
            assertEquals(before,Wire.events.size());
            assertFalse(home.isFinishing());
            assertEquals("settings",getField(home,"page"));
            assertEquals("library",history.peek());
            assertNull(getField(host,"launchedPackage"));
            assertNull(shadowOf(home).getNextStartedActivity());
            View root=getField(host,"root");
            root.findViewWithTag("key3").performClick();
            root.findViewWithTag("key5").performClick();
            assertEquals(List.of(tv+"/home/3",tv+"/home/5"),Wire.events.subList(before,Wire.events.size()));
            desktop.newIntent(plainHome);
            assertTrue(history.isEmpty());
        });
    }
    private interface MirrorCase {
        void run(ActivityController<HomeActivity> desktop, HomeActivity home, ComponentName player, Intent plainHome) throws Exception;
    }
    private void withMirror(boolean early,MirrorCase exercise) throws Exception {
        // Robolectric rewinds elapsedRealtime between cases but retains the
        // process-wide debounce deadline. Keep real debounce within each case.
        AppLaunchGate gate=getStaticField(UnifiedAppLaunch.class,"GATE");
        assertFalse((Boolean)getField(gate,"inFlight"));
        setField(gate,"nextLaunch",0L);
        RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
        PhoneRemoteInput.install(app);
        new HomeStore(app).reduceMotion(true);
        Policy.deny=false;
        Policy.caller=null;
        Wire.events.clear();
        Wire.foreground=early?null:VIDEO;
        Wire.held=null;
        try(var desktop=Robolectric.buildActivity(HomeActivity.class).setup().windowFocusChanged(true)){
            HomeActivity home=desktop.get();
            panel();
            DisplayManager dm=app.getSystemService(DisplayManager.class);
            Display d=dm.getDisplay(tv);
            shadowOf(d).setName("HDMI");
            shadowOf(d).setState(Display.STATE_ON);
            shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
            shadowOf(dm.getDisplay(1)).setState(Display.STATE_ON);
            ShadowBuild.setModel("SM-F731B");
            CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
            Intent plainHome=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r=new ResolveInfo();
            r.activityInfo=new ActivityInfo();
            r.activityInfo.packageName=app.getPackageName();
            r.activityInfo.name=HomeActivity.class.getName();
            r.activityInfo.exported=true;
            r.isDefault=true;r.priority=100;
            shadowOf(app.getPackageManager()).setResolveInfosForIntent(plainHome,List.of(r));
            ComponentName player=new ComponentName(VIDEO,VIDEO+".Player");
            ActivityInfo video=shadowOf(app.getPackageManager()).addActivityIfNotPresent(player);
            video.exported=true;
            video.enabled=true;
            video.applicationInfo.enabled=true;
            assertNotNull(CoverExtension.installed(activity));
            assertNotNull(CoverExtension.panel(activity));
            assertEquals(tv,CoverHost.outputId(activity));
            assertTrue(CoverSession.controls(activity,tv));
            assertTrue(host.valid());
            assertEquals(0,ScreenRoute.target(home));
            assertEquals(0,home.getWindow().getDecorView().getDisplay().getDisplayId());
            assertFalse(home.isFinishing());
            assertTrue(home.getWindow().getDecorView().isShown());
            Object attached=getField(home.getWindow().getDecorView(),"mAttachInfo");
            setField(attached,"mWindowVisibility",View.VISIBLE);
            assertEquals(View.VISIBLE,home.getWindow().getDecorView().getWindowVisibility());
            assertSame(home,PhoneRemoteInput.televisionActivity(0,false));
            exercise.run(desktop,home,player,plainHome);
        }
    }


    // The started-activity queue is process-wide. Capture the actual sender
    // before forwarding the call into Robolectric's normal instrumented path.
    @Implements(Activity.class)
    public static class Sender extends ShadowActivity {
        @RealObject Activity sender;
        static final List<Activity> calls=new ArrayList<>();
        @Implementation protected void startActivity(Intent intent,Bundle options){
            if(intent.getComponent()!=null && (intent.getComponent().getPackageName().startsWith("org.example.")
                    || HONGGUO.equals(intent.getComponent().getPackageName())))
                calls.add(sender);
            Shadow.directlyOn(sender,Activity.class,"startActivity",from(Intent.class,intent),from(Bundle.class,options));
        }
    }
    private void clickCover(AppCatalog.Entry entry){
        CoverPages pages=getField(ui,"pages");
        List<AppCatalog.Entry> items=getField(pages,"visible");
        ListView list=getField(pages,"list");
        items.add(entry);
        ViewGroup row=(ViewGroup)list.getAdapter().getView(items.size()-1,null,list);
        assertTrue(row.getChildAt(0).performClick());
    }
    private void clickDesktop(HomeActivity home,AppCatalog.Entry entry){
        HomeCatalogController catalog=getField(home,"catalog");
        setField(catalog,"apps",List.of(entry));
        setField(home,"desktopApps",List.of(entry));
        callInstanceMethod(home,"launch",from(String.class,entry.id()));
    }
    private Intent oneLaunch(HomeActivity home,ComponentName component){
        assertEquals(List.of(home),Sender.calls);
        Sender.calls.clear();
        var start=shadowOf(home).getNextStartedActivityForResult();
        assertNotNull(start);
        assertEquals(component,start.intent.getComponent());
        assertEquals(Intent.ACTION_MAIN,start.intent.getAction());
        assertNull(start.intent.getCategories());
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,start.intent.getFlags());
        assertEquals(0,start.options.getInt("android.activity.launchDisplayId",-1));
        assertEquals(component,shadowOf(home).getNextStartedActivity().getComponent());
        assertNull(shadowOf(home).getNextStartedActivity());
        return start.intent;
    }
    private void noSubmission(HomeActivity home){
        assertTrue(Sender.calls.isEmpty());
        assertNull(shadowOf(home).getNextStartedActivity());
        assertFalse(ui.launchPending());
        assertNull(getField(host,"launchedPackage"));
        assertTrue(Wire.events.isEmpty());
        assertTrue(new HomeStore(home).recent().isEmpty());
    }
    private void settle(){
        shadowOf(Looper.getMainLooper()).idleFor(400,java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void coverAndDesktopSendTheSameLaunchFromTheSameHomeTwice() throws Exception {
        withMirror(false,(desktop,home,player,plainHome)->{
            Sender.calls.clear();
            AppCatalog.Entry entry=new AppCatalog.Entry(player,"Video",null,null);
            clickDesktop(home,entry);
            Intent original=oneLaunch(home,player);
            // A tap crossing the two entry points must share the desktop gate.
            clickCover(entry);
            assertFalse(ui.launchPending());
            assertTrue(Sender.calls.isEmpty());
            assertTrue(Wire.events.isEmpty());
            for(int i=0;i<2;i++){
                settle();
                ui.select(1);
                desktop.windowFocusChanged(false); // the controller can own window focus
                clickCover(entry);
                assertSame(home,Policy.caller);
                assertTrue(ui.launchPending());
                clickCover(entry);
                assertTrue(original.filterEquals(oneLaunch(home,player)));
                desktop.pause();
                assertPanelActive();
                assertTrue(ui.remoteVisible());
                assertEquals(VIDEO,getField(host,"launchedPackage"));
                press(KeyEvent.KEYCODE_BACK);
                assertEquals(tv+"/0/"+VIDEO+"/6",Wire.events.get(Wire.events.size()-1));
                desktop.newIntent(plainHome).resume().windowFocusChanged(true);
                setField(getField(home.getWindow().getDecorView(),"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
                assertNull(getField(host,"launchedPackage"));
                assertPanelActive();
                View root=getField(host,"root");
                root.findViewWithTag("key4").performClick();
                assertEquals(tv+"/home/4",Wire.events.get(Wire.events.size()-1));
            }
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void noTrustedHomeDoesNotLaunchFromControllerOrPoll() throws Exception {
        withMirror(false,(desktop,home,player,plainHome)->{
            Sender.calls.clear();
            desktop.windowFocusChanged(false).pause();
            assertNull(PhoneRemoteInput.televisionActivity(0,false));
            clickCover(new AppCatalog.Entry(player,"Video",null,null));
            noSubmission(home);
            assertNull(Policy.caller);
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void deniedThenAcceptedRecordsOnlyAfterConfirmedForeground() throws Exception {
        withMirror(true,(desktop,home,player,plainHome)->{
            Sender.calls.clear();
            AppCatalog.Entry entry=new AppCatalog.Entry(player,"Video",null,null);
            Policy.deny=true;
            clickCover(entry);
            assertSame(home,Policy.caller);
            noSubmission(home);
            Policy.deny=false;
            clickCover(entry);
            oneLaunch(home,player);
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            HomeStore store=new HomeStore(home);
            assertTrue(store.recent().isEmpty());
            assertNotNull(Wire.held);
            Wire.held.accept(true);
            assertEquals(List.of(entry.id()),store.recent());
            var times=store.recentTimes();
            settle();
            Wire.held.accept(true);
            assertEquals(times,store.recentTimes());
            assertTrue(Sender.calls.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void anotherCoverSelectionWhileVideoIsOpenUsesOriginalHome() throws Exception {
        secondVideo(false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void coverCanSwitchFromAPlayerStartedOnTheDesktop() throws Exception {
        secondVideo(true);
    }
    private void secondVideo(boolean fromDesktop) throws Exception {
        withMirror(false,(desktop,home,player,plainHome)->{
            Sender.calls.clear();
            AppCatalog.Entry first=new AppCatalog.Entry(player,"Video",null,null);
            if(fromDesktop)clickDesktop(home,first);
            else clickCover(first);
            oneLaunch(home,player);
            desktop.windowFocusChanged(false).pause();
            settle();
            assertEquals(fromDesktop?null:VIDEO,getField(host,"launchedPackage"));
            ComponentName second=new ComponentName("org.example.other","org.example.other.Player");
            ActivityInfo info=shadowOf(home.getPackageManager()).addActivityIfNotPresent(second);
            info.enabled=info.exported=info.applicationInfo.enabled=true;
            Wire.foreground=second.getPackageName();
            ui.select(1);
            clickCover(new AppCatalog.Entry(second,"Other",null,null));
            oneLaunch(home,second);
            assertPanelActive();
            assertEquals(second.getPackageName(),getField(host,"launchedPackage"));
            assertSame(home,CoverHost.replacementOrigin(home));
        });
    }
    // Keep the actual menu, display selection, rotation command and readback.
    // Only replace connection setup and the command stream at the device boundary.
    @Implements(value=MirrorSettings.class,isInAndroidSdk=false)
    public static class RotationConnection {
        @Implementation protected static String execute(Context context,MirrorSettings.Operation operation)throws Exception{
            if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("blocking UI");
            connecting.countDown();
            if(!connected.await(8,TimeUnit.SECONDS))throw new java.io.IOException("test connection timed out");
            return operation.run(context,new WirelessAdbClient(context,true),12345);
        }
    }
    @Implements(value=WirelessAdbClient.class,isInAndroidSdk=false)
    public static class RotationShell {
        @Implementation protected void __constructor__(Context context,boolean existingOnly){}
        @Implementation protected void runDisplayOperation(int port,WirelessAdbClient.DisplayOperation op)throws Exception{
            op.run(command->{
                rotationCommands.add(command);
                String query="wm user-rotation -d "+sink.getDisplayId();
                if(command.equals(query))return mismatch?"free":"lock "+sink.getRotation();
                for(int direction:new int[]{1,3,0})if(command.equals(query+" lock "+direction)){
                    shadowOf(sink).setRotation(direction);
                    return "";
                }
                throw new java.io.IOException("unexpected command "+command);
            });
        }
    }
    private static final List<String> rotationCommands=new CopyOnWriteArrayList<>();
    private static CountDownLatch connecting,connected;
    // Robolectric omits the type in DisplayInfo on API 33/35. Use the explicit
    // fixture's actual external type, even when its logical display sleeps.
    @Implements(value=DisplayInventory.class,isInAndroidSdk=false)
    public static class Inventory {
        @Implementation protected static int connection(Display display){
            return PanelInventory298.connection(display);
        }
        @Implementation protected static String type(String description,String name){
            Display actual=sink;
            return actual!=null && actual.isValid() && actual.getName().equals(name)
                    && ((int)callInstanceMethod(actual,"getType"))==2 ? "EXTERNAL" : "";
        }
    }
    private static Display sink;
    private static boolean mismatch;
    private void displayControls(boolean wait){
        sink=activity.getSystemService(DisplayManager.class).getDisplay(tv);
        rotationCommands.clear();
        mismatch=false;
        connecting=new CountDownLatch(1);
        connected=new CountDownLatch(wait?1:0);
        View root=getField(host,"root");
        assertTrue(root.findViewWithTag("tab2").performClick());
        assertTrue(root.findViewWithTag("more").isShown());
    }
    private String status(){
        View root=getField(host,"root");
        return ((TextView)root.findViewWithTag("status")).getText().toString();
    }
    private void direction(String label){
        assertTrue("external display fixture",DisplayRoute.read(activity).confirmed());
        View root=getField(host,"root");
        ArrayList<View> matches=new ArrayList<>();
        root.findViewWithTag("more").findViewsWithText(matches,label,View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1,matches.size());
        assertTrue(matches.get(0).performClick());
        assertNotEquals("当前电视窗口不支持旋转",status());
    }
    private void finishRotation()throws Exception{
        connected.countDown();
        ExecutorService worker=getStaticField(CoverHost.class,"rotations");
        worker.submit(()->{}).get(8,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }
    private void checkRotation(int direction)throws Exception{
        finishRotation();
        String query="wm user-rotation -d "+tv;
        assertEquals(List.of(query+" lock "+direction,query),rotationCommands);
        rotationCommands.clear();
        assertEquals(direction,sink.getRotation());
        assertEquals(mismatch?"系统未确认外接屏方向":"已调整外接屏方向",status());
        assertPanelActive();
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class,RotationConnection.class,RotationShell.class})
    @Test public void displayControlsRotateOnlyHdmiEvenWhenLogicalSinkIsOff()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(true);
            shadowOf(sink).setState(Display.STATE_OFF);
            assertEquals(Display.STATE_OFF,sink.getState());
            try{
                direction("竖屏向左");
                assertTrue(connecting.await(4,TimeUnit.SECONDS));
                direction("竖屏向左");
                assertTrue(rotationCommands.isEmpty());
            }finally{connected.countDown();}
            checkRotation(1);
            direction("竖屏向右");
            checkRotation(3);
            direction("横屏");
            checkRotation(0);
            press(KeyEvent.KEYCODE_BACK);
            assertTrue(ui.remoteVisible());
            View root=getField(host,"root");
            assertTrue(root.findViewWithTag("key4").performClick());
            assertEquals(List.of(tv+"/home/4"),Wire.events);
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class,RotationConnection.class,RotationShell.class})
    @Test public void unconfirmedHdmiRotationDoesNotBlockRetry()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(false);
            mismatch=true;
            direction("竖屏向右");
            checkRotation(3);
            mismatch=false;
            direction("竖屏向右");
            checkRotation(3);
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            RotationConnection.class,RotationShell.class})
    @Test public void rotatingHdmiDuringPlaybackPreservesPlayerAndDesktopControl()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            setField(home,"page","library");
            Sender.calls.clear();
            clickCover(new AppCatalog.Entry(player,"Video",null,null));
            oneLaunch(home,player);
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            displayControls(false);
            direction("竖屏向左");
            checkRotation(1);
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            press(KeyEvent.KEYCODE_BACK);
            assertTrue(ui.remoteVisible());
            assertEquals(List.of(tv+"/0/"+VIDEO+"/0"),Wire.events);
            press(KeyEvent.KEYCODE_BACK);
            assertEquals(tv+"/0/"+VIDEO+"/6",Wire.events.get(Wire.events.size()-1));
            desktop.newIntent(plainHome).resume().windowFocusChanged(true);
            assertPanelActive();
            assertNull(getField(host,"launchedPackage"));
            assertEquals("library",getField(home,"page"));
            displayControls(false);
            direction("横屏");
            checkRotation(0);
            press(KeyEvent.KEYCODE_BACK);
            View root=getField(host,"root");
            assertTrue(root.findViewWithTag("key4").performClick());
            assertEquals(tv+"/home/4",Wire.events.get(Wire.events.size()-1));
            assertNull(shadowOf(home).getNextStartedActivity());
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class,RotationConnection.class,RotationShell.class})
    @Test public void closingPanelWhileConnectingCancelsRotation()throws Exception{
        abandonedRotation(true);
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class,RotationConnection.class,RotationShell.class})
    @Test public void changedOutputWhileConnectingCancelsRotation()throws Exception{
        abandonedRotation(false);
    }
    private void abandonedRotation(boolean close)throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(true);
            try{
                direction("竖屏向左");
                assertTrue(connecting.await(4,TimeUnit.SECONDS));
                if(close)host.close();
                else setField(session,"current",tv+1);
            }finally{connected.countDown();}
            finishRotation();
            assertTrue(rotationCommands.toString(),rotationCommands.isEmpty());
            assertNotEquals("已调整外接屏方向",status());
        });
    }
    private TextView remoteFullscreen(){
        View root=getField(host,"root");
        assertTrue(root.findViewWithTag("tab0").performClick());
        assertTrue(ui.remoteVisible());
        TextView full=root.findViewWithTag("play");
        assertTrue(full.isShown() && full.hasOnClickListeners());
        assertEquals("全屏",full.getText().toString());
        assertEquals("全屏",full.getContentDescription());
        return full;
    }
    private void finishFullscreen()throws Exception{
        ExecutorService worker=getStaticField(CoverFullscreen.class,"worker");
        worker.submit(()->{}).get(8,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void remoteFullscreenReplacesPlayPauseAndExplainsMissingService()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            PhoneRemoteAccessibility.connected=null;
            var audio=shadowOf(activity.getSystemService(android.media.AudioManager.class));
            audio.clearDispatchedMediaKeyEvents();
            assertTrue(remoteFullscreen().performClick());
            assertTrue(status(),status().contains("无障碍"));
            assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());
            assertTrue(Wire.events.isEmpty());
            assertTrue(ui.remoteVisible());
            assertPanelActive();
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            CoverFullscreenTest.Access.class,CoverFullscreenTest.Window.class,CoverFullscreenTest.Nodes.class})
    @Test public void remoteFullscreenClicksOnceWithoutPausing()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            setField(home,"page","library");
            Sender.calls.clear();
            clickCover(new AppCatalog.Entry(player,"Video",null,null));
            oneLaunch(home,player);
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            assertTrue(ui.remoteVisible());
            CoverFullscreenTest video=new CoverFullscreenTest();
            video.setUp();
            try{
                var audio=shadowOf(activity.getSystemService(android.media.AudioManager.class));
                audio.clearDispatchedMediaKeyEvents();
                video.button("全屏观看");
                TextView full=remoteFullscreen();
                assertTrue(full.performClick());
                assertTrue(full.performClick());
                finishFullscreen();
                assertEquals("已点击全屏",status());
                assertTrue(full.performClick()); // still within the post-click debounce period
                finishFullscreen();
                assertEquals(1,CoverFullscreenTest.clicks);
                assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());
                assertTrue(ui.remoteVisible());
                assertEquals(VIDEO,getField(host,"launchedPackage"));
                assertEquals(List.of(tv+"/0/"+VIDEO+"/0"),Wire.events);
                press(KeyEvent.KEYCODE_BACK);
                assertEquals(tv+"/0/"+VIDEO+"/6",Wire.events.get(Wire.events.size()-1));
                desktop.newIntent(plainHome).resume().windowFocusChanged(true);
                assertPanelActive();
                assertEquals("library",getField(home,"page"));
                assertNull(getField(host,"launchedPackage"));
                assertNull(shadowOf(home).getNextStartedActivity());
            }finally{video.close();}
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class,
            CoverFullscreenTest.Access.class,CoverFullscreenTest.Window.class,CoverFullscreenTest.Nodes.class})
    @Test public void leavingRemoteCancelsPendingFullscreen()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            CoverFullscreenTest video=new CoverFullscreenTest();
            video.setUp();
            CountDownLatch started=new CountDownLatch(1),go=new CountDownLatch(1);
            try{
                video.button("全屏");
                CoverFullscreenTest.duringSearch=()->{
                    started.countDown();
                    try{go.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}
                };
                try{
                    assertTrue(remoteFullscreen().performClick());
                    assertTrue(started.await(4,TimeUnit.SECONDS));
                    displayControls(false);
                    assertFalse(ui.remoteVisible());
                    assertTrue(moreButton("设置向导").isShown());
                    assertTrue(moreButton("故障排查").isShown());
                }finally{go.countDown();}
                finishFullscreen();
                assertEquals(0,CoverFullscreenTest.clicks);
                assertNotEquals("已点击全屏",status());
                assertTrue(Wire.events.isEmpty());
                assertPanelActive();
            }finally{video.close();}
        });
    }
    private TextView moreButton(String name){
        View root=getField(host,"root");
        ArrayList<View> matches=new ArrayList<>();
        root.findViewWithTag("more").findViewsWithText(matches,name,View.FIND_VIEWS_WITH_TEXT);
        assertEquals(name,1,matches.size());
        return (TextView)matches.get(0);
    }
    private Intent requestSetup(HomeActivity home,boolean diagnostics){
        String title=diagnostics?"故障排查":"设置向导";
        assertTrue(moreButton(title).performClick());
        // A second tap (including the other mode) must not replace a pending request.
        moreButton(title).performClick();
        moreButton(diagnostics?"设置向导":"故障排查").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(ui.remoteVisible());
        var start=shadowOf(home).getNextStartedActivityForResult();
        assertNotNull(status(),start);
        Intent intent=start.intent;
        assertEquals(new ComponentName(home,PhonePairActivity.class),intent.getComponent());
        assertEquals(diagnostics?"system-check":"setup-wizard",intent.getStringExtra(OrdinarySetup.MODE));
        assertFalse(intent.hasExtra("welcome"));
        assertFalse(intent.hasExtra(PhonePairActivity.GUIDE_PAIR));
        assertEquals(Display.DEFAULT_DISPLAY,start.options.getInt("android.activity.launchDisplayId",-1));
        assertNull(shadowOf(home).getNextStartedActivityForResult());
        assertEquals(intent.getComponent(),shadowOf(home).getNextStartedActivity().getComponent());
        assertNull(shadowOf(home).getNextStartedActivity());
        return intent;
    }
    private void focusSetup(ActivityController<PhonePairActivity> page,boolean diagnostics)throws Exception{
        PhonePairActivity opened=page.get();
        assertNotNull(opened.setup);
        assertFalse(opened.isFinishing());
        assertFalse(ui.remoteVisible());
        assertEquals(Display.DEFAULT_DISPLAY,ScreenRoute.target(opened));
        View decor=opened.getWindow().getDecorView();
        setField(getField(decor,"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
        decor.dispatchWindowVisibilityChanged(View.VISIBLE);
        assertTrue(decor.isShown());
        page.windowFocusChanged(true);
        for(int n=0;n<2;n++){
            shadowOf(Looper.getMainLooper()).idle();
            ExecutorService worker=getField(opened.setup,"worker");
            worker.submit(()->{}).get(6,TimeUnit.SECONDS);
        }
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(opened.isFinishing());
        assertSame(opened,PhoneRemoteInput.televisionActivity(0,false));
        assertTrue(status(),ui.remoteVisible());
        assertEquals(diagnostics?OrdinarySetupFlow.Screen.CHECKS:OrdinarySetupFlow.Screen.WELCOME,opened.setup.flow.screen);
        assertNotNull(opened.setup.flow.state);
        assertFalse(opened.setup.flow.direction);
        assertPanelActive();
    }
    private void assertExpired(Intent intent){
        PhonePairActivity late=Robolectric.buildActivity(PhonePairActivity.class,intent).get();
        late.setIntent(intent);
        assertFalse(RemoteSetup.accept(late,false));
    }

    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void setupRowReplacesMediaPreservingOtherControls()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(false);
            View root=getField(host,"root");
            FrameLayout more=root.findViewWithTag("more");
            LinearLayout content=(LinearLayout)((ScrollView)more.getChildAt(0)).getChildAt(0);
            assertEquals(11,content.getChildCount());
            for(String removed:List.of("媒体控制","上一条","下一条","全屏","声音输出")){
                ArrayList<View> found=new ArrayList<>();
                more.findViewsWithText(found,removed,View.FIND_VIEWS_WITH_TEXT);
                assertTrue(removed,found.isEmpty());
            }
            assertSame(moreButton("显示控制"),content.getChildAt(0));
            assertSame(moreButton("悦伴设置"),content.getChildAt(3));
            LinearLayout row=(LinearLayout)content.getChildAt(4);
            assertEquals(2,row.getChildCount());
            assertSame(moreButton("设置向导"),row.getChildAt(0));
            assertSame(moreButton("故障排查"),row.getChildAt(1));
            assertSame(moreButton("运行管理"),content.getChildAt(5));
            assertSame(moreButton("高级诊断"),content.getChildAt(7));
            for(String name:List.of("设置向导","故障排查","横屏","竖屏向左","竖屏向右","恢复双屏",
                    "翻转副屏","后台运行与恢复","检查权限与控制服务","退出控制")){
                TextView button=moreButton(name);
                assertTrue(name,button.isShown() && button.isFocusable() && button.hasOnClickListeners());
            }
            for(String tag:List.of("play","minus","plus"))assertTrue(tag,root.findViewWithTag(tag).hasOnClickListeners());
            assertTrue(Wire.events.isEmpty());
            assertTrue(rotationCommands.isEmpty());
            assertPanelActive();
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,TvPoster227Test.WindowFocusShadow.class})
    @Test public void coverSetupOpensBothModesOnlyAfterTvFocus()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            PhoneRemoteAccessibility.connected=null;
            for(boolean diagnostics:List.of(false,true)){
                displayControls(false);
                Intent intent=requestSetup(home,diagnostics);
                desktop.windowFocusChanged(false).pause();
                try(var page=Robolectric.buildActivity(PhonePairActivity.class,intent).setup()){
                    focusSetup(page,diagnostics);
                    tapCover(6);
                    assertTrue(page.get().isFinishing());
                    assertTrue(Wire.events.isEmpty());
                }
                desktop.resume().windowFocusChanged(true);
                assertPanelActive();
            }
            assertNull(PhoneRemoteAccessibility.connected);
            assertTrue(rotationCommands.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void setupDuringPlaybackReturnsKeysToOriginalPlayer()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            PhoneRemoteAccessibility.connected=null;
            setField(home,"page","library");
            Sender.calls.clear();
            clickCover(new AppCatalog.Entry(player,"Video",null,null));
            oneLaunch(home,player);
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            displayControls(false);
            assertEquals(List.of(tv+"/0/"+VIDEO+"/0"),Wire.events);
            Wire.events.clear();
            Intent intent=requestSetup(home,true);
            try(var page=Robolectric.buildActivity(PhonePairActivity.class,intent).setup()){
                focusSetup(page,true);
                tapCover(2);
                tapCover(6);
                assertTrue(page.get().isFinishing());
                assertTrue(Wire.events.isEmpty());
                assertTrue(rotationCommands.isEmpty());
            }
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            tapCover(4);
            tapCover(6);
            assertEquals(List.of(tv+"/0/"+VIDEO+"/4",tv+"/0/"+VIDEO+"/6"),Wire.events);
            desktop.newIntent(plainHome).resume().windowFocusChanged(true);
            assertPanelActive();
            assertEquals("library",getField(home,"page"));
            assertNull(getField(host,"launchedPackage"));
            assertNull(shadowOf(home).getNextStartedActivity());
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void leavingMoreCancelsPendingSetup()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(false);
            Intent delayed=requestSetup(home,false);
            press(KeyEvent.KEYCODE_BACK);
            assertTrue(ui.remoteVisible());
            assertExpired(delayed);
            assertTrue(Wire.events.isEmpty());
            assertNull(shadowOf(home).getNextStartedActivity());
            assertPanelActive();
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void coverSetupTimeoutAllowsRetry()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(false);
            Intent old=requestSetup(home,true);
            shadowOf(Looper.getMainLooper()).idleFor(4100,TimeUnit.MILLISECONDS);
            assertFalse(ui.remoteVisible());
            assertExpired(old);
            Intent retry=requestSetup(home,false);
            assertExpired(old);
            press(KeyEvent.KEYCODE_BACK);
            assertExpired(retry);
            assertTrue(ui.remoteVisible());
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void coverSetupRejectsDisconnectedOutput()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(false);
            TextView button=moreButton("故障排查");
            shadowOf(sink).setFlags(Display.FLAG_PRIVATE);
            assertNull(CoverHost.television(activity));
            button.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertNull(shadowOf(home).getNextStartedActivity());
            assertTrue(Wire.events.isEmpty());
        });
    }
    // The global active window is the controller. Only a lookup on display 0
    // can see the short-drama home page, its two rows of cards and navigation.
    private static final String HONGGUO="com.phoenix.read";
    private static HongguoPage hongguoPage;
    private static final class HongguoPage {
        final PhoneRemoteAccessibility service=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        final AccessibilityNodeInfo root=AccessibilityNodeInfo.obtain(new View(service));
        final List<AccessibilityNodeInfo> nodes=new ArrayList<>();
        final List<String> clicks=new ArrayList<>();
        int window=73, display=0, activeReads;
        boolean keyboard;
        HongguoPage(){
            root.setPackageName(HONGGUO);
            root.setClassName("android.widget.FrameLayout");
            root.setBoundsInScreen(new Rect(0,0,1080,1920));
            root.setVisibleToUser(true);
            root.setEnabled(true);
            for(String title:List.of("首页","剧场","关注","真人剧","卡片甲","卡片乙","卡片丙","卡片丁")){
                int i=nodes.size(),x=(i%2)*350+100,y=i<2?1720:i<4?80:i<6?260:640;
                AccessibilityNodeInfo node=AccessibilityNodeInfo.obtain(new View(service));
                node.setPackageName(HONGGUO);
                node.setClassName("android.widget.Button");
                node.setText(title);
                node.setBoundsInScreen(new Rect(x,y,x+240,y+(i<4?90:280)));
                node.setVisibleToUser(true);
                node.setEnabled(true);
                node.setClickable(true);
                nodes.add(node);
            }
        }
        String selected(){
            HongguoPhoneFocus focus=getField(service,"hongguo");
            AccessibilityNodeInfo node=getField(focus,"selected");
            return node==null?null:node.getText().toString();
        }
        void close(){
            PhoneRemoteAccessibility.connected=null;
            ((HongguoPhoneFocus)getField(service,"hongguo")).forget();
            service.watch.stop();
            root.recycle();
            for(AccessibilityNodeInfo node:nodes)node.recycle();
        }
    }
    @Implements(AccessibilityService.class)
    public static class CoverAccess extends org.robolectric.shadows.ShadowService {
        @Implementation public SparseArray<List<AccessibilityWindowInfo>> getWindowsOnAllDisplays(){
            SparseArray<List<AccessibilityWindowInfo>> displays=new SparseArray<>();
            displays.put(hongguoPage.display,List.of(callConstructor(AccessibilityWindowInfo.class)));
            return displays;
        }
        @Implementation public AccessibilityNodeInfo getRootInActiveWindow(){
            hongguoPage.activeReads++;
            AccessibilityNodeInfo cover=AccessibilityNodeInfo.obtain(new View(hongguoPage.service));
            cover.setPackageName("local.yueban.android");
            return cover;
        }
    }
    @Implements(AccessibilityWindowInfo.class)
    public static class CoverWindow {
        @Implementation public void recycle(){} // keep this double out of Android's window pool
        @Implementation public int getDisplayId(){return hongguoPage.display;}
        @Implementation public int getId(){return hongguoPage.window;}
        @Implementation public boolean isActive(){return false;}
        @Implementation public boolean isFocused(){return false;}
        @Implementation public int getType(){
            return hongguoPage.keyboard?AccessibilityWindowInfo.TYPE_INPUT_METHOD:AccessibilityWindowInfo.TYPE_APPLICATION;
        }
        @Implementation public AccessibilityNodeInfo getRoot(){return AccessibilityNodeInfo.obtain(hongguoPage.root);}
    }
    @Implements(AccessibilityNodeInfo.class)
    public static class CoverNodes extends org.robolectric.shadows.ShadowAccessibilityNodeInfo {
        @RealObject AccessibilityNodeInfo self;
        @Implementation public int getChildCount(){
            return "android.widget.FrameLayout".equals(self.getClassName())?hongguoPage.nodes.size():0;
        }
        @Implementation public AccessibilityNodeInfo getChild(int i){return AccessibilityNodeInfo.obtain(hongguoPage.nodes.get(i));}
        @Implementation public int getWindowId(){return hongguoPage.window;}
        @Implementation public boolean refresh(){return true;}
        @Implementation public AccessibilityNodeInfo getParent(){return null;}
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText(String text){
            List<AccessibilityNodeInfo> matches=new ArrayList<>();
            for(AccessibilityNodeInfo n:hongguoPage.nodes)
                if(n.getText().toString().contains(text))matches.add(AccessibilityNodeInfo.obtain(n));
            return matches;
        }
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String id){return List.of();}
        @Implementation public boolean performAction(int action){
            assertEquals(AccessibilityNodeInfo.ACTION_CLICK,action);
            hongguoPage.clicks.add(self.getText().toString());
            return true;
        }
    }
    private void withHongguo(java.util.function.Consumer<HongguoPage> exercise)throws Exception{
        withMirror(false,(desktop,home,unused,plainHome)->{
            ComponentName component=new ComponentName(HONGGUO,HONGGUO+".HomeActivity");
            ActivityInfo info=shadowOf(home.getPackageManager()).addActivityIfNotPresent(component);
            info.enabled=info.exported=info.applicationInfo.enabled=true;
            Wire.foreground=HONGGUO;
            Sender.calls.clear();
            clickCover(new AppCatalog.Entry(component,"红果",null,null));
            oneLaunch(home,component);
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            assertTrue(ui.remoteVisible());
            assertEquals(HONGGUO,getField(host,"launchedPackage"));
            assertEquals(List.of(tv+"/0/"+HONGGUO+"/0"),Wire.events);
            Wire.events.clear();
            hongguoPage=new HongguoPage();
            PhoneRemoteAccessibility.connected=hongguoPage.service;
            try{
                exercise.accept(hongguoPage);
                assertEquals(0,hongguoPage.activeReads);
            }finally{
                hongguoPage.close();
                hongguoPage=null;
            }
        });
    }
    private void tapCover(int button){
        View root=getField(host,"root");
        View v=root.findViewWithTag("key"+button);
        if(button>4)assertTrue(v.performClick());
        else{
            v.layout(0,0,100,100);
            long now=android.os.SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                MotionEvent event=MotionEvent.obtain(now,now+action*20,action,50,50,0);
                try{assertTrue(v.dispatchTouchEvent(event));}finally{event.recycle();}
            }
        }
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void coverHongguoHomeNavigatesAllFourDirectionsAndClicksExactlyOnce()throws Exception{
        withHongguo(page->{
            tapCover(2); assertEquals("卡片甲",page.selected());
            tapCover(4); assertEquals("卡片乙",page.selected());
            tapCover(2); assertEquals("卡片丁",page.selected());
            tapCover(3); assertEquals("卡片丙",page.selected());
            tapCover(1); assertEquals("卡片甲",page.selected());
            tapCover(4); assertEquals("卡片乙",page.selected());
            assertTrue(page.clicks.isEmpty());
            tapCover(5);
            assertEquals(List.of("卡片乙"),page.clicks);
            assertEquals(java.util.Collections.nCopies(7,tv+"/0/"+HONGGUO+"/0"),Wire.events);
            Wire.events.clear();
            tapCover(6);
            assertEquals(List.of(tv+"/0/"+HONGGUO+"/6"),Wire.events);
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void coverHongguoNeverNavigatesAnotherAppKeyboardOrWrongDisplay()throws Exception{
        withHongguo(page->{
            page.root.setPackageName(VIDEO);
            tapCover(2); assertNull(page.selected());
            page.root.setPackageName(HONGGUO);
            page.keyboard=true;
            tapCover(2); assertNull(page.selected());
            page.keyboard=false;
            page.display=1;
            tapCover(2); assertNull(page.selected());
            page.display=0;
            PhoneRemoteAccessibility.connected=null;
            tapCover(5); assertNull(page.selected());
            PhoneRemoteAccessibility.connected=page.service;
            Wire.foreground=VIDEO;
            tapCover(2); assertNull(page.selected());
            assertTrue(page.clicks.isEmpty());
            assertFalse(Wire.events.isEmpty());
            for(String event:Wire.events)assertEquals(tv+"/0/"+HONGGUO+"/0",event);
        });
    }
    private java.util.function.Consumer<Boolean> holdHongguo(int action){
        Wire.foreground=null;
        Wire.held=null;
        tapCover(action);
        assertNotNull(Wire.held);
        Wire.foreground=HONGGUO;
        return Wire.held;
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void coverHongguoDelayedConfirmCannotClickReplacementWindow()throws Exception{
        withHongguo(page->{
            tapCover(2); assertEquals("卡片甲",page.selected());
            var pending=holdHongguo(5);
            page.window++;
            pending.accept(true);
            assertTrue(page.clicks.isEmpty());
            assertEquals(java.util.Collections.nCopies(2,tv+"/0/"+HONGGUO+"/0"),Wire.events);
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void coverHongguoPendingNavigationDiesOnBackOrRebinding()throws Exception{
        withHongguo(page->{
            var pending=holdHongguo(2);
            tapCover(6);
            pending.accept(true);
            assertNull(page.selected());
            assertEquals(List.of(tv+"/0/"+HONGGUO+"/0",tv+"/0/"+HONGGUO+"/6"),Wire.events);
            var second=holdHongguo(2);
            CoverHost.launched(activity,0,VIDEO);
            CoverHost.launched(activity,0,HONGGUO);
            second.accept(true);
            assertNull(page.selected());
            assertTrue(page.clicks.isEmpty());
            CoverHost.launched(activity,0,VIDEO);
            Wire.foreground=VIDEO;
            Wire.events.clear();
            tapCover(4);tapCover(5);
            assertEquals(List.of(tv+"/0/"+VIDEO+"/4",tv+"/0/"+VIDEO+"/5"),Wire.events);
        });
    }
    private void replacePanel(boolean newId){
        DisplayManager dm=RuntimeEnvironment.getApplication().getSystemService(DisplayManager.class);
        var old=activity;
        int before=tv;
        if(newId){
            setField(session,"token","a".repeat(64));
            ShadowDisplayManager.removeDisplay(before);
            session.onDisplayRemoved(before);
        }
        CoverHost.leaving(old);
        assertFalse(dialog.isShowing());
        assertFalse(CoverSession.active());
        assertNull(getField(host,"launchedPackage"));
        if(newId){
            assertEquals("a".repeat(64),getField(session,"resume"));
            tv=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
            assertNotEquals(before,tv);
            Display d=dm.getDisplay(tv);
            shadowOf(d).setName("HDMI");
            shadowOf(d).setState(Display.STATE_ON);
            shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        }
        // Model a successful handshake only. Keep the same live Hongguo task.
        setField(session,"resume","");
        setField(session,"current",tv);
        setField(session,"token","a".repeat(64));
        ((CoverSession.Dismissal)getField(session,"dismissal")).clear();
        activity=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        setField(activity,"mBase",activity.getBaseContext().createDisplayContext(dm.getDisplay(1)));
        assertEquals(tv,CoverHost.outputId(activity));
        assertEquals(tv,CoverHost.outputId(RuntimeEnvironment.getApplication()));
        assertEquals(1,ScreenRoute.target(activity));
        assertNull(getField(session,"panel"));
        assertTrue("allowed", (Boolean)callInstanceMethod(session,"allowed",from(int.class,tv)));
        assertTrue("inner", (Boolean)callInstanceMethod(session,"on",from(int.class,0)));
        assertTrue("cover", (Boolean)callInstanceMethod(session,"on",from(int.class,1)));
        activity.setIntent(new Intent().putExtra(CoverSession.REQUEST,(long)getField(session,"serial")));
        assertTrue(CoverSession.attach(activity));
        host=callConstructor(CoverHost.class,from(Activity.class,activity),from(Display.class,dm.getDisplay(1)),from(PackageInfo.class,CoverExtension.installed(activity)));
        setStaticField(CoverHost.class,"current",new WeakReference<>(host));
        dialog=getField(host,"window");ui=getField(host,"ui");
        dialog.show();
        shadowOf(Looper.getMainLooper()).idle();
        setField(getField(dialog.getWindow().getDecorView(),"mAttachInfo"),"mDisplay",dm.getDisplay(1));
        callInstanceMethod(host,"refresh");
        assertPanelActive();
        assertTrue(CoverSession.controls(activity,tv));
        assertTrue(ui.remoteVisible());
        assertTrue(status(),CoverHost.ready(activity,tv));
    }
    private void redAfterRebuild(boolean newId)throws Exception{
        withHongguo(page->{
            var late=holdHongguo(2);
            replacePanel(newId);
            late.accept(true);
            assertNull("late key from old session",page.selected());
            assertTrue(page.clicks.isEmpty());
            Wire.events.clear();
            tapCover(2);tapCover(4);tapCover(5);
            String result=page.clicks.toString();
            System.out.println("SCENARIO rebuilt newId="+newId+" status="+status()+" foreground="+Wire.foreground+" binding="+getField(host,"launchedPackage")+" dispatch="+Wire.events+" chosen="+result);
            assertEquals("reconnected Hongguo should navigate card B",List.of("卡片乙"),page.clicks);
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void samePlayerAfterPanelRecreation()throws Exception{redAfterRebuild(false);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void samePlayerAfterOutputReenumeration()throws Exception{redAfterRebuild(true);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void beforeRecreationAndAfterAutomaticRebind()throws Exception{
        withHongguo(page->{
            tapCover(2);tapCover(4);tapCover(5);
            assertEquals(List.of("卡片乙"),page.clicks);
            replacePanel(true);
            assertEquals(HONGGUO,getField(host,"launchedPackage"));
            // No explicit application launch needed after the new foreground check.
            Wire.events.clear();
            tapCover(2);tapCover(4);tapCover(5);
            System.out.println("SCENARIO rebind foreground="+Wire.foreground+" binding="+getField(host,"launchedPackage")+" dispatch="+Wire.events+" chosen="+page.clicks);
            assertEquals(2,page.clicks.size());
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void disconnectBeforeSetupFocus()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            displayControls(false);
            Intent pending=requestSetup(home,false);
            ShadowDisplayManager.removeDisplay(tv);
            session.onDisplayRemoved(tv);
            host.onDisplayRemoved(tv);
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(250));
            assertFalse(CoverSession.active());
            assertExpired(pending);
            assertTrue(Wire.events.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class,CoverFullscreenTest.Access.class,CoverFullscreenTest.Window.class,CoverFullscreenTest.Nodes.class})
    @Test public void disconnectWhileSearchingFullscreen()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            CoverFullscreenTest video=new CoverFullscreenTest();
            video.setUp();
            CountDownLatch started=new CountDownLatch(1),go=new CountDownLatch(1);
            try{
                video.button("全屏");
                CoverFullscreenTest.duringSearch=()->{
                    started.countDown();
                    try{go.await(6,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}
                };
                try{
                    assertTrue(remoteFullscreen().performClick());
                    assertTrue(started.await(4,TimeUnit.SECONDS));
                    ShadowDisplayManager.removeDisplay(tv);
                    session.onDisplayRemoved(tv);
                }finally{go.countDown();}
                finishFullscreen();
                assertEquals(0,CoverFullscreenTest.clicks);
                assertNotEquals("已点击全屏",status());
                assertTrue(Wire.events.isEmpty());
            }finally{video.close();}
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void unplugDuringHongguoConfirm()throws Exception{
        withHongguo(page->{
            tapCover(2);assertEquals("卡片甲",page.selected());
            var late=holdHongguo(5);
            ShadowDisplayManager.removeDisplay(tv);
            session.onDisplayRemoved(tv);
            host.onDisplayRemoved(tv);
            assertFalse(CoverSession.active());
            late.accept(true);
            assertTrue(page.clicks.isEmpty());
            assertFalse(CoverSession.controls(activity,tv));
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void outputResolutionChangeRetainsBinding()throws Exception{
        withHongguo(page->{
            DisplayManager dm=activity.getSystemService(DisplayManager.class);
            setField(host,"first",false);
            for(int width:new int[]{3840,1280,1920,3840,1920}){
                Display d=dm.getDisplay(tv);
                shadowOf(d).setWidth(width);shadowOf(d).setHeight(width*9/16);
                session.onDisplayChanged(tv);host.onDisplayChanged(tv);
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(180));
                assertTrue(CoverSession.controls(activity,tv));
                assertEquals(HONGGUO,getField(host,"launchedPackage"));
            }
            tapCover(2);tapCover(4);tapCover(5);
            assertEquals(List.of("卡片乙"),page.clicks);
        });
    }

    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void returningToHomeThenReopeningHongguoRestoresCardSelection()throws Exception{
        withMirror(false,(desktop,home,unused,plainHome)->{
            ComponentName component=new ComponentName(HONGGUO,HONGGUO+".HomeActivity");
            ActivityInfo info=shadowOf(home.getPackageManager()).addActivityIfNotPresent(component);
            info.enabled=info.exported=info.applicationInfo.enabled=true;
            AppCatalog.Entry red=new AppCatalog.Entry(component,"红果",null,null);
            Wire.foreground=HONGGUO;Sender.calls.clear();
            clickCover(red);
            oneLaunch(home,component);
            desktop.windowFocusChanged(false).pause();
            assertPanelActive();
            assertEquals(HONGGUO,getField(host,"launchedPackage"));
            // The retained foreground window must be visible to accessibility
            // both during reconstruction and after the later explicit launch.
            hongguoPage=new HongguoPage();
            PhoneRemoteAccessibility.connected=hongguoPage.service;
            try{
                replacePanel(true);
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(450));
                Sender.calls.clear(); Wire.events.clear();
                ui.select(1);
                clickCover(red);
                shadowOf(Looper.getMainLooper()).idle();
                assertEquals(HONGGUO,getField(host,"launchedPackage"));
                assertTrue(Sender.calls.isEmpty());
                System.out.println("SCENARIO direct retry while player foreground: "+status());
                // Simulate the OS delivering Home, not a physical Back/Home press.
                desktop.newIntent(plainHome).resume().windowFocusChanged(true);
                setField(getField(home.getWindow().getDecorView(),"mAttachInfo"),"mWindowVisibility",View.VISIBLE);
                assertSame(home,PhoneRemoteInput.televisionActivity(0,false));
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(450));
                ui.select(1);
                clickCover(red);
                oneLaunch(home,component);
                desktop.windowFocusChanged(false).pause();
                assertPanelActive();
                assertEquals(HONGGUO,getField(host,"launchedPackage"));
                assertTrue(ui.remoteVisible());
                tapCover(2);tapCover(4);tapCover(5);
                System.out.println("SCENARIO Home then re-open from cover selected "+hongguoPage.clicks);
                assertEquals(List.of("卡片乙"),hongguoPage.clicks);
            }finally{hongguoPage.close();hongguoPage=null;}
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void removalRevokesPendingLaunchEvenIfSinkIdReturns()throws Exception{
        withMirror(true,(desktop,home,player,plainHome)->{
            Sender.calls.clear();
            clickCover(new AppCatalog.Entry(player,"Video",null,null));
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(ui.launchPending());
            assertNotNull(Wire.held);
            var delayed=Wire.held;
            press(KeyEvent.KEYCODE_BACK);
            host.onDisplayRemoved(tv);
            host.onDisplayAdded(tv);
            assertFalse(ui.launchPending());
            assertEquals("未连接 HDMI",status());
            delayed.accept(true);
            assertNull(getField(host,"launchedPackage"));
            assertFalse(Wire.events.stream().anyMatch(s->s.endsWith("/6")));
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(145));
            assertEquals(tv,host.output());
            assertEquals("正在连接",status());
            assertNotSame(delayed,Wire.held);
            Wire.held.accept(false);
            assertEquals("控制异常",status());
            assertFalse(CoverHost.ready(activity,tv));
            Wire.foreground=null;
            callInstanceMethod(host,"refresh");
            Wire.held.accept(true);
            assertEquals("已连接",status());
            assertTrue(CoverHost.ready(activity,tv));
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void recoveryCannotAdoptAChangedWindowOrRepeatAnOldKey()throws Exception{
        withHongguo(page->{
            callInstanceMethod(host,"clearTarget");
            Wire.foreground=null;
            tapCover(2);
            assertNotNull(Wire.held);
            page.window++;
            Wire.held.accept(true);
            assertNull(getField(host,"launchedPackage"));
            assertTrue(page.clicks.isEmpty());
            assertNull(page.selected());
            assertEquals("控制异常",status());
            tapCover(5);
            var stale=Wire.held;
            ui.select(2);
            ui.select(0);
            stale.accept(true);
            assertNull(getField(host,"launchedPackage"));
            assertTrue(page.clicks.isEmpty());
            Wire.foreground=HONGGUO;
            tapCover(2);
            assertEquals(HONGGUO,getField(host,"launchedPackage"));
            assertEquals("卡片甲",page.selected());
            assertTrue(page.clicks.isEmpty());
        });
    }

    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void hongguoLosingServiceClearsReadinessAndRecoversAfterReconnect()throws Exception{
        withHongguo(page->{
            setField(host,"first",false);
            PhoneRemoteAccessibility.connected=null;
            callInstanceMethod(host,"refresh");
            assertFalse(CoverHost.ready(activity,tv));
            assertEquals("控制异常",status());
            tapCover(5);
            assertTrue(status().contains("无障碍"));
            assertTrue(page.clicks.isEmpty());
            PhoneRemoteAccessibility.connected=page.service;
            callInstanceMethod(host,"refresh");
            assertTrue(CoverHost.ready(activity,tv));
            tapCover(2);tapCover(5);
            assertEquals(List.of("卡片甲"),page.clicks);
        });
    }
    @Config(shadows={Template.class,Peer.class,Wire.class,HomeWire.class})
    @Test public void confirmedTaskReceiptChangesOnlyOnSameLiveSession()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            String physical="b".repeat(64),old="a".repeat(64);
            setField(session,"sinkDigest",physical);
            setField(session,"token",old);
            long lease=CoverSession.receiptLease(tv);
            assertTrue(lease>=0);
            CoverSession.rememberForeground(lease+1,tv,HONGGUO,"t23}");
            CoverSession.rememberForeground(lease,tv+1,HONGGUO,"t23}");
            assertEquals(old,getField(session,"token"));
            CoverSession.rememberForeground(lease,tv,HONGGUO,"t23}");
            String confirmed=CoverSession.resumeDigest(physical,HONGGUO,"t23}");
            assertEquals(confirmed,getField(session,"token"));
            session.onDisplayRemoved(tv);
            CoverSession.rememberForeground(lease,tv,VIDEO,"t45}");
            assertEquals(confirmed,getField(session,"resume"));
            assertFalse(CoverSession.active());
        });
    }
    private void homeReceiptAfterVideo(boolean focus,boolean confirmed,boolean leave)throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            String physical="b".repeat(64);
            setField(session,"sinkDigest",physical);
            setField(session,"token","a".repeat(64));
            desktop.windowFocusChanged(false).pause();
            CoverHost.launched(activity,0,VIDEO);
            long lease=CoverSession.receiptLease(tv);
            CoverSession.rememberForeground(lease,tv,VIDEO,"t314}");
            String old=CoverSession.resumeDigest(physical,VIDEO,"t314}");
            assertEquals(old,getField(session,"token"));
            Wire.events.clear();
            Wire.foreground=null;
            desktop.resume();
            assertEquals(57,home.getTaskId());
            if(focus){
                desktop.windowFocusChanged(true);
                shadowOf(Looper.getMainLooper()).idle();
                assertEquals(1,Wire.events.stream().filter((tv+"/0/null/0")::equals).count());
            }
            assertNull(getField(host,"launchedPackage"));
            // A late receipt for the old player must not replace Home.
            CoverSession.rememberForeground(lease,tv,VIDEO,"t315}");
            if(confirmed)CoverSession.rememberForeground(lease,tv,null,"t57}");
            if(leave)desktop.pause();
            session.onDisplayRemoved(tv);
            String expected=leave?"":confirmed?CoverSession.resumeDigest(physical,null,"t57}"):
                    BindingStatusAccess.digest(("cover-home "+physical+" local.yueban.android:t57}\n")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertNotEquals(old,getField(session,"resume"));
            assertEquals(expected,getField(session,"resume"));
            CoverSession.rememberForeground(lease,tv,VIDEO,"t316}");
            assertEquals(expected,getField(session,"resume"));
            assertFalse(CoverSession.active());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,CoverHome286Test.Task.class})
    @Test public void playerToHomeUnplugBeforeFocus()throws Exception{
        homeReceiptAfterVideo(false,false,false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,CoverHome286Test.Task.class})
    @Test public void playerToHomeUnplugBeforeReceipt()throws Exception{
        homeReceiptAfterVideo(true,false,false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,CoverHome286Test.Task.class})
    @Test public void playerToHomeUnplugAfterReceipt()throws Exception{
        homeReceiptAfterVideo(true,true,false);
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,CoverHome286Test.Task.class})
    @Test public void leavingHomeAgainVoidsItsUnconfirmedReceipt()throws Exception{
        homeReceiptAfterVideo(true,false,true);
    }
    private static final String SECOND="org.example.other";
    private long requestedAt;
    private void advanceFromRequest(long millis){
        // Inflating a tab and running queued frames can each advance the
        // Robolectric clock. Dispatch normal timers first, then land exactly
        // on the requested millisecond before injecting the result.
        long target=requestedAt+millis;
        long left=target-android.os.SystemClock.elapsedRealtime();
        assertTrue(left>100);
        shadowOf(Looper.getMainLooper()).idleFor(left-100,TimeUnit.MILLISECONDS);
        left=target-android.os.SystemClock.elapsedRealtime();
        assertTrue("remaining "+left,left>=0);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(left));
        assertEquals(millis,android.os.SystemClock.elapsedRealtime()-requestedAt);
    }
    private void submitPlayer(HomeActivity home,String pkg){
        ComponentName next=new ComponentName(pkg,pkg+".Player");
        ActivityInfo info=shadowOf(home.getPackageManager()).addActivityIfNotPresent(next);
        info.enabled=info.exported=info.applicationInfo.enabled=true;
        ui.select(1);
        clickCover(new AppCatalog.Entry(next,"Other",null,null));
        oneLaunch(home,next);
        assertPanelActive();
    }
    private java.util.function.Consumer<Boolean> switchingPlayer(
            ActivityController<HomeActivity> desktop,HomeActivity home,ComponentName player){
        Sender.calls.clear();
        setField(host,"first",false);
        clickCover(new AppCatalog.Entry(player,"Video",null,null));
        oneLaunch(home,player);
        desktop.windowFocusChanged(false).pause();
        settle();
        assertEquals(VIDEO,getField(host,"launchedPackage"));
        Wire.events.clear();
        Wire.foreground=null;
        Wire.held=null;
        submitPlayer(home,SECOND);
        assertTrue(ui.launchPending());
        CoverPages pages=getField(ui,"pages");
        CoverLaunch launches=getField(pages,"launches");
        Object request=getField(launches,"pending");
        requestedAt=(Long)getField(request,"deadline")-4800;
        assertNotNull(Wire.held);
        return Wire.held;
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void earlyRemoteRechecksSelectedPlayerWithoutHistoryOrQueuedBack()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var old=switchingPlayer(desktop,home,player);
            var history=new HomeStore(home).recentTimes();
            press(KeyEvent.KEYCODE_BACK);
            ui.select(0);
            assertFalse(ui.launchPending());
            Wire.foreground=SECOND;
            assertPanelActive();
            assertEquals(SECOND,getField(host,"launchedPackage"));
            assertEquals(2,Wire.events.stream().filter(s->s.endsWith("/"+SECOND+"/0")).count());
            old.accept(true);
            assertTrue(Wire.events.stream().allMatch(s->s.endsWith("/0")));
            tapCover(5);
            assertEquals(tv+"/0/"+SECOND+"/5",Wire.events.get(Wire.events.size()-1));
            assertEquals(history,new HomeStore(home).recentTimes());
            assertTrue(Sender.calls.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void backgroundPlayerConfirmationKeepsMoreOpenAndDiscardsOldBack()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var old=switchingPlayer(desktop,home,player);
            var history=new HomeStore(home).recentTimes();
            press(KeyEvent.KEYCODE_BACK);
            ui.select(2);
            Wire.foreground=SECOND;
            callInstanceMethod(host,"refresh");
            old.accept(true);
            assertEquals(2,(int)getField(ui,"tab"));
            assertFalse(ui.launchPending());
            assertEquals(SECOND,getField(host,"launchedPackage"));
            assertTrue(Wire.events.stream().allMatch(s->s.endsWith("/0")));
            assertEquals(history,new HomeStore(home).recentTimes());
            assertTrue(Sender.calls.isEmpty());
        });
    }
    private void launchBoundary(long millis)throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var delayed=switchingPlayer(desktop,home,player);
            var history=new HomeStore(home).recentTimes();
            press(KeyEvent.KEYCODE_BACK);
            advanceFromRequest(millis);
            Wire.foreground=SECOND;
            delayed.accept(true);
            delayed.accept(true);
            assertFalse(ui.launchPending());
            if(millis<4800){
                assertTrue(ui.remoteVisible());
                assertEquals(1,Wire.events.stream().filter(s->s.endsWith("/"+SECOND+"/6")).count());
                assertNotEquals(history,new HomeStore(home).recentTimes());
            }else{
                assertFalse(ui.remoteVisible());
                ui.select(0);
                assertPanelActive();
                assertTrue(Wire.events.stream().allMatch(s->s.endsWith("/0")));
                assertEquals(history,new HomeStore(home).recentTimes());
            }
            assertEquals(SECOND,getField(host,"launchedPackage"));
            assertTrue(Sender.calls.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void timelyLaunchStillCommitsBackAndHistoryOnce()throws Exception{launchBoundary(4799);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void exactLaunchDeadlineNeedsFreshObservation()throws Exception{launchBoundary(4800);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void slowPlayerCanStillBeControlledWithoutChangingTabs()throws Exception{launchBoundary(5000);}
    private void recheckBoundary(long millis)throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var old=switchingPlayer(desktop,home,player);
            ui.select(2);
            Wire.foreground=VIDEO;
            advanceFromRequest(9500);
            assertFalse(ui.remoteVisible());
            // Changing tabs takes time. Hold the NEW query, then test the
            // exact moment its result arrives, including an expired reply.
            Wire.foreground=null;
            Wire.held=null;
            host.restore();
            var fresh=Wire.held;
            assertNotNull(fresh);
            assertNotSame(old,fresh);
            assertEquals(tv+"/0/"+SECOND+"/0",Wire.events.get(Wire.events.size()-1));
            advanceFromRequest(millis);
            Wire.foreground=SECOND;
            fresh.accept(true);
            old.accept(true);
            assertEquals(millis<10_000?SECOND:VIDEO,getField(host,"launchedPackage"));
            assertEquals(millis<10_000,CoverHost.ready(activity,tv));
            assertTrue(Sender.calls.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void restoreStillChecksSubmittedPlayerJustBeforeExpiry()throws Exception{recheckBoundary(9999);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void restoreNeverExtendsSubmittedPlayerExpiry()throws Exception{recheckBoundary(10_000);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void interruptedLaunchKeepsAThenPollsBWithoutAdoptingUnknownApp()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var old=switchingPlayer(desktop,home,player);
            Wire.foreground=VIDEO;
            ui.select(0);
            assertPanelActive();
            tapCover(5);
            assertEquals(tv+"/0/"+VIDEO+"/5",Wire.events.get(Wire.events.size()-1));
            Wire.foreground="org.example.stranger";
            host.restore();
            assertFalse(CoverHost.ready(activity,tv));
            old.accept(true);
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            Wire.foreground=SECOND;
            shadowOf(Looper.getMainLooper()).idleFor(2100,TimeUnit.MILLISECONDS);
            assertEquals(SECOND,getField(host,"launchedPackage"));
            assertTrue(CoverHost.ready(activity,tv));
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void onlyLastManualRestoreMayCommitAProbe()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var old=switchingPlayer(desktop,home,player);
            ui.select(2);
            host.restore();var one=Wire.held;
            host.restore();var two=Wire.held;
            host.restore();var three=Wire.held;
            assertNotSame(old,one);
            assertNotSame(one,two);
            assertNotSame(two,three);
            old.accept(true);one.accept(true);two.accept(true);
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            assertFalse(CoverHost.ready(activity,tv));
            three.accept(true);
            assertEquals(SECOND,getField(host,"launchedPackage"));
            assertTrue(Sender.calls.isEmpty());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void newChoiceRevokesBothLaunchAndFreshProbeForB()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            var old=switchingPlayer(desktop,home,player);
            ui.select(0);
            settle();
            var recheck=Wire.held;
            assertNotSame(old,recheck);
            String third="org.example.third";
            submitPlayer(home,third);
            var current=Wire.held;
            old.accept(true);recheck.accept(true);
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            assertTrue(ui.launchPending());
            Wire.foreground=third;
            current.accept(true);
            assertEquals(third,getField(host,"launchedPackage"));
            Wire.foreground=SECOND;
            host.restore();
            assertEquals(third,getField(host,"launchedPackage"));
            assertFalse(CoverHost.ready(activity,tv));
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class,
            CoverAccess.class,CoverWindow.class,CoverNodes.class})
    @Test public void lostHongguoServiceDoesNotBlockVerifiedPreviousPlayer()throws Exception{
        withHongguo(page->{
            setField(host,"first",false);
            CoverHost.launched(activity,0,VIDEO);
            CoverHost.launched(activity,0,HONGGUO);
            var old=holdHongguo(5);
            PhoneRemoteAccessibility.connected=null;
            Wire.foreground=VIDEO;
            host.restore();
            old.accept(true);
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            assertTrue(CoverHost.ready(activity,tv));
            tapCover(5);
            assertEquals(tv+"/0/"+VIDEO+"/5",Wire.events.get(Wire.events.size()-1));
            assertTrue(page.clicks.isEmpty());
            PhoneRemoteAccessibility.connected=page.service;
            Wire.foreground=HONGGUO;
            page.keyboard=true;
            host.restore();
            assertFalse(CoverHost.ready(activity,tv));
            page.keyboard=false;
            host.restore();
            assertEquals(HONGGUO,getField(host,"launchedPackage"));
            tapCover(2);tapCover(5);
            assertEquals(List.of("卡片甲"),page.clicks);
        });
    }
    // Block only after CoverTarget has checked its live transport lease.
    // Keep the real parsing, queued main-thread result and receipt writer.
    @Implements(value=ControlConnection.class,isInAndroidSdk=false)
    public static class ReceiptControl {
        @Implementation protected static String use(Context app,int seconds,java.util.function.BooleanSupplier live,
                                                    ControlConnection.Action action)throws Exception{
            action.run(new WirelessAdbClient(app,true),47000);
            return null;
        }
    }
    @Implements(value=WirelessAdbClient.class,isInAndroidSdk=false)
    public static class ReceiptShell {
        static CountDownLatch started,release;
        static final List<String> checks=new CopyOnWriteArrayList<>();
        @Implementation protected void __constructor__(Context context,boolean existingOnly){}
        @Implementation protected void runDisplayOperation(int port,WirelessAdbClient.DisplayOperation operation)throws Exception{
            operation.run(script->{
                checks.add(script);
                started.countDown();
                if(!release.await(6,TimeUnit.SECONDS))throw new java.io.IOException("fixture timeout");
                return "OK t314}";
            });
        }
    }
    private void finishReceipt()throws Exception{
        java.util.concurrent.Executor queries=getStaticField(CoverTarget.class,"queries");
        CountDownLatch posted=new CountDownLatch(1);
        queries.execute(posted::countDown);
        assertTrue(posted.await(5,TimeUnit.SECONDS));
        assertPanelActive();
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,HomeWire.class,Sender.class,ReceiptControl.class,ReceiptShell.class})
    @Test public void leavingAppsBeforeReceiptCannotRewriteTheTaskUntilFreshProbe()throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            String physical="b".repeat(64),previous="a".repeat(64);
            setField(session,"sinkDigest",physical);
            setField(session,"token",previous);
            setField(host,"first",false);
            Sender.calls.clear();
            ReceiptShell.checks.clear();
            ReceiptShell.started=new CountDownLatch(1);
            ReceiptShell.release=new CountDownLatch(1);
            try{
                clickCover(new AppCatalog.Entry(player,"Video",null,null));
                oneLaunch(home,player);
                desktop.windowFocusChanged(false).pause();
                assertPanelActive();
                assertTrue(ReceiptShell.started.await(4,TimeUnit.SECONDS));
                assertTrue(ui.launchPending());
                ui.select(2);
            }finally{ReceiptShell.release.countDown();}
            finishReceipt();
            assertFalse(ui.remoteVisible());
            assertEquals(previous,getField(session,"token"));
            assertNull(getField(host,"launchedPackage"));
            host.restore();
            finishReceipt();
            assertEquals(VIDEO,getField(host,"launchedPackage"));
            assertEquals(CoverSession.resumeDigest(physical,VIDEO,"t314}"),getField(session,"token"));
            assertEquals(2,ReceiptShell.checks.size());
            for(String script:ReceiptShell.checks){
                assertTrue(script.contains("-v expected="+VIDEO+" -v capture=1"));
                assertFalse(script.contains("input -d "));
            }
            assertTrue(Sender.calls.isEmpty());
            assertTrue(new HomeStore(home).recent().isEmpty());
        });
    }
    @After public void stop(){
        sink=null;
        AppLaunchGate gate=getStaticField(UnifiedAppLaunch.class,"GATE");
        setField(gate,"nextLaunch",0L);
        Policy.caller=null;
        Sender.calls.clear();
        if(session==null)return;
        if(dialog!=null && dialog.isShowing())dialog.dismiss();
        setStaticField(CoverSession.class,"instance",null);
        setStaticField(CoverHost.class,"current",new WeakReference<CoverHost>(null));
    }

    private void lateRedWithoutService(boolean fromPlayer)throws Exception{
        withMirror(false,(desktop,home,player,plainHome)->{
            setField(host,"first",false);
            if(fromPlayer){
                clickCover(new AppCatalog.Entry(player,"Video",null,null));
                oneLaunch(home,player);
                desktop.windowFocusChanged(false).pause();
                settle();
                assertEquals(VIDEO,getField(host,"launchedPackage"));
            }
            assertNull(PhoneRemoteAccessibility.connected);
            Wire.events.clear();
            Wire.foreground=null;
            Wire.held=null;
            submitPlayer(home,HONGGUO);
            if(!fromPlayer)desktop.windowFocusChanged(false).pause();
            var delayed=Wire.held;
            assertTrue(ui.launchPending());
            assertNotNull(delayed);
            press(KeyEvent.KEYCODE_BACK);
            Wire.foreground=HONGGUO;
            ui.select(0);
            assertPanelActive();
            delayed.accept(true);
            assertEquals(HONGGUO,getField(host,"launchedPackage"));
            assertFalse(CoverHost.ready(activity,tv));
            tapCover(2);tapCover(5);
            assertTrue(Wire.events.stream().allMatch(s->s.endsWith("/0")));
            press(KeyEvent.KEYCODE_BACK);
            assertEquals(1,Wire.events.stream().filter(s->s.endsWith("/"+HONGGUO+"/6")).count());
            assertEquals(1,Wire.events.stream().filter(s->!s.endsWith("/0")).count());
        });
    }
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void lateRedFromPlayerKeepsOnlyNewBackWithoutAccessibility()throws Exception{lateRedWithoutService(true);}
    @Config(shadows={Template.class,Peer.class,Policy.class,Wire.class,HomeWire.class,Sender.class})
    @Test public void lateRedFromHomeKeepsOnlyNewBackWithoutAccessibility()throws Exception{lateRedWithoutService(false);}
}
