package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

/** Child views only. The pairing host is never resumed and no real invitation is displayed. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverChild291Test {
    private DisplayManager displays;
    private int min;
    private <T extends Activity> ActivityController<T> create(Class<T> cl,String model,String metrics){
        Context app=RuntimeEnvironment.getApplication();
        ShadowBuild.setModel(model);
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        displays=app.getSystemService(DisplayManager.class);
        assertEquals(1,ShadowDisplayManager.addDisplay(metrics,1));
        Display screen=displays.getDisplay(1);
        shadowOf(screen).setName("内置屏幕");
        shadowOf(screen).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(screen).setState(Display.STATE_ON);
        shadowOf(displays.getDisplay(0)).setState(Display.STATE_OFF);
        ActivityController<T> c=Robolectric.buildActivity(cl,new Intent(app,cl).putExtra("material.settings.theme",2)
                .putExtra("material_stream",cl==com.limelight.preferences.AddComputerManually.class));
        T a=c.get();
        setField(a,"mBase",a.getBaseContext().createDisplayContext(screen));
        assertTrue(Flip5Cards.localCards(a));
        min=Flip5Cards.large(model)?112:100;
        if(a instanceof WallpaperUploadActivity){
            // Drop network work before onCreate. Only a synthetic QR is injected in this test.
            setField(a,"worker",new java.util.concurrent.ScheduledThreadPoolExecutor(1){
                @Override public void execute(Runnable task){}
            });
        }
        return c.create();
    }
    @After public void close(){
        if(displays!=null){
            shadowOf(displays.getDisplay(0)).setState(Display.STATE_ON);
            ShadowDisplayManager.removeDisplay(1);
        }
    }
    private void size(View v,int w,int h){
        assertNotNull(v);
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
    }
    private void frame(View panel,int w,int h,int bottom){
        assertNotNull(panel);
        panel.dispatchApplyWindowInsets(new WindowInsets.Builder()
            .setInsets(WindowInsets.Type.systemGestures(),Insets.of(60,0,60,bottom))
            .setInsets(WindowInsets.Type.displayCutout(),Insets.of(0,0,0,bottom)).build());
        size(panel,w,h);
        assertTrue(panel.getPaddingLeft()<60 && panel.getPaddingRight()<60);
        assertTrue(panel.getPaddingBottom()>=bottom);
    }
    private void capture(View v,String page)throws Exception{
        String dir=System.getenv("YUEBAN_C4_CAPTURES");
        if(dir==null)return;
        Bitmap bitmap=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(new File(dir,"child291-"+page+".png"))){
            v.draw(new Canvas(bitmap));
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }
    private void target(View v){
        assertNotNull(v);
        assertTrue(v.isEnabled() && v.isClickable());
        assertTrue(v.getWidth()+" × "+v.getHeight(),v.getWidth()>=min && v.getHeight()>=min);
        if(v instanceof TextView)assertTrue(((TextView)v).getTextSize()>=26);
    }
    @Test public void remoteDetectionAndEditor()throws Exception{
        try(ActivityController<RemoteLearningActivity> c=create(RemoteLearningActivity.class,"SM-F731B","w374dp-h360dp-land-xhdpi")){
            RemoteLearningActivity a=c.get();
            callInstanceMethod(a,"openEditor",ClassParameter.from(boolean.class,false));
            RemoteMappingEditor editor=getField(a,"editor");
            frame(editor.root,748,720,96);
            target(editor.root.findViewWithTag("map-close"));
            target(editor.root.findViewWithTag("map-edit"));
            assertFalse(editor.keys.isEmpty());
            for(View button:editor.keys.values())assertTrue(button.getWidth()>=min && button.getHeight()>=min);
            capture(editor.root,"remote");
            assertTrue(editor.root.findViewWithTag("map-edit").performClick());
            frame(editor.root,748,720,96);
            target(editor.root.findViewWithTag("map-close"));
            target(editor.root.findViewWithTag("map-save"));
            target(editor.root.findViewWithTag("map-test"));
            capture(editor.root,"map");
            editor.dispose();
        }
    }
    // Only the locale lookup (native codec defaults) and unavailable GameManager
    // are shimmed. Inflate the original form and run its actual Activity callbacks.
    @org.robolectric.annotation.Implements(com.limelight.utils.UiHelper.class)
    public static class OfflineForm {
        @org.robolectric.annotation.Implementation protected static void setLocale(Activity activity){}
        @org.robolectric.annotation.Implementation protected static void setGameModeStatus(Context c,boolean stream,boolean interruptible){}
    }
    @Test @Config(shadows=OfflineForm.class)
    public void streamAddFormOnly()throws Exception{
        try(ActivityController<com.limelight.preferences.AddComputerManually> c=create(com.limelight.preferences.AddComputerManually.class,"SM-F731B","w374dp-h360dp-land-xhdpi")){
            Activity a=c.get();
            View content=a.findViewById(android.R.id.content);
            size(content,728,604);
            View cancel=a.findViewById(com.limelight.R.id.streamBack);
            target(cancel);target(a.findViewById(com.limelight.R.id.addPcButton));
            target(a.findViewById(com.limelight.R.id.hostTextView));
            capture(content,"stream");
            assertTrue(cancel.performClick());assertTrue(a.isFinishing());
        }
    }
    @Test public void wallpaperUploadFitsAndRetriesOffline()throws Exception{
        try(ActivityController<WallpaperUploadActivity> c=create(WallpaperUploadActivity.class,"SM-F731B","w374dp-h360dp-land-xhdpi")){
            WallpaperUploadActivity a=c.get();
            View decor=a.getWindow().getDecorView();
            View page=decor.findViewWithTag("cover:wallpaper-upload");
            ImageView code=getField(a,"coverCode");
            android.widget.LinearLayout body=getField(a,"body");
            frame(page,748,720,96);
            assertEquals(View.GONE,code.getVisibility());
            callInstanceMethod(a,"showCode",ClassParameter.from(Bitmap.class,PhoneSetupActivity.qr("https://example.invalid/")));
            for(int width:new int[]{748,550,748}){
                frame(page,width,720,96);
                assertEquals(View.VISIBLE,code.getVisibility());
                assertEquals(code.getWidth(),code.getHeight());
                assertTrue(code.getWidth()>=260 && code.getWidth()<=width);
                assertTrue(((TextView)body.getChildAt(0)).getTextSize()>=26);
                target(body.getChildAt(1));
                target(page.findViewWithTag("cover:wallpaper-back"));
                if(width==748)capture(page,"upload");
            }
            callInstanceMethod(a,"failed",ClassParameter.from(int.class,1),ClassParameter.from(String.class,"本次扫码配置已结束。"));
            frame(page,748,720,96);
            assertNull(code.getDrawable());
            assertEquals(View.GONE,code.getVisibility());
            TextView retry=(TextView)body.getChildAt(1);
            target(retry);
            assertEquals("重新生成二维码",retry.getText().toString());
            assertTrue(retry.performClick());
            assertEquals(2,(int)getField(a,"generation"));
            assertEquals(1,body.getChildCount());
            setField(a,"mBase",a.getBaseContext().createDisplayContext(displays.getDisplay(0)));
            callInstanceMethod(a,"syncUploadLayout");
            assertNull(decor.findViewWithTag("cover:wallpaper-upload"));
            assertEquals(2,(int)getField(a,"generation"));
        }
    }
    @Test public void pairingFitsInvitationOfflineAndInnerTransition()throws Exception{
        try(ActivityController<PhonePairActivity> c=create(PhonePairActivity.class,"SM-F731B","w374dp-h360dp-land-xhdpi")){
            PhonePairActivity a=c.get();
            View page=a.getWindow().getDecorView().findViewWithTag("cover:pair");
            ImageView code=getField(a,"code");
            TextView status=getField(a,"message");
            TextView wifi=a.findViewById(R.id.pair_wifi);
            TextView close=a.findViewById(R.id.pair_close);
            a.findViewById(R.id.pair_toggle).setVisibility(View.GONE);
            a.findViewById(R.id.pair_forget).setVisibility(View.GONE);
            status.setText("请让主机连上 Wi-Fi 或有线网络。二维码会在连接就绪后出现。");
            frame(page,748,720,96);
            target(wifi);target(close);assertTrue(status.getTextSize()>=26);
            assertEquals(View.GONE,code.getVisibility());
            code.setImageBitmap(PhoneSetupActivity.qr("https://example.invalid/"));
            wifi.setVisibility(View.GONE);
            status.setText("让另一台手机连接同一局域网，用相机扫码，即可遥控悦伴和修改设置。");
            for(int width:new int[]{748,550,748}){
                frame(page,width,720,96);
                assertEquals(View.VISIBLE,code.getVisibility());
                assertEquals(code.getWidth(),code.getHeight());
                assertTrue(code.getWidth()>=260 && code.getWidth()<=width);
                target(close);
                ScrollView scroll=a.findViewById(R.id.pair_scroll);
                assertTrue(scroll.getBottom()<=624);
                if(width==550)assertTrue(scroll.canScrollVertically(1) || scroll.getChildAt(0).getHeight()<=scroll.getHeight());
            }
            capture(page,"pair");
            setField(a,"mBase",a.getBaseContext().createDisplayContext(displays.getDisplay(0)));
            ((Runnable)getField(a,"fitPair")).run();
            assertNull(a.getWindow().getDecorView().findViewWithTag("cover:pair"));
            assertEquals(status.getText().toString(),((TextView)getField(a,"message")).getText().toString());
            assertTrue(a.findViewById(R.id.pair_close).performClick());
            assertTrue(a.isFinishing());
        }
    }
    @Test @Config(qualifiers="zh-rCN-w474dp-h524dp-port-xhdpi")
    public void supportAndSubdialogKeepAccessibleExit()throws Exception{
        try(ActivityController<SupportActivity> c=create(SupportActivity.class,"SM-F766B","w474dp-h524dp-port-xhdpi")){
            SupportActivity a=c.get();
            View page=a.getWindow().getDecorView().findViewWithTag("cover:support");
            frame(page,948,1048,218);
            View back=page.findViewWithTag("cover:support-back");
            View project=page.findViewWithTag("cover:support-project");
            target(back);target(project);
            capture(page,"support");
            assertTrue(project.performClick());
            Dialog dialog=getField(a,"activeDialog");
            assertTrue(dialog!=null && dialog.isShowing());
            View card=dialog.getWindow().getDecorView().findViewWithTag("cover:support-dialog");
            size(card,928,810);
            View close=card.findViewWithTag("cover:support-close");
            target(close);
            assertTrue(close.performClick());
            assertFalse(dialog.isShowing());
            assertTrue(back.performClick());
            assertTrue(a.isFinishing());
        }
    }
}
