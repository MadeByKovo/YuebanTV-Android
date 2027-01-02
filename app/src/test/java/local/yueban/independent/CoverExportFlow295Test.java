package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import static android.content.DialogInterface.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad",
        application=RemoteInput.class,shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverExportFlow295Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private final Intent checks=new Intent(app,PhonePairActivity.class).putExtra(OrdinarySetup.MODE,"system-check");

    @Before public void configure(){
        UpdateCenter.prefs(app).edit().putBoolean("auto",false).commit();
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
    }

    private static void await(String step,BooleanSupplier ready)throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        do{
            shadowOf(Looper.getMainLooper()).idle();
            if(ready.getAsBoolean())return;
            Thread.sleep(5);
        }while(System.nanoTime()<until);
        fail(step);
    }

    private static AlertDialog dialogWith(int which,String label)throws Exception{
        await(label,()->{
            var dialog=ShadowDialog.getLatestDialog();
            if(!(dialog instanceof AlertDialog) || !dialog.isShowing())return false;
            var button=((AlertDialog)dialog).getButton(which);
            return button!=null && label.contentEquals(button.getText());
        });
        return (AlertDialog)ShadowDialog.getLatestDialog();
    }

    private static AlertDialog preview(PhonePairActivity page)throws Exception{
        View root=page.getWindow().getDecorView();
        await("更多检测",()->root.findViewWithTag("diagnosis:more")!=null);
        assertTrue(root.findViewWithTag("diagnosis:more").performClick());
        AlertDialog more=dialogWith(BUTTON_NEGATIVE,"导出副屏诊断");
        assertTrue(more.getButton(BUTTON_NEGATIVE).performClick());
        AlertDialog report=dialogWith(BUTTON_POSITIVE,"保存 TXT");
        TextView message=report.findViewById(android.R.id.message);
        assertTrue(message.getText().toString().contains("YuebanCover"));
        assertEquals("复制文本",report.getButton(BUTTON_NEUTRAL).getText().toString());
        assertEquals("取消",report.getButton(BUTTON_NEGATIVE).getText().toString());
        return report;
    }

    @Test public void previewAndCancelLeaveClipboardAloneAndNeverOpenPicker()throws Exception{
        try(var controller=Robolectric.buildActivity(PhonePairActivity.class,checks).setup().windowFocusChanged(true)){
            PhonePairActivity page=controller.get();
            ClipboardManager clipboard=page.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("test","原有内容"));
            AlertDialog report=preview(page);
            assertTrue(report.getButton(BUTTON_NEGATIVE).performClick());
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(report.isShowing());
            assertEquals("原有内容",clipboard.getPrimaryClip().getItemAt(0).getText().toString());
            assertNull(shadowOf(page).getNextStartedActivityForResult());
        }
    }

    @Test public void copyUsesPreviewTextWithoutOpeningPicker()throws Exception{
        try(var controller=Robolectric.buildActivity(PhonePairActivity.class,checks).setup().windowFocusChanged(true)){
            PhonePairActivity page=controller.get();
            AlertDialog report=preview(page);
            TextView message=report.findViewById(android.R.id.message);
            String expected=message.getText().toString();
            assertTrue(report.getButton(BUTTON_NEUTRAL).performClick());
            shadowOf(Looper.getMainLooper()).idle();
            ClipData clip=app.getSystemService(ClipboardManager.class).getPrimaryClip();
            assertNotNull(clip);
            assertEquals(expected,clip.getItemAt(0).getText().toString());
            assertNull(shadowOf(page).getNextStartedActivityForResult());
        }
    }

    @Test public void cancelledPickerIgnoresLateSuccess()throws Exception{
        try(var controller=Robolectric.buildActivity(PhonePairActivity.class,checks).setup().windowFocusChanged(true)){
            PhonePairActivity page=controller.get();
            Uri late=Uri.parse("content://test.documents/document/late.txt");
            CountDownLatch written=new CountDownLatch(1);
            shadowOf(app.getContentResolver()).registerOutputStream(late,new java.io.OutputStream(){
                @Override public void write(int value){written.countDown();}
            });
            assertTrue(preview(page).getButton(BUTTON_POSITIVE).performClick());
            shadowOf(Looper.getMainLooper()).idle();
            var picker=shadowOf(page).getNextStartedActivityForResult();
            assertNotNull(picker);
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,picker.intent.getAction());
            page.onActivityResult(picker.requestCode,Activity.RESULT_CANCELED,null);
            page.onActivityResult(picker.requestCode,Activity.RESULT_OK,new Intent().setData(late));
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(written.await(500,TimeUnit.MILLISECONDS));
        }
    }

    @Test public void saveWritesReportToUserSelectedDocument()throws Exception{
        try(var controller=Robolectric.buildActivity(PhonePairActivity.class,checks).setup().windowFocusChanged(true)){
            PhonePairActivity page=controller.get();
            Uri chosen=Uri.parse("content://test.documents/document/report.txt");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            shadowOf(app.getContentResolver()).registerOutputStream(chosen,bytes);
            AlertDialog report=preview(page);
            assertTrue(report.getButton(BUTTON_POSITIVE).performClick());
            shadowOf(Looper.getMainLooper()).idle();
            var picker=shadowOf(page).getNextStartedActivityForResult();
            assertNotNull(picker);
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,picker.intent.getAction());
            assertEquals("text/plain",picker.intent.getType());
            assertEquals(0,bytes.size());
            page.onActivityResult(picker.requestCode,Activity.RESULT_OK,new Intent().setData(chosen));
            await("写入副屏诊断",()->new String(bytes.toByteArray(),StandardCharsets.UTF_8).contains("YuebanCover"));
        }
    }
}
