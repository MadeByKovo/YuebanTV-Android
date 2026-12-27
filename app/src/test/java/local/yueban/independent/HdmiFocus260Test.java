package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import java.io.File;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDisplayManager;

import static org.junit.Assert.*;

/** Synthetic focus loss around the HDMI report. No pairing or physical display operations. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = TvPoster227Test.WindowFocusShadow.class)
public class HdmiFocus260Test {
    private ActivityController<Activity> host;
    private Activity activity;
    private Display display;
    private Button first, external;

    private Button row(LinearLayout parent, String label) {
        Button button = new Button(activity);
        button.setText(label);
        button.setFocusableInTouchMode(true);
        parent.addView(button);
        return button;
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    @Before public void setup() {
        host = Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true);
        activity = host.get();
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        first = row(list, "默认桌面");
        row(list, "悦伴界面方向");
        external = row(list, "外接屏幕");
        external.setTag("setting:mirror");
        activity.setContentView(list);
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1280dp-land-mdpi", 2);
        display = activity.getSystemService(DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        Shadows.shadowOf(display).setName("HDMI");
        Shadows.shadowOf(display).setState(Display.STATE_ON);
        idle();
        visibility(View.VISIBLE);
        focus(external);
    }

    @After public void cleanup() {
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        if (d != null && d.isShowing()) d.dismiss();
        idle();
        if (display != null) ShadowDisplayManager.removeDisplay(display.getDisplayId());
        idle();
        if (host != null) host.close();
    }

    // As in ProjectedHomeTest, model WindowManager's visibility notification.
    // Robolectric can leave the attached window at GONE despite visible().
    private void visibility(int state) {
        View decor = activity.getWindow().getDecorView();
        ReflectionHelpers.setField(ReflectionHelpers.getField(decor,"mAttachInfo"),"mWindowVisibility",state);
        decor.dispatchWindowVisibilityChanged(state);
        assertEquals(state, external.getWindowVisibility());
    }

    private void focus(View target) {
        assertTrue(target.requestFocusFromTouch());
        assertSame(target, activity.getCurrentFocus());
    }

    private AlertDialog current(String positive) {
        idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        assertEquals(positive, dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        return dialog;
    }

    private AlertDialog picker() throws Exception {
        // Only an empty marker in the test sandbox, matching HdmiDiagnostics259Test.
        File marker = new File(activity.getNoBackupFilesDir(), "wireless-control/identity-v1.enc");
        assertTrue(marker.getParentFile().isDirectory() || marker.getParentFile().mkdirs());
        assertTrue(marker.createNewFile());
        MirrorSettings.choose(activity, display);
        return current("输出诊断");
    }

    private AlertDialog report() throws Exception {
        AlertDialog menu = picker();
        // Simulate a touch switching the underlying settings list to the first row
        // before the nested dialog can sample the activity's current focus.
        focus(first);
        assertTrue(menu.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        AlertDialog report = current("刷新");
        assertFalse(menu.isShowing());
        focus(first);
        return report;
    }

    @Test public void backAfterTouchReturnsToOriginalExternalDisplayRow() throws Exception {
        AlertDialog details = report();
        details.onBackPressed();
        idle();
        assertFalse(details.isShowing());
        assertSame(external, activity.getCurrentFocus());
    }

    @Test public void refreshRestoresOnlyWhenLastReportCloses() throws Exception {
        AlertDialog details = report();
        for (int i = 0; i < 2; i++) {
            assertTrue(details.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
            details = current("刷新");
            assertSame(first, activity.getCurrentFocus());
        }
        assertTrue(details.getButton(AlertDialog.BUTTON_NEGATIVE).performClick());
        idle();
        assertFalse(details.isShowing());
        assertSame(external, activity.getCurrentFocus());
    }

    @Test public void unpairedDirectReportRestoresRowToo() {
        assertFalse(WirelessAdbClient.hasSavedIdentity(activity));
        MirrorSettings.choose(activity, display);
        AlertDialog details = current("刷新");
        focus(first);
        details.onBackPressed();
        idle();
        assertFalse(details.isShowing());
        assertSame(external, activity.getCurrentFocus());
    }

    @Test public void cancellingOriginalPickerDoesNotForceFocus() throws Exception {
        AlertDialog menu = picker();
        focus(first);
        menu.onBackPressed();
        idle();
        assertFalse(menu.isShowing());
        assertSame(first, activity.getCurrentFocus());
    }

    @Test public void changedPageKeepsItsOwnFocus() throws Exception {
        AlertDialog details = report();
        Button replacement = new Button(activity);
        replacement.setFocusableInTouchMode(true);
        activity.setContentView(replacement);
        focus(replacement);
        details.dismiss();
        idle();
        assertFalse(external.isAttachedToWindow());
        assertSame(replacement, activity.getCurrentFocus());
    }

    @Test public void hiddenWindowCannotStealFocus() throws Exception {
        AlertDialog details = report();
        visibility(View.GONE);
        details.dismiss();
        idle();
        assertFalse(external.hasFocus());
    }

    @Test public void disabledEntryCannotStealFocus() throws Exception {
        AlertDialog details = report();
        external.setEnabled(false);
        details.dismiss();
        idle();
        assertSame(first, activity.getCurrentFocus());
    }

    @Test public void finishingActivityDoesNotReclaimFocus() throws Exception {
        AlertDialog details = report();
        activity.finish();
        details.dismiss();
        idle();
        assertTrue(activity.isFinishing());
        assertFalse(external.hasFocus());
    }

    @Test public void disconnectionClosesReportWithoutRefocusingOldEntry() throws Exception {
        AlertDialog details = report();
        ShadowDisplayManager.removeDisplay(display.getDisplayId());
        display = null;
        idle();
        assertFalse(details.isShowing());
        assertSame(first, activity.getCurrentFocus());
    }
}
