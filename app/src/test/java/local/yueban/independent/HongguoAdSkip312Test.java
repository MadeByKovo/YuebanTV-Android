package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.app.AlertDialog;
import android.view.accessibility.AccessibilityEvent;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.util.SparseArray;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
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
@Config(sdk=35,shadows={HongguoAdSkip312Test.Access.class,HongguoAdSkip312Test.Nodes.class,
        HongguoAdSkip312Test.Window.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class HongguoAdSkip312Test {
    static final List<AccessibilityNodeInfo> all=new ArrayList<>(), parents=new ArrayList<>();
    static final List<String> clicks=new ArrayList<>();
    static final List<GestureDescription> gestures=new ArrayList<>();
    static AccessibilityNodeInfo root;
    static int display,reads;
    static boolean keyboard,coverActive;
    static AccessibilityServiceInfo info;
    static final int CONTENT=AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
    static final int BASE=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_VIEW_SCROLLED;
    PhoneRemoteAccessibility service;
    static final String PREFIX="com.phoenix.read:id/";

    @Implements(AccessibilityService.class)
    public static class Access extends org.robolectric.shadows.ShadowService {
        @Implementation public AccessibilityServiceInfo getServiceInfo(){return info;}
        @Implementation public void setServiceInfo(AccessibilityServiceInfo value){info=value;}
        @Implementation public SparseArray<List<AccessibilityWindowInfo>> getWindowsOnAllDisplays(){
            reads++;
            SparseArray<List<AccessibilityWindowInfo>> windows=new SparseArray<>();
            windows.put(display,List.of(ReflectionHelpers.callConstructor(AccessibilityWindowInfo.class)));
            return windows;
        }
        @Implementation public AccessibilityNodeInfo getRootInActiveWindow(){if(coverActive)throw new AssertionError("cover is active");return AccessibilityNodeInfo.obtain(root);}
        @Implementation public boolean dispatchGesture(GestureDescription gesture,
                AccessibilityService.GestureResultCallback callback, Handler handler){
            gestures.add(gesture);
            return true;
        }
    }
    @Implements(AccessibilityWindowInfo.class)
    public static class Window {
        @Implementation public int getId(){return 73;}
        @Implementation public boolean isInPictureInPictureMode(){return false;}
        @Implementation public int getType(){return keyboard?AccessibilityWindowInfo.TYPE_INPUT_METHOD:AccessibilityWindowInfo.TYPE_APPLICATION;}
        @Implementation public AccessibilityNodeInfo getRoot(){return AccessibilityNodeInfo.obtain(root);}
        @Implementation public int getDisplayId(){return display;}
        @Implementation public void recycle(){}
    }
    @Implements(AccessibilityNodeInfo.class)
    public static class Nodes extends org.robolectric.shadows.ShadowAccessibilityNodeInfo {
        @RealObject AccessibilityNodeInfo self;
        @Implementation public int getWindowId(){return 73;}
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
            assertEquals(AccessibilityNodeInfo.ACTION_CLICK,action);
            clicks.add(self.getViewIdResourceName());
            return true;
        }
    }
    private AccessibilityNodeInfo add(AccessibilityNodeInfo parent,String id,String text,boolean clickable,int x,int y,int w,int h){
        AccessibilityNodeInfo n=AccessibilityNodeInfo.obtain(new View(service));
        n.setPackageName("com.phoenix.read");
        n.setClassName("android.view.View");
        if(id!=null)n.setViewIdResourceName(PREFIX+id);
        n.setBoundsInScreen(new Rect(1354+x,y,1354+x+w,y+h));
        n.setVisibleToUser(true);n.setEnabled(true);n.setClickable(clickable);
        if(text!=null)n.setText(text);
        all.add(n);parents.add(parent);
        return n;
    }
    @Before public void init(){
        service=Robolectric.buildService(PhoneRemoteAccessibility.class).create().get();
        display=reads=0;
        keyboard=coverActive=false;
        info=new AccessibilityServiceInfo();
        info.eventTypes=BASE;
        PhoneRemoteAccessibility.connected=service;
        assertFalse(HongguoAdSkip.enabled(service));
        HongguoAdSkip.enable(service,true);
        root=add(null,"root",null,false,0,0,1134,2160);
    }
    @After public void close(){
        ((HongguoPhoneFocus)ReflectionHelpers.getField(service,"hongguo")).forget();
        HongguoAdSkip.enable(service,false);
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
    private void feed(String id,boolean recommended){
        add(root,"home","首页",true,32,1960,267,200);
        add(root,"theater","剧场",true,300,1960,267,200);
        add(root,"me","我的",true,835,1960,267,200);
        add(root,id,"关注",false,256,94,136,105).setSelected(!recommended);
        add(root,id,"推荐",false,472,94,136,105).setSelected(recommended);
        add(root,"l0",null,false,0,0,1134,1936);
    }
    private AccessibilityNodeInfo modern(String id){
        AccessibilityNodeInfo container=add(root,"bottom_relate_series_container",null,false,0,1760,1134,176);
        return add(container,id,null,true,0,1760,1134,176);
    }
    private void one(String id){assertEquals(List.of(PREFIX+id),clicks);assertTrue(gestures.isEmpty());}
    private void none(){assertTrue(clicks.isEmpty());assertTrue(gestures.isEmpty());}
    private void player(){ReflectionHelpers.setField(service,"playerWindow",73);}
    private void event(int type,String pkg,int id,int screen){
        AccessibilityEvent e=AccessibilityEvent.obtain(type);
        e.setPackageName(pkg);
        ReflectionHelpers.callInstanceMethod(e,"setWindowId",from(int.class,id));
        ReflectionHelpers.callInstanceMethod(e,"setDisplayId",from(int.class,screen));
        service.onAccessibilityEvent(e);
        e.recycle();
    }
    private void change(){event(CONTENT,HongguoPhoneFocus.PACKAGE,73,0);}
    private void waitMs(int ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,java.util.concurrent.TimeUnit.MILLISECONDS);}
    private void check(){change();waitMs(500);}
    private AccessibilityNodeInfo button(String text){return add(root,"random",text,true,902,52,182,94);}
    private AccessibilityNodeInfo mark(String text){return add(root,"mark",text,false,48,112,320,90);}
    private AccessibilityNodeInfo sponsored(){
        feed("other",true);
        AccessibilityNodeInfo p=add(root,"unused",null,false,0,0,1134,1936);
        p.setClassName("androidx.viewpager2.widget.ViewPager2");p.setScrollable(true);
        add(p,null,"广告",false,42,310,90,65);
        add(p,null,"立即下载",true,34,1620,1010,112);
        return p;
    }
    @Test public void toggleDuringPending(){
        assertEquals(BASE|CONTENT,info.eventTypes);
        button("跳过广告");change();waitMs(250);
        HongguoAdSkip.enable(service,false);
        assertEquals(BASE,info.eventTypes);check();none();
        HongguoAdSkip.enable(service,true);check();one("random");
    }
    @Test public void newWindow(){button("跳过广告");event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,HongguoPhoneFocus.PACKAGE,73,0);waitMs(500);one("random");}
    @Test public void genericSkipRequiresAd(){button("跳过");check();none();mark("广告");check();one("random");}
    @Test public void audioLabel(){button(null).setContentDescription("关 闭 广 告，按钮");check();one("random");}
    @Test public void countdownWithoutMoreEvents(){
        AccessibilityNodeInfo c=mark("5 秒后可跳过");button("跳过广告");check();none();
        c.setText("广告");waitMs(1400);one("random");
    }
    @Test public void disabledThenReady(){AccessibilityNodeInfo b=button("跳过广告");b.setEnabled(false);check();none();b.setEnabled(true);waitMs(1500);one("random");}
    @Test public void rewardMustFinish(){
        AccessibilityNodeInfo c=mark("看广告解锁下一集");button("关闭广告");check();none();
        c.setText("广告");waitMs(1400);none();
        c.setText("奖励已发放");waitMs(1400);one("random");
    }
    @Test public void skipThenClose(){AccessibilityNodeInfo b=button("跳过广告");check();one("random");b.setText("关闭广告");waitMs(1700);assertEquals(2,clicks.size());}
    @Test public void sponsoredSwipe(){sponsored();check();assertEquals(1,gestures.size());assertEquals(0,gestures.get(0).getDisplayId());assertTrue(clicks.isEmpty());}
    @Test public void confirmAfterAd(){
        AccessibilityNodeInfo b=button("跳过广告");check();one("random");clicks.clear();
        b.setVisibleToUser(false);feed("unknown",true);modern("current");assertTrue(press(KEYCODE_ENTER));one("current");
    }
    @Test public void switchInAppEditor(){
        HongguoAdSkip.enable(service,false);
        AppleTvStyle.choose(service,AppleTvStyle.CLASSIC);
        var controller=Robolectric.buildActivity(HomeActivity.class).create().start().visible();
        HomeActivity home=controller.get();
        try{
            ReflectionHelpers.callInstanceMethod(home,"go",from(String.class,"edit:other/.Test"));
            View decor=home.getWindow().getDecorView();
            String tag="row:红果广告自动跳过";
            assertNull(decor.findViewWithTag(tag));
            ReflectionHelpers.callInstanceMethod(home,"go",from(String.class,"edit:com.phoenix.read/.Test"));
            assertNotNull(decor.findViewWithTag("row:红果全屏适配"));
            View row=decor.findViewWithTag(tag);
            assertNotNull(row);assertTrue(row.isFocusable());
            row.performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            waitMs(100);
            assertFalse(HongguoAdSkip.enabled(home));
            row.performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            waitMs(100);assertTrue(HongguoAdSkip.enabled(home));assertEquals(BASE|CONTENT,info.eventTypes);
            decor.findViewWithTag(tag).performClick();
            assertFalse(HongguoAdSkip.enabled(home));assertEquals(BASE,info.eventTypes);
        }finally{controller.stop().destroy();}
    }
    @Test public void disconnectedServiceRemembersOptIn(){
        PhoneRemoteAccessibility.connected=null;
        HongguoAdSkip.enable(service,true);info.eventTypes=BASE;
        button("关闭广告");check();none();
        PhoneRemoteAccessibility.connected=service;
        service.ads.configure();assertEquals(BASE|CONTENT,info.eventTypes);check();one("random");
    }
    @Test public void anonymousControl(){add(root,null,"跳过广告",true,810,90,186,82);check();assertEquals(1,clicks.size());assertNull(clicks.get(0));}
    @Test public void labelAndDescription(){button("关闭广告").setContentDescription("关闭广告，按钮");check();one("random");}
    @Test public void popupClose(){mark("广告");button("关闭");check();one("random");}
    @Test public void noBareClose(){button("关闭");check();none();}
    @Test public void noBlindX(){mark("广告");button("×");check();none();}
    @Test public void guardedWrapper(){
        AccessibilityNodeInfo parent=button(null);
        add(parent,null,"跳过广告",false,913,62,136,59);check();one("random");
    }
    @Test public void neverPressDownloadWrapper(){
        AccessibilityNodeInfo parent=button("立即下载");
        add(parent,null,"跳过广告",false,913,62,136,59);check();none();
    }
    @Test public void neverPressFullPage(){add(root,"creative","跳过广告",true,0,0,1134,2160);check();none();}
    @Test public void noMixedLabels(){button("关闭广告").setContentDescription("立即下载");check();none();}
    @Test public void noAmbiguousButtons(){button("关闭广告");add(root,"second","跳过广告",true,20,60,190,100);check();none();}
    @Test public void onlySkipBesideDownload(){button("跳过广告");add(root,"download","立即下载",true,52,1635,962,140);check();one("random");}
    @Test public void noStaleButton(){
        AccessibilityNodeInfo b=button("跳过广告");change();waitMs(250);
        b.setText("立即安装");waitMs(1000);none();
    }
    @Test public void movingButtonNeedsNewConfirmation(){
        AccessibilityNodeInfo b=button("关闭广告");change();waitMs(250);
        b.setBoundsInScreen(new Rect(1450,72,1670,164));waitMs(180);none();waitMs(220);one("random");
    }
    @Test public void hidden(){button("关闭广告").setVisibleToUser(false);check();none();}
    @Test public void clipped(){button("跳过广告").setBoundsInScreen(new Rect(1300,75,1380,160));check();none();}
    @Test public void unrelatedCloseBesideCard(){
        AccessibilityNodeInfo card=add(root,null,null,false,0,800,1134,700);
        add(card,null,"广告",false,45,885,80,70);button("关闭");check();none();
    }
    @Test public void suppressDangerousPrompts(){
        button("关闭广告");AccessibilityNodeInfo prompt=mark("确认下载");
        for(String word:List.of("确认下载","确认安装","购买会员","支付","开通会员","是否允许通知权限","隐私政策")){
            prompt.setText(word);check();none();
        }
    }
    @Test public void noMembershipPitch(){button("开通会员跳过广告");check();none();}
    @Test public void noEpisodeIntro(){mark("广告");button("跳过片头");check();none();}
    @Test public void noInput(){button("关闭广告");mark("搜索").setEditable(true);check();none();}
    @Test public void otherWindow(){button("关闭广告");event(CONTENT,HongguoPhoneFocus.PACKAGE,74,0);waitMs(1000);none();}
    @Test public void otherAppAfterProbe(){button("关闭广告");change();waitMs(240);root.setPackageName("other");waitMs(600);none();}
    @Test public void foreignButton(){button("关闭广告").setPackageName("other");check();none();}
    @Test public void wrongDisplay(){button("关闭广告");display=1;check();none();}
    @Test public void coverEventIgnored(){button("关闭广告");event(CONTENT,HongguoPhoneFocus.PACKAGE,73,1);waitMs(1000);assertEquals(0,reads);none();}
    @Test public void unrelatedEventIgnored(){button("关闭广告");event(CONTENT,"other",73,0);waitMs(1000);assertEquals(0,reads);none();}
    @Test public void keyboardBlocksAction(){keyboard=true;button("关闭广告");check();none();}
    @Test public void onInterruptCancels(){button("跳过广告");change();waitMs(240);service.onInterrupt();waitMs(1000);none();}
    @Test public void manualRemoteWins(){button("跳过广告");change();waitMs(260);press(KEYCODE_BACK);waitMs(1000);none();}
    @Test public void debounceUnderLoad(){
        button("跳过广告");
        for(int i=0;i<120;i++){change();waitMs(20);}
        one("random");assertTrue(reads<12);
    }
    @Test public void pollingStops(){button("跳过广告").setEnabled(false);check();waitMs(65000);int before=reads;assertTrue(before>1 && before<70);waitMs(5000);assertEquals(before,reads);none();}
    @Test public void rewardNoEarlySkip(){button("跳过广告");mark("继续观看广告可获得奖励");check();waitMs(2400);none();}
    @Test public void rewardCompletedButCountdown(){button("关闭广告");mark("已获得奖励");mark("3s");check();none();}
    @Test public void feedOneSwipeOnly(){sponsored();for(int i=0;i<10;i++)check();assertEquals(1,gestures.size());assertTrue(clicks.isEmpty());}
    @Test public void noSwipeNormalEpisode(){sponsored();mark("第 3 集");check();none();}
    @Test public void noSwipeGrid(){sponsored().setClassName("androidx.recyclerview.widget.RecyclerView");check();none();}
    @Test public void noSwipePopup(){sponsored();mark("推广").setClassName("android.app.Dialog");check();none();}
    @Test public void noSwipeOffChannel(){sponsored();for(var n:all)n.setSelected(false);check();none();}
    @Test public void noSwipeSmallPanel(){sponsored().setBoundsInScreen(new Rect(1354,0,2488,660));check();none();}
    @Test public void noSwipeUnrelatedOffer(){
        feed("other",true);AccessibilityNodeInfo p=add(root,null,null,false,0,0,1134,1910);
        p.setClassName("androidx.viewpager.widget.ViewPager");p.setScrollable(true);
        add(p,null,"广告",false,50,310,90,60);button("立即下载");check();none();
    }
    @Test public void noSwipeDuringCountdown(){sponsored();mark("5秒后可跳过");check();none();}
    @Test public void preferSkipOverSwipe(){sponsored();button("跳过广告");check();one("random");}
    @Test public void noActionAfterEventWindowExit(){
        button("跳过广告");change();waitMs(230);
        event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,"other",81,0);waitMs(900);none();
    }
    @Test public void foldedCoverActiveStillUsesMainWindow(){coverActive=true;button("关闭广告");check();one("random");}
    @Test public void blankFrameDoesNotRearmSameAd(){
        AccessibilityNodeInfo b=button("跳过广告");check();one("random");b.setVisibleToUser(false);
        waitMs(930);b.setVisibleToUser(true);check();waitMs(2000);one("random");
    }
    @Test public void blankFrameDoesNotEndReward(){
        AccessibilityNodeInfo b=button("关闭广告"),hint=mark("看广告可解锁");check();none();
        b.setVisibleToUser(false);hint.setVisibleToUser(false);waitMs(800);
        b.setVisibleToUser(true);waitMs(2300);none();
    }
    @Test public void newAdAfterRegularEpisode(){
        AccessibilityNodeInfo b=button("关闭广告");check();one("random");
        b.setVisibleToUser(false);AccessibilityNodeInfo episode=mark("第 9 集");waitMs(3300);
        episode.setVisibleToUser(false);b.setVisibleToUser(true);check();assertEquals(2,clicks.size());
    }
    @Test public void separateTimerDigits(){
        AccessibilityNodeInfo counter=mark("5");button("跳过广告");check();none();
        counter.setVisibleToUser(false);waitMs(1500);one("random");
    }
    @Test public void finishedAdClose(){mark("广告播放完毕");button("关闭");check();one("random");}
    @Test public void swipeCancelledWhenContentChanges(){
        sponsored();change();waitMs(260);mark("选集");waitMs(500);none();
    }
    @Test public void differentGeometry(){
        root.setBoundsInScreen(new Rect(0,0,2560,1440));
        AccessibilityNodeInfo b=button("跳过广告");
        b.setBoundsInScreen(new Rect(40,1196,361,1350));check();one("random");
    }
    @Test public void disabledDoesNotReadWindows(){
        HongguoAdSkip.enable(service,false);button("跳过广告");
        for(int i=0;i<15;i++)check();
        assertEquals(0,reads);none();
    }
    @Test public void rewardEndingNeedsVisibleSuccess(){
        mark("看广告解锁");button("关闭广告");check();none();
        for(var n:all)if("看广告解锁".contentEquals(String.valueOf(n.getText())))n.setVisibleToUser(false);
        mark("已解锁").setBoundsInScreen(new Rect());waitMs(1600);none();
    }
    @Test public void multiCardAdNeverSwipes(){sponsored();mark("广告");check();none();}
    @Test public void windowMismatchDuringConfirmation(){
        button("关闭广告");change();waitMs(260);event(CONTENT,HongguoPhoneFocus.PACKAGE,86,0);waitMs(1000);none();
    }
}
