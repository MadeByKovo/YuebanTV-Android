package local.yueban.independent;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import static android.view.KeyEvent.*;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static org.junit.Assert.*;

/** Exercise the two renderers with the same ordinary-edition observations and no system actions. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=35,qualifiers="zh-rCN-w1920dp-h1080dp-land-mdpi-notouch-dpad")
public class SetupScreens269Test {
    private ActivityController<Activity> host;
    private final OrdinarySetupFlow flow=new OrdinarySetupFlow(false);
    private TvWizardView wide;
    private CompactSetupView phone;
    private ViewGroup root;
    private Bitmap coast;
    private int width,height,back,refresh,more;
    private final List<Integer> clicks=new ArrayList<>();

    private static OrdinaryChecks snapshot(boolean connected){
        OrdinaryChecks s=new OrdinaryChecks();
        s.model="SM-F731N";
        s.lan=s.paired=s.remoteEnabled=s.listening=true;
        s.accessEnabled=s.bound=s.home=true;
        s.wirelessSupported=s.coverSupported=true;
        s.developer=s.wirelessOn=s.identity=true;
        s.wireless=connected?"connected":"disconnected";
        s.panel="disabled";
        s.external=s.wired=true;
        s.resolution="1920 × 1080";
        s.coverInstalled=true;
        s.coverEnabled=false;
        return s;
    }

    private void start(int w,int h){
        width=w;
        height=h;
        host=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true);
        Activity context=host.get();
        coast=BitmapFactory.decodeResource(context.getResources(),R.drawable.coast_dawn);
        assertNotNull(coast);
        if(w>h)root=wide=new TvWizardView(context,clicks::add);
        else root=phone=new CompactSetupView(context,clicks::add,()->back++);
        context.setContentView(root);
        flow.update(snapshot(false));
    }

    @After public void close(){
        if(host!=null)host.pause().stop().destroy();
        if(coast!=null)coast.recycle();
    }

    private void layout(){
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
    }

    private void capture(String page)throws Exception{
        Bitmap frame=AmbientFoundationTest.draw(root,width,height);
        try{
            assertEquals(width,frame.getWidth());
            assertEquals(height,frame.getHeight());
            assertNotEquals(frame.getPixel(width-2,1),frame.getPixel(width-2,height-2));
            AmbientFoundationTest.capture(frame,"269-setup-"+width+"x"+height+"-"+page);
        }finally{frame.recycle();}
    }

    private void show(TvWizardPage page,int index){
        if(wide!=null){
            wide.targeted(flow.targeted);
            wide.show(page,coast,index);
        }else{
            phone.targeted(flow.targeted);
            phone.show(page,coast,index);
        }
        layout();
    }

    private void report(){
        if(wide!=null)wide.report(flow.report,()->refresh++,()->more++);
        else phone.report(flow.report,()->refresh++,()->more++);
        layout();
    }

    private void move(int keyCode){
        if(wide!=null)wide.navigateReport(keyCode);
        else phone.navigateReport(keyCode);
        layout();
    }

    private void press(){
        if(wide!=null)wide.pressReport();
        else phone.pressReport();
    }

    private View target(String tag){
        View child=root.findViewWithTag(tag);
        assertNotNull(tag,child);
        assertTrue(tag,child.isShown());
        assertTrue(tag,child.isClickable());
        return child;
    }

    private void selected(int index,String tag){
        View button=target(tag);
        assertEquals(tag,index,wide!=null?wide.selected():phone.selected());
        assertTrue(tag,button.isSelected());
        if(wide!=null)assertSame(tag,button,root.findFocus());
    }

    private Rect bounds(View child){
        int[] origin=new int[2],point=new int[2];
        root.getLocationOnScreen(origin);
        child.getLocationOnScreen(point);
        int x=point[0]-origin[0],y=point[1]-origin[1];
        return new Rect(x,y,x+child.getWidth(),y+child.getHeight());
    }

    private void collect(View v,List<View> visible){
        if(v.getVisibility()!=View.VISIBLE){
            assertFalse(v.hasFocus());
            return;
        }
        if(v.isClickable()&&!"wizard:back".equals(v.getTag()))visible.add(v);
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),visible);
        }
    }

    private void actions(int count){
        List<View> visible=new ArrayList<>();
        collect(root,visible);
        assertEquals(count,visible.size());
        for(int i=0;i<count;i++){
            View button=visible.get(i);
            String tag=String.valueOf(button.getTag());
            assertTrue(tag,button.isFocusable());
            assertNotNull(tag,button.getContentDescription());
            Rect area=bounds(button);
            assertTrue(tag+" "+area,area.left>=0&&area.right<=width);
            if(wide!=null)assertTrue(tag+" "+area,area.top>=0&&area.bottom<=height);
            assertTrue(tag+" "+area,area.width()>=40&&area.height()>=(wide!=null?40:48));
            for(int j=0;j<i;j++)assertFalse(tag+" overlaps "+visible.get(j).getTag(),
                    Rect.intersects(area,bounds(visible.get(j))));
        }
    }

    private void tap(String tag){
        View button=target(tag);
        button.requestRectangleOnScreen(new Rect(0,0,button.getWidth(),button.getHeight()),true);
        Rect area=bounds(button);
        assertTrue(tag+" "+area,new Rect(0,0,width,height).contains(area.centerX(),area.centerY()));
        long now=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(now,now+action*20L,action,area.centerX(),area.centerY(),0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{assertTrue(tag,root.dispatchTouchEvent(event));}
            finally{event.recycle();}
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(180,TimeUnit.MILLISECONDS);
        layout();
    }

    private void click(String tag,int expected){
        int previous=clicks.size();
        tap(tag);
        assertEquals(tag,previous+1,clicks.size());
        assertEquals(tag,expected,clicks.get(previous).intValue());
        selected(expected,tag);
    }

    private void exercise(int w,int h)throws Exception{
        start(w,h);
        show(OrdinarySetupFlow.waiting(false),0);
        actions(0);
        show(flow.page(),0);
        actions(2);
        selected(0,"wizard:0");
        capture("welcome");
        click("wizard:0",0);
        flow.advance();
        assertEquals(PHONE,flow.current);
        assertTrue(flow.receiveDirection(true));
        for(TvDiagnostics.Id next:new TvDiagnostics.Id[]{ACCESS,HOME,WIRELESS,PAIR}){
            flow.advance();
            assertEquals(next,flow.current);
        }
        TvWizardPage page=flow.page();
        assertEquals("重新配对",page.shortcut);
        show(page,2);
        actions(3);
        selected(2,"wizard:2");
        capture("step");
        click("wizard:1",1);
        click("wizard:2",2);
        assertEquals(TvDiagnostics.Action.REPAIR,flow.action(2));
        assertTrue(flow.openChild(flow.action(2)));
        assertEquals(TvDiagnostics.Action.CODE,flow.action(2));
        assertEquals("本机输入",flow.page().shortcut);
        assertTrue(flow.back());
        for(TvDiagnostics.Id next:new TvDiagnostics.Id[]{PANEL,HDMI}){
            flow.advance();
            assertEquals(next,flow.current);
        }
        flow.advance();
        assertEquals(OrdinarySetupFlow.Screen.RESULTS,flow.screen);
        assertEquals(7,flow.page().rows.length);
        show(flow.page(),0);
        actions(2);
        selected(0,"wizard:0");
        capture("summary");
        click("wizard:1",1);
        flow.checks();
        assertEquals(9,flow.report.items.size());
        assertEquals(1,flow.report.issues);
        assertEquals(PAIR,flow.report.selected);
        int index=flow.report.index();
        report();
        actions(11);
        selected(index,"diagnosis:PAIR");
        for(TvDiagnostics.Item item:flow.report.items)
            assertTrue(target("diagnosis:"+item.id).getContentDescription().toString().contains(item.value));
        capture("report");

        move(KEYCODE_DPAD_RIGHT);
        selected(9,"diagnosis:refresh");
        press();
        move(KEYCODE_DPAD_RIGHT);
        selected(10,"diagnosis:more");
        press();
        assertEquals(1,refresh);
        assertEquals(1,more);
        move(KEYCODE_DPAD_LEFT);
        move(KEYCODE_DPAD_UP);
        selected(index,"diagnosis:PAIR");
        move(KEYCODE_DPAD_UP);
        selected(index-1,"diagnosis:WIRELESS");
        click("diagnosis:PAIR",index);
        flow.inspect(index);
        show(flow.page(),0);
        actions(3);
        selected(0,"wizard:0");
        assertEquals("返回检测",flow.page().second);
        capture("targeted");
        click("wizard:0",0);
        assertEquals(TvDiagnostics.Action.PROBE,flow.action(0));
        show(OrdinarySetupFlow.waiting(true),0);
        actions(0);
        flow.update(snapshot(true));
        flow.afterAction(TvDiagnostics.Action.PROBE);
        assertEquals(OrdinarySetupFlow.Screen.STEP,flow.screen);
        assertTrue(flow.back());
        assertEquals(OrdinarySetupFlow.Screen.CHECKS,flow.screen);
        assertTrue(flow.report.reviewed);
        assertEquals("本次未连通",flow.report.before.value);
        assertEquals("本次验证成功",flow.report.find(PAIR).value);
        report();
        actions(11);
        selected(index,"diagnosis:PAIR");
        if(phone!=null){
            String review=target("diagnosis:PAIR").getContentDescription().toString();
            assertTrue(review.contains("设置前")&&review.contains("本次未连通"));
            assertTrue(review.contains("本次复查")&&review.contains("本次验证成功"));
        }
        capture("review");
        tap("diagnosis:refresh");
        tap("diagnosis:more");
        assertEquals(2,refresh);
        assertEquals(2,more);
        if(phone!=null){
            tap("wizard:back");
            assertEquals(1,back);
        }
        assertTrue(flow.back());
        show(flow.page(),0);
        actions(2);
        selected(0,"wizard:0");
    }

    @Test public void fullHdWithDpadAndTouch()throws Exception{exercise(1920,1080);}
    @Test @Config(qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad")
    public void hdWithDpadAndTouch()throws Exception{exercise(1280,720);}
    @Test @Config(qualifiers="zh-rCN-w400dp-h840dp-port-mdpi-finger")
    public void portraitWithTouchAndBack()throws Exception{exercise(400,840);}
}
