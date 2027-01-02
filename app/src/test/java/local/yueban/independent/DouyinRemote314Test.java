package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Rect;
import android.os.Handler;
import android.view.KeyEvent;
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
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static android.view.KeyEvent.*;
import static org.junit.Assert.*;

/** Screen coordinates include the offset of the phone window on a mirrored TV. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows={DouyinRemote314Test.Access.class,DouyinRemote314Test.Nodes.class,
        DouyinRemote314Test.Window.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class DouyinRemote314Test {
    static final List<AccessibilityNodeInfo> all=new ArrayList<>(), parents=new ArrayList<>();
    static final List<String> clicks=new ArrayList<>();
    static final List<GestureDescription> gestures=new ArrayList<>();
    static AccessibilityNodeInfo root;
    static int display;
    PhoneRemoteAccessibility service;
    static final String PREFIX="com.ss.android.ugc.aweme.mobile:id/";

    @Implements(AccessibilityService.class)
    public static class Access extends org.robolectric.shadows.ShadowService {
        @Implementation public android.util.SparseArray<List<AccessibilityWindowInfo>> getWindowsOnAllDisplays(){
            android.util.SparseArray<List<AccessibilityWindowInfo>> out=new android.util.SparseArray<>();
            out.put(0,List.of(ReflectionHelpers.callConstructor(AccessibilityWindowInfo.class)));
            return out;
        }
        @Implementation public AccessibilityNodeInfo getRootInActiveWindow(){return AccessibilityNodeInfo.obtain(root);}
        @Implementation public boolean dispatchGesture(GestureDescription gesture,
                AccessibilityService.GestureResultCallback callback, Handler handler){
            gestures.add(gesture);
            return true;
        }
    }
    @Implements(AccessibilityWindowInfo.class)
    public static class Window {
        @Implementation public int getDisplayId(){return display;}
        @Implementation public int getId(){return 73;}
        @Implementation public int getType(){return AccessibilityWindowInfo.TYPE_APPLICATION;}
        @Implementation public AccessibilityNodeInfo getRoot(){return AccessibilityNodeInfo.obtain(root);}
        @Implementation public boolean isInPictureInPictureMode(){return false;}
        @Implementation public void recycle(){}
    }
    @Implements(AccessibilityNodeInfo.class)
    public static class Nodes extends org.robolectric.shadows.ShadowAccessibilityNodeInfo {
        @RealObject AccessibilityNodeInfo self;
        @Implementation public int getWindowId(){return self.equals(otherWindow) ? 91 : 73;}
        @Implementation public AccessibilityNodeInfo findFocus(int focus){
            return input==null?null:AccessibilityNodeInfo.obtain(input);
        }
        @Implementation public AccessibilityWindowInfo getWindow(){return ReflectionHelpers.callConstructor(AccessibilityWindowInfo.class);}
        @Implementation public AccessibilityNodeInfo getParent(){
            AccessibilityNodeInfo p=parents.get(all.indexOf(self));
            return p==null?null:AccessibilityNodeInfo.obtain(p);
        }
        @Implementation public int getChildCount(){return java.util.Collections.frequency(parents,self);}
        @Implementation public AccessibilityNodeInfo getChild(int idx){
            for(int i=0;i<parents.size();i++) if(self.equals(parents.get(i)) && idx--==0)
                return AccessibilityNodeInfo.obtain(all.get(i));
            return null;
        }
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText(String text){
            List<AccessibilityNodeInfo> result=new ArrayList<>();
            for(AccessibilityNodeInfo n:all) if(String.valueOf(n.getText()).contains(text)
                    || String.valueOf(n.getContentDescription()).contains(text)) result.add(AccessibilityNodeInfo.obtain(n));
            return result;
        }
        @Implementation public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String id){
            List<AccessibilityNodeInfo> result=new ArrayList<>();
            for(AccessibilityNodeInfo n:all) if(id.equals(n.getViewIdResourceName()))result.add(AccessibilityNodeInfo.obtain(n));
            return result;
        }
        @Implementation public boolean performAction(int action){
            actions.add(action);
            clicks.add(self.getViewIdResourceName());
            return accepted;
        }
    }
    private AccessibilityNodeInfo add(AccessibilityNodeInfo parent,String id,String text,boolean clickable,int x,int y,int w,int h){
        AccessibilityNodeInfo n=AccessibilityNodeInfo.obtain(new View(service));
        n.setPackageName("com.ss.android.ugc.aweme.mobile");
        n.setClassName("android.view.View");
        if(id!=null)n.setViewIdResourceName(PREFIX+id);
        n.setBoundsInScreen(new Rect(566+x,y,566+x+w,y+h));
        n.setVisibleToUser(true);n.setEnabled(true);n.setClickable(clickable);
        if(text!=null)n.setText(text);
        all.add(n);parents.add(parent);
        return n;
    }
    @Before public void init(){
        service=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        display=0;accepted=true;otherWindow=input=null;actions.clear();
        root=add(null,"root",null,false,0,0,789,1280);
    }
    @After public void close(){
        ((HongguoPhoneFocus)ReflectionHelpers.getField(service,"hongguo")).forget();
        ((DouyinPhoneRemote)ReflectionHelpers.getField(service,"douyin")).clear();
        service.watch.stop();
        PhoneRemoteAccessibility.connected=null;
        root=null;all.clear();parents.clear();clicks.clear();gestures.clear();
    }
    private boolean press(int code){
        boolean down=service.onKeyEvent(new KeyEvent(123,123,ACTION_DOWN,code,0));
        boolean up=service.onKeyEvent(new KeyEvent(123,160,ACTION_UP,code,0));
        assertEquals(down,up);
        return down;
    }
    static AccessibilityNodeInfo otherWindow,input;
    static boolean accepted;
    static final List<Integer> actions=new ArrayList<>();
    AccessibilityNodeInfo like,comment,video,pager;
    private AccessibilityNodeInfo node(String id,String desc,boolean click,int x,int y,int w,int h){
        AccessibilityNodeInfo n=add(root,id,null,click,x,y,w,h);
        n.setContentDescription(desc);
        return n;
    }
    // 731N display 0. Relative x coordinates, origin 566. Source IDs from 32.2.6.
    private void video(){
        node("viewpager",null,false,0,0,789,1280).setScrollable(true);
        pager=node("viewpager","视频",false,0,0,789,1280);
        pager.setScrollable(true);
        like=node("egu","未点赞，喜欢1，按钮",true,669,496,120,141);
        comment=node("cws","评论2，按钮",true,669,637,120,134);
        node("ct7","评论，按钮",false,693,653,72,72);
        video=node("mgg","暂停视频，按钮",true,0,0,789,1280);
    }
    private void comments(){
        video();
        node("r2z",null,false,0,625,789,655).setClassName("androidx.recyclerview.widget.RecyclerView");
        node("back_btn","关闭",true,701,476,80,80);
        node("mgg",null,true,0,625,789,171);
    }
    private void installDouyin(String version){
        android.content.pm.PackageInfo info=new android.content.pm.PackageInfo();
        info.packageName=DouyinPhoneRemote.MOBILE;
        info.versionName=version;info.versionCode=320206;
        org.robolectric.Shadows.shadowOf(service.getPackageManager()).installPackage(info);
    }
    private void speed(int width,String version){
        installDouyin(version);
        node("mgr",null,false,0,602,789,678);
        node("dzv",null,false,32,730,width,104);
        add(root,"wuh","倍速",false,128,758,60,48);
    }
    private float[] stroke(int millis){
        assertEquals(1,gestures.size());
        GestureDescription.StrokeDescription s=gestures.get(0).getStroke(0);
        assertEquals(millis,s.getDuration());
        float[] path=s.getPath().approximate(.5f);
        assertTrue(path[1]>800 && path[1]<1295);
        return path;
    }
    private void none(){assertTrue(gestures.isEmpty());assertTrue(actions.isEmpty());}
    @Test public void nextOnCenteredPortraitWindow(){
        video();assertTrue(press(KEYCODE_DPAD_DOWN));float[] p=stroke(180);
        assertEquals(905,p[1],2);assertEquals(896,p[2],1);assertEquals(358,p[p.length-1],1);
    }
    @Test public void previousSwipesDown(){
        video();assertTrue(press(KEYCODE_DPAD_UP));float[] p=stroke(180);
        assertTrue(p[2]<p[p.length-1]);
    }
    @Test public void confirmOnlyOnce(){
        video();assertTrue(press(KEYCODE_ENTER));assertTrue(press(KEYCODE_DPAD_CENTER));
        assertTrue(press(KEYCODE_MEDIA_PLAY_PAUSE));assertEquals(550,stroke(40)[2],2);
    }
    @Test public void playDescription(){
        video();video.setContentDescription("播放视频，按钮");assertTrue(press(KEYCODE_MEDIA_PLAY_PAUSE));stroke(40);
    }
    @Test public void rightOpensOnlyComment(){
        video();assertTrue(press(KEYCODE_DPAD_RIGHT));assertEquals(List.of(PREFIX+"cws"),clicks);
        assertEquals(List.of(AccessibilityNodeInfo.ACTION_CLICK),actions);assertTrue(gestures.isEmpty());
    }
    @Test public void nativeClickRejectedUsesCommentBounds(){
        video();accepted=false;assertTrue(press(KEYCODE_DPAD_RIGHT));assertEquals(1,gestures.size());
        float[] p=gestures.get(0).getStroke(0).getPath().approximate(.5f);
        assertEquals(1295,p[1],1);assertEquals(704,p[2],1);
    }
    @Test public void leftLongPress(){video();assertTrue(press(KEYCODE_DPAD_LEFT));stroke(650);}
    @Test public void menuOnlyExplicitEpisodeButton(){
        video();assertFalse(press(KEYCODE_MENU));none();
        add(root,"episodes","选集",true,120,870,120,60);
        assertTrue(press(KEYCODE_MENU));assertEquals(List.of(PREFIX+"episodes"),clicks);
    }
    @Test public void commentListTakesPriority(){
        comments();assertTrue(press(KEYCODE_DPAD_UP));assertTrue(press(KEYCODE_DPAD_DOWN));
        assertEquals(List.of(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,AccessibilityNodeInfo.ACTION_SCROLL_FORWARD),actions);
        assertEquals(List.of(PREFIX+"r2z",PREFIX+"r2z"),clicks);assertTrue(gestures.isEmpty());
    }
    @Test public void listEndNeverChangesVideo(){
        comments();accepted=false;assertTrue(press(KEYCODE_DPAD_DOWN));assertEquals(1,actions.size());assertTrue(gestures.isEmpty());
    }
    @Test public void commentsNoVoting(){comments();assertTrue(press(KEYCODE_DPAD_CENTER));assertTrue(press(KEYCODE_DPAD_RIGHT));none();}
    @Test public void nativeBack(){comments();assertFalse(press(KEYCODE_BACK));none();}
    @Test public void cannotUseHalfOpenCommentPanel(){video();node("r2z",null,false,0,620,789,650);assertFalse(press(KEYCODE_DPAD_UP));none();}
    @Test public void modalConsent(){video();node("w68",null,true,20,100,600,200);assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void liveGuard(){video();node("live","进入直播间",true,34,240,350,120);assertFalse(press(KEYCODE_DPAD_DOWN));none();}
    @Test public void otherPackage(){video();root.setPackageName("example.other");assertFalse(press(KEYCODE_DPAD_LEFT));none();}
    @Test public void otherDisplay(){video();display=17;assertFalse(press(KEYCODE_DPAD_UP));none();}
    @Test public void foreignWindow(){video();otherWindow=comment;assertFalse(press(KEYCODE_DPAD_DOWN));none();}
    @Test public void hiddenComment(){video();comment.setVisibleToUser(false);assertFalse(press(KEYCODE_DPAD_RIGHT));none();}
    @Test public void loginGuard(){video();node("popup","手机号登录",true,70,600,460,110);assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void purchaseGuard(){video();node("cart","立即购买",true,70,600,460,110);assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void paymentGuard(){video();node("cart","确认支付",true,70,600,460,110);assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void regularPackageRenamedRail(){
        video();
        for(AccessibilityNodeInfo n:all){
            n.setPackageName("com.ss.android.ugc.aweme");
            if(n.getViewIdResourceName()!=null)n.setViewIdResourceName(n.getViewIdResourceName()
                    .replace(".mobile:id/",":id/").replace("mgg","video_zone").replace("cws","talk").replace("egu","like"));
        }
        assertTrue(press(KEYCODE_DPAD_DOWN));stroke(180);
    }
    @Test public void graphicPost(){video();pager.setContentDescription("图文");assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void editing(){video();input=node("input",null,false,12,240,730,60);input.setEditable(true);assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void twoRails(){video();node("cws","评论4，按钮",true,669,820,120,130);assertFalse(press(KEYCODE_DPAD_DOWN));none();}
    @Test public void offscreenPager(){video();pager.setBoundsInScreen(new Rect(566,1240,1355,2520));assertFalse(press(KEYCODE_DPAD_UP));none();}
    @Test public void holdDoesNotRepeat(){
        video();assertTrue(service.onKeyEvent(new KeyEvent(100,100,ACTION_DOWN,KEYCODE_DPAD_DOWN,0)));
        assertTrue(service.onKeyEvent(new KeyEvent(100,1100,ACTION_DOWN,KEYCODE_DPAD_DOWN,1)));
        assertTrue(service.onKeyEvent(new KeyEvent(100,1150,ACTION_UP,KEYCODE_DPAD_DOWN,0)));stroke(180);
    }
    @Test public void handset(){video();assertTrue(service.key(0,KEYCODE_DPAD_UP));stroke(180);}
    @Test public void coverUsesMirroredDisplay(){
        video();PhoneRemoteAccessibility.connected=service;
        assertEquals(73,service.coverDouyinWindow(DouyinPhoneRemote.MOBILE));
        assertTrue(service.coverDouyinKey(DouyinPhoneRemote.MOBILE,73,KEYCODE_DPAD_DOWN));stroke(180);
    }
    @Test public void rejectStaleCover(){
        video();PhoneRemoteAccessibility.connected=service;
        assertFalse(service.coverDouyinKey(DouyinPhoneRemote.MOBILE,72,KEYCODE_DPAD_DOWN));
        assertFalse(service.coverDouyinKey("com.ss.android.ugc.aweme",73,KEYCODE_DPAD_DOWN));
        PhoneRemoteAccessibility.connected=null;
        assertFalse(service.coverDouyinKey(DouyinPhoneRemote.MOBILE,73,KEYCODE_DPAD_DOWN));none();
    }
    @Test public void speedNeedsExplicitConfirmation(){
        speed(725,"32.2.6");assertTrue(press(KEYCODE_DPAD_CENTER));none();
        assertTrue(press(KEYCODE_DPAD_RIGHT));none();assertTrue(press(KEYCODE_DPAD_CENTER));
        float[] p=stroke(40);assertEquals(1001,p[1],2);assertEquals(782,p[2],1);
    }
    @Test public void unknownSpeedGeometry(){speed(669,"32.2.6");assertFalse(press(KEYCODE_DPAD_RIGHT));none();}
    @Test public void unknownSpeedVersion(){speed(725,"33.0.0");assertFalse(press(KEYCODE_DPAD_RIGHT));none();}
    @Test public void speedBackClears(){speed(725,"32.2.6");press(KEYCODE_DPAD_UP);press(KEYCODE_BACK);press(KEYCODE_ENTER);none();}

    @Test public void replay731Pause(){
        node("viewpager",null,false,0,0,789,1280).setScrollable(true);
        node("viewpager",null,false,0,0,789,1280);
        node("viewpager","视频",false,0,0,789,1280).setScrollable(true);
        node("egu","未点赞，喜欢1，按钮",true,669,509,120,134);
        node("cws","评论1，按钮",true,669,643,120,134);
        node("comment_container",null,true,669,643,120,104);
        node("ct7","评论，按钮",false,693,659,72,72);
        node("mgg","播放视频，按钮",true,0,0,789,1280);
        press(KEYCODE_DPAD_DOWN);stroke(180);
    }

    @Test public void replay731Pause2(){
        node("viewpager",null,false,0,0,789,1280).setScrollable(true);
        node("viewpager",null,false,0,0,789,1280);
        node("viewpager","视频",false,0,0,789,1280).setScrollable(true);
        node("egu","未点赞，喜欢1，按钮",true,669,496,120,141);
        node("cws","评论1，按钮",true,669,637,120,134);
        node("comment_container",null,true,669,637,120,104);
        node("ct7","评论，按钮",false,693,653,72,72);
        node("mgg","暂停视频，按钮",true,0,0,789,1280);
        press(KEYCODE_ENTER);stroke(40);
    }

    @Test public void replay731Cm(){
        node("viewpager",null,false,0,0,789,1280).setScrollable(true);
        node("viewpager",null,false,0,0,789,1280);
        node("viewpager","视频",false,0,0,789,1280).setScrollable(true);
        node("mgg","播放视频，按钮",true,0,0,789,1280);
        node("r2z",null,false,0,625,789,655).setClassName("androidx.recyclerview.widget.RecyclerView");
        node("mgg",null,true,0,625,789,171);
        node("mgg",null,true,0,853,789,177);
        node("mgg",null,true,0,1087,789,177);
        node("back_btn","关闭",true,701,476,80,80);
        press(KEYCODE_DPAD_DOWN);assertEquals(List.of(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD),actions);assertTrue(gestures.isEmpty());
    }

    @Test public void replay731Rate(){
        installDouyin("32.2.6");
        node("mgr",null,false,0,602,789,678).setScrollable(true);
        add(root,"wuh",null,false,128,654,120,48);
        node("dzv",null,false,32,730,725,104);
        add(root,"wuh","倍速",false,128,758,60,48);
        add(root,"wuh",null,false,128,862,60,48);
        add(root,"wuh",null,false,128,966,120,48);
        add(root,"wuh",null,false,128,1070,210,48);
        add(root,"wuh",null,false,128,1174,120,48);
        add(root,"wuh",null,false,128,1278,120,2);
        press(KEYCODE_DPAD_CENTER);none();press(KEYCODE_ENTER);assertEquals(918,stroke(40)[1],1);
    }
}
