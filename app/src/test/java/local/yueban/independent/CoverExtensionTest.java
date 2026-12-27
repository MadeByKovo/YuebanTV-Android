package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=33,qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverExtensionTest {
    private static String focus(String mode,String cover,String window,String app)throws Exception{
        String dump="Display: mDisplayId=1 (organized)\n"+cover+"\n"
                +"Display: mDisplayId=0 (organized)\n"+window+"\n"
                +"mFocusedApp=ActivityRecord{195363167 u0 "+app+" t2416}\n";
        java.lang.Process p=new ProcessBuilder("awk","-v","mode="+mode,CoverSession.WINDOWS).start();
        try(java.io.OutputStream in=p.getOutputStream()){
            in.write(dump.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        String text=new String(p.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).trim();
        int code=p.waitFor();
        assertTrue(code==0 || code==1);
        return code==0?text:"denied";
    }
    @Test public void explicitCoverLauncherOnlyRejoinsFromOurOwnHome()throws Exception{
        String y="local.yueban.android/local.yueban.independent.HomeActivity";
        String cover="mFocusedApp=ActivityRecord{103685437 u0 "+y+" t2428}\n"
                +"mCurrentFocus=Window{2f67e26 u0 "+y+"}";
        String app="com.phoenix.read/com.dragon.read.ShortSeriesLandActivity";
        String none="mCurrentFocus=null";
        assertEquals("ok com.phoenix.read:t2416}",focus("manual",cover,none,app));
        assertEquals("ok local.yueban.android:t2416}",focus("manualready",cover,none,y));
        assertEquals("denied",focus("before",cover,none,app));
        assertEquals("denied",focus("manual",cover.replace(y,"other.app/.HomeActivity"),none,app));
        assertEquals("denied",focus("manual",cover,none,"com.android.settings/.Settings"));
        assertEquals("denied",focus("manual",cover.replace("2f67e26 u0 "+y,"2f67e26 u0 com.android.systemui/.Dialog"),none,app));
    }
    @Test public void primaryHomeCanStayOnInnerWithoutMovingOtherYuebanTasks()throws Exception{
        String home="mFocusedApp=ActivityRecord{51672199 u0 com.android.systemui/.subscreen.SubHomeActivity t4}\n"
                +"mCurrentFocus=Window{feffce4 u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity}";
        String y="local.yueban.android/local.yueban.independent.";
        assertEquals("ok local.yueban.android:t2416}",focus("before",home,"mCurrentFocus=null",y+"HomeActivity"));
        assertEquals("denied",focus("before",home,"mCurrentFocus=null",y+"CoverRemoteActivity"));
        assertEquals("denied",focus("manual",home,"mCurrentFocus=null",y+"HomeActivity"));
    }
    @Test public void hdmiPowerLossRecoveryExpiresAndRequiresUnlock()throws Exception{
        String hash="a".repeat(64);
        assertTrue(CoverSession.canResume(hash,4000,true,true));
        assertFalse(CoverSession.canResume(hash,0,true,true));
        assertFalse(CoverSession.canResume(hash,8001,true,true));
        assertFalse(CoverSession.canResume(hash,4000,false,true));
        assertFalse(CoverSession.canResume(hash,4000,true,false));
        assertFalse(CoverSession.canResume("",4000,true,true));
        assertFalse(CoverSession.canResume(null,4000,true,true));
    }
    @Test public void slowAdapterWaitsThroughSleepButRequiresUnlock(){
        String hash="a".repeat(64);
        long window=CoverSession.RECONNECT_WAIT;
        assertTrue(CoverSession.retryBeforeWake(true,0,window-54202));
        assertTrue(CoverSession.retryBeforeWake(true,1,window-81399));
        assertFalse(CoverSession.retryBeforeWake(true,2,window-81399));
        assertFalse(CoverSession.retryBeforeWake(false,0,window));
        assertFalse(CoverSession.retryBeforeWake(true,0,1500));
        assertFalse(CoverSession.retryBeforeWake(true,0,window+1));
        assertTrue(window>81399 && window<=120000);
        assertEquals(CoverSession.Pending.WAIT,CoverSession.reconnect(hash,window,-1,true,true,true));
        assertEquals(CoverSession.Pending.WAIT,CoverSession.reconnect(hash,window-81399,147,false,true,false));
        assertEquals(CoverSession.Pending.START,CoverSession.reconnect(hash,window-81399,147,false,true,true));
        assertEquals(CoverSession.Pending.DROP,CoverSession.reconnect(hash,window+1,147,false,true,true));
        assertEquals(CoverSession.Pending.DROP,CoverSession.reconnect(hash,window-81399,147,true,false,true));
        assertTrue(CoverSession.draining(window-500,true,true));
        assertFalse(CoverSession.draining(window-500,false,true));
        assertFalse(CoverSession.draining(window-500,true,false));
        assertFalse(CoverSession.draining(window-2500,true,true));
        assertFalse(CoverSession.draining(window-81399,true,true));
        assertFalse(CoverSession.draining(0,true,true));
        assertEquals(CoverSession.Pending.WAIT,CoverSession.reconnect(hash,45000,-1,true,true,true));
        assertEquals(CoverSession.Pending.WAIT,CoverSession.reconnect(hash,42000,-1,false,false,false));
        assertEquals(CoverSession.Pending.WAIT,CoverSession.reconnect(hash,26176,141,false,true,false));
        assertEquals(CoverSession.Pending.START,CoverSession.reconnect(hash,45000-18824,141,false,true,true));
        assertEquals(CoverSession.Pending.DROP,CoverSession.reconnect(hash,20000,141,true,false,true));
        assertEquals(CoverSession.Pending.DROP,CoverSession.reconnect(hash,0,141,false,true,true));
        assertEquals(CoverSession.Pending.DROP,CoverSession.reconnect("",40000,141,false,true,true));
    }
    @Test public void sleepingTaskIsOnlyAHintBeforeTheHandoff()throws Exception{
        String home="mFocusedApp=ActivityRecord{51672199 u0 com.android.systemui/.subscreen.SubHomeActivity t4}\n"
                +"mCurrentFocus=Window{feffce4 u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity}";
        String y="local.yueban.android/local.yueban.independent.HomeActivity";
        String idle="mCurrentFocus=null\nmFocusedApp=null\n"
                +"  * Task{a4b631f #2438 type=home U=0 rootTaskId=1 visible=true visibleRequested=false mode=fullscreen sz=1}\n"
                +"    * ActivityRecord{199076217 u0 "+y+" t2438}\nDisplay: mDisplayId=141 (organized)";
        assertEquals("ok local.yueban.android:t2438}",focus("before",home,idle,y));
        assertEquals("denied",focus("ready",home,idle,y));
        assertEquals("denied",focus("before",home,idle.replace("visible=true","visible=false"),y));
        assertEquals("denied",focus("before",home,idle.replace("u0 ","u10 "),y));
        assertEquals("denied",focus("before",home,idle.replace(y,"com.android.settings/.Settings"),y));
        assertEquals("denied",focus("before",home,idle.replace("mode=fullscreen","mode=freeform"),y));
    }
    @Test @Config(qualifiers="w880dp-h360dp-land-xxhdpi",shadows=VisiblePosterDesktop.class)
    public void shortPosterOverviewKeepsPhoneInsetsAndNavigation(){
        AppleTvStyle.select(c,true);
        try(var ctl=Robolectric.buildActivity(HomeActivity.class).setup()){
            HomeActivity owner=ctl.get();
            assertTrue(owner.shortInnerOverview());
            assertFalse(MonitorLayout.fitWindow(owner,owner.shortInnerOverview()));
            assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,
                    owner.getWindow().getAttributes().layoutInDisplayCutoutMode);
            int flags=owner.getWindow().getDecorView().getSystemUiVisibility();
            assertEquals(0,flags & (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION));
            AppleTvStyle.select(c,false);
            assertFalse(owner.shortInnerOverview());
            assertFalse(MonitorLayout.fitWindow(owner));
            assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
                    owner.getWindow().getAttributes().layoutInDisplayCutoutMode);
        }
    }
    @Test public void reconnectChecksPhysicalSinkAndOriginalTaskBeforeEntering()throws Exception{
        String hash="ab".repeat(32);
        CoverSession.open(139,false,hash,cmd->{
            assertTrue(cmd.contains("displayId=139,") && cmd.contains("uniqueId=local:"));
            assertTrue(cmd.contains("$physical $original") && cmd.contains("sha256sum"));
            assertTrue(cmd.indexOf(hash)>0 && cmd.indexOf(hash)<cmd.indexOf("cmd device_state state 4"));
            assertTrue(cmd.contains("windows before") && cmd.contains("windows ready") && !cmd.contains("windows manual"));
            return "OK";
        });
        CoverSession.open(139,true,"",cmd->{
            assertTrue(cmd.contains("windows manual") && cmd.contains("windows manualready"));
            return "OK";
        });
        for(String invalid:new String[]{null,"*",hash+";","A".repeat(64),"a".repeat(65)})
            assertThrows(java.io.IOException.class,()->CoverSession.open(139,false,invalid,c->{fail();return "";}));
        assertThrows(java.io.IOException.class,()->CoverSession.open(139,true,hash,c->{fail();return "";}));
    }
    @Test public void waitOnlyForSameCoverHomeBeforeConcurrentHandoff()throws Exception{
        String home="mFocusedApp=ActivityRecord{51672199 u0 com.android.systemui/.subscreen.SubHomeActivity t4}\n";
        String focus="mCurrentFocus=Window{feffce4 u0 com.android.systemui/com.android.systemui.subscreen.SubHomeActivity}";
        String app="com.phoenix.read/com.dragon.read.ShortSeriesActivity";
        String none="mCurrentFocus=null";
        String expected="ok com.phoenix.read:t2416}";
        assertEquals("wait com.phoenix.read:t2416}",focus("before",home+none,none,app));
        assertEquals(expected,focus("before",home+focus,none,app));
        assertEquals(expected,focus("ready",home+none,none,app));
        assertEquals("denied",focus("ready",home.replace("com.android.systemui","other.app")+none,none,app));
        assertEquals("denied",focus("before",home+focus,none,"com.android.settings/.Settings"));
        CoverSession.command(138,0,cmd->{
            assertTrue(cmd.contains("flock -n 0") && cmd.contains("windows before") && cmd.contains("windows ready"));
            assertTrue(cmd.contains("ok $original") && cmd.contains("sleep 0.2"));
            return "OK";
        });
    }
    @Test public void remoteKeysRequireRealInnerWindowAndCoverTaskOnDisplayOne()throws Exception{
        String panel="mCurrentFocus=null\nmFocusedApp=ActivityRecord{122408829 u0 "
                +"local.yueban.android/local.yueban.independent.CoverRemoteActivity t2419}";
        String app="com.phoenix.read/com.dragon.read.ShortSeriesLandActivity";
        String window="mCurrentFocus=Window{e914bd3 u0 "+app+"}";
        assertEquals("",focus("key",panel,window,app));
        assertEquals("denied",focus("key",panel,"mCurrentFocus=null",app));
        assertEquals("denied",focus("key",panel,window.replace(app,"com.android.systemui/.Dialog"),app));
        String permission="com.google.android.permissioncontroller/.GrantPermissionsActivity";
        assertEquals("denied",focus("key",panel,window.replace(app,permission),permission));
        assertEquals("denied",focus("key","Display: mDisplayId=138 (organized)\n"+panel,window,app));
        CoverSession.command(138,5,cmd->{
            assertTrue(cmd.contains("mBaseState=") && cmd.contains("mCommittedState=") && cmd.contains("mode=key"));
            return "OK";
        });
    }
    @Test public void oneFoldRequiresSameWiredOutputAndUnlockedPhysicalCover(){
        assertTrue(CoverSession.eligible(138,138,true,true,true,false,1));
        assertFalse(CoverSession.eligible(138,139,true,true,true,false,1));
        assertFalse(CoverSession.eligible(1,1,true,true,true,false,1));
        assertFalse(CoverSession.eligible(-1,-1,true,true,true,false,1));
        assertFalse(CoverSession.eligible(138,138,false,true,true,false,1));
        assertFalse(CoverSession.eligible(138,138,true,false,true,false,1));
        assertFalse(CoverSession.eligible(138,138,true,true,false,false,1));
        assertFalse(CoverSession.eligible(138,138,true,true,true,true,1));
        assertFalse(CoverSession.eligible(138,138,true,true,true,false,0));
    }
    @Test public void concurrentRemoteIsNotAnExportedLauncher()throws Exception{
        Context app=RuntimeEnvironment.getApplication();
        ActivityInfo a=app.getPackageManager().getActivityInfo(new ComponentName(app,CoverRemoteActivity.class),0);
        assertFalse(a.exported);
        assertNotEquals(app.getPackageName(),a.taskAffinity);
        assertFalse(CoverSession.active());
    }
    @Test public void concurrentSessionNeverLaunchesOrRestartsSourceApp()throws Exception{
        CoverSession.command(138,0,cmd->{
            assertTrue(cmd.contains("mOverrideState=Optional.empty") && cmd.contains("CONCURRENT_INNER_DEFAULT"));
            assertTrue(cmd.contains("cmd device_state state reset") && cmd.contains("CoverRemoteActivity"));
            assertTrue(cmd.contains("Display id 138:") && cmd.contains("inputRestricted=false"));
            assertTrue(cmd.contains("original=") && cmd.contains("mFocusedApp=ActivityRecord"));
            assertFalse(cmd.contains("am start") || cmd.contains("force-stop") || cmd.contains("input -d") || cmd.contains("wm size"));
            return "OK";
        });
    }
    @Test public void scopedCoverInputOnlyAcceptsKnownActionsOnLiveMirror()throws Exception{
        for(int k:new int[]{-1,8,66})assertThrows(java.io.IOException.class,()->CoverSession.command(138,k,c->{fail();return "";}));
        for(int d:new int[]{-1,0,1})assertThrows(java.io.IOException.class,()->CoverSession.command(d,1,c->{fail();return "";}));
        int[] codes={19,20,21,22,23,4,3};
        for(int i=0;i<codes.length;i++){
            int expected=codes[i];
            CoverSession.command(138,i+1,cmd->{
                assertTrue(cmd.contains("Display id 138:") && cmd.contains("inputRestricted=false"));
                assertTrue(cmd.contains("CoverRemoteActivity") && cmd.contains("mOverrideState="));
                assertTrue(cmd.contains("input -d 0 keyevent "+expected+" &&"));
                return "OK";
            });
        }
    }
    @Test public void samePreferenceCanLosePhysicalRotationWithoutPause(){
        assertTrue(HomeRotation.checkInner(1,1,0,Display.STATE_ON,false,false,false));
        assertTrue(HomeRotation.checkInner(2,2,0,Display.STATE_ON,false,false,false));
        assertFalse(HomeRotation.checkInner(1,1,0,Display.STATE_ON,true,false,false));
        assertFalse(HomeRotation.checkInner(1,1,0,Display.STATE_ON,false,true,false));
        assertFalse(HomeRotation.checkInner(1,1,0,Display.STATE_ON,false,false,true));
    }
    @Test public void neverReassertOnCoverExternalSleepManualOrReleased(){
        for(int id:new int[]{1,130,131})assertFalse(HomeRotation.checkInner(1,1,id,Display.STATE_ON,false,false,false));
        for(int state:new int[]{Display.STATE_OFF,Display.STATE_DOZE})assertFalse(HomeRotation.checkInner(1,1,0,state,false,false,false));
        for(int requested:new int[]{-1,0,2})assertFalse(HomeRotation.checkInner(requested,1,0,Display.STATE_ON,false,false,false));
        assertFalse(HomeRotation.checkInner(0,0,0,Display.STATE_ON,false,false,false));
    }
    private final Context c=RuntimeEnvironment.getApplication();
    private PackageInfo peer(){
        PackageInfo p=new PackageInfo();p.packageName=CoverExtension.PKG;p.setLongVersionCode(1);
        p.applicationInfo=new ApplicationInfo();p.applicationInfo.enabled=true;p.applicationInfo.uid=11222;
        p.applicationInfo.metaData=new Bundle();p.applicationInfo.metaData.putInt(CoverExtension.PROTOCOL,1);
        ActivityInfo a=new ActivityInfo();a.name=CoverExtension.PANEL;a.enabled=a.exported=true;
        a.permission=CoverExtension.PERMISSION;p.activities=new ActivityInfo[]{a};return p;
    }
    private JSONObject record(String pkg)throws Exception{
        return new JSONObject().put("code","006731").put("schema",1).put("channel","install")
        .put("repository",BuildConfig.CNB_UPDATE_REPO).put("packageName",pkg).put("title","悦伴副屏扩展")
        .put("versionName","1.0").put("versionCode",1).put("releaseNotes","测试").put("apkCertificate",BuildConfig.UPDATE_CERT)
        .put("tag","extension-1").put("apk","extension.apk").put("size",18000).put("sha256","1".repeat(64));
    }
    @Test public void managementRequiresARealPeer(){
        assertNull(CoverExtension.installed(c));assertFalse(CoverExtension.enabled(c));
        assertNull(CoverExtension.panel(c));
        try(var ctl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctl.get();LinearLayout body=new LinearLayout(a);a.setContentView(body);
            new UpdateActivity.Content(a,new Handler(Looper.getMainLooper()),body,true);
            assertEquals(View.GONE,body.findViewWithTag("update:cover").getVisibility());
            assertEquals(View.VISIBLE,body.findViewWithTag("update:install-code").getVisibility());
            assertNotNull(CoverExtension.launch(a));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        }
    }
    @Test public void noLegacyDesktopOrController(){
        assertTrue(CoverExtension.legacy("local.yueban.independent"));assertTrue(CoverExtension.legacy("local.coverpanel"));
        assertFalse(CoverExtension.legacy(CoverExtension.PKG));assertFalse(CoverExtension.legacy("local.yueban.android"));
    }
    @Test public void trustIncludesMetadataAndSignaturePermission(){
        PackageInfo p=peer();assertTrue(CoverExtension.valid(p));
        p.activities[0].permission=null;assertFalse(CoverExtension.valid(p));
        p=peer();p.activities[0].exported=false;assertFalse(CoverExtension.valid(p));
        p=peer();p.applicationInfo.flags=ApplicationInfo.FLAG_DEBUGGABLE;assertFalse(CoverExtension.valid(p));
        p=peer();p.applicationInfo.metaData.putInt(CoverExtension.PROTOCOL,2);assertFalse(CoverExtension.valid(p));
        p=peer();p.applicationInfo.enabled=false;assertFalse(CoverExtension.valid(p));
        p=peer();p.packageName="local.coverpanel";assertFalse(CoverExtension.valid(p));
    }
    @Test public void wrongSignerNeverAccepted()throws Exception{
        assertThrows(SecurityException.class,()->new InstallCode("006731",record(CoverExtension.PKG).put("apkCertificate","e".repeat(64))));
    }
    @Test public void updateCannotChangeTarget()throws Exception{
        InstallCode other=new InstallCode("006731",record("local.yueban.android"));
        assertThrows(SecurityException.class,()->CoverExtension.offer(other,true));
        CoverExtension.offer(other,false);
        InstallCode valid=new InstallCode("006731",record(CoverExtension.PKG));CoverExtension.offer(valid,true);
        assertTrue(valid.assetUrl().endsWith("/extension-1/extension.apk"));
    }
    @Test public void cancelledInstallCannotReplaceSavedCode()throws Exception{
        SharedPreferences p=CoverExtension.prefs(c);p.edit().putString("code","000123").apply();
        CoverExtension.remember(c,new InstallCode("006731",record(CoverExtension.PKG)));
        assertEquals("000123",p.getString("code",""));assertEquals("006731",p.getString("pendingCode",""));
        assertFalse(CoverExtension.enabled(c));
    }
    @Test public void restrictUserAndCommandSpace(){
        assertFalse(CoverBridge.accept(1,null));assertFalse(CoverBridge.accept(1,peer()));assertTrue(CoverBridge.accept(11222,peer()));
        assertNull(CoverBridge.command(0));assertNull(CoverBridge.command(-1));assertNull(CoverBridge.command(8));
        assertArrayEquals(new String[]{"up","down","left","right","ok","back","home"},CoverBridge.KEYS);
    }
    @Test public void supportedModels(){
        assertTrue(CoverExtension.supportedDevice("SM-F731B"));assertTrue(CoverExtension.supportedDevice("SM-F731N"));
        assertFalse(CoverExtension.supportedDevice("SM-S9280"));assertFalse(CoverExtension.supportedDevice(null));
    }
    @Test public void hostServiceRequiresSignature()throws Exception{
        PackageManager pm=c.getPackageManager();
        assertEquals(CoverExtension.PERMISSION,pm.getServiceInfo(new ComponentName(c,CoverBridge.class),0).permission);
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE,pm.getPermissionInfo(CoverExtension.PERMISSION,0).protectionLevel);
    }
    @Test public void hostedLayoutRequiresV2AndMetadata(){
        PackageInfo p=peer();
        assertFalse(CoverHost.hasLayout(null));assertFalse(CoverHost.hasLayout(p));
        p.applicationInfo.metaData.putInt(CoverHost.LAYOUT,0x7f020000);
        assertFalse(CoverHost.hasLayout(p));
        p.setLongVersionCode(2);assertTrue(CoverHost.hasLayout(p));
        p.applicationInfo.metaData.remove(CoverHost.LAYOUT);assertFalse(CoverHost.hasLayout(p));
        p.applicationInfo.metaData=null;assertFalse(CoverHost.hasLayout(p));
    }
    @Test public void padUsesDominantAxisAndTap(){
        assertEquals(5,CoverHost.gesture(11,-11,12));
        assertEquals(1,CoverHost.gesture(2,-12,12));
        assertEquals(2,CoverHost.gesture(-13,14,12));
        assertEquals(3,CoverHost.gesture(-20,15,12));
        assertEquals(4,CoverHost.gesture(22,-10,12));
    }
    @Test public void noCoverKeyMayLoopBackOrUseAnAbsentDisplay(){
        assertEquals(Display.INVALID_DISPLAY,CoverHost.outputId(c));
        for(int id:new int[]{1,0,Display.INVALID_DISPLAY,128}){
            assertFalse(PhoneRemoteInput.coverReady(id));
            for(int i=0;i<=8;i++){
                int action=i;
                assertThrows(PhoneSetupConfig.InputError.class,()->PhoneRemoteInput.coverKey(c,id,action));
            }
        }
        assertNull(Shadows.shadowOf((Application)c).getNextStartedActivity());
    }
    @Test public void disabledExtensionLeavesHomeAlone(){
        try(var ctl=Robolectric.buildActivity(HomeActivity.class).setup()){
            HomeActivity home=ctl.get();
            Intent welcome=Shadows.shadowOf(home).getNextStartedActivity();
            assertNotNull(welcome);
            assertEquals(new ComponentName(home,PhonePairActivity.class),welcome.getComponent());
            CoverExtension.route(home);
            assertFalse(CoverHost.showing());assertFalse(CoverHost.suppressed(home));
            CoverHost.leaving(home);CoverHost.reset();
            assertFalse(home.isFinishing());assertNull(Shadows.shadowOf(home).getNextStartedActivity());
        }
    }
    @Test public void wiredOutputNeverSelectsTheInternalPresentation(){
        int id=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w374dp-h360dp-land-xhdpi",1);
        int hdmi=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        try{
            android.hardware.display.DisplayManager dm=c.getSystemService(android.hardware.display.DisplayManager.class);
            for(int key:new int[]{id,hdmi}){
                Display d=dm.getDisplay(key);
                Shadows.shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
                Shadows.shadowOf(d).setName(key==hdmi?"HDMI":"内置屏幕");
                Shadows.shadowOf(d).setState(Display.STATE_ON);
            }
            assertEquals(hdmi,CoverHost.outputId(c));
            assertNull(CoverHost.tvRoot(hdmi));assertNull(CoverHost.tvHome(hdmi));assertFalse(CoverHost.homeKey(hdmi));
            for(int i=1;i<=7;i++){
                int key=i;
                assertThrows(PhoneSetupConfig.InputError.class,()->PhoneRemoteInput.coverKey(c,hdmi,key));
            }
        }finally{
            org.robolectric.shadows.ShadowDisplayManager.removeDisplay(hdmi);
            org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);
        }
    }
    @Test public void coverUsesOnlyReportedCutoutEdge(){
        android.graphics.Insets bottom=android.graphics.Insets.of(0,0,0,66);
        android.graphics.Insets top=android.graphics.Insets.of(0,66,0,0);
        assertEquals(bottom,CoverV2.panelInsets(bottom,false));
        assertEquals(top,CoverV2.panelInsets(bottom,true));
        assertEquals(top,CoverV2.panelInsets(top,false));
        assertEquals(android.graphics.Insets.NONE,CoverV2.panelInsets(android.graphics.Insets.NONE,false));
    }
    @Test public void projectionKeepsFocusAcrossControllerTouches(){
        try(var ctl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctl.get();
            LinearLayout strip=new LinearLayout(a);
            TextView first=new TextView(a),second=new TextView(a),title=new TextView(a);
            first.setFocusable(true);second.setFocusable(true);
            for(View item:new View[]{first,second,title}){strip.addView(item);CoverTv.keepFocus(item);}
            a.setContentView(strip);
            assertTrue(first.isFocusableInTouchMode());assertTrue(second.isFocusableInTouchMode());
            assertFalse(title.isFocusableInTouchMode());
            assertTrue(first.requestFocus());
            java.util.List<java.util.List<View>> rows=java.util.List.of(java.util.List.of(first,second));
            assertTrue(FocusNavigation.move(rows,strip.findFocus(),KeyEvent.KEYCODE_DPAD_RIGHT));
            assertSame(second,strip.findFocus());
            assertTrue(FocusNavigation.move(rows,strip.findFocus(),KeyEvent.KEYCODE_DPAD_LEFT));
            assertSame(first,strip.findFocus());
        }
    }
    @Test public void foldWithExistingHdmiRebindsOnlyOnCover(){
        CoverExtension.Startup s=new CoverExtension.Startup();
        s.created(0,null);
        assertFalse(s.rebind(129));assertFalse(s.rebind(0));
        assertTrue(s.rebind(1));assertFalse(s.allowed());assertFalse(s.rebind(1));
        Bundle state=new Bundle();s.save(state);
        CoverExtension.Startup fresh=new CoverExtension.Startup();
        fresh.created(1,state);
        assertTrue(fresh.allowed());assertFalse(fresh.rebind(1));
        fresh.attached();assertFalse(fresh.rebind(1));
    }
    @Test public void onlyRebindOnAwakeInnerAfterCoverAndAllowNextFold(){
        CoverExtension.Startup s=new CoverExtension.Startup();
        s.created(1,null);s.attached();
        assertFalse(s.rebindInner(129,true,true));assertFalse(s.rebindInner(1,true,true));
        assertFalse(s.rebindInner(0,false,true));assertFalse(s.rebindInner(0,true,false));
        assertTrue(s.rebindInner(0,true,true));assertFalse(s.rebindInner(0,true,true));
        Bundle state=new Bundle();s.save(state);
        CoverExtension.Startup inner=new CoverExtension.Startup();inner.created(0,state);
        assertFalse(inner.rebindInner(0,true,true));assertTrue(inner.rebind(1));
    }
    @Test public void honorHomePreferenceOnInnerWithoutRotatingCover(){
        for(int mode=0;mode<=2;mode++){
            assertEquals(mode,HomeActivity.homeMode(mode,false,false,false));
            assertEquals(0,HomeActivity.homeMode(mode,false,true,false));
            assertEquals(0,HomeActivity.homeMode(mode,false,false,true));
            assertEquals(1,HomeActivity.homeMode(mode,true,false,false));
            assertEquals(0,HomeActivity.homeMode(mode,true,false,true));
        }
    }
    @Test public void onlyAwakeOpenInnerUsesOrdinaryMirror(){
        assertTrue(MirrorSettings.ordinaryMirror(0,true,false));
        assertFalse(MirrorSettings.ordinaryMirror(0,false,false));
        assertFalse(MirrorSettings.ordinaryMirror(0,true,true));
        assertFalse(MirrorSettings.ordinaryMirror(1,true,false));
        assertFalse(MirrorSettings.ordinaryMirror(130,true,false));
        for(int m:new int[]{0,1,1024})assertEquals(m,MirrorSettings.trackedMode(MirrorSettings.trackedMode(m)));
    }
    @Test public void unplugPreservesUserCanvasAcrossRepeatedModes(){
        String a=WirelessAdbClient.canvasRecord("null","1080x2640","reset","1080x1920");
        assertEquals("reset",WirelessAdbClient.unplugTarget(a,tvPanel));
        String b=WirelessAdbClient.canvasRecord(a,"1080x2640","1080x1920","1050x1680");
        assertEquals("reset",WirelessAdbClient.unplugTarget(b,tvPanel.replace("1080x1920","1050x1680")));
        String c=WirelessAdbClient.canvasRecord(a,"1080x2640","990x2420","1080x1920");
        assertEquals("990x2420",WirelessAdbClient.unplugTarget(c,tvPanel));
        assertNull(WirelessAdbClient.unplugTarget(c,tvPanel.replace("1080x1920","990x2420")));
        assertNull(WirelessAdbClient.unplugTarget(c,tvPanel.replace("1080x2640","1080x2400")));
        assertNull(WirelessAdbClient.unplugTarget(c.replace("990x2420","reset;other"),tvPanel));
    }
    @Test public void unplugRechecksCableBeforeWritingAndVerifiesRestore()throws Exception{
        class Fake implements WirelessAdbClient.DisplayCommand {
            boolean reconnect,cleared;int checks,writes;String current=tvPanel;
            public String run(String command){
                if(command.startsWith("settings --user current get "))return "1080x2640:reset:1080x1920";
                if(command.startsWith("settings --user current delete ")){cleared=true;return "";}
                if(command.equals("cmd display get-displays"))return "Display id 0: type INTERNAL"+(reconnect && ++checks==2?"\nDisplay id 130: type EXTERNAL":"");
                if(command.equals("wm size"))return current;
                if(command.equals("wm size reset")){writes++;current=nativePanel;return "";}
                throw new AssertionError(command);
            }
        }
        Fake success=new Fake();WirelessAdbClient.unplugCanvas(success);assertTrue(success.cleared);assertEquals(1,success.writes);
        Fake changed=new Fake();changed.current=nativePanel;WirelessAdbClient.unplugCanvas(changed);assertEquals(0,changed.writes);
        Fake retry=new Fake();retry.reconnect=true;
        assertThrows(java.io.IOException.class,()->WirelessAdbClient.unplugCanvas(retry));
        assertEquals(0,retry.writes);assertFalse(retry.cleared);
    }
    @Test public void lateAttachIsRetryableButCannotLoop(){
        CoverExtension.Startup s=new CoverExtension.Startup();
        s.created(1,null);assertFalse(s.rebind(1));
        s.failed();assertTrue(s.allowed());assertTrue(s.rebind(1));
        Bundle state=new Bundle();s.save(state);
        CoverExtension.Startup next=new CoverExtension.Startup();next.created(1,state);
        next.failed();assertFalse(next.rebind(1));assertTrue(next.allowed());
        next.failed();assertFalse(next.allowed());
        next.retry();assertTrue(next.allowed());assertFalse(next.rebind(1));
    }
    @Test public void unlockAfterFoldTransfersOnlyOnceWithUnchangedHdmi(){
        CoverExtension.Handoff h=new CoverExtension.Handoff();
        h.focused(0);h.leavingInner(100,129);
        assertFalse(h.take(150,129,false,true));
        assertFalse(h.take(550,129,true,false));
        h.leavingInner(7200,129);
        assertTrue(h.take(7450,129,true,true));
        assertFalse(h.take(7600,129,true,true));
    }
    @Test public void noTransferFromOtherDisplaysUserExitExpiryOrOutputChange(){
        CoverExtension.Handoff h=new CoverExtension.Handoff();
        for(int d:new int[]{1,129}){h.focused(d);h.leavingInner(10,129);assertFalse(h.take(20,129,true,true));}
        h.focused(0);h.cancel();h.leavingInner(10,129);assertFalse(h.take(20,129,true,true));
        h.focused(0);h.leavingInner(10,-1);assertFalse(h.take(20,-1,true,true));
        h.focused(0);h.leavingInner(10,129);assertFalse(h.take(20,130,true,true));assertFalse(h.take(30,129,true,true));
        h.focused(0);h.leavingInner(10,129);assertFalse(h.take(46000,129,true,true));
    }
    private Display.Mode panelMode(int id,int w,int h)throws Exception{
        return Display.Mode.class.getConstructor(int.class,int.class,int.class,float.class).newInstance(id,w,h,60f);
    }
    private final String nativePanel="Physical size: 1080x2640";
    private final String tvPanel=nativePanel+"\nOverride size: 1080x1920";
    private final String mirrored="Physical density: 480\nOverride density: 320";
    private String target(String size,String density,String lease,String origin)throws Exception{
        Display.Mode tv=panelMode(1,1920,1080);
        return WirelessAdbClient.innerTarget(size,density,lease,origin,tv,new Display.Mode[]{tv,panelMode(2,1680,1050)});
    }
    @Test public void releaseOldHdmiCanvasWithoutClearingCustomSize()throws Exception{
        assertEquals("reset",target(tvPanel,mirrored,"reset:320","480:reset:1080x2640:1050x1680"));
        assertEquals("reset",target(tvPanel,mirrored,"reset:320","480:reset:1080x2640:reset"));
        assertEquals("990x2420",target(tvPanel,mirrored,"440:320","480:440:1080x2640:990x2420"));
        assertEquals("",target(nativePanel,mirrored,"440:320","480:440:1080x2640:reset"));
    }
    @Test public void ignoreChangedOrUnownedInnerPanel()throws Exception{
        String origin="480:reset:1080x2640:reset";
        for(String lease:new String[]{"user","null","reset:280","reset:reset:320","440:320"})
            assertNull(target(tvPanel,mirrored,lease,origin));
        assertNull(target(tvPanel,mirrored.replace("320","420"),"reset:320",origin));
        assertNull(target(tvPanel.replace("1920","2160"),mirrored,"reset:320",origin));
        assertNull(target(tvPanel,mirrored,"reset:320",origin+";other"));
        assertNull(target(tvPanel,mirrored,"reset:320",origin.replace("2640","2340")));
        assertFalse(CoverExtension.independentOutput(c,null));
    }
    @Test public void presentationUsesItsOwnViewport(){
        int id=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        try(var ctl=Robolectric.buildActivity(HomeActivity.class).setup()){
            HomeActivity owner=ctl.get();
            int dpi=owner.getResources().getDisplayMetrics().densityDpi;
            Display d=owner.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
            CoverTv tv=new CoverTv(owner,d);
            assertEquals(1920,tv.layout().availableWidthPx);assertEquals(1080,tv.layout().availableHeightPx);
            assertEquals(960,tv.layout().width);
            tv.configure(1);
            assertEquals(1080,tv.layout().availableWidthPx);assertEquals(1920,tv.layout().availableHeightPx);
            assertEquals(dpi,owner.getResources().getDisplayMetrics().densityDpi);
        }finally{org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
    }
    @Test public void coverPlayerBoundToMirroredLandWindow(){
        String app="com.phoenix.read";
        android.graphics.Rect wide=new android.graphics.Rect(0,0,1920,1080);
        assertTrue(CoverV2.samePlayer(-1,17,0,app,wide,true));
        assertTrue(CoverV2.samePlayer(17,17,0,app,wide,true));
        assertFalse(CoverV2.samePlayer(16,17,0,app,wide,true));
        assertFalse(CoverV2.samePlayer(17,17,1,app,wide,true));
        assertFalse(CoverV2.samePlayer(17,17,138,app,wide,true));
        assertFalse(CoverV2.samePlayer(17,17,0,"dev.eden.eden_emulator",wide,true));
        assertFalse(CoverV2.samePlayer(17,17,0,app,wide,false));
        assertFalse(CoverV2.samePlayer(17,17,0,app,new android.graphics.Rect(0,0,1080,1920),true));
    }
    @Test public void coverToggleRequiresCenteredControl(){
        android.graphics.Rect screen=new android.graphics.Rect(0,0,1920,1080);
        android.graphics.Rect button=new android.graphics.Rect(900,480,1020,600);
        assertTrue(CoverV2.centerPlayButton(screen,button,true));
        assertFalse(CoverV2.centerPlayButton(screen,button,false));
        assertFalse(CoverV2.centerPlayButton(screen,screen,true));
        assertFalse(CoverV2.centerPlayButton(screen,new android.graphics.Rect(1655,977,1709,1019),true));
        assertFalse(CoverV2.centerPlayButton(screen,new android.graphics.Rect(),true));
        assertTrue(CoverV2.centerPlayButton(new android.graphics.Rect(0,0,1280,720),
                new android.graphics.Rect(600,320,680,400),true));
    }
    @Test public void coverHardwarePadForwardsOneCommandPerPress(){
        java.util.List<Integer> sent=new java.util.ArrayList<>();
        for(int code:new int[]{KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER}){
            KeyEvent down=new KeyEvent(10,10,KeyEvent.ACTION_DOWN,code,0,0,8,1,0,InputDevice.SOURCE_DPAD);
            assertTrue(CoverV2.forwardPad(down,true,sent::add));
            assertTrue(CoverV2.forwardPad(KeyEvent.changeTimeRepeat(down,410,1),true,sent::add));
            assertTrue(CoverV2.forwardPad(KeyEvent.changeAction(down,KeyEvent.ACTION_UP),true,sent::add));
        }
        assertEquals(java.util.List.of(1,2,3,4,5,5,5),sent);
    }
    @Test public void coverHardwarePadIgnoresVirtualKeysBackAndInactiveOutput(){
        java.util.function.IntConsumer reject=button->fail("Unexpected TV button "+button);
        int ok=KeyEvent.KEYCODE_DPAD_CENTER;
        assertFalse(CoverV2.forwardPad(new KeyEvent(1,1,0,ok,0,0,8,1),false,reject));
        assertFalse(CoverV2.forwardPad(new KeyEvent(1,1,0,ok,0,0,-1,0),true,reject));
        assertFalse(CoverV2.forwardPad(new KeyEvent(1,1,0,ok,0,0,0,0),true,reject));
        assertFalse(CoverV2.forwardPad(new KeyEvent(1,1,0,ok,0,KeyEvent.META_CTRL_ON,8,1),true,reject));
        for(int key:new int[]{KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_HOME,KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_VOLUME_UP,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_BUTTON_A})
            assertFalse(CoverV2.forwardPad(new KeyEvent(1,1,0,key,0,0,8,1),true,reject));
    }
}
