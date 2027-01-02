package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Looper;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.InputDeviceBuilder;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},application=RemoteInput.class,
        shadows={PanelInventory298.class,CoverBackTest.Template.class,CoverBackTest.Peer.class,CoverPadFocusTest.Keys.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverPadFocusTest {
    // Use real Activity, Dialog, CoverHost and page routing. Stand in for the
    // signed layout and the final wired session, without injecting system keys.
    @Implements(value=CoverSession.class,isInAndroidSdk=false)
    public static class Keys {
        static final List<Integer> sent=new ArrayList<>();
        static int sink;
        static long serial;
        @Implementation protected static boolean controls(Activity owner,int id){
            return owner instanceof CoverRemoteActivity && id==sink;
        }
        @Implementation protected static long controlLease(Activity owner,int id){
            return controls(owner,id)?serial:-1;
        }
        @Implementation protected static void key(Activity owner,int id,int action){
            assertTrue(controls(owner,id));
            sent.add(action);
        }
    }
    private CoverRemoteActivity activity;
    private CoverHost host;
    private Dialog dialog;
    private CoverV2 panel;
    private InputDevice remote;
    private int tv;

    @Before public void open(){
        RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
        ShadowBuild.setModel("SM-F731B");
        DisplayManager dm=app.getSystemService(DisplayManager.class);
        int sub=ShadowDisplayManager.addDisplay("w748dp-h720dp-land-mdpi",1);
        assertEquals(1,sub);
        tv=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        shadowOf(dm.getDisplay(sub)).setState(Display.STATE_ON);
        Display display=dm.getDisplay(tv);
        shadowOf(display).setName("HDMI");
        shadowOf(display).setState(Display.STATE_ON);
        shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        Keys.sink=tv;
        Keys.serial=5;
        Keys.sent.clear();
        PackageInfo peer=new PackageInfo();
        peer.packageName=CoverExtension.PKG;
        peer.setLongVersionCode(2);
        peer.applicationInfo=new ApplicationInfo(app.getApplicationInfo());
        peer.applicationInfo.packageName=peer.packageName;
        peer.applicationInfo.metaData=new Bundle();
        peer.applicationInfo.metaData.putInt(CoverV2.UI,2);
        peer.applicationInfo.metaData.putInt(CoverHost.LAYOUT,0x7f030000);
        shadowOf(app.getPackageManager()).installPackage(peer);
        CoverExtension.prefs(app).edit().putBoolean("enabled",true).commit();
        activity=Robolectric.buildActivity(CoverRemoteActivity.class).get();
        setField(activity,"mBase",activity.getBaseContext().createDisplayContext(dm.getDisplay(sub)));
        activity.getWindow().getDecorView();
        host=callConstructor(CoverHost.class,from(Activity.class,activity),
                from(Display.class,dm.getDisplay(sub)),from(PackageInfo.class,peer));
        setField(host,"output",tv);
        dialog=getField(host,"window");
        dialog.show();
        shadowOf(Looper.getMainLooper()).idle();
        Object info=getField(dialog.getWindow().getDecorView(),"mAttachInfo");
        setField(info,"mDisplay",dm.getDisplay(sub));
        assertTrue(host.valid());
        assertEquals(tv,CoverHost.outputId(activity));
        panel=getField(host,"ui");
        assertSame(panel,activity.panel);
        panel.select(0);
        assertTrue(panel.remoteVisible());
        if(RuntimeEnvironment.getApiLevel()>=34){
            remote=InputDeviceBuilder.newBuilder().setId(37).setExternal(true).setName("Remote")
                    .setDescriptor("remote-37").setSources(InputDevice.SOURCE_DPAD).build();
        }else{
            // InputDevice.Builder does not exist on Android 13.
            remote=Shadow.newInstanceOf(InputDevice.class);
            setField(remote,"mId",37);
            setField(remote,"mIsExternal",true);
            setField(remote,"mName","Remote");
            setField(remote,"mDescriptor","remote-37");
            setField(remote,"mSources",InputDevice.SOURCE_DPAD);
        }
        assertEquals(37,remote.getId());
        assertFalse(remote.isVirtual());
    }
    @After public void close(){
        setStaticField(PhoneRemoteInput.class,"dispatchingKey",false);
        if(dialog!=null)dialog.dismiss();
        shadowOf(Looper.getMainLooper()).idle();
    }
    private KeyEvent event(int code,long time,int action,int repeat,int flags){
        KeyEvent e=new KeyEvent(time,time+repeat,action,code,repeat,0,37,1,flags,InputDevice.SOURCE_DPAD);
        shadowOf(e).setDevice(remote);
        return e;
    }
    private KeyEvent down(int code,long time){return event(code,time,KeyEvent.ACTION_DOWN,0,0);}
    private KeyEvent up(int code,long time){return event(code,time,KeyEvent.ACTION_UP,0,0);}

    @Test public void theRightDisplayWithoutALiveLeaseCannotReceiveAKey(){
        Keys.serial=-1;
        assertTrue(Keys.controls(activity,tv));
        assertFalse(panel.padKey(down(KeyEvent.KEYCODE_DPAD_RIGHT,501)));
        host.send(5);
        assertTrue(Keys.sent.isEmpty());
    }
    @Test public void oneCommandWhenTheWindowsTradeFocus(){
        int[] codes={KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER};
        for(int code:codes){
            assertTrue(activity.dispatchKeyEvent(down(code,100)));
            assertTrue(dialog.dispatchKeyEvent(down(code,100)));
            assertTrue(dialog.dispatchKeyEvent(event(code,100,KeyEvent.ACTION_DOWN,1,0)));
            assertTrue(dialog.dispatchKeyEvent(up(code,100)));
        }
        assertEquals(List.of(1,2,3,4,5,5,5),Keys.sent);
        int ok=KeyEvent.KEYCODE_DPAD_CENTER;
        assertTrue(dialog.dispatchKeyEvent(down(ok,200)));
        assertTrue(activity.dispatchKeyEvent(event(ok,200,KeyEvent.ACTION_DOWN,2,0)));
        assertTrue(activity.dispatchKeyEvent(up(ok,200)));
        assertTrue(activity.dispatchKeyEvent(event(ok,300,KeyEvent.ACTION_DOWN,0,KeyEvent.FLAG_CANCELED)));
        assertEquals(List.of(1,2,3,4,5,5,5,5),Keys.sent);
    }
    @Test public void noCommandsFromVirtualModifiedOrReinjectedInput(){
        int right=KeyEvent.KEYCODE_DPAD_RIGHT;
        for(int id:new int[]{0,-1})
            activity.dispatchKeyEvent(new KeyEvent(1,1,KeyEvent.ACTION_DOWN,right,0,0,id,0));
        KeyEvent modified=new KeyEvent(2,2,KeyEvent.ACTION_DOWN,right,0,KeyEvent.META_CTRL_ON,37,1);
        shadowOf(modified).setDevice(remote);
        activity.dispatchKeyEvent(modified);
        activity.dispatchKeyEvent(down(KeyEvent.KEYCODE_BUTTON_A,3));
        setStaticField(PhoneRemoteInput.class,"dispatchingKey",true);
        activity.dispatchKeyEvent(down(right,4));
        dialog.dispatchKeyEvent(down(right,5));
        assertTrue(Keys.sent.isEmpty());
    }
    @Test public void pagesSessionAndReleaseGateBothWindows(){
        int left=KeyEvent.KEYCODE_DPAD_LEFT;
        for(int page:new int[]{1,2}){
            panel.select(page);
            activity.dispatchKeyEvent(down(left,page));
            dialog.dispatchKeyEvent(down(left,page+2));
            assertFalse(panel.remoteVisible());
        }
        panel.select(0);
        Keys.sink=tv+1;
        activity.dispatchKeyEvent(down(left,10));
        dialog.dispatchKeyEvent(down(left,11));
        Keys.sink=tv;
        setField(host,"output",tv+1);
        assertFalse(panel.padKey(down(left,12)));
        setField(host,"output",tv);
        panel.root.setVisibility(View.INVISIBLE);
        activity.dispatchKeyEvent(down(left,13));
        panel.root.setVisibility(View.VISIBLE);
        assertTrue(Keys.sent.isEmpty());
        assertTrue(activity.dispatchKeyEvent(down(left,20)));
        panel.release();
        assertNull(activity.panel);
        activity.dispatchKeyEvent(up(left,20));
        activity.dispatchKeyEvent(down(left,21));
        assertFalse(panel.padKey(down(left,22)));
        assertEquals(List.of(3),Keys.sent);
    }
}
