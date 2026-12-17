package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows={HongguoRepair189Test.Access.class,HongguoRepair189Test.Nodes.class,
        HongguoRepair189Test.Window.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class HongguoRepair189Test {
    static AccessibilityNodeInfo root;
    static final List<AccessibilityNodeInfo> targets=new ArrayList<>();
    static int clicks, display;
    static boolean accepted;
    PhoneRemoteAccessibility service;

    @Implements(AccessibilityService.class)
    public static class Access extends org.robolectric.shadows.ShadowService {
        @Implementation public AccessibilityNodeInfo getRootInActiveWindow(){
            return root==null ? null : AccessibilityNodeInfo.obtain(root);
        }
    }

    @Implements(AccessibilityWindowInfo.class)
    public static class Window {
        @Implementation public int getDisplayId(){return display;}
    }

    @Implements(AccessibilityNodeInfo.class)
    public static class Nodes extends org.robolectric.shadows.ShadowAccessibilityNodeInfo {
        @Implementation public int getWindowId(){return 73;}
        @Implementation public AccessibilityWindowInfo getWindow(){return AccessibilityWindowInfo.obtain();}
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText(String label){
            List<AccessibilityNodeInfo> matches=new ArrayList<>();
            if ("全屏观看".equals(label)) for (AccessibilityNodeInfo target:targets)
                matches.add(AccessibilityNodeInfo.obtain(target));
            return matches;
        }
        @Implementation public boolean performAction(int action){
            assertEquals(AccessibilityNodeInfo.ACTION_CLICK,action);
            clicks++;
            return accepted;
        }
    }

    @Before public void setUp(){
        service=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        root=AccessibilityNodeInfo.obtain(new View(service));
        root.setPackageName("com.phoenix.read");
        root.setBoundsInScreen(new Rect(0,0,1280,1920));
        display=0;
        clicks=0;
        accepted=true;
    }
    @After public void close(){
        root=null;
        targets.clear();
        service.watch.stop();
        PhoneRemoteAccessibility.connected=null;
    }
    void addButton(){
        AccessibilityNodeInfo target=AccessibilityNodeInfo.obtain(new View(service));
        target.setText("全屏观看");
        target.setBoundsInScreen(new Rect(480,1100,800,1200));
        target.setVisibleToUser(true);
        target.setEnabled(true);
        target.setClickable(true);
        targets.add(target);
    }
    private void mustNotRepair() {
        try {service.tryHongguoFullscreen(0,true);fail("No permission to restart");}
        catch (PhoneSetupConfig.InputError expected) {assertNotNull(expected.getMessage());}
    }
    @Test public void nativeFirst() throws Exception {
        addButton();
        assertTrue(service.tryHongguoFullscreen(0,true));
        assertEquals(1,clicks);
    }
    @Test public void existingPlayerUnchanged() throws Exception {
        ReflectionHelpers.setField(service,"landWindow",73);
        addButton();
        assertTrue(service.tryHongguoFullscreen(0,true));
        assertEquals(0,clicks);
    }
    @Test public void noButtonIsDistinctFromOrdinaryRemote() throws Exception {
        assertFalse(service.tryHongguoFullscreen(0,true));
        try {service.openHongguoFullscreen(0);fail();}
        catch (PhoneSetupConfig.InputError e) {assertEquals("当前页面没有可用的全屏控件",e.getMessage());}
        assertEquals(0,clicks);
    }
    @Test public void otherDisplay(){addButton();display=1;mustNotRepair();assertEquals(0,clicks);}
    @Test public void otherPackage(){root.setPackageName("local.yueban.android");mustNotRepair();}
    @Test public void ambiguous(){addButton();addButton();mustNotRepair();assertEquals(0,clicks);}
    @Test public void rejectedClick(){addButton();accepted=false;mustNotRepair();assertEquals(1,clicks);}
    @Test public void ordinaryNativeClick() throws Exception {
        addButton();
        service.openHongguoFullscreen(0);
        assertEquals(1,clicks);
    }
}
