package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.util.SparseArray;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35},shadows={CoverFullscreenTest.Access.class,CoverFullscreenTest.Window.class,
        CoverFullscreenTest.Nodes.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverFullscreenTest {
    private static final Rect screen=new Rect(0,0,1080,1920);
    private static final List<AccessibilityNodeInfo> buttons=new ArrayList<>();
    private static AccessibilityNodeInfo root,container;
    private static int display,windowId;
    static int clicks;
    private static boolean accepted,live,refreshable;
    static Runnable duringSearch;
    private PhoneRemoteAccessibility service;

    @Implements(AccessibilityService.class)
    public static class Access extends org.robolectric.shadows.ShadowService {
        @Implementation public SparseArray<List<AccessibilityWindowInfo>> getWindowsOnAllDisplays(){
            SparseArray<List<AccessibilityWindowInfo>> all=new SparseArray<>();
            // Framework window pooling would retain this test's Shadow across
            // different Robolectric @Config classes sharing the same JVM.
            all.put(display,List.of(org.robolectric.util.ReflectionHelpers.callConstructor(AccessibilityWindowInfo.class)));
            return all;
        }
        @Implementation public AccessibilityNodeInfo getRootInActiveWindow(){
            throw new AssertionError("Global focus may be on the cover");
        }
    }

    @Implements(AccessibilityWindowInfo.class)
    public static class Window {
        @Implementation public void recycle(){} // never publish a test double into the shared pool
        @Implementation public int getDisplayId(){return display;}
        @Implementation public int getId(){return windowId;}
        @Implementation public int getType(){return AccessibilityWindowInfo.TYPE_APPLICATION;}
        @Implementation public boolean isFocused(){return true;}
        @Implementation public boolean isActive(){return true;}
        @Implementation public void getBoundsInScreen(Rect out){out.set(screen);}
        @Implementation public AccessibilityNodeInfo getRoot(){return AccessibilityNodeInfo.obtain(root);}
    }

    @Implements(AccessibilityNodeInfo.class)
    public static class Nodes extends org.robolectric.shadows.ShadowAccessibilityNodeInfo {
        @Implementation public int getWindowId(){return 73;}
        @Implementation public boolean refresh(){return refreshable;}
        @Implementation public AccessibilityNodeInfo getParent(){
            return container==null?null:AccessibilityNodeInfo.obtain(container);
        }
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText(String query){
            List<AccessibilityNodeInfo> results=new ArrayList<>();
            String needle=query.toLowerCase(Locale.ROOT);
            for(AccessibilityNodeInfo node:buttons){
                if(String.valueOf(node.getText()).toLowerCase(Locale.ROOT).contains(needle) ||
                        String.valueOf(node.getContentDescription()).toLowerCase(Locale.ROOT).contains(needle))
                    results.add(AccessibilityNodeInfo.obtain(node));
            }
            duringSearch.run();
            return results;
        }
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String id){
            return List.of();
        }
        @Implementation public boolean performAction(int action){
            assertEquals(AccessibilityNodeInfo.ACTION_CLICK,action);
            clicks++;
            return accepted;
        }
    }

    @Before public void setUp(){
        service=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        PhoneRemoteAccessibility.connected=service;
        root=AccessibilityNodeInfo.obtain(new View(service));
        root.setPackageName("org.example.video");
        root.setBoundsInScreen(screen);
        root.setVisibleToUser(true);
        root.setEnabled(true);
        display=0;
        windowId=73;
        clicks=0;
        accepted=live=refreshable=true;
        duringSearch=()->{};
    }
    @After public void close(){
        buttons.clear();
        root=container=null;
        duringSearch=null;
        service.watch.stop();
        PhoneRemoteAccessibility.connected=null;
    }
    AccessibilityNodeInfo button(String text){
        AccessibilityNodeInfo node=AccessibilityNodeInfo.obtain(new View(service));
        node.setPackageName(root.getPackageName());
        node.setClassName("android.widget.Button");
        node.setText(text);
        int y=990+buttons.size()*120;
        node.setBoundsInScreen(new Rect(420,y,660,y+88));
        node.setVisibleToUser(true);
        node.setEnabled(true);
        node.setClickable(true);
        buttons.add(node);
        return node;
    }
    private void clicked(int requested){
        assertEquals("已点击全屏",CoverFullscreen.click(service,1,requested,()->live));
        assertEquals(1,clicks);
    }
    private void blocked(int requested){
        String message=CoverFullscreen.click(service,1,requested,()->live);
        assertTrue(message!=null && !message.isEmpty() && !message.startsWith("已点击"));
        assertEquals(0,clicks);
    }

    @Test public void fullscreenBoundToMirroredPlayerWindow(){
        root.setPackageName(HongguoPhoneFocus.PACKAGE);
        root.setBoundsInScreen(new Rect(0,0,1920,1080));
        button("全屏观看").setBoundsInScreen(new Rect(1655,977,1709,1019));
        blocked(1); // controller display
        blocked(138); // another output
        windowId=74;
        blocked(0); // the label is from the previous window
        windowId=73;
        clicked(0);
    }
    @Test public void fullscreenNeverClicksCenteredPlayPause(){
        root.setPackageName(HongguoPhoneFocus.PACKAGE);
        for(Rect frame:List.of(new Rect(0,0,1920,1080),new Rect(0,0,1280,720))){
            root.setBoundsInScreen(frame);
            int x=frame.centerX(),y=frame.centerY();
            for(String name:List.of("播放","暂停","播放 / 暂停","退出全屏")){
                buttons.clear();
                AccessibilityNodeInfo center=button(null);
                center.setClassName("android.widget.ImageView");
                center.setContentDescription(name);
                center.setBoundsInScreen(new Rect(x-40,y-40,x+40,y+40));
                blocked(0);
            }
        }
    }
    @Test public void hongguoNativeAction(){
        root.setPackageName("com.phoenix.read");
        button("全屏观看");
        clicked(0);
    }
    @Test public void douyinIconDescription(){
        root.setPackageName("com.ss.android.ugc.aweme");
        button(null).setContentDescription("全屏播放");
        clicked(0);
    }
    @Test public void independentVideoDisplay(){
        display=16;
        button("全屏");
        clicked(16);
    }
    @Test public void englishPlayer(){button("Full screen");clicked(0);}
    @Test public void staleButtonNeverClicks(){
        button("全屏");
        refreshable=false;
        blocked(0);
    }
    @Test public void unrelatedVideoOptionsDoNotMatch(){
        button("全屏播放设置");
        button("全屏广告");
        button("全屏").setCheckable(true);
        button("全屏").setPackageName("other.example");
        blocked(0);
    }
    @Test public void horizontalVideoLabel(){
        button(null).setContentDescription("横屏观看，按钮");
        clicked(0);
    }
    @Test public void labelInsideAnIconButton(){
        button("全屏观看").setClickable(false);
        container=button(null);
        container.setBoundsInScreen(new Rect(404,970,676,1100));
        clicked(0);
    }
    @Test public void doNotClickWholeVideoBehindALabel(){
        button("全屏").setClickable(false);
        container=button(null);
        container.setBoundsInScreen(screen);
        blocked(0);
    }
    @Test public void neverUseCoverOrAnotherDisplay(){
        display=1;
        button("全屏");
        blocked(1);
        blocked(0);
        display=16;
        blocked(0);
    }
    @Test public void multipleControlsAreAmbiguous(){
        button("全屏观看");
        button("全屏播放");
        blocked(0);
    }
    @Test public void hiddenDisabledAndOffscreenAreNotActions(){
        button("全屏").setVisibleToUser(false);
        button("全屏").setEnabled(false);
        button("全屏").setBoundsInScreen(new Rect(30,2200,220,2300));
        blocked(0);
    }
    @Test public void noButtonOrExitOnlyNeverToggles(){
        blocked(0);
        button("退出全屏");
        button("Exit full screen");
        button("全屏播放设置");
        blocked(0);
    }
    @Test public void failureDoesNotRetryOrReportSuccess(){
        accepted=false;
        button("全屏");
        String message=CoverFullscreen.click(service,1,0,()->live);
        assertTrue(message!=null && !message.isEmpty() && !message.startsWith("已点击"));
        assertEquals(1,clicks);
    }
    @Test public void cancelWhileFindingTheControl(){
        button("全屏");
        duringSearch=()->live=false;
        blocked(0);
    }
    @Test public void displayChangesBeforeClick(){
        button("全屏");
        duringSearch=()->display=16;
        blocked(0);
    }
    @Test public void otherWindowReplacesThePlayer(){
        button("全屏");
        duringSearch=()->windowId=74;
        blocked(0);
    }
    @Test public void rejectSystemAndOwnWindows(){
        for(String pkg:List.of("com.android.systemui","com.android.settings","local.yueban.android",CoverExtension.PKG)){
            buttons.clear();
            root.setPackageName(pkg);
            button("全屏");
            blocked(0);
        }
    }
}
