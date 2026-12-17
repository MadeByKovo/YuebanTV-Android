package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w600dp-h500dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class AdaptiveDialogTest {
    private static void size(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    @Test public void settingsDialogHasFinalWidthAndBarPolicyBeforeItIsShown() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible();
        Activity activity = controller.get();
        View host = activity.getWindow().getDecorView();
        size(host, 600, 500);
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        host.setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        AlertDialog dialog = SettingsUi.dialog(activity)
                .setMessage("设置").setNegativeButton("返回", null).create();
        try {
            assertFalse(dialog.isShowing());
            int width = dialog.getWindow().getAttributes().width;
            assertEquals(460, width);
            int bars = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            assertEquals(bars, dialog.getWindow().getDecorView().getSystemUiVisibility() & bars);
            boolean[] shown = { false };
            dialog.setOnShowListener(ignored -> shown[0] = true);
            dialog.show();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(shown[0]);
            assertEquals(width, dialog.getWindow().getAttributes().width);
        } finally {
            dialog.dismiss();
            controller.pause().stop().destroy();
        }
    }

    @Test public void openPickerRefitsTheSameDialogWhenItsHostShrinks() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible();
        Activity activity = controller.get();
        View host = activity.getWindow().getDecorView();
        size(host, 600, 500);
        AlertDialog dialog = SettingsUi.quickDialog(activity,true)
                .setSingleChoiceItems(new String[]{"选项一","选项二"},1,(d,i)->{})
                .setNegativeButton("关闭",null).show();
        try {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            int wide = dialog.getWindow().getAttributes().width;
            size(host, 230, 240);
            host.getViewTreeObserver().dispatchOnGlobalLayout();
            WindowManager.LayoutParams window = dialog.getWindow().getAttributes();
            assertTrue("resized width=" + window.width + ", original=" + wide, window.width>0 && window.width<=230);
            assertTrue(window.width<wide);
            assertEquals(1,dialog.getListView().getCheckedItemPosition());
        } finally {
            dialog.dismiss();
            controller.pause().stop().destroy();
        }
    }

    @Test public void samePairingControlsReflowAndStayScrollableInShortWindow() {
        ActivityController<PhonePairActivity> controller = Robolectric.buildActivity(PhonePairActivity.class).setup().visible();
        try {
            PhonePairActivity activity = controller.get();
            ScrollView scroll = activity.findViewById(R.id.pair_scroll);
            FrameLayout viewport = (FrameLayout)scroll.getParent();
            LinearLayout body = (LinearLayout)scroll.getChildAt(0);
            TextView close = activity.findViewById(R.id.pair_close);
            size(activity.getWindow().getDecorView(),600,330);
            size(viewport,600,330);
            assertEquals(LinearLayout.HORIZONTAL,body.getOrientation());
            size(activity.getWindow().getDecorView(),240,200);
            size(viewport,240,200);
            assertEquals(LinearLayout.VERTICAL,body.getOrientation());
            assertTrue(scroll.getLayoutParams().width<=240);
            assertTrue(scroll.getLayoutParams().height<=200);
            assertSame(close,activity.findViewById(R.id.pair_close));
            size(scroll,scroll.getLayoutParams().width,scroll.getLayoutParams().height);
            scroll.fullScroll(View.FOCUS_DOWN);
            assertTrue(scroll.getScrollY()>0);
            assertTrue(close.performClick());
            assertTrue(activity.isFinishing());
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
