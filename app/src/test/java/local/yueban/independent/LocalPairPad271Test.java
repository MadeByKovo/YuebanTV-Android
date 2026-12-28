package local.yueban.independent;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.*;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
import static android.view.WindowManager.LayoutParams.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w360dp-h780dp-port-xhdpi",application=RemoteInput.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LocalPairPad271Test {
    ActivityController<Activity> host;
    ServiceController<PhoneRemoteAccessibility> controller;
    PhoneRemoteAccessibility service;
    LocalPairPad pad;
    @Before public void start(){
        host=Robolectric.buildActivity(Activity.class).setup().visible();
        controller=Robolectric.buildService(PhoneRemoteAccessibility.class).create();
        service=controller.get();
        PhoneRemoteAccessibility.connected=service;
        ResolveInfo r=new ResolveInfo();
        r.activityInfo=new ActivityInfo();
        r.activityInfo.packageName="com.android.settings";
        r.activityInfo.name="com.android.settings.Settings";
        r.activityInfo.exported=true;
        r.activityInfo.applicationInfo=new ApplicationInfo();
        r.activityInfo.applicationInfo.flags=ApplicationInfo.FLAG_SYSTEM;
        r.activityInfo.applicationInfo.packageName=r.activityInfo.packageName;
        r.isDefault=true;
        shadowOf(service.getPackageManager()).setResolveInfosForIntent(new Intent(Settings.ACTION_SETTINGS),List.of(r));
    }
    @After public void tearDown(){
        if(pad!=null)pad.close();
        controller.destroy();
        PhoneRemoteAccessibility.connected=null;
        host.close();
    }
    private void idle(){shadowOf(Looper.getMainLooper()).idle();}
    private View panel(){return ReflectionHelpers.getField(pad,"panel");}
    private TextView key(int id){return panel().findViewWithTag("local-pair:"+id);}
    private void click(int id){assertTrue(key(id).performClick());idle();}
    private void enter(){
        assertTrue(LocalPairPad.open(host.get()));
        pad=service.pairPad;
        assertNotNull(pad);
        assertNotNull(shadowOf(host.get()).getNextStartedActivity());
        assertEquals(View.INVISIBLE,panel().getVisibility());
        pad.window("com.android.settings");
        idle();
        assertEquals(View.VISIBLE,panel().getVisibility());
        assertEquals("悦伴输入",key(0).getText().toString());
        click(0);
    }
    private void check(String name)throws Exception{
        View view=panel();
        WindowManager.LayoutParams p=(WindowManager.LayoutParams)view.getLayoutParams();
        assertEquals(TYPE_ACCESSIBILITY_OVERLAY,p.type);
        int required=FLAG_SECURE|FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL;
        assertEquals(required,p.flags&required);
        int h=service.getResources().getDisplayMetrics().heightPixels;
        assertTrue(p.width<=service.getResources().getDisplayMetrics().widthPixels);
        view.measure(View.MeasureSpec.makeMeasureSpec(p.width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST));
        view.layout(0,0,p.width,view.getMeasuredHeight());
        assertTrue(view.getHeight()<h);
        for(int i=0;i<17;i++){
            TextView b=key(i);
            assertTrue(b.isShown());
            assertTrue(b.getWidth()>0 && b.getHeight()>0);
            assertTrue(b.getText().toString(),b.getPaint().measureText(b.getText().toString())<=b.getWidth());
        }
        String dest=System.getenv("PAIRING_PREVIEW");
        if(dest==null)return;
        Bitmap image=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));
        try(FileOutputStream out=new FileOutputStream(new File(new File(dest).getParentFile(),name+".png"))){
            assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));
        }
    }
    @Test public void localEntryIsManualMaskedAndCanChangeEdges()throws Exception{
        enter();
        click(5);click(3);click(6);click(11);click(10);click(9);
        assertEquals("端口 42509",key(0).getText().toString());
        click(1);
        for(int i=0;i<7;i++)click(11);
        assertEquals("码 ●●●●●●",key(1).getText().toString());
        assertFalse((boolean)ReflectionHelpers.getField(pad,"busy"));
        check("pad-portrait");
        click(12);click(13);
        assertFalse((boolean)ReflectionHelpers.getField(pad,"busy"));
        click(14);
        assertEquals(Gravity.TOP,((WindowManager.LayoutParams)panel().getLayoutParams()).gravity & Gravity.VERTICAL_GRAVITY_MASK);
        assertEquals("码 ●●●●●",key(1).getText().toString());
        assertTrue(pad.navigate(KeyEvent.KEYCODE_BACK));
        assertFalse(pad.navigate(KeyEvent.KEYCODE_DPAD_CENTER));
        click(0);
        click(16);
        assertNull(service.pairPad);
        assertNull(panel());
        assertEquals("",ReflectionHelpers.getField(pad,"code"));
    }
    @Test @Config(qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi")
    public void landscapePadMovesSidewaysAndLeavesSystemWindowFocused()throws Exception{
        enter();
        check("pad-landscape");
        assertTrue(service.key(0,KeyEvent.KEYCODE_DPAD_DOWN));
        assertTrue(service.key(0,KeyEvent.KEYCODE_DPAD_CENTER));
        assertEquals("端口 1",key(0).getText().toString());
        click(14);
        assertEquals(Gravity.LEFT,((WindowManager.LayoutParams)panel().getLayoutParams()).gravity & Gravity.HORIZONTAL_GRAVITY_MASK);
        service.onInterrupt();
        assertNull(service.pairPad);
    }
    @Test public void noAccessNoWindowOrSystemLaunch(){
        PhoneRemoteAccessibility.connected=null;
        assertFalse(LocalPairPad.open(host.get()));
        assertNull(shadowOf(host.get()).getNextStartedActivity());
    }
    @Test public void leavingSettingsRemovesKeypadAndDropsDigits(){
        enter();
        click(1);click(4);
        pad.window("another.app");
        assertNull(service.pairPad);
        assertEquals("",ReflectionHelpers.getField(pad,"code"));
        assertFalse(pad.navigate(KeyEvent.KEYCODE_DPAD_CENTER));
    }
    @Test public void timeoutClosesPadWithoutSubmission(){
        enter();click(4);
        shadowOf(Looper.getMainLooper()).idleFor(181,TimeUnit.SECONDS);
        assertNull(service.pairPad);
        assertNull(panel());
    }
    @Test public void originalPageReturnClearsPad(){
        enter();
        host.pause().resume();
        assertNull(service.pairPad);
    }
}
