package local.yueban.independent;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.hardware.display.DeviceProductInfo;
import android.hardware.display.DisplayManager;
import android.view.Display;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35})
public class DisplayInventory296Test {
    private final Context app = RuntimeEnvironment.getApplication();
    private final DisplayManager manager = app.getSystemService(DisplayManager.class);
    private final java.util.Map<Integer,String> samples = new java.util.HashMap<>();

    // API 33/35 omit type from simulated Display.toString(). Replay known typed
    // descriptions separately from testing the actual missing-field case below.
    private String typedReport(){
        return DisplayInventory.describe(app,d->samples.getOrDefault(d.getDisplayId(),d.toString()));
    }

    private Display add(int type, String name, int flags, int state) {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", type);
        Display display = manager.getDisplay(id);
        shadowOf(display).setName(name);
        shadowOf(display).setFlags(flags);
        shadowOf(display).setState(state);
        String typeName = new String[]{"UNKNOWN","INTERNAL","EXTERNAL","WIFI","OVERLAY","VIRTUAL"}[type];
        samples.put(id,"DisplayInfo{\""+name+"\", type "+typeName+", state ON}");
        return display;
    }

    @Test public void publicMirrorAndPresentationAreSeparateAndNoNameEscapes() {
        Display sink = add(2, "serial-Private-987", 0, Display.STATE_ON);
        assertEquals(1, sink.getDisplayId());
        shadowOf(app.getPackageManager()).setSystemFeature(
                PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS, false);
        String report = typedReport();
        assertTrue(report, report.contains("未声明"));
        assertTrue(report, report.contains("id=1 ON flags=0x0"));
        assertTrue(report, report.contains("缺展示标志"));
        assertTrue(report, report.endsWith("有线候选 id=1"));
        assertFalse(report, report.contains("serial-Private"));
        assertFalse(report, report.contains("DisplayInfo{"));
        String brief = DisplayInventory.compact(app);
        assertTrue(brief, brief.contains("0/"));
        assertTrue(brief, brief.contains("1/ON/"));
        assertFalse(brief, brief.contains("serial-Private"));
        shadowOf(sink).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(app.getPackageManager()).setSystemFeature(
                PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS, true);
        report = typedReport();
        assertTrue(report, report.contains("已声明"));
        assertTrue(report, report.contains("公开展示条件 符合"));
        assertTrue(report, report.contains("未测试"));
    }

    @Test public void privateOffDozeAndUnknownStayVisibleButIneligible() {
        add(2, "private", Display.FLAG_PRESENTATION | Display.FLAG_PRIVATE, Display.STATE_ON);
        add(2, "off", Display.FLAG_PRESENTATION, Display.STATE_OFF);
        add(2, "sleep", Display.FLAG_PRESENTATION, Display.STATE_DOZE);
        add(2, "unknown", Display.FLAG_PRESENTATION, Display.STATE_UNKNOWN);
        String report = DisplayInventory.describe(app);
        for (String token : new String[]{"id=1 ON", "私有屏", "id=2 OFF", "id=3 DOZE", "id=4 未知"})
            assertTrue(report, report.contains(token));
        assertTrue(report, report.endsWith("有线候选 未发现"));
        String brief = DisplayInventory.compact(app);
        for (String token : new String[]{"私有", "2/OFF", "3/DOZE", "4/未知"})
            assertTrue(brief, brief.contains(token));
    }

    @Test public void namesAndPresentationFlagsNeverProveACable() {
        add(1, "HDMI", Display.FLAG_PRESENTATION, Display.STATE_ON);
        add(3, "HDMI", Display.FLAG_PRESENTATION, Display.STATE_ON);
        add(4, "secret\", type EXTERNAL, ", Display.FLAG_PRESENTATION, Display.STATE_ON);
        add(5, "HDMI", Display.FLAG_PRESENTATION, Display.STATE_ON);
        add(2, manager.getDisplay(Display.DEFAULT_DISPLAY).getName(), 0, Display.STATE_ON);
        String report = typedReport();
        for (String token : new String[]{"内置", "无线", "虚拟或模拟", "与主屏同名"})
            assertTrue(report, report.contains(token));
        assertFalse(report, report.contains("secret"));
        assertTrue(report, report.endsWith("有线候选 未发现"));
    }

