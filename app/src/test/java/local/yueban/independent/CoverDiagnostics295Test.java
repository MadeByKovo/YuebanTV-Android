package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.provider.Settings;
import android.view.Display;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},application=RemoteInput.class,shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverDiagnostics295Test {
    private final RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
    private final DisplayManager dm=app.getSystemService(DisplayManager.class);
    private Display display(int type,String name,int flags){
        int id=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",type);
        Display d=dm.getDisplay(id);
        shadowOf(d).setName(name);
        shadowOf(d).setFlags(flags);
        shadowOf(d).setState(Display.STATE_ON);
        return d;
    }
    private void enabled(boolean value){CoverExtension.prefs(app).edit().putBoolean("enabled",value).commit();}
    @Before public void setup(){ShadowBuild.setModel("SM-F731N");}

    @Test public void readOnlyWithStalePreferenceAndNoCompanion(){
        enabled(true);
        Settings.Global.putInt(app.getContentResolver(),SharedHdmiPairing.WIRELESS_SETTING,0);
        var prefs=CoverExtension.prefs(app).getAll();
        boolean credential=WirelessAdbClient.hasSavedIdentity(app);
        String result=CoverDiagnostics.report(app);
        for(String text:new String[]{"SM-F731N","Android ","未安装或不可见","悦伴内副屏开关  开启",
                "默认桌面","无线调试开关  关闭","0 主屏  id=0","1 候选副屏  未识别","H 有线输出  未识别",
                "未确认可用","YuebanCover"})assertTrue(result,result.contains(text));
        assertEquals(prefs,CoverExtension.prefs(app).getAll());
        assertEquals(Boolean.FALSE,OrdinaryChecks.setting(app,SharedHdmiPairing.WIRELESS_SETTING));
        assertEquals(credential,WirelessAdbClient.hasSavedIdentity(app));
        assertFalse(CoverSession.mirroring());
    }

    @Test public void packageVisibilityDoesNotGrantTrust(){
        PackageInfo pkg=new PackageInfo();
        pkg.packageName=CoverExtension.PKG;
        pkg.setLongVersionCode(3);
        pkg.applicationInfo=new ApplicationInfo();
        pkg.applicationInfo.packageName=pkg.packageName;
        shadowOf(app.getPackageManager()).installPackage(pkg);
        enabled(false);
        String report=CoverDiagnostics.report(app);
        assertTrue(report,report.contains("已安装 #3"));
        assertTrue(report.contains("未确认可用"));
        assertTrue(report.contains("悦伴内副屏开关  关闭"));
        assertNull(CoverExtension.installed(app));
    }

    @Test public void reportKeepsOnlyLastFortyEventsWithoutExceptionBody(){
        for(int n=0;n<41;n++)CoverDiagnostics.info("sample="+n+"!");
        CoverDiagnostics.warn("panel unavailable",new IllegalStateException("private-identity"));
        String report=CoverDiagnostics.report(app);
        assertFalse(report.contains("sample=1!"));
        assertTrue(report.contains("sample=2!"));
        assertTrue(report.contains("sample=40!"));
        assertTrue(report.contains("panel unavailable (IllegalStateException)"));
        assertFalse(report.contains("private-identity"));
    }

    @Test public void internalPresentationNeverTakesOverHomeEvenWhenDisabledOrPackageMissing(){
        Display one=display(1,"hidden-device-name",Display.FLAG_PRESENTATION);
        assertEquals(1,one.getDisplayId());
        enabled(false);
        assertNull(ScreenRoute.television(app));
        Display hdmi=display(2,"HDMI",Display.FLAG_PRESENTATION);
        assertEquals(hdmi.getDisplayId(),ScreenRoute.television(app).getDisplayId());
        enabled(true);
        assertEquals(hdmi.getDisplayId(),ScreenRoute.television(app).getDisplayId());
        shadowOf(hdmi).setState(Display.STATE_OFF);
        String report=CoverDiagnostics.report(app);
        assertTrue(report,report.contains("1 候选副屏  id=1 ON"));
        assertTrue(report,report.contains("H 有线输出  id=2 OFF"));
        assertFalse(report.contains("hidden-device-name"));
        assertNull(ScreenRoute.television(app));
    }

    @Test public void ordinaryPhoneCanUseHdmiOneWithoutStartingFlipSession(){
        ShadowBuild.setModel("Generic Phone");
        enabled(true);
        display(2,"HDMI",Display.FLAG_PRESENTATION);
        CoverSession.install(app);
        assertNull(CoverExtension.panel(app));
        assertEquals(1,ScreenRoute.television(app).getDisplayId());
        String report=CoverDiagnostics.report(app);
        assertTrue(report.contains("未确认双本地屏"));
        assertTrue(report.contains("H 有线输出  id=1 ON"));
        assertFalse(CoverSession.mirroring());
    }

    @Test public void otherFoldableRetainsLocalScreenAndSkipsItForTelevision(){
        ShadowBuild.setModel("SM-F741B");
        enabled(true);
        display(1,"cover",Display.FLAG_PRESENTATION);
        assertNotNull(CoverExtension.panel(app));
        assertTrue(DisplayRoute.read(app).local(1));
        assertFalse(CoverSession.mirroring());
        assertNull(ScreenRoute.television(app));
        assertEquals(display(2,"HDMI",Display.FLAG_PRESENTATION).getDisplayId(),
                ScreenRoute.television(app).getDisplayId());
    }

    // These SDK shadows omit type from Display.toString(). Supply the wired product
    // evidence exposed by the device even before the PRESENTATION flag arrives.
    @Implements(Display.class)
    public static class Cable extends org.robolectric.shadows.ShadowDisplay {
        @org.robolectric.annotation.RealObject private Display real;
        @Implementation(minSdk=31) protected android.hardware.display.DeviceProductInfo getDeviceProductInfo(){
            return real.getDisplayId()!=1?null:new android.hardware.display.DeviceProductInfo(
                    "TV","ABC","123",2025,android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_DIRECT);
        }
    }
    @Config(shadows=Cable.class)
    @Test public void externalOneWithoutPresentationFlagIsNotACover(){
        display(2,"cable",0);
        assertNull(CoverExtension.panel(app));
        assertNull(ScreenRoute.television(app));
    }

    @Test public void reportedVirtualAndOverlayOutputsAreNotPhysicalTargets(){
        assertTrue(DeviceCapabilities.simulatedOutput("DisplayInfo type VIRTUAL, HDMI"));
        assertTrue(DeviceCapabilities.simulatedOutput("DisplayInfo type OVERLAY"));
        assertFalse(DeviceCapabilities.simulatedOutput("DisplayInfo type EXTERNAL"));
        assertFalse(DeviceCapabilities.simulatedOutput("DisplayInfo type HDMI"));
    }

    @Test public void privateOffAndRemovedPanelsAreNotAvailable(){
        Display one=display(1,"cover",Display.FLAG_PRIVATE);
        assertNull(CoverExtension.panel(app));
        shadowOf(one).setFlags(0);
        assertNotNull(CoverExtension.panel(app));
        shadowOf(one).setState(Display.STATE_OFF);
        assertNull(CoverExtension.panel(app));
        ShadowDisplayManager.removeDisplay(1);
        assertNull(CoverExtension.panel(app));
    }
}
