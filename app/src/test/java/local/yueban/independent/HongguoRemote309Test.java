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
@Config(sdk=35,shadows={HongguoRemote309Test.Access.class,HongguoRemote309Test.Nodes.class,
        HongguoRemote309Test.Window.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class HongguoRemote309Test {
    static final List<AccessibilityNodeInfo> all=new ArrayList<>(), parents=new ArrayList<>();
    static final List<String> clicks=new ArrayList<>();
    static final List<GestureDescription> gestures=new ArrayList<>();
    static AccessibilityNodeInfo root;
    static int display;
    PhoneRemoteAccessibility service;
    static final String PREFIX="com.phoenix.read:id/";

    @Implements(AccessibilityService.class)
    public static class Access extends org.robolectric.shadows.ShadowService {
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
        display=0;
        root=add(null,"root",null,false,0,0,1134,2160);
    }
    @After public void close(){
        ((HongguoPhoneFocus)ReflectionHelpers.getField(service,"hongguo")).forget();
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
    @Test public void oldRecommendation(){feed("cx",true);add(root,"ard",null,true,0,1760,1134,176);assertTrue(press(KEYCODE_DPAD_CENTER));one("ard");}
    @Test public void newRecommendation(){feed("cw",true);modern("as5");assertTrue(press(KEYCODE_ENTER));one("as5");}
    @Test public void renamedChildAndTags(){feed("changed",true);modern("future");add(root,"tag","赞",true,0,1440,765,88);press(KEYCODE_NUMPAD_ENTER);one("future");}
    @Test public void semanticChildWithoutId(){
        feed("cw",true);
        AccessibilityNodeInfo bar=add(root,"entry",null,true,0,1760,1134,176);
        add(bar,null,"观看完整短剧",false,160,1807,830,82);
        press(KEYCODE_DPAD_CENTER);one("entry");
    }
    @Test public void noGuessFromGeometry(){feed("cw",true);add(root,"ad","立即下载",true,0,1760,1134,176);press(KEYCODE_ENTER);none();}
    @Test public void hiddenAndDisabled(){feed("cw",true);modern("off").setVisibleToUser(false);modern("disabled").setEnabled(false);press(KEYCODE_ENTER);none();}
    @Test public void ambiguousMixedEntries(){feed("cx",true);modern("unknown");add(root,"ard",null,true,0,1580,1134,165);press(KEYCODE_ENTER);none();}
    @Test public void clipped(){feed("cw",true);modern("cut").setBoundsInScreen(new Rect(1200,1760,2380,1936));press(KEYCODE_ENTER);none();}
    @Test public void notRecommended(){feed("cw",false);modern("wrong");press(KEYCODE_ENTER);none();}
    @Test public void otherDisplay(){feed("cw",true);modern("wrong");display=1;assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void otherApp(){feed("cw",true);modern("wrong");root.setPackageName("other");assertFalse(press(KEYCODE_ENTER));none();}
    @Test public void channelSelectionTakesPriority(){feed("cw",true);modern("new");press(KEYCODE_DPAD_LEFT);press(KEYCODE_ENTER);none();}
    @Test public void backClearsNavigationThenPassesThrough(){
        feed("cw",true);modern("new");press(KEYCODE_DPAD_LEFT);assertTrue(press(KEYCODE_BACK));assertFalse(press(KEYCODE_BACK));none();
    }
    @Test public void upDownSwipe(){feed("cw",true);assertTrue(press(KEYCODE_DPAD_DOWN));assertTrue(press(KEYCODE_DPAD_UP));
        assertEquals(2,gestures.size());assertTrue(clicks.isEmpty());for(GestureDescription g:gestures)assertEquals(0,g.getDisplayId());}
    @Test public void playPause(){player();add(root,"play","暂停",true,430,950,200,200);assertTrue(press(KEYCODE_ENTER));one("play");}
    @Test public void resume(){player();add(root,"play","继续播放",true,430,950,200,200);assertTrue(press(KEYCODE_MEDIA_PLAY_PAUSE));one("play");}
    @Test public void speedLabel(){player();add(root,"speed","倍速",true,754,160,221,96);press(KEYCODE_DPAD_LEFT);one("speed");}
    @Test public void speedValue(){player();add(root,"newSpeed","1.5x",true,754,160,221,96);press(KEYCODE_DPAD_LEFT);one("newSpeed");}
    @Test public void episodeLabel(){player();add(root,"episodes","选集",true,64,1968,911,160);press(KEYCODE_DPAD_RIGHT);one("episodes");}
    @Test public void menuOpensList(){player();add(root,"episodes","选集",true,64,1968,911,160);press(KEYCODE_MENU);one("episodes");}
    @Test public void normalBack(){player();assertFalse(press(KEYCODE_BACK));none();}
    @Test public void oldGrid(){player();add(root,"jqi","3",true,10,1200,128,128);assertTrue(PhoneRemoteAccessibility.episodeGridVisible(root));}
    @Test public void renamedGrid(){player();add(root,"header","选集",false,32,100,200,100);
        for(int i=0;i<4;i++)add(root,"cell",""+(i+1),true,10+145*i,400,128,128);
        assertTrue(PhoneRemoteAccessibility.episodeGridVisible(root));press(KEYCODE_DPAD_DOWN);none();}
    @Test public void likesAreNotEpisodes(){player();add(root,"button","选集",true,32,1900,800,128);
        for(int i=0;i<4;i++)add(root,"count",""+(i+1),true,902,400+i*200,120,128);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));}
    @Test public void nativeFullscreen() throws Exception {player();add(root,"wide","全屏观看",true,435,1389,344,118);service.openHongguoFullscreen(0);one("wide");}
    @Test public void newChannelNames(){
        feed("arbitrary",true);
        for(AccessibilityNodeInfo n:all)if("关注".contentEquals(String.valueOf(n.getText())))n.setText("新频道");
        modern("entry");press(KEYCODE_ENTER);one("entry");
    }
    @Test public void flattenedTree(){
        feed("cw",true);
        AccessibilityNodeInfo bar=add(root,"new",null,true,0,1760,1134,176);
        bar.setContentDescription("剧名 · 共 53 集");
        press(KEYCODE_ENTER);one("new");
    }
    @Test public void unrelatedComment(){
        feed("cw",true);
        add(root,"comment","第3集很好看",true,64,1518,820,96);
        press(KEYCODE_ENTER);none();
    }
    @Test public void staleHiddenNeighbor(){
        feed("cw",true);modern("offscreen").setBoundsInScreen(new Rect(1354,-176,2488,0));
        modern("visible");press(KEYCODE_ENTER);one("visible");
    }
    @Test public void repeatDoesNotReopen(){
        feed("cw",true);modern("active");
        assertTrue(service.onKeyEvent(new KeyEvent(1,1,ACTION_DOWN,KEYCODE_ENTER,0)));
        assertTrue(service.onKeyEvent(new KeyEvent(1,50,ACTION_DOWN,KEYCODE_ENTER,1)));
        assertTrue(service.onKeyEvent(new KeyEvent(1,150,ACTION_UP,KEYCODE_ENTER,0)));
        one("active");
    }
    @Test public void upperToolbarSpeedChild(){
        player();AccessibilityNodeInfo button=add(root,"toolbar",null,true,754,160,221,96);
        add(button,"text","1.25×",false,760,170,185,76);press(KEYCODE_DPAD_LEFT);one("toolbar");
    }
    @Test public void pickSpeedDoesNotChangeEpisode(){
        player();add(root,"first","1.25x",true,400,400,128,96);
        add(root,"next","1.5x",true,400,620,128,96);
        press(KEYCODE_DPAD_DOWN);none();
    }
    @Test public void navigateNewEpisodeGrid(){
        player();add(root,"header","选集",false,32,100,200,100);
        for(int i=0;i<4;i++)add(root,"cell",""+(i+1),true,10+145*i,400,128,128);
        press(KEYCODE_DPAD_CENTER);none();
        press(KEYCODE_DPAD_RIGHT);none();
        press(KEYCODE_DPAD_CENTER);assertEquals(1,gestures.size());
        assertEquals(40,gestures.get(0).getStroke(0).getDuration());
    }
    @Test public void gridWithoutTitleNotAssumed(){
        player();for(int i=0;i<4;i++)add(root,"count",""+(i+1),true,10+145*i,400,128,128);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));
    }
    @Test public void legacySpeed(){player();add(root,"kvn",null,true,754,160,221,96);press(KEYCODE_DPAD_LEFT);one("kvn");}
    @Test public void hardwareVolumeNotConsumed(){player();assertFalse(press(KEYCODE_VOLUME_UP));assertFalse(press(KEYCODE_VOLUME_DOWN));none();}

    // Switching channels and opening the active episode are separate OK presses.
    private AccessibilityNodeInfo channel(String title, boolean active){
        feed("cw", !active);
        AccessibilityNodeInfo tab=all.get(4);
        tab.setText(title);
        tab.setClickable(true);
        all.get(5).setClickable(true);
        return tab;
    }
    @Test public void comicConfirm(){
        channel("漫剧",true);modern("comic");press(KEYCODE_DPAD_CENTER);one("comic");
    }
    @Test public void newVideoChannel(){
        channel("新频道",true);modern("renamed");press(KEYCODE_ENTER);one("renamed");
    }
    @Test public void oldComicLayout(){
        channel("漫剧",true);add(root,"ard",null,true,0,1760,1134,176);
        press(KEYCODE_NUMPAD_ENTER);one("ard");
    }
    @Test public void switchThenOpen(){
        AccessibilityNodeInfo tab=channel("漫剧",false), recommended=all.get(5);
        AccessibilityNodeInfo old=modern("old");
        press(KEYCODE_DPAD_LEFT);press(KEYCODE_ENTER);one("cw");
        clicks.clear();old.setVisibleToUser(false);
        recommended.setSelected(false);tab.setSelected(true);modern("comic");
        press(KEYCODE_ENTER);one("comic");
    }
    @Test public void switchWhileWaitingDoesNotOpenOld(){
        channel("漫剧",false);modern("old");
        press(KEYCODE_DPAD_LEFT);press(KEYCODE_ENTER);one("cw");
        clicks.clear();press(KEYCODE_ENTER);none();
    }
    @Test public void returnFromComicToRecommendation(){
        channel("漫剧",true);modern("comic");
        press(KEYCODE_DPAD_RIGHT);press(KEYCODE_ENTER);one("cw");
    }
    @Test public void selectedChannelInOutline(){
        channel("漫剧",true);modern("comic");
        press(KEYCODE_DPAD_RIGHT);press(KEYCODE_DPAD_LEFT);press(KEYCODE_ENTER);one("comic");
    }
    @Test public void activeComicWithoutParent(){
        channel("漫剧",true);
        add(root,"flat","全 55 集",true,0,1760,1134,176);
        press(KEYCODE_ENTER);one("flat");
    }
    @Test public void comicAmbiguous(){
        channel("漫剧",true);modern("a");modern("b");press(KEYCODE_ENTER);none();
    }
    @Test public void comicCardsDoNotAutoOpen(){
        channel("漫剧",true);all.get(6).setVisibleToUser(false);
        add(root,"card","第 1 集",true,0,1760,1134,176);press(KEYCODE_ENTER);none();
    }
    @Test public void comicNoGuess(){
        channel("漫剧",true);add(root,"ad","立即下载",true,0,1760,1134,176);
        press(KEYCODE_ENTER);none();
    }
    @Test public void unknownSelectionDoesNotHijackSwitch(){
        channel("漫剧",false);all.get(5).setSelected(false);modern("comic");
        press(KEYCODE_DPAD_LEFT);press(KEYCODE_DPAD_RIGHT);press(KEYCODE_ENTER);one("cw");
    }
    @Test public void selectionOnWrapper(){
        channel("漫剧",false);all.get(5).setSelected(false);
        AccessibilityNodeInfo wrapper=add(root,"wrapper",null,true,250,90,146,120);
        wrapper.setSelected(true);parents.set(4,wrapper);
        modern("comic");press(KEYCODE_DPAD_RIGHT);press(KEYCODE_ENTER);one("cw");
    }
    @Test public void twoSelectedTabs(){
        channel("漫剧",false).setSelected(true);modern("comic");press(KEYCODE_ENTER);none();
    }
    @Test public void recommendationOutsideVisibleStrip(){
        channel("漫剧",true).setSelected(false);all.get(5).setText("真人剧");
        modern("playing");press(KEYCODE_ENTER);one("playing");
        assertFalse(((HongguoPhoneFocus)ReflectionHelpers.getField(service,"hongguo")).hasSelection());
    }
    @Test public void activeChannelRenamedPager(){
        channel("漫剧",true);all.get(6).setViewIdResourceName(PREFIX+"changedPager");
        modern("playing");press(KEYCODE_ENTER);one("playing");
    }
    @Test public void noParentCompactEpisodeAction(){
        channel("漫剧",true);AccessibilityNodeInfo bar=add(root,"bar",null,true,0,1760,1134,176);
        add(bar,null,"看全剧",false,65,1780,784,112);
        press(KEYCODE_ENTER);one("bar");
    }
    @Test public void explicitSearchFocusStillWins(){
        channel("漫剧",true);modern("playing");add(root,"search","搜索",true,940,94,123,105);
        press(KEYCODE_DPAD_RIGHT);press(KEYCODE_DPAD_RIGHT);press(KEYCODE_ENTER);one("search");
    }
    @Test public void userMovesAfterHighlight(){
        AccessibilityNodeInfo tab=channel("漫剧",true);modern("playing");
        press(KEYCODE_DPAD_LEFT);
        tab.setBoundsInScreen(new Rect(1499,94,1635,199));
        press(KEYCODE_ENTER);none();
    }
    @Test public void comicModalFirst(){
        channel("漫剧",true);modern("playing");root.setClassName("android.app.Dialog");
        press(KEYCODE_ENTER);none();
    }

    private HongguoPhoneFocus focus311(){return ReflectionHelpers.getField(service,"hongguo");}
    private void comicPage(){
        channel("漫剧",true);
        add(root,"side","点赞",true,955,592,148,148);
        modern("current");
    }
    private void swipe311(boolean next){
        assertTrue(press(next?KEYCODE_DPAD_DOWN:KEYCODE_DPAD_UP));
        assertFalse("paging should not focus a button",focus311().hasSelection());
        assertTrue(clicks.isEmpty());
        assertEquals(1,gestures.size());
        GestureDescription g=gestures.remove(0);
        assertEquals(0,g.getDisplayId());assertEquals(1,g.getStrokeCount());
        assertEquals(180,g.getStroke(0).getDuration());
        float[] p=g.getStroke(0).getPath().approximate(.5f);
        assertTrue(p.length>=6);
        assertEquals(p[1],p[p.length-2],1f);
        assertTrue(p[1]>1354 && p[1]<2488);
        assertTrue(next?p[2]>p[p.length-1]:p[2]<p[p.length-1]);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void comicDownThenUp(){
        comicPage();swipe311(true);swipe311(false);swipe311(true);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void switchComicDownThenConfirm(){
        AccessibilityNodeInfo tab=channel("漫剧",false);
        add(root,"side","点赞",true,955,592,148,148);
        press(KEYCODE_DPAD_LEFT);press(KEYCODE_ENTER);one("cw");clicks.clear();
        all.get(5).setSelected(false);tab.setSelected(true);
        AccessibilityNodeInfo old=modern("old");swipe311(true);
        old.setVisibleToUser(false);modern("new");press(KEYCODE_ENTER);one("new");
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void comicActiveTabOutlineCanPage(){
        comicPage();press(KEYCODE_DPAD_RIGHT);press(KEYCODE_DPAD_LEFT);swipe311(true);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void newVideoChannelCanPage(){
        channel("其他内容",true);swipe311(true);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void olderChannelCanPage(){
        feed("cx",false);all.get(4).setText("漫剧");swipe311(false);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void comicPagerRenamed(){
        channel("漫剧",true);AccessibilityNodeInfo pager=all.get(6);
        pager.setViewIdResourceName(PREFIX+"renamed");
        pager.setClassName("androidx.viewpager.widget.ViewPager");pager.setScrollable(true);
        modern("playing");parents.set(7,pager);swipe311(true);
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void visiblePageIgnoresPreload(){
        comicPage();all.get(6).setBoundsInScreen(new Rect(0,0,1134,1936));
        add(root,"l0",null,false,0,0,1134,1936);swipe311(true);
    }
    @Test public void comicCardListKeepsFocus(){
        channel("漫剧",true);all.get(6).setVisibleToUser(false);
        add(root,"card","卡片",true,150,380,352,320);press(KEYCODE_DPAD_DOWN);press(KEYCODE_ENTER);one("card");
    }
    @Test public void comicSmallPreviewNoSwipe(){
        comicPage();all.get(6).setBoundsInScreen(new Rect(1354,50,1600,500));press(KEYCODE_DPAD_DOWN);none();
    }
    @Test public void followsStillNavigates(){
        channel("关注",true);modern("entry");press(KEYCODE_DPAD_DOWN);none();
        assertTrue(focus311().hasSelection());
    }
    @Test public void comicChannelNavigationDoesNotPage(){
        comicPage();press(KEYCODE_DPAD_RIGHT);press(KEYCODE_DPAD_DOWN);none();
        assertTrue(focus311().hasSelection());
    }
    @Test public void comicBackLeavesOutline(){
        comicPage();press(KEYCODE_DPAD_RIGHT);assertTrue(press(KEYCODE_BACK));none();
        assertFalse(focus311().hasSelection());
    }
    @Test public void comicSpeedPanelBeforePager(){
        comicPage();add(root,"a","1.25x",true,100,400,180,95);
        add(root,"b","1.5x",true,100,600,180,95);press(KEYCODE_DPAD_DOWN);none();
    }
    @Test public void comicDialogBeforePager(){
        comicPage();root.setClassName("android.app.Dialog");press(KEYCODE_DPAD_DOWN);none();
    }
    @Test public void comicGridBeforePager(){
        comicPage();add(root,"header","选集",false,32,100,200,100);
        for(int i=0;i<4;i++)add(root,"cell",""+(i+1),true,10+145*i,400,128,128);
        press(KEYCODE_DPAD_DOWN);none();
    }
    @Test public void comicRepeatDoesNotSkip(){
        comicPage();
        assertTrue(service.onKeyEvent(new KeyEvent(1,1,ACTION_DOWN,KEYCODE_DPAD_DOWN,0)));
        assertTrue(service.onKeyEvent(new KeyEvent(1,501,ACTION_DOWN,KEYCODE_DPAD_DOWN,1)));
        assertTrue(service.onKeyEvent(new KeyEvent(1,550,ACTION_UP,KEYCODE_DPAD_DOWN,0)));
        assertEquals(1,gestures.size());assertTrue(clicks.isEmpty());assertFalse(focus311().hasSelection());
    }

    // Exercise navigation through the actual key dispatcher, including the player swipe shortcut.
    private void landscape313(){
        player(); ReflectionHelpers.setField(service,"landWindow",73);
        root.setBoundsInScreen(new Rect(1354,0,3274,1280));
        add(root,"l0",null,false,0,0,1920,1280);
        add(root,"open","选集",true,1650,1130,130,90);
    }
    private void focus313(int key, AccessibilityNodeInfo cell){
        assertTrue(press(key));
        assertTrue("no episode selection",focus311().hasSelection());
        assertTrue("episode layer inactive",ReflectionHelpers.<Boolean>getField(focus311(),"inEpisodes"));
        View box=ReflectionHelpers.getField(focus311(),"outline");
        assertNotNull(box); assertEquals(View.VISIBLE,box.getVisibility());
        Rect bounds=new Rect();cell.getBoundsInScreen(bounds);
        assertEquals(bounds,ReflectionHelpers.<Rect>getField(focus311(),"outlinedBounds"));
        none();
    }
    private void confirm313(AccessibilityNodeInfo cell){
        Rect bounds=new Rect();cell.getBoundsInScreen(bounds);
        assertTrue(press(KEYCODE_ENTER));assertEquals(1,gestures.size());
        GestureDescription.StrokeDescription stroke=gestures.get(0).getStroke(0);
        assertEquals(40,stroke.getDuration());
        float[] path=stroke.getPath().approximate(.5f);
        assertEquals(bounds.exactCenterX(),path[1],.5f);
        assertEquals(bounds.exactCenterY(),path[2],.5f);
        assertTrue(clicks.isEmpty());
    }
    @Test public void landscapePlayerWithoutDrawerStillPages(){
        landscape313();assertTrue(press(KEYCODE_DPAD_DOWN));assertFalse(focus311().hasSelection());
        assertEquals(1,gestures.size());assertEquals(180,gestures.get(0).getStroke(0).getDuration());
    }
    @Test public void landscapeLegacyGridKeepsNavigation(){
        landscape313();
        AccessibilityNodeInfo a=add(root,"jqi","4",true,1160,360,120,120);
        AccessibilityNodeInfo b=add(root,"jqi","8",true,1160,510,120,120);
        focus313(KEYCODE_DPAD_UP,a);focus313(KEYCODE_DPAD_DOWN,b);confirm313(b);
    }
    private AccessibilityNodeInfo[] sideGrid313(String title, int cols, boolean byDescription){
        landscape313();
        if(title!=null)add(root,"heading",title,false,1270,62,320,80);
        AccessibilityNodeInfo list=add(root,"list",null,false,1200,240,720,840);
        list.setClassName("androidx.recyclerview.widget.RecyclerView");list.setScrollable(true);
        AccessibilityNodeInfo[] cells=new AccessibilityNodeInfo[cols*3];
        for(int i=0;i<cells.length;i++){
            String label=String.valueOf(i+1);
            cells[i]=add(list,"renamed",byDescription?null:label,true,1230+i%cols*158,270+i/cols*168,138,138);
            if(byDescription)cells[i].setContentDescription(label);
        }
        return cells;
    }
    @Test public void landscapeSideGridWithTotal(){
        AccessibilityNodeInfo[] cells=sideGrid313("选集（共36集）",4,false);
        focus313(KEYCODE_DPAD_DOWN,cells[0]);focus313(KEYCODE_DPAD_DOWN,cells[4]);
        focus313(KEYCODE_DPAD_RIGHT,cells[5]);focus313(KEYCODE_DPAD_UP,cells[1]);confirm313(cells[1]);
    }
    @Test public void landscapeSideGridDescriptionOnly(){
        AccessibilityNodeInfo[] cells=sideGrid313("选集",4,true);
        focus313(KEYCODE_DPAD_UP,cells[0]);focus313(KEYCODE_DPAD_DOWN,cells[4]);
        focus313(KEYCODE_DPAD_DOWN,cells[8]);confirm313(cells[8]);
    }
    @Test public void landscapeSideGridNarrow(){
        AccessibilityNodeInfo[] cells=sideGrid313("选集",2,false);
        focus313(KEYCODE_DPAD_DOWN,cells[0]);focus313(KEYCODE_DPAD_DOWN,cells[2]);confirm313(cells[2]);
    }
    @Test public void landscapeNoDrawerWithCounts(){
        landscape313();
        for(int i=0;i<5;i++)add(root,"count",""+(i+1),true,1740,260+i*120,100,100);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));
    }

    // 731N, 7.5.2.32. Geometry and IDs from the native view hierarchy.
    // Replay both a searchable title and a missing title in the accessibility tree.
    private AccessibilityNodeInfo[] drawer731(boolean titled,boolean marker){
        landscape313();
        if(titled)add(root,"iy","选集",false,1608,32,68,53);
        AccessibilityNodeInfo grid=add(root,"hqs",null,false,1396,128,492,1152);
        grid.setClassName("androidx.recyclerview.widget.RecyclerView");grid.setScrollable(true);
        AccessibilityNodeInfo[] cells=new AccessibilityNodeInfo[44];
        for(int i=0;i<cells.length;i++){
            int x=1396+i%4*129,y=128+i/4*112;
            AccessibilityNodeInfo item=add(grid,null,null,true,x,y,105,88);
            cells[i]=add(item,"jsl",String.valueOf(i+1),false,x,y,105,88);
            if(marker&&i==5)add(item,"a1i",null,false,x+73,y+4,28,28);
        }
        return cells;
    }
    @Test public void land731DownFromPlaying(){
        AccessibilityNodeInfo[] cells=drawer731(true,true);
        focus313(KEYCODE_DPAD_DOWN,cells[9]);focus313(KEYCODE_DPAD_UP,cells[5]);
        focus313(KEYCODE_DPAD_RIGHT,cells[6]);confirm313(cells[6]);
    }
    @Test public void land731UpWithoutTitleIndex(){
        AccessibilityNodeInfo[] cells=drawer731(false,true);
        focus313(KEYCODE_DPAD_UP,cells[1]);focus313(KEYCODE_DPAD_LEFT,cells[0]);confirm313(cells[0]);
    }
    @Test public void land731NoPlaybackMarker(){
        AccessibilityNodeInfo[] cells=drawer731(false,false);
        focus313(KEYCODE_DPAD_DOWN,cells[0]);focus313(KEYCODE_DPAD_DOWN,cells[4]);confirm313(cells[4]);
    }
    @Test public void land731PartialLastRowNotFocusable(){
        AccessibilityNodeInfo[] cells=drawer731(false,false);
        List<AccessibilityNodeInfo> visible=ReflectionHelpers.callInstanceMethod(focus311(),"visibleEpisodes",
            ReflectionHelpers.ClassParameter.from(AccessibilityNodeInfo.class,root));
        try{assertEquals(40,visible.size());assertFalse(visible.contains(cells[40]));}
        finally{for(AccessibilityNodeInfo n:visible)n.recycle();}
    }
    @Test public void land731PlayerIconAmbiguityDoesNotGuess(){
        AccessibilityNodeInfo[] cells=drawer731(true,true);
        add(root,"a1i",null,false,1469,244,28,28);
        focus313(KEYCODE_DPAD_DOWN,cells[0]);
    }
    @Test public void land731PreloadedCellsIgnored(){
        landscape313();add(root,"hqs",null,false,1396,128,492,1152);
        for(int i=0;i<4;i++)add(root,"jsl",""+(i+1),false,1396+129*i,1400,105,88);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));
    }
    @Test public void land731CounterOutsideListIgnored(){
        landscape313();add(root,"hqs",null,false,1396,128,492,1152);
        add(root,"jsl","39",false,280,350,105,88);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));
    }
    @Test public void land731ButtonBelowGridNotTarget(){
        AccessibilityNodeInfo[] cells=drawer731(false,true);
        add(root,"jsl","999",true,800,240,105,88);
        focus313(KEYCODE_DPAD_DOWN,cells[9]);focus313(KEYCODE_DPAD_LEFT,cells[8]);
        focus313(KEYCODE_DPAD_LEFT,cells[8]);
    }
    @Test public void land731FlattenedDrawer(){
        AccessibilityNodeInfo[] cells=drawer731(false,true);
        for(AccessibilityNodeInfo n:all)if((PREFIX+"hqs").equals(n.getViewIdResourceName()))n.setViewIdResourceName(null);
        focus313(KEYCODE_DPAD_UP,cells[1]);focus313(KEYCODE_DPAD_DOWN,cells[5]);confirm313(cells[5]);
    }
    @Test public void land731StrayNumbersNotADrawer(){
        landscape313();
        for(int i=0;i<4;i++)add(root,"jsl",""+(i+1),false,1690,160+110*i,105,88);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));
    }
    @Test public void land731NonSeriesListNotADrawer(){
        landscape313();
        for(int i=0;i<4;i++)add(root,"number",""+(i+1),false,1396+129*i,128,105,88);
        assertFalse(PhoneRemoteAccessibility.episodeGridVisible(root));
    }
}
