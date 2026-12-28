package local.yueban.independent;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import static android.view.KeyEvent.*;
import static local.yueban.independent.TvDiagnostics.Action.*;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Simulated handset and HDMI viewports. No external settings, network or device input. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=35,qualifiers="zh-rCN-w360dp-h880dp-port-xxhdpi-finger")
public class SetupLayout271Test {
    private final OrdinarySetupFlow flow=new OrdinarySetupFlow(true);
    private ActivityController<Activity> host;
    private ViewGroup root;
    private CompactSetupView phone;
    private TvWizardView wide;
    private Bitmap coast;
    private int width,height,choice=-1,presses,backs,refresh,more;

    private static OrdinaryChecks snapshot(){
        OrdinaryChecks s=new OrdinaryChecks();
        s.model="SM-F731B";
        s.lan=s.paired=s.remoteEnabled=s.listening=true;
        s.accessEnabled=s.bound=s.home=true;
        s.wirelessSupported=s.coverSupported=true;
        s.developer=s.wirelessOn=s.identity=s.wirelessPaired=true;
        s.wireless="disconnected";
        s.panel="disabled";
        s.external=s.wired=s.coverInstalled=true;
        s.resolution="1920 × 1080";
        s.coverEnabled=false;
        return s;
    }

    private void start(int w,int h){
        width=w;height=h;
        host=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true);
        Activity c=host.get();
        coast=BitmapFactory.decodeResource(c.getResources(),R.drawable.coast_dawn);
        if(w>h){
            root=wide=new TvWizardView(c,this::clicked,()->backs++);
            wide.targeted(true);
        }else{
            root=phone=new CompactSetupView(c,this::clicked,()->backs++);
            phone.targeted(true);
        }
        c.setContentView(root);
        flow.update(snapshot());
        assertEquals(9,flow.report.items.size());
        report();
    }

    @After public void close(){
        if(host!=null)host.close();
        if(coast!=null)coast.recycle();
    }

    private void clicked(int index){choice=index;presses++;}

    private void layout(){
        shadowOf(Looper.getMainLooper()).idle();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
    }

    private void capture(String name)throws Exception{
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try{
            // A parent normally applies this offset when it draws a scrolled child.
            Canvas canvas=new Canvas(image);
            canvas.translate(-root.getScrollX(),-root.getScrollY());
            root.draw(canvas);
            assertEquals(255,Color.alpha(image.getPixel(width-3,1)));
            if(phone!=null&&root.getScrollY()>0&&root.findFocus() instanceof TextView){
                Rect area=bounds(root.findFocus());
                assertTrue("selected button must be visible in the captured viewport",
                        Color.red(image.getPixel(area.left+area.height()/2,area.centerY()))>230);
            }
            String preview=System.getenv("PAIRING_PREVIEW");
            if(preview==null)return;
            File dir=new File(new File(preview).getParentFile(),"setup-layout-271");
            assertTrue(dir.isDirectory()||dir.mkdirs());
            try(FileOutputStream out=new FileOutputStream(new File(dir,width+"x"+height+"-"+name+".png"))){
                assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));
            }
        }finally{image.recycle();}
    }

    private void report(){
        if(phone!=null)phone.report(flow.report,()->refresh++,()->more++);
        else wide.report(flow.report,()->refresh++,()->more++);
        layout();
        focused("diagnosis:"+flow.report.selected);
    }

    private void show(TvWizardPage p,int selected){
        if(phone!=null)phone.show(p,coast,selected);
        else wide.show(p,coast,selected);
        layout();
        if(wide!=null)assertTrue(wide.getContentDescription().toString().startsWith("系统检测与故障排查"));
    }

    private int selected(){return phone!=null?phone.selected():wide.selected();}

    private Rect bounds(View v){
        int[] a=new int[2],b=new int[2];
        v.getLocationOnScreen(a);
        root.getLocationOnScreen(b);
        int x=a[0]-b[0],y=a[1]-b[1];
        return new Rect(x,y,x+v.getWidth(),y+v.getHeight());
    }

    private View focused(String tag){
        View v=root.findViewWithTag(tag);
        assertNotNull(tag,v);
        assertTrue(tag,v.isShown()&&v.isClickable()&&v.isEnabled()&&v.isSelected());
        assertSame(tag,v,root.findFocus());
        Rect rect=bounds(v);
        assertTrue(tag+" "+rect,new Rect(0,0,width,height).contains(rect));
        assertTrue(tag+" "+rect,rect.height()>=(phone==null?40:48));
        if(v instanceof TextView&&phone!=null){
            TextView text=(TextView)v;
            for(int i=0;i<text.getLineCount();i++)assertEquals(tag,0,text.getLayout().getEllipsisCount(i));
        }
        return v;
    }

    private void navigate(int code){
        if(phone!=null)phone.navigateReport(code);else wide.navigateReport(code);
        layout();
    }

    private void chooseRow(int row){
        while(selected()!=row){
            int before=selected();
            navigate(row>before?KEYCODE_DPAD_DOWN:KEYCODE_DPAD_UP);
            assertEquals(before+(row>before?1:-1),selected());
        }
        focused("diagnosis:"+flow.report.items.get(row).id);
    }

    private void confirmRow(){
        if(phone!=null)phone.pressReport();else wide.pressReport();
    }

    private void open(TvDiagnostics.Id id){
        int row=flow.report.items.indexOf(flow.report.find(id));
        chooseRow(row);
        int old=presses;
        confirmRow();
        assertEquals(old+1,presses);
        assertEquals(row,choice);
        flow.inspect(choice);
        assertEquals(id,flow.current);
        show(flow.page(),0);
        focused("wizard:0");
    }

    private void select(int index){
        if(phone!=null)phone.select(index);else wide.select(index);
        layout();
    }

    private void checkActions(){
        TvWizardPage p=flow.page();
        String[] labels={p.first,p.second,p.shortcut};
        int count=p.shortcut.isEmpty()?2:3;
        for(int i=0;i<count;i++){
            select(i);
            View v=focused("wizard:"+i);
            assertEquals(labels[i],v.getContentDescription().toString());
            int old=presses;
            for(int action:new int[]{ACTION_DOWN,ACTION_UP})
                assertTrue(v.dispatchKeyEvent(new KeyEvent(action,KEYCODE_DPAD_CENTER)));
            assertEquals(old+1,presses);
            assertEquals(i,choice);
        }
        select(count);
        assertEquals(count-1,selected());
        select(-1);
        focused("wizard:0");
    }

    private void tap(float x,float y){
        long time=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(time,time+action*20L,action,x,y,0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{assertTrue(root.dispatchTouchEvent(e));}
            finally{e.recycle();}
        }
        shadowOf(Looper.getMainLooper()).idleFor(180,TimeUnit.MILLISECONDS);
        layout();
    }

    private void tapBack(){
        View up=root.findViewWithTag("wizard:back");
        up.requestRectangleOnScreen(new Rect(0,0,up.getWidth(),up.getHeight()),true);
        Rect area=bounds(up);
        int previous=backs;
        tap(area.centerX(),area.centerY());
        assertEquals(previous+1,backs);
    }

    private void exercise(int w,int h)throws Exception{
        start(w,h);
        capture("report");
        for(TvDiagnostics.Item item:flow.report.items){
            open(item.id);
            capture("item-"+item.id);
            checkActions();
            assertTrue(flow.back());
            assertEquals(OrdinarySetupFlow.Screen.CHECKS,flow.screen);
            report();
            assertEquals(item.id,flow.report.selected);
        }
        navigate(KEYCODE_DPAD_RIGHT);
        focused("diagnosis:refresh");
        confirmRow();
        navigate(KEYCODE_DPAD_RIGHT);
        focused("diagnosis:more");
        confirmRow();
        assertEquals(1,refresh);
        assertEquals(1,more);
        navigate(KEYCODE_DPAD_LEFT);
        navigate(KEYCODE_DPAD_UP);
        focused("diagnosis:COVER");
        chooseRow(flow.report.items.indexOf(flow.report.find(WIRELESS)));
        if(wide!=null){
            int previous=presses;
            tap(1260*w/1920f,841*h/1080f);
            assertEquals(previous+1,presses);
            assertEquals(flow.report.index(),choice);
        }
        open(ACCESS);
        assertTrue(flow.openChild(TEST_PHONE));
        show(flow.page(),0);
        capture("test-phone");
        checkActions();
        assertTrue(flow.receiveDirection(true));
        assertTrue(flow.back());
        assertEquals(ACCESS,flow.current);
        flow.afterAction(CROSS);
        assertEquals(OrdinarySetupFlow.Screen.CONFIRM,flow.screen);
        show(flow.page(),0);
        capture("confirm");
        checkActions();
        tapBack();
        assertTrue(flow.back());
        assertNull(flow.cross);
        assertEquals(OrdinarySetupFlow.Screen.STEP,flow.screen);
        assertTrue(flow.back());
        report();
        open(PANEL);
        assertTrue(flow.openChild(PAIRING));
        show(flow.page(),0);
        checkActions();
        assertTrue(flow.openChild(REPAIR));
        show(flow.page(),2);
        focused("wizard:2");
        capture("repair");
        checkActions();
        assertTrue(flow.back());
        assertEquals(PAIR,flow.current);
        show(OrdinarySetupFlow.waiting(true),0);
        capture("probe");
        for(int i=0;i<3;i++){
            View target=root.findViewWithTag("wizard:"+i);
            assertTrue(target==null||!target.isShown()&&!target.hasFocus());
        }
        tapBack();
        assertTrue(flow.back());
        assertEquals(PANEL,flow.current);
        assertTrue(flow.back());
        report();
        open(PAIR);
        OrdinaryChecks connected=snapshot();
        connected.wireless="connected";
        flow.update(connected);
        flow.afterAction(PROBE);
        assertTrue(flow.back());
        report();
        assertTrue(flow.report.reviewed);
        focused("diagnosis:PAIR");
        capture("review");
    }

    @Test public void portraitTouchModeAndDpad()throws Exception{exercise(1080,2640);}

    @Test @Config(qualifiers="zh-rCN-w1280dp-h720dp-land-mdpi-notouch-dpad")
    public void landscapeTouchAndDpad()throws Exception{exercise(1280,720);}

    @Test @Config(qualifiers="zh-rCN-w320dp-h480dp-port-mdpi-finger")
    public void shortViewportRevealsRestoredActionAndOffscreenRows()throws Exception{
        start(320,480);
        chooseRow(8);
        assertTrue(phone.getScrollY()>0);
        chooseRow(0);
        open(PAIR);
        assertTrue(flow.openChild(REPAIR));
        show(flow.page(),2);
        focused("wizard:2");
        capture("restored");
        checkActions();
        tapBack();
    }
}
