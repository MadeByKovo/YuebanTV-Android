package local.yueban.independent;

import android.animation.ValueAnimator;
import android.graphics.Insets;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

/** Dispatch through the real activity with the same simulated Flip panel as the 292 suite. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w374dp-h360dp-land-xhdpi",shadows=PanelInventory298.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class MinimalCoverPager294Test {
    private final CoverTouch289Test f=new CoverTouch289Test();
    private HomeActivity a;
    private long down;
    private ViewGroup root(){return getField(a,"root");}
    private String page(){return getField(a,"page");}
    private MinimalCover preview(){
        MinimalCoverPager pager=getField(a,"minimalPager");
        return pager==null?null:getField(pager,"preview");
    }
    private View tag(String id){
        View v=root().findViewWithTag(id);
        assertNotNull(id,v);
        return v;
    }

    @Before public void open() throws Exception {
        f.start("SM-F731B",748,720,624);
        a=f.activity;
        shadowOf(a.getSystemService(DisplayManager.class).getDisplay(1)).setFlags(
                Display.FLAG_PRESENTATION|Display.FLAG_SECURE|Display.FLAG_SUPPORTS_PROTECTED_BUFFERS);
        HomeCatalogController apps=getField(a,"catalog");
        setField(apps,"apps",f.apps);
        setField(apps,"catalogLoaded",true);
        setField(apps,"catalogLoading",false);
        List<String> pins=new ArrayList<>();
        for(AppCatalog.Entry entry:f.apps)pins.add(entry.id());
        new HomeStore(a).pins(pins);
        AppleTvStyle.choose(a,AppleTvStyle.TELEVISION);
        new NavigationPreferences(a).replace(Arrays.asList("home","library","pcstream","games"),"home");
        callInstanceMethod(a,"render");
        layout();
        assertTrue(a.localMinimalShown());
        assertEquals("home",page());
    }
    @After public void close(){f.close();}

    private void layout() throws Exception {
        WindowInsets safe=new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.systemGestures(),Insets.of(45,0,45,16))
                .setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,96)).build();
        ExecutorService worker=getField(a,"worker");
        for(int n=0;n<3;n++){
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(5,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            root().dispatchApplyWindowInsets(safe);
            root().measure(View.MeasureSpec.makeMeasureSpec(f.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(f.height,View.MeasureSpec.EXACTLY));
            root().layout(0,0,f.width,f.height);
        }
    }
    private void send(int action,int x,int y,int time){
        if(action==ACTION_DOWN)down=SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(down,down+time,action,x,y,0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{a.dispatchTouchEvent(event);}finally{event.recycle();}
    }

    @Test public void liveNeighborTracksMovesAndCancelPreservesCurrentViews(){
        View bar=tag("topNavigationBar"),dock=tag("home:shortcuts");
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,469,300,32);
        assertEquals(-81,dock.getTranslationX(),.01f);
        assertEquals(0,bar.getTranslationX(),.01f);
        MinimalCover next=preview();
        assertNotNull(next);
        assertEquals(f.width-81,next.getTranslationX(),.01f);
        assertTrue(next.findViewWithTag("browse:viewport") instanceof MinimalGrid);
        send(ACTION_MOVE,290,302,96);
        assertSame(next,preview());
        assertEquals(-260,dock.getTranslationX(),.01f);
        assertEquals(f.width-260,next.getTranslationX(),.01f);
        assertEquals("home",page());
        send(ACTION_CANCEL,290,302,120);
        assertNull(preview());
        assertSame(dock,tag("home:shortcuts"));
        assertEquals(0,dock.getTranslationX(),.01f);
        assertEquals("home",page());
    }

    @Test public void lineTravelsBetweenActualTagsWithoutMovingLabelsAndRestoresOnCancel(){
        ViewGroup from=(ViewGroup)tag("nav:home"), to=(ViewGroup)tag("nav:library");
        View mark=from.getChildAt(1), target=to.getChildAt(1);
        float start=from.getX()+mark.getX()+mark.getWidth()*.5f;
        float end=to.getX()+target.getX()+target.getWidth()*.5f;
        assertTrue(end>start);
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,550-f.width/2,300,70);
        MinimalCoverPager pager=getField(a,"minimalPager");
        View line=getField(pager,"slidingLine");
        assertNotNull(line);
        assertEquals(View.INVISIBLE,mark.getVisibility());
        assertEquals(View.INVISIBLE,target.getVisibility());
        assertEquals((start+end)*.5f,line.getX()+line.getWidth()*.5f,.01f);
        assertEquals(0,from.getTranslationX(),.01f);
        assertEquals(0,to.getTranslationX(),.01f);
        send(ACTION_MOVE,495,300,98);
        assertEquals(start+(end-start)*55/f.width,line.getX()+line.getWidth()*.5f,.01f);
        send(ACTION_CANCEL,495,300,100);
        assertNull(getField(pager,"slidingLine"));
        assertEquals(View.VISIBLE,mark.getVisibility());
        assertEquals(View.INVISIBLE,target.getVisibility());
        assertEquals("home",page());
    }

    @Test public void fastFlickWithoutMoveEventsStillCommitsOnce() throws Exception {
        send(ACTION_DOWN,550,300,0);
        send(ACTION_UP,240,300,60);
        layout();
        assertEquals("library",page());
        assertNull(preview());
        assertEquals(View.VISIBLE,((ViewGroup)tag("nav:library")).getChildAt(1).getVisibility());
    }

    @Test public void enabledMotionAnimatesRollbackAndANewFingerCanCancelPendingCommit(){
        new HomeStore(a).reduceMotion(false);
        View dock=tag("home:shortcuts");
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,490,300,25);
        send(ACTION_UP,490,300,60);
        assertEquals(-60,dock.getTranslationX(),.01f);
        // Seek the actual Android animator. Idling the whole activity also dispatches
        // queued display changes from the fixture's swap of the inner and outer panels.
        MinimalCoverPager pager=getField(a,"minimalPager");
        ValueAnimator rollback=getField(pager,"animator");
        assertTrue(rollback.isStarted());
        rollback.setCurrentPlayTime(64);
        float partial=dock.getTranslationX();
        assertTrue("partial rollback "+partial,partial>-60 && partial<0);
        assertEquals(f.width+partial,preview().getTranslationX(),.01f);
        rollback.end();
        assertNull(preview());
        assertEquals("home",page());
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,330,300,25);
        send(ACTION_UP,330,300,60);
        ValueAnimator settle=getField(pager,"animator");
        assertTrue(settle.isStarted());
        settle.setCurrentPlayTime(48);
        partial=dock.getTranslationX();
        assertTrue("partial commit "+partial,partial<-220 && partial>-f.width);
        assertEquals("home",page());
        send(ACTION_DOWN,80,300,0);
        assertFalse(settle.isStarted());
        assertEquals(partial,dock.getTranslationX(),.01f);
        int back=80-Math.round(partial)-20;
        send(ACTION_MOVE,back,300,25);
        send(ACTION_UP,back,300,60);
        ValueAnimator returned=getField(pager,"animator");
        assertTrue(returned.isStarted());
        returned.end();
        assertEquals(0,dock.getTranslationX(),.01f);
        shadowOf(Looper.getMainLooper()).idleFor(260,TimeUnit.MILLISECONDS);
        assertEquals("home",page());
        assertNull(preview());
        assertEquals(0,dock.getTranslationX(),.01f);
    }

    @Test public void tapFeedbackAndCancelledDragOnTileDoNotBecomeTwoLaunches() throws Exception {
        View tile=tag("apps:pin:"+f.apps.get(2).id());
        Rect r=new Rect();
        assertTrue(tile.getGlobalVisibleRect(r));
        int x=r.centerX(),y=r.centerY();
        List<Integer> events=new ArrayList<>();
        int[] clicks={0};
        tile.setOnClickListener(v->clicks[0]++);
        tile.setOnTouchListener((v,e)->{events.add(e.getActionMasked());return false;});
        float alpha=tile.getAlpha();
        send(ACTION_DOWN,x,y,0);
        MinimalCoverPager pager=getField(a,"minimalPager");
        assertSame(tile,getField(pager,"pressed"));
        android.graphics.drawable.GradientDrawable light=getField(pager,"highlight");
        assertNotNull(light);
        assertEquals(0x2cffffff,light.getColor().getDefaultColor());
        assertEquals(alpha,tile.getAlpha(),.01f);
        send(ACTION_MOVE,x-58,y,40);
        assertNull(getField(pager,"highlight"));
        assertEquals(alpha,tile.getAlpha(),.01f);
        send(ACTION_UP,x-58,y,76);
        assertEquals(Arrays.asList(ACTION_DOWN,ACTION_CANCEL),events);
        assertEquals("home",page());
        assertNull(preview());
        assertEquals(0,clicks[0]);
        send(ACTION_DOWN,x,y,0);
        send(ACTION_UP,x,y,70);
        shadowOf(Looper.getMainLooper()).idleFor(200,TimeUnit.MILLISECONDS);
        assertEquals(1,clicks[0]);
    }

    @Test public void oneCommitPerGestureAndNoDiscoveryDuringPreview() throws Exception {
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,370,302,45);
        send(ACTION_UP,310,302,120);
        layout();
        assertEquals("library",page());
        assertNull(preview());
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,360,302,45);
        StreamPane pane=preview().findViewWithTag("pcstream:page");
        assertNotNull(pane);
        assertNull(getField(pane,"connection"));
        assertNull(getField(pane,"discovery"));
        send(ACTION_MOVE,540,302,90);
        send(ACTION_UP,542,302,130);
        assertEquals("library",page());
        assertNull(preview());
        send(ACTION_DOWN,220,300,0);
        send(ACTION_MOVE,400,300,45);
        assertNotNull(preview().findViewWithTag("home:shortcuts"));
        send(ACTION_UP,440,300,90);
        layout();
        assertEquals("home",page());
    }

    @Test public void outerLimitResistsWithoutWrappingAndSingleTabStaysFixed() throws Exception {
        View dock=tag("home:shortcuts");
        send(ACTION_DOWN,250,300,0);
        send(ACTION_MOVE,450,300,60);
        assertEquals(26,dock.getTranslationX(),.01f);
        assertNull(preview());
        send(ACTION_UP,450,300,80);
        assertEquals(0,dock.getTranslationX(),.01f);
        assertEquals("home",page());
        new NavigationPreferences(a).replace(java.util.Collections.singletonList("home"),"home");
        callInstanceMethod(a,"render");
        layout();
        send(ACTION_DOWN,250,300,0);
        send(ACTION_MOVE,450,300,60);
        assertEquals(0,tag("home:shortcuts").getTranslationX(),.01f);
        assertNull(preview());
        send(ACTION_CANCEL,450,300,80);
    }

    @Test public void edgeVerticalFirstAndHeldGestureKeepCurrentPage(){
        send(ACTION_DOWN,735,300,0);
        send(ACTION_MOVE,480,300,50);
        assertNull(preview());
        send(ACTION_UP,478,300,80);
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,548,180,50);
        send(ACTION_MOVE,260,185,80);
        assertNull(preview());
        send(ACTION_UP,250,185,100);
        send(ACTION_DOWN,550,300,0);
        send(ACTION_MOVE,490,300,100);
        send(ACTION_UP,250,300,620);
        assertEquals("home",page());
        assertNull(preview());
        assertEquals(0,tag("home:shortcuts").getTranslationX(),.01f);
    }
}