    @Test public void multipleCandidatesNeverChooseByEnumerationOrderAndRemovalIsFresh() {
        add(1, "inside", Display.FLAG_PRESENTATION, Display.STATE_ON);
        Display a = add(2, "sink A", 0, Display.STATE_ON);
        Display b = add(2, "sink B", Display.FLAG_PRESENTATION, Display.STATE_ON);
        String report = typedReport();
        assertTrue(report, report.contains("多个候选"));
        ShadowDisplayManager.removeDisplay(a.getDisplayId());
        report = typedReport();
        assertFalse(report, report.contains("多个候选"));
        assertTrue(report, report.endsWith("有线候选 id=" + b.getDisplayId()));
        assertFalse(report, report.contains("id=" + a.getDisplayId() + " "));
    }

    @Test public void unknownFormatsAndConflictingTokensDoNotSupplyTypeEvidence() {
        assertEquals("", DisplayInventory.type("HDMI, type EXTERNAL, ", "HDMI"));
        assertEquals("", DisplayInventory.type("DisplayInfo{\"HDMI\", type EXTERNAL_FAKE}", "HDMI"));
        assertEquals("", DisplayInventory.type("DisplayInfo{\"HDMI\", type WIFI, type HDMI}", "HDMI"));
        assertEquals("", DisplayInventory.type("DisplayInfo{\"HDMI\", type HDMI}", "new name"));
        assertEquals("VIRTUAL", DisplayInventory.type(
                "DisplayInfo{\"X\", type EXTERNAL, \", type VIRTUAL, state ON}", "X\", type EXTERNAL, "));
    }

    @Test public void unavailableManagerDoesNotExposeExceptionOrClaimNoCable() {
        Context blocked = new ContextWrapper(app) {
            @Override public Object getSystemService(String name) {
                if (Context.DISPLAY_SERVICE.equals(name)) throw new SecurityException("sensitive payload");
                return super.getSystemService(name);
            }
        };
        String report = DisplayInventory.describe(blocked);
        assertTrue(report, report.contains("有线候选未知"));
        assertFalse(report, report.contains("sensitive"));
        assertEquals("屏幕未知", DisplayInventory.compact(blocked));
    }

    @Implements(Display.class)
    public static class Product extends org.robolectric.shadows.ShadowDisplay {
        @RealObject private Display display;
        @Implementation(minSdk = 31) protected DeviceProductInfo getDeviceProductInfo() {
            if (display.getDisplayId() == Display.DEFAULT_DISPLAY) return null;
            if (display.getDisplayId() == 1) throw new SecurityException("secret denied");
            return new DeviceProductInfo("secret receiver", "ABC", "123", 2025,
                    DeviceProductInfo.CONNECTION_TO_SINK_DIRECT);
        }
    }

    @Config(sdk = 35, shadows = Product.class)
    @Test public void oneFailedDisplayDoesNotHideOthersOrTurnVirtualIntoWired() {
        add(2, "broken", 0, Display.STATE_ON);
        add(5, "virtual", Display.FLAG_PRESENTATION, Display.STATE_ON);
        add(2, manager.getDisplay(Display.DEFAULT_DISPLAY).getName(), 0, Display.STATE_ON);
        String report = typedReport();
        assertTrue(report, report.contains("id=1 读取异常"));
        assertTrue(report, report.contains("有线候选 id=3（部分屏幕信息不完整）"));
        assertFalse(report, report.contains("secret"));
        String brief = DisplayInventory.compact(app);
        assertTrue(brief, brief.contains("1/读取异常"));
        assertTrue(brief, brief.contains("3/ON/有线线索"));
        assertFalse(brief, brief.contains("secret"));
        String hidden = DisplayInventory.describe(app);
        assertTrue(hidden,hidden.contains("仅有产品连接线索"));
        assertTrue(hidden,hidden.contains("有线候选 未发现"));
    }

    @Config(sdk={28,33,35})
    @Test public void nativeFormatWithOrWithoutTypeIsNeverInferredFromNameOrFlag(){
        add(2,"HDMI",Display.FLAG_PRESENTATION,Display.STATE_ON);
        String report=DisplayInventory.describe(app);
        String brief=DisplayInventory.snapshot(app,true);
        if(android.os.Build.VERSION.SDK_INT==28){
            assertTrue(report,report.endsWith("有线候选 id=1"));
            assertTrue(brief,brief.contains("1/ON/有线候选"));
        }else{
            assertTrue(report,report.contains("证据不足"));
            assertTrue(report,report.endsWith("有线候选 未发现"));
            assertTrue(brief,brief.contains("1/ON/证据不足"));
        }
    }
}
