package local.yueban.independent;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Keep the real connected -> modeOperation -> MirrorChange path. Replace
 * transport, window owner and display descriptors, never the size readback. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,shadows={SamsungReconnect300Test.Evidence.class,
    SamsungMirrorFit300Test.Owner.class,SamsungMirrorFit300Test.Transport.class,
    SamsungMirrorFit300Test.Dispatch.class,SamsungMirrorFit300Test.Dialog.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class SamsungMirrorFit300Test {
    private final Application app=RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private Display panel,sink;
    private TestHome home;
    private CoverRemoteActivity remote;
    private static int output;
    private static long lease;
    private static boolean attached;
    private static MirrorSettings.Operation scheduled;
    private static WirelessAdbClient.DisplayCommand commands;
    public static class TestHome extends HomeActivity {
        boolean focused=true;
        @Override public boolean hasWindowFocus(){return focused;}
        @Override public Display getDisplay(){return getSystemService(DisplayManager.class).getDisplay(0);}
    }

    @Implements(value=CoverHost.class,isInAndroidSdk=false)
    public static class Dialog {
        @Implementation protected static boolean showing(){return attached;}
    }
    @Implements(value=CoverSession.class,isInAndroidSdk=false)
    public static class Owner {
        @Implementation protected static boolean controls(Activity a,int id){
            return a instanceof CoverRemoteActivity && controlsOutput(id);
        }
        @Implementation protected static boolean controlsOutput(int id){return attached && id==output;}
        @Implementation protected static boolean controlsOutput(int id,long token){return token==lease && controlsOutput(id);}
        @Implementation protected static boolean mirroring(){return attached;}
        @Implementation protected static long outputLease(int id){return controlsOutput(id)?lease:-1;}
    }
    @Implements(value=MirrorSettings.class,isInAndroidSdk=false)
    public static class Dispatch {
        @Implementation protected static void run(Activity a,MirrorSettings.Operation op,Display automatic){
            if(automatic!=null)assertEquals(output,automatic.getDisplayId());
            scheduled=op;
        }
    }
    @Implements(value=WirelessAdbClient.class,isInAndroidSdk=false)
    public static class Transport {
        @Implementation protected void __constructor__(Context context,boolean existingOnly){}
        @Implementation protected static boolean hasSavedIdentity(Context context){return true;}
        @Implementation protected void runDisplayOperation(int port,WirelessAdbClient.DisplayOperation op)throws Exception{
            op.run(commands);
        }
    }
    private Display add(String name,int type){
        Display d=dm.getDisplay(ShadowDisplayManager.addDisplay("w1280dp-h720dp-land-mdpi",type));
        shadowOf(d).setName(name);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setState(Display.STATE_ON);
        return d;
    }
    // Each fixture creates a new Application with display IDs starting at 0.
    @Before @org.junit.After public void resetReceipt(){
        org.robolectric.util.ReflectionHelpers.setStaticField(SamsungCoverHardware.class,"applied",null);
        MirrorSettings.connectionChanged();
    }

    @Before public void setup(){
        ShadowBuild.setManufacturer("samsung");
        ShadowBuild.setModel("SM-F731B");
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        shadowOf(dm.getDisplay(0)).setState(Display.STATE_ON);
        panel=add("panel",1);
        sink=add("direct",2);
        output=sink.getDisplayId();
        home=Robolectric.buildActivity(TestHome.class).get();
        remote=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        attached=true;
        lease=23;
        scheduled=null;
        assertFalse(DisplayRoute.read(app).confirmed());
    }
    private void opened(){
        attached=false;
        shadowOf(panel).setState(Display.STATE_OFF);
    }
    private String execute(WirelessAdbClient.DisplayCommand shell)throws Exception{
        commands=shell;
        assertNotNull(scheduled);
        return scheduled.run(app,new WirelessAdbClient(app,true),12345);
    }
    private void idle(){
        assertFalse(SamsungCoverHardware.pending(app));
        assertFalse(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
    }
    private static final class Shell implements WirelessAdbClient.DisplayCommand {
        String size="",dpi="reset",mode="null",record="null";
        int n;
        public String run(String cmd){
            if(n++==0){
                if(attached){
                    assertTrue(cmd.contains("mode=key"));
                    assertFalse(cmd.contains("keyevent"));
                    return "OK\n";
                }
                assertTrue(cmd.endsWith("hdmi-panel check-home "+output+") || echo WAIT"));
                return "YUEBAN_OPEN_MIRROR";
            }
            if(cmd.startsWith("cmd display get-user-preferred-display-mode "))return "User preferred display mode: "+mode;
            if(cmd.startsWith("cmd display set-user-preferred-display-mode ")){
                mode=cmd.substring("cmd display set-user-preferred-display-mode ".length(),cmd.lastIndexOf(' '));
            }else if(cmd.equals("wm size"))return "Physical size: 1080x2640"+size;
            else if(cmd.startsWith("wm size "))size="\nOverride size: "+cmd.substring(8);
            else if(cmd.equals("wm density"))return "Physical density: 480"+("reset".equals(dpi)?"":"\nOverride density: "+dpi);
            else if(cmd.equals("settings --user current get secure yueban_density_lease_v2"))return "reset:"+dpi;
            else if(cmd.equals(SamsungCoverHardware.GET_SIZE))return record;
            else if(cmd.startsWith("settings --user current put "+SamsungCoverHardware.SIZE_KEY+" "))record=cmd.substring(cmd.lastIndexOf(' ')+1);
            else if(cmd.endsWith(" density capture && echo YUEBAN_MIRROR_DENSITY_OK"))return "YUEBAN_MIRROR_DENSITY_OK";
            else if(cmd.contains(" density apply ")){
                dpi=cmd.split(" density apply ")[1].split(" ")[0];
                return "YUEBAN_MIRROR_DENSITY_OK";
            }else assertTrue(cmd,cmd.contains("assets/hdmi_density_watch.sh"));
            return "";
        }
    }
    private void fit()throws Exception{
        MirrorSettings.connected(attached?remote:home);
        Shell shell=new Shell();
        assertNotNull(execute(shell));
        assertEquals("\nOverride size: 720x1280",shell.size);
        assertTrue(shell.record.contains("720x1280"));
        assertTrue(SamsungCoverHardware.pending(app));
        assertTrue(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
        scheduled=null;
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    @Test public void koreanFlipWithVisibleSleepingCoverUsesHomeProbe()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        opened();
        fit();
    }
    @Test public void koreanFlipAttachedCoverVerifiesAndFitsOnce()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        fit();
    }
    @Test public void attachedControllerFitsAndRecordsOnce()throws Exception{fit();}
    @Test public void openFocusedHomeFitsAndRecordsOnce()throws Exception{opened();fit();}
    @Test public void rejectionAllowsSecondAttachWithoutLosingTransport()throws Exception{
        MirrorSettings.connected(attached?remote:home);
        assertNull(execute(cmd->"WAIT"));
        idle();
        scheduled=null;
        fit();
    }
    @Test public void changedLeaseDuringProbeDoesNotClaimCanvas()throws Exception{
        MirrorSettings.connected(attached?remote:home);
        assertNull(execute(cmd->{lease++;return "OK";}));
        idle();
    }
    @Test public void closedBeforeOpenProbeStopsWithoutShell()throws Exception{
        opened();
        MirrorSettings.connected(attached?remote:home);
        shadowOf(panel).setState(Display.STATE_ON);
        assertNull(execute(cmd->{throw new AssertionError(cmd);}));
        idle();
    }
    @Test public void slowDiscoveryMayMissAttachCheckButAppliesOnce()throws Exception{
        MirrorSettings.connected(remote);
        android.os.SystemClock.sleep(1900);
        Shell shell=new Shell();
        int[] calls={0};
        assertNotNull(execute(cmd->{
            if(calls[0]++==0){
                assertTrue(cmd.contains("mode=key"));
                assertFalse(cmd.contains("keyevent"));
                return "WAIT";
            }
            return shell.run(cmd);
        }));
        assertEquals("\nOverride size: 720x1280",shell.size);
        assertTrue(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
    }
    @Test public void slowWaitIsBoundedAndNeverWrites()throws Exception{
        opened();
        MirrorSettings.connected(home);
        android.os.SystemClock.sleep(1900);
        int[] calls={0};
        assertNull(execute(cmd->{
            assertTrue(cmd.endsWith("hdmi-panel check-home "+output+") || echo WAIT"));
            calls[0]++;
            return "WAIT";
        }));
        assertEquals(2,calls[0]);
        idle();
    }
    @Test public void lateCheckCannotFollowAnotherController()throws Exception{
        MirrorSettings.connected(remote);
        android.os.SystemClock.sleep(1900);
        int[] calls={0};
        assertNull(execute(cmd->{calls[0]++;lease++;return "WAIT";}));
        assertEquals(1,calls[0]);
        idle();
    }
    @Test public void wrongOrMixedProofIsNotEnough()throws Exception{
        long started=android.os.SystemClock.elapsedRealtime()-2000;
        for(String s:new String[]{null,"","WAIT","OK\nOK","YUEBAN_OPEN_MIRROR"})
            assertFalse(SamsungMirrorFit.COVER.verify(output,cmd->s,()->true,started));
        for(String s:new String[]{"OK","YUEBAN_OPEN_MIRROR\nWAIT"})
            assertFalse(SamsungMirrorFit.OPEN.verify(output,cmd->s,()->true,started));
    }
    @Test public void homeDoesNotCompeteWithAttachedController(){
        MirrorSettings.connected(home);
        assertNull(scheduled);
    }
    @Test public void lateHdmiProbeIsCoalescedAndUsesCurrentFocus(){
        opened();
        org.robolectric.util.ReflectionHelpers.setField(home,"resumed",true);
        home.onDisplayAdded(output);
        android.os.Handler h=org.robolectric.util.ReflectionHelpers.getField(home,"handler");
        Runnable check=org.robolectric.util.ReflectionHelpers.getField(home,"innerCheck");
        assertTrue(h.hasCallbacks(check));
        home.focused=false;
        check.run();
        assertNull(scheduled);
        home.focused=true;
        check.run();
        assertNotNull(scheduled);
        h.removeCallbacksAndMessages(null);
    }
    @Test public void noControllerDuringFold(){
        attached=false;
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    @Test public void openNeedsHomeFocus(){
        opened();home.focused=false;
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    @Test public void openNeedsUnlockedSession(){
        opened();
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(true);
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    @Test public void noAmbiguousOutput(){
        add("adapter",2);
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    @Test public void noLabelOrOtherModel(){
        ShadowBuild.setModel("SM-F9460");
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
        ShadowBuild.setModel("SM-F731B");
        shadowOf(sink).setName("HDMI");
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    @Test public void respectSystemPreference(){
        app.getSharedPreferences("mirror_output",0).edit().putString(MirrorSettings.key(sink),"system").commit();
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
        opened();
        MirrorSettings.connected(attached?remote:home);
        assertNull(scheduled);
    }
    // 301 uses the same owner, transport and readback fixtures as the frozen 300 cases.
    private void single(String model){
        opened();
        ShadowDisplayManager.removeDisplay(panel.getDisplayId());
        ShadowBuild.setModel(model);
        assertNull(DisplayRoute.read(app).localDisplay(1));
    }
    private String token(){
        return "YUEBAN_CANVAS 0:0:5000000000000000001:12:-:"+output+":5000000000000000003:46:2:32:1542:1477:1:0";
    }
    private void manual(){
        org.robolectric.util.ReflectionHelpers.callStaticMethod(MirrorSettings.class,"apply",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Activity.class,home),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Display.class,sink),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Display.Mode.class,sink.getMode()),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(String.class,"auto"));
    }
    private void checkedCanvas(boolean manual)throws Exception{
        Shell shell=new Shell();
        shell.n=1;
        int[] probes={0},manualCaptures={0};
        assertEquals("已调整镜像比例",execute(cmd->{
            if(cmd.endsWith("hdmi-panel check-canvas "+output+(manual?"":" home")+") || echo WAIT")){
                probes[0]++;
                return token();
            }
            if(cmd.contains(" density manual-capture "))manualCaptures[0]++;
            return shell.run(cmd.replace(" density manual-"," density "));
        }));
        assertEquals(2,probes[0]);
        assertEquals(manual?1:0,manualCaptures[0]);
        assertTrue(shell.record.contains("720x1280"));
        assertEquals("\nOverride size: 720x1280",shell.size);
        assertTrue(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
        assertFalse(CoverSession.mirroring());
    }
    @Test public void singlePanelOtherBrandFitsWithoutCoverOrPower()throws Exception{
        single("ordinary");
        ShadowBuild.setManufacturer("another");
        MirrorSettings.connected(home);
        checkedCanvas(false);
    }
    @Test public void onlyActiveModeKeepsPickerUntilDisconnect(){
        single("ordinary");
        assertEquals(0,sink.getSupportedModes().length);
        assertFalse(MirrorSettings.choices(sink).isEmpty());
        Activity page=Robolectric.buildActivity(Activity.class).setup().get();
        MirrorSettings.choose(page,sink);
        android.app.AlertDialog picker=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(picker.isShowing());
        ShadowDisplayManager.removeDisplay(output);
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(picker.isShowing());
    }
    @Implements(value=CoverWire.class,isInAndroidSdk=false)
    public static class ReplacedWire {
        static boolean changedOnce;
        @Implementation protected boolean changed(Display display){
            boolean replaced=changedOnce;
            changedOnce=false;
            return replaced;
        }
    }
    @Test @Config(shadows=ReplacedWire.class)
    public void sameNumberReplacementAfterModeWriteCannotReceiveCompensation(){
        single("ordinary");
        MirrorSettings.connected(home);
        Shell shell=new Shell();
        shell.n=1;
        java.util.List<String> after=new java.util.ArrayList<>();
        assertThrows(java.io.IOException.class,()->execute(cmd->{
            if(cmd.contains("check-canvas"))return token();
            if(!"null".equals(shell.mode))after.add(cmd);
            if(cmd.startsWith("cmd display set-user-preferred-display-mode "))ReplacedWire.changedOnce=true;
            return shell.run(cmd);
        }));
        assertNotEquals("null",shell.mode);
        assertFalse(ReplacedWire.changedOnce);
        assertTrue(after.toString(),after.isEmpty());
        assertTrue(shell.size.isEmpty());
    }
    @Test public void missingFoldPanelKeepsManualPickerOnly()throws Exception{
        single("SM-F731B");
        MirrorSettings.connected(home,"接入外屏");
        assertNull(scheduled);
        assertTrue(CoverDiagnostics.report(app).contains("默认列表缺本机屏 1"));
        manual();
        checkedCanvas(true);
    }
    @Test public void recheckRejectionPreservesPickerAndFirstReason()throws Exception{
        opened();
        MirrorSettings.connected(home);
        assertNull(execute(cmd->"YUEBAN_SKIP recheck/missing-local-1\nWAIT\n"));
        idle();
        String report=CoverDiagnostics.report(app);
        assertTrue(report.contains("first/passed"));
        assertTrue(report.contains("recheck/missing-local-1"));
        scheduled=null;
        manual();
        checkedCanvas(true);
    }
    @Test public void manualModeOnOtherModelWithSleepingPanel()throws Exception{
        opened();
        ShadowBuild.setModel("SM-F9460");
        CoverExtension.prefs(app).edit().putBoolean("enabled",false).commit();
        MirrorSettings.connected(home);
        assertNull(scheduled);
        manual();
        checkedCanvas(true);
    }
    @Test public void changedSinkAcrossReadOnlyChecksCannotClaimCanvas()throws Exception{
        single("ordinary");
        MirrorSettings.connected(home);
        Shell shell=new Shell();
        shell.n=1;
        int[] calls={0};
        assertNull(execute(cmd->{
            if(cmd.contains("check-canvas"))return calls[0]++==0?token():token().replace(":46:",":48:");
            assertTrue(cmd,cmd.equals("wm size") || cmd.equals("wm density") || cmd.startsWith("cmd display get-"));
            return shell.run(cmd);
        }));
        assertEquals(2,calls[0]);
        idle();
    }
    @Test public void mismatchAfterWriteCannotReportSuccess()throws Exception{
        single("ordinary");
        MirrorSettings.connected(home);
        Shell shell=new Shell();
        shell.n=1;
        assertThrows(java.io.IOException.class,()->execute(cmd->{
            if(cmd.contains("check-canvas"))return token();
            if(cmd.equals("wm size") && !shell.size.isEmpty())return "Physical size: 1080x2640\nOverride size: 1111x2222";
            return shell.run(cmd);
        }));
        assertFalse(shell.size.isEmpty());
        assertFalse(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
        assertFalse(app.getSharedPreferences("mirror_output",0).contains(MirrorSettings.key(sink)));
        assertTrue(CoverDiagnostics.report(app).contains("写入失败"));
    }
    @Test public void malformedOrWrongOutputAndPolicyDenialsDoNotStartWrites()throws Exception{
        single("ordinary");
        for(String reply:new String[]{"YUEBAN_CANVAS 0",token()+"\nWAIT",token().replace(":-:"+output+":",":-:88:"),
                "YUEBAN_OPEN_MIRROR","YUEBAN_SKIP first/user\nWAIT","YUEBAN_SKIP recheck/changed\nWAIT",
                "YUEBAN_SKIP first/keyguard\nWAIT","YUEBAN_SKIP first/windows\nWAIT"}){
            MirrorSettings.connected(home);
            assertNull(execute(cmd->{assertTrue(cmd.contains("check-canvas"));return reply;}));
            idle();
        }
    }
    @Test public void lostOutputBeforeManualProbeDoesNotReachTransport()throws Exception{
        single("SM-F731B");
        manual();
        ShadowDisplayManager.removeDisplay(output);
        DisplaySession.connection(home);
        assertNull(execute(cmd->{throw new AssertionError(cmd);}));
        idle();
    }
    @Test public void invalidModesAreNotSystemResetRequests()throws Exception{
        for(float rate:new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY}){
            Display.Mode invalid=Display.Mode.class.getConstructor(int.class,int.class,int.class,float.class)
                    .newInstance(0,1920,1080,rate);
            assertFalse(MirrorSettings.validMode(invalid));
        }
        assertFalse(MirrorSettings.validMode(null));
    }
    @Test public void unreadableOriginalValuesStopBeforeMutations()throws Exception{
        single("ordinary");
        MirrorSettings.connected(home);
        assertThrows(java.io.IOException.class,()->execute(cmd->{
            if(cmd.contains("check-canvas"))return token();
            assertTrue(cmd.startsWith("cmd display get-"));
            return "unknown";
        }));
        idle();
    }

    // The ordinary list omits display 1. getDisplay(1) still resolves it.
    @Implements(value=DisplayInventory.class,isInAndroidSdk=false)
    public static class Hidden {
        @Implementation protected static Display[] visible(Context app){
            return java.util.Arrays.stream(app.getSystemService(DisplayManager.class).getDisplays())
                    .filter(d->d.getDisplayId()!=1).toArray(Display[]::new);
        }
        @Implementation protected static String type(String description,String name){
            return SamsungReconnect300Test.Evidence.type(description,name);
        }
        @Implementation protected static int connection(Display d){
            return SamsungReconnect300Test.Evidence.connection(d);
        }
    }
    private void hidden(){
        opened();
        DisplayRoute route=DisplayRoute.read(app);
        assertNull(route.localDisplay(1));
        assertTrue(route.onlyInnerAndMirror(output));
        assertFalse(route.canResize(output));
        assertFalse(SamsungCoverCapabilities.protocol(route));
        assertEquals(SamsungMirrorFit.UNFOLDED,SamsungMirrorFit.select(home,route,output));
    }
    private String proof(){
        return token().replace("YUEBAN_CANVAS","YUEBAN_UNFOLDED").replace(":1477:1:0",":1477:1:1");
    }
    private final class OpenShell implements WirelessAdbClient.DisplayCommand {
        final Shell state=new Shell();
        int checks, captures, watchers, writes, deletes;
        String displays="Display id 0: type INTERNAL";
        OpenShell(){state.n=1;}
        public String run(String cmd){
            if(cmd.contains("hdmi-panel ")){
                assertTrue(cmd,cmd.endsWith("hdmi-panel check-canvas "+output+" unfolded) || echo WAIT"));
                checks++;
                return proof();
            }
            assertFalse(cmd,cmd.contains("manual-"));
            if(cmd.contains(" density capture "))captures++;
            if(cmd.contains("assets/hdmi_density_watch.sh"))watchers++;
            if(cmd.startsWith("wm size ")){
                writes++;
                if(cmd.equals("wm size reset")){state.size="";return "";}
            }
            if(cmd.equals("cmd display get-displays"))return displays;
            if(cmd.equals("settings --user current delete "+SamsungCoverHardware.SIZE_KEY)){
                deletes++;state.record="null";return "";
            }
            return state.run(cmd);
        }
    }
    private OpenShell applyOpen(String original)throws Exception{
        hidden();
        MirrorSettings.connected(home,"接入外屏");
        OpenShell shell=new OpenShell();
        shell.state.size=original;
        assertEquals("已调整镜像比例",execute(shell));
        assertEquals(2,shell.checks);
        assertEquals(1,shell.captures);
        assertEquals(1,shell.watchers);
        assertEquals(1,shell.writes);
        assertTrue(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
        assertTrue(SamsungCoverHardware.pending(app));
        assertFalse(CoverSession.mirroring());
        scheduled=null;
        MirrorSettings.connected(home,"桌面复查");
        assertNull(scheduled);
        return shell;
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedFullHdAndUnplugRestorePhysicalSize()throws Exception{
        ShadowDisplayManager.removeDisplay(output);
        output=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        sink=dm.getDisplay(output);
        shadowOf(sink).setName("direct");
        shadowOf(sink).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(sink).setState(Display.STATE_ON);
        OpenShell shell=applyOpen("");
        assertEquals("\nOverride size: 1080x1920",shell.state.size);
        assertEquals("320",shell.state.dpi);
        assertEquals("1080x2640:reset:1080x1920",shell.state.record);
        ShadowDisplayManager.removeDisplay(output);
        SamsungCoverHardware.unplugCanvas(shell,()->true);
        assertEquals("",shell.state.size);
        assertEquals(1,shell.deletes);
        assertEquals(2,shell.writes);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedKoreanFlipRestoresCustomSizeWithoutCoverPower()throws Exception{
        ShadowBuild.setModel("SM-F731N");
        assertTrue(SamsungMirrorFit.flip5());
        String original="\nOverride size: 900x2200";
        OpenShell shell=applyOpen(original);
        assertEquals("\nOverride size: 720x1280",shell.state.size);
        ShadowDisplayManager.removeDisplay(output);
        SamsungCoverHardware.unplugCanvas(shell,()->true);
        assertEquals(original,shell.state.size);
        assertEquals(1,shell.deletes);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedRapidReconnectAndForeignChangeKeepCurrentSize()throws Exception{
        OpenShell shell=applyOpen("");
        shell.displays+="\nDisplay id 5: type EXTERNAL";
        assertThrows(java.io.IOException.class,()->SamsungCoverHardware.unplugCanvas(shell,()->true));
        assertEquals(0,shell.deletes);
        assertEquals(1,shell.writes);
        shell.displays="Display id 0: type INTERNAL";
        shell.state.size="\nOverride size: 960x2100";
        SamsungCoverHardware.unplugCanvas(shell,()->true);
        assertEquals(1,shell.deletes);
        assertEquals(1,shell.writes);
        assertEquals("\nOverride size: 960x2100",shell.state.size);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedRespectsSystemModeAndManualPicker()throws Exception{
        hidden();
        app.getSharedPreferences("mirror_output",0).edit().putString(MirrorSettings.key(sink),"system").commit();
        MirrorSettings.connected(home);
        assertNull(scheduled);
        manual();
        checkedCanvas(true);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedNeedsEnabledFocusedUnlockedHome(){
        hidden();
        home.focused=false;
        MirrorSettings.connected(home);
        assertNull(scheduled);
        home.focused=true;
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(true);
        MirrorSettings.connected(home);
        assertNull(scheduled);
        shadowOf(app.getSystemService(android.app.KeyguardManager.class)).setKeyguardLocked(false);
        CoverExtension.prefs(app).edit().putBoolean("enabled",false).commit();
        // This fixture is also the default launcher. Close its independent
        // recovery gate as well as the cover switch.
        shadowOf(home.getSystemService(android.os.UserManager.class)).setUserUnlocked(false);
        assertFalse(SharedHdmiPairing.canRecover(home));
        MirrorSettings.connected(home);
        assertNull(scheduled);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedNeverTakesActiveOrUnknownCover(){
        hidden();
        attached=true;
        MirrorSettings.connected(home);
        assertNull(scheduled);
        attached=false;
        for(int state:new int[]{Display.STATE_ON,Display.STATE_DOZE,Display.STATE_UNKNOWN}){
            shadowOf(panel).setState(state);
            MirrorSettings.connected(home);
            assertNull(scheduled);
        }
        opened();
        Display byId=home.getSystemService(DisplayManager.class).getDisplay(1);
        shadowOf(byId).setFlags(Display.FLAG_PRESENTATION|Display.FLAG_PRIVATE);
        assertEquals(DisplayPolicy.Link.PRIVATE,new DisplayRoute.Port(
                home.getSystemService(DisplayManager.class).getDisplay(1),null).link);
        MirrorSettings.connected(home);
        assertNull(scheduled);
        shadowOf(byId).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(byId).setName("conflict");
        MirrorSettings.connected(home);
        assertNull(scheduled);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedRejectsLabelOnlyAndAdditionalScreen(){
        hidden();
        shadowOf(sink).setName("HDMI");
        MirrorSettings.connected(home);
        assertNull(scheduled);
        shadowOf(sink).setName("direct");
        add("unknown",2);
        MirrorSettings.connected(home);
        assertNull(scheduled);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedWaitsForLateOnOnceAndClearsOnDetach(){
        hidden();
        org.robolectric.util.ReflectionHelpers.setField(home,"resumed",true);
        android.os.Handler h=org.robolectric.util.ReflectionHelpers.getField(home,"handler");
        Runnable check=org.robolectric.util.ReflectionHelpers.getField(home,"innerCheck");
        shadowOf(sink).setState(Display.STATE_OFF);
        home.onDisplayAdded(output);
        assertTrue(h.hasCallbacks(check));
        h.removeCallbacksAndMessages(null);
        check.run();
        assertNull(scheduled);
        shadowOf(sink).setState(Display.STATE_ON);
        home.onDisplayChanged(output);
        assertTrue(h.hasCallbacks(check));
        h.removeCallbacksAndMessages(null);
        check.run();
        assertNotNull(scheduled);
        home.onDisplayChanged(output);
        assertFalse(h.hasCallbacks(check));
        shadowOf(sink).setState(Display.STATE_OFF);
        home.onDisplayAdded(output);
        home.onDisplayRemoved(output);
        h.removeCallbacksAndMessages(null);
        shadowOf(sink).setState(Display.STATE_ON);
        home.onDisplayChanged(output);
        assertFalse(h.hasCallbacks(check));
        h.removeCallbacksAndMessages(null);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedFoldBeforeDiscoveryNeverStartsShell()throws Exception{
        hidden();
        MirrorSettings.connected(home);
        shadowOf(panel).setState(Display.STATE_ON);
        assertNull(execute(cmd->{throw new AssertionError(cmd);}));
        idle();
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedFoldDuringFinalProbeNeverWrites()throws Exception{
        hidden();
        MirrorSettings.connected(home);
        OpenShell shell=new OpenShell();
        assertNull(execute(cmd->{
            String reply=shell.run(cmd);
            if(shell.checks==2)attached=true;
            return reply;
        }));
        assertEquals(2,shell.checks);
        assertEquals(0,shell.captures);
        idle();
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedDisconnectDuringFinalProbeNeverWrites()throws Exception{
        hidden();
        MirrorSettings.connected(home);
        OpenShell shell=new OpenShell();
        assertNull(execute(cmd->{
            String reply=shell.run(cmd);
            if(shell.checks==2)ShadowDisplayManager.removeDisplay(output);
            return reply;
        }));
        assertEquals(2,shell.checks);
        assertEquals(0,shell.captures);
        idle();
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedRequiresStableSinkAndUniqueProof()throws Exception{
        hidden();
        for(String reply:new String[]{token(),proof().replace(":1477:1:1",":1477:1:0"),
                "YUEBAN_OPEN_MIRROR",proof().replace(":-:"+output+":",":-:66:"),
                proof().replace(":1477:1:1",":1477:2:1"),proof()+"\nWAIT","YUEBAN_SKIP first/posture\nWAIT"}){
            MirrorSettings.connected(home);
            assertNull(execute(cmd->{assertTrue(cmd.contains(" unfolded)"));return reply;}));
            idle();
        }
        OpenShell shell=new OpenShell();
        MirrorSettings.connected(home);
        assertNull(execute(cmd->{
            String reply=shell.run(cmd);
            return shell.checks==2?reply.replace(":46:",":47:"):reply;
        }));
        assertEquals(2,shell.checks);
        assertEquals(0,shell.captures);
        assertEquals(0,shell.writes);
        idle();
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedForeignDensityStopsBeforeModeOrSize(){
        hidden();
        MirrorSettings.connected(home);
        OpenShell shell=new OpenShell();
        assertThrows(java.io.IOException.class,()->execute(cmd->cmd.endsWith("get secure yueban_density_lease_v2")
                ?"reset:333":shell.run(cmd)));
        assertEquals(0,shell.writes);
        assertEquals(0,shell.watchers);
        assertEquals("null",shell.state.mode);
        assertFalse(SamsungCoverHardware.applied(output,DisplaySession.observedConnection()));
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedSlowInitialRejectionCatchesUpOnlyOnce()throws Exception{
        hidden();
        org.robolectric.util.ReflectionHelpers.setField(home,"resumed",true);
        MirrorSettings.connected(home,"接入外屏");
        for(int pass=0;pass<2;pass++){
            assertNotNull(scheduled);
            android.os.SystemClock.sleep(1900);
            assertNull(execute(cmd->"YUEBAN_SKIP first/windows\nWAIT"));
            scheduled=null;
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(450));
            idle();
        }
        assertNull(scheduled);
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedSlowProbeCannotRetryAcrossFold()throws Exception{
        hidden();
        org.robolectric.util.ReflectionHelpers.setField(home,"resumed",true);
        MirrorSettings.connected(home,"接入外屏");
        android.os.SystemClock.sleep(1900);
        assertNull(execute(cmd->"YUEBAN_SKIP first/windows\nWAIT"));
        scheduled=null;
        shadowOf(panel).setState(Display.STATE_ON);
        attached=true;
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(450));
        assertNull(scheduled);
        idle();
    }
    @Test @Config(shadows=Hidden.class)
    public void unfoldedInvalidatedWindowCannotWriteEvenIfFocusReturns()throws Exception{
        hidden();
        MirrorSettings.connected(home);
        OpenShell shell=new OpenShell();
        assertNull(execute(cmd->{
            String reply=shell.run(cmd);
            if(shell.checks==2)org.robolectric.util.ReflectionHelpers.setField(home,"mirrorWindow",home.mirrorWindow()+1);
            return reply;
        }));
        assertEquals(2,shell.checks);
        assertEquals(0,shell.captures);
        assertEquals(0,shell.writes);
        idle();
    }
}
