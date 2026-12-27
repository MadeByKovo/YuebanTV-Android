package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDisplayManager;

import static org.junit.Assert.*;

/** Synthetic Android display and UI checks only. No physical output or ADB transport. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=33)
public class HdmiDiagnostics259Test {
    private final Context app = RuntimeEnvironment.getApplication();
    private final DisplayManager manager = app.getSystemService(DisplayManager.class);
    private final SharedPreferences prefs = app.getSharedPreferences("mirror_output", 0);
    private final ArrayList<Integer> attached = new ArrayList<>();

    private static Display.Mode mode(int id, int w, int h, float hz) throws Exception {
        return Display.Mode.class.getConstructor(int.class, int.class, int.class, float.class)
                .newInstance(id, w, h, hz);
    }

    private Display attach(int type, String name, int state, Display.Mode... modes) {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", type);
        attached.add(id);
        Display display = manager.getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        Shadows.shadowOf(display).setName(name);
        Shadows.shadowOf(display).setState(state);
        // Robolectric keeps mode 0 active regardless of the order of the capability list.
        if (modes.length > 0) ShadowDisplayManager.setSupportedModes(id, modes);
        return manager.getDisplay(id);
    }

    private Display hdmi(Display.Mode... modes) {
        return attach(2, "HDMI", Display.STATE_ON, modes);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void unplug(Display display) {
        int id = display.getDisplayId();
        ShadowDisplayManager.removeDisplay(id);
        attached.remove(Integer.valueOf(id));
        idle();
    }

    @After public void cleanup() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        idle();
        for (int id : attached) ShadowDisplayManager.removeDisplay(id);
        idle();
    }

    private JSONObject panel() throws Exception {
        return RemoteHostPanel.handle(app, new JSONObject().put("panel", "mirror-picture"));
    }

    private void save(Display d, String value) {
        assertTrue(prefs.edit().putString(MirrorSettings.key(d), value).commit());
    }

    @Test public void logicalOffSinkBesideFoldPanelStillReportsActualTiming() throws Exception {
        attach(1, "内置屏幕", Display.STATE_UNKNOWN);
        Display d = attach(2, "HDMI", Display.STATE_OFF, mode(0,1920,1080,59.94f));
        JSONObject result = panel();
        assertEquals(d.getDisplayId(), result.getInt("display"));
        JSONObject info = result.getJSONObject("hdmi");
        assertTrue(info.getBoolean("checking"));
        assertEquals("1920x1080@59.94", info.getString("actual"));
        assertTrue(info.getString("current").contains("59.94 Hz"));
        assertTrue(info.getString("saved").contains("自动匹配"));
        assertFalse(info.getString("canvas").trim().isEmpty());
        assertFalse(info.getString("hint").trim().isEmpty());
    }

    @Test public void repeatedUnpairedReadsCannotEditMirrorPreferencesOrEnableControls() throws Exception {
        Display d = hdmi(mode(0,1920,1080,60), mode(1,3840,2160,60));
        assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        Map<String, ?> before = new HashMap<>(prefs.getAll());
        ArrayList<String> writes = new ArrayList<>();
        SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> writes.add(key);
        prefs.registerOnSharedPreferenceChangeListener(listener);
        try {
            for (int read = 0; read < 2; read++) {
                JSONObject result = panel();
                assertEquals("1920x1080@60.0", result.getJSONObject("hdmi").getString("actual"));
                JSONArray options = result.getJSONArray("options");
                assertTrue(options.length() > 0);
                for (int i = 0; i < options.length(); i++)
                    assertFalse(options.getJSONObject(i).getBoolean("enabled"));
            }
            idle();
            assertTrue(writes.toString(), writes.isEmpty());
            assertEquals(before, prefs.getAll());
            assertEquals(0, d.getMode().getModeId());
            assertFalse(WirelessAdbClient.hasSavedIdentity(app));
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(listener);
        }
    }

    @Test public void missingManualTimingDoesNotBecomeAutomaticOrCurrent() throws Exception {
        Display d = hdmi(mode(0,1920,1080,60));
        save(d, "1920x1080@59.94");
        JSONObject info = panel().getJSONObject("hdmi");
        String saved = info.getString("saved");
        assertTrue(saved, saved.contains("已保存") && saved.contains("不可用"));
        assertFalse(saved, saved.contains("自动匹配"));
        assertEquals("1920x1080@60.0", info.getString("actual"));
        assertEquals("1920x1080@59.94", prefs.getString(MirrorSettings.key(d), null));
    }

    @Test public void sameSizeDifferentRefreshIsNotReportedAsApplied() throws Exception {
        Display.Mode other = mode(1,1920,1080,59.94f);
        Display d = hdmi(other, mode(0,1920,1080,60));
        save(d, MirrorSettings.signature(other));
        JSONObject info = panel().getJSONObject("hdmi");
        assertEquals("1920x1080@60.0", info.getString("actual"));
        assertTrue(info.getBoolean("unique"));
        assertTrue(info.getString("rates").contains("59.94 Hz"));
        assertTrue(info.getString("saved").contains("与当前不同"));
    }

    @Test public void duplicateTimingsCannotConfirmAStoredModeBySignature() throws Exception {
        Display d = hdmi(mode(0,1920,1080,60), mode(2,1920,1080,60));
        save(d, MirrorSettings.signature(d.getMode()));
        JSONObject info = panel().getJSONObject("hdmi");
        assertFalse(info.getBoolean("unique"));
        assertTrue(info.getString("saved").contains("无法区分"));
    }

    @Test public void systemPreferenceRemainsDistinctFromActualTiming() throws Exception {
        Display d = hdmi(mode(0,1920,1080,60), mode(1,4096,2160,30));
        save(d, "system");
        JSONObject info = panel().getJSONObject("hdmi");
        assertTrue(info.getString("saved").contains("跟随系统"));
        assertEquals("1920x1080@60.0", info.getString("actual"));
        assertEquals("system", prefs.getString(MirrorSettings.key(d), null));
    }

    @Test public void ordinaryFourByThreeOutputRetainsItsNativeDimensions() throws Exception {
        hdmi(mode(0,1024,768,60), mode(1,1920,1080,60));
        JSONObject info = panel().getJSONObject("hdmi");
        assertEquals("1024x768@60.0", info.getString("actual"));
        String current = info.getString("current");
        assertTrue(current, current.contains("1024") && current.contains("768"));
        assertFalse(current, current.contains("1920"));
        Display.Mode real = mode(1,1920,1280,60.000004f);
        assertEquals("1920 × 1280 · 60 Hz",HdmiDiagnostics.label(real));
        assertEquals("1920x1280@60.000004",MirrorSettings.signature(real));
        assertTrue(HdmiDiagnostics.label(mode(2,1920,1080,23.976f)).endsWith("23.976 Hz"));
    }

    @Test public void reconnectDropsOldTimingsAndStartsCheckingAgain() throws Exception {
        Display old = hdmi(mode(0,1920,1080,59.94f));
        save(old, "system");
        assertTrue(panel().getJSONObject("hdmi").getString("rates").contains("59.94 Hz"));
        unplug(old);
        JSONObject absent = panel();
        assertFalse(absent.has("hdmi"));
        assertFalse(absent.has("display"));
        Display next = hdmi(mode(0,800,600,60));
        JSONObject result = panel();
        assertEquals(next.getDisplayId(), result.getInt("display"));
        JSONObject info = result.getJSONObject("hdmi");
        assertTrue(info.getBoolean("checking"));
        assertEquals("800x600@60.0", info.getString("actual"));
        assertTrue(info.getString("saved").contains("自动匹配"));
        assertFalse(info.getString("rates").contains("59.94"));
    }

    @Test public void wirelessPresentationKeepsOriginalPanelWithoutWiredDiagnosis() throws Exception {
        Display wifi = attach(3, "无线投屏", Display.STATE_ON);
        JSONObject result = panel();
        assertEquals(wifi.getDisplayId(), result.getInt("display"));
        assertFalse(result.has("hdmi"));
        assertTrue(result.getJSONArray("options").length() > 0);
    }

    private AlertDialog open(Activity activity, Display d) {
        MirrorSettings.choose(activity, d);
        idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private View text(AlertDialog dialog, String label) {
        ArrayList<View> matches = new ArrayList<>();
        dialog.getWindow().getDecorView().findViewsWithText(matches, label, View.FIND_VIEWS_WITH_TEXT);
        assertFalse(label, matches.isEmpty());
        return matches.get(0);
    }

    @Test public void unpairedLocalDiagnosisCanBeReadAndClosedWithoutSaving() {
        try (ActivityController<Activity> host = Robolectric.buildActivity(Activity.class).setup()) {
            Display d = hdmi();
            assertFalse(WirelessAdbClient.hasSavedIdentity(app));
            Map<String, ?> before = new HashMap<>(prefs.getAll());
            AlertDialog dialog = open(host.get(), d);
            text(dialog, "HDMI 输出诊断");
            assertTrue(text(dialog, "关闭").performClick());
            idle();
            assertFalse(dialog.isShowing());
            assertEquals(before, prefs.getAll());
        }
    }

    @Test public void unplugDismissesOpenDiagnosis() {
        try (ActivityController<Activity> host = Robolectric.buildActivity(Activity.class).setup()) {
            Display d = hdmi();
            AlertDialog dialog = open(host.get(), d);
            unplug(d);
            assertFalse(dialog.isShowing());
        }
    }

    @Test public void pairedPickerPreservesChoicesAndDirectionBesideReadOnlyDetails() throws Exception {
        try (ActivityController<Activity> host = Robolectric.buildActivity(Activity.class).setup()) {
            Display d = hdmi(mode(0,1920,1080,60), mode(1,1280,720,60));
            // Empty marker in the isolated Robolectric app. No identity or pairing request.
            File marker = new File(app.getNoBackupFilesDir(), "wireless-control/identity-v1.enc");
            assertTrue(marker.getParentFile().isDirectory() || marker.getParentFile().mkdirs());
            assertTrue(marker.createNewFile());
            Map<String, ?> before = new HashMap<>(prefs.getAll());
            AlertDialog picker = open(host.get(), d);
            assertTrue(picker.getListView().isShown());
            assertEquals(4, picker.getListView().getCount());
            assertEquals("外接屏方向", picker.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
            assertEquals("输出诊断", picker.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
            assertTrue(picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
            idle();
            AlertDialog details = ShadowAlertDialog.getLatestAlertDialog();
            assertNotSame(picker, details);
            assertTrue(details.isShowing());
            text(details, "HDMI 输出诊断");
            details.dismiss();
            idle();
            assertEquals(before, prefs.getAll());
        }
    }

    private static void waitForRead() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350));
    }

    @Test public void stableComparisonIsConditionalAndDoesNotApplyUhdOrPersistAnything() throws Exception {
        Display d = hdmi(mode(0,4096,2160,60),mode(1,3840,2160,59.94f),mode(2,1920,1080,60));
        // A native landscape timing with no output rotation. The land qualifier alone gives 90°.
        Shadows.shadowOf(d).setRotation(0);
        assertEquals(0,d.getRotation());
        Map<String, ?> before = new HashMap<>(prefs.getAll());
        Shadows.shadowOf(d).setRotation(1);
        panel();
        waitForRead();
        JSONObject rotated = panel().getJSONObject("hdmi");
        assertTrue(rotated.toString(),rotated.optString("route").contains("90°"));
        assertFalse(rotated.optString("hint").contains("3840"));
        Shadows.shadowOf(d).setRotation(0);
        JSONObject first = panel().getJSONObject("hdmi");
        assertTrue(first.getBoolean("checking"));
        assertFalse(first.optString("hint").contains("3840"));
        waitForRead();
        JSONObject checked = panel().getJSONObject("hdmi");
        assertFalse(checked.getBoolean("checking"));
        assertTrue(checked.toString(), checked.optString("hint").contains("3840 × 2160 · 59.94 Hz"));
        assertTrue(checked.optString("hint").contains("仅当"));
        assertEquals("4096x2160@60.0",checked.getString("actual"));
        assertEquals(0,d.getMode().getModeId());
        assertEquals(before,prefs.getAll());
    }

    @Test public void newCapabilitiesOnSameDisplayInvalidateReadAndDropSuggestedTiming() throws Exception {
        Display d = hdmi(mode(0,4096,2160,60),mode(1,3840,2160,60));
        // A native landscape timing with no output rotation. The land qualifier alone gives 90°.
        Shadows.shadowOf(d).setRotation(0);
        assertEquals(0,d.getRotation());
        panel();
        waitForRead();
        assertTrue(panel().getJSONObject("hdmi").getString("hint").contains("3840"));
        ShadowDisplayManager.setSupportedModes(d.getDisplayId(),mode(0,4096,2160,60));
        assertTrue(panel().getJSONObject("hdmi").getBoolean("checking"));
        waitForRead();
        assertFalse(panel().getJSONObject("hdmi").toString().contains("3840"));
    }

    @Test public void twoPublicOutputsNeverGiveSingleScreenUhdAdvice() throws Exception {
        hdmi(mode(0,4096,2160,60),mode(1,3840,2160,60));
        hdmi(mode(0,4096,2160,60),mode(1,3840,2160,60));
        panel();
        waitForRead();
        JSONObject info = panel().getJSONObject("hdmi");
        assertTrue(info.getString("route").contains("多屏"));
        assertFalse(info.getBoolean("unique"));
        assertFalse(info.getString("hint").contains("3840"));
    }

    @Test public void readingWhileCoolingDownSuppressesAdviceAndLeavesCooldownAlone() throws Exception {
        Display d = hdmi(mode(0,4096,2160,60),mode(1,3840,2160,60));
        // A native landscape timing with no output rotation. The land qualifier alone gives 90°.
        Shadows.shadowOf(d).setRotation(0);
        assertEquals(0,d.getRotation());
        MirrorSettings.failed(d.getDisplayId(),android.os.SystemClock.elapsedRealtime());
        try {
            panel();
            waitForRead();
            JSONObject info = panel().getJSONObject("hdmi");
            assertFalse(info.getString("hint").contains("3840"));
            assertTrue(MirrorSettings.coolingDown(d.getDisplayId(),android.os.SystemClock.elapsedRealtime()));
        } finally {
            MirrorSettings.connectionChanged();
        }
    }
}
