package local.yueban.independent;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static local.yueban.independent.FeatureRuntime.Feature.STREAM_DISCOVERY;
import static local.yueban.independent.FeatureRuntime.Mode.*;
import static local.yueban.independent.FeatureRuntime.State.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=RemoteInput.class,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",
        shadows={Stream196Test.Arm.class,TvPoster227Test.WindowFocusShadow.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class StreamStorage244Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private final FeatureRuntime runtime=FeatureRuntime.get(app);
    private final NavigationPreferences nav=new NavigationPreferences(app);
    private ActivityController<HomeActivity> controller;
    private HomeActivity home;
    private StreamPane pane;
    private String prefix;
    private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private AlertDialog sheet(){return ReflectionHelpers.getField(home,"functionSheet");}
    private Object connection(){return ReflectionHelpers.getField(pane,"connection");}
    private TextView button(String id){return pane.findViewWithTag(prefix+"stream-"+id);}
    private Map<String,?> prefs(){return app.getSharedPreferences(NavigationPreferences.STORE,0).getAll();}
    private void open(int style)throws Exception{
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        AppleTvStyle.choose(app,style);
        new HomeStore(app).reduceMotion(true);
        nav.replace(Arrays.asList("games","pcstream","library","home"),"pcstream");
        nav.rename("pcstream","我的电脑");
        runtime.setMode(STREAM_DISCOVERY,OFF);
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=controller.get();
        idle();
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        idle();
        boolean classic=style==AppleTvStyle.CLASSIC;
        prefix=classic?"material:":"pcstream:";
        View root=home.getWindow().getDecorView();
        AmbientFoundationTest.draw(root,1920,1080).recycle();
        idle();
        pane=root.findViewWithTag(classic?"material:page-pcstream":"pcstream:page");
        assertNotNull(pane);
        assertNull(connection());
        assertEquals("打开功能管理",button("retry").getText().toString());
        TextView state=ReflectionHelpers.getField(pane,"state");
        assertEquals(style==AppleTvStyle.TELEVISION?"设置 → 系统与关于 → 功能管理 → 电脑发现":
                "在「功能管理」中开启「电脑发现」即可搜索电脑。",state.getText().toString());
        if(style==AppleTvStyle.TELEVISION){
            Bitmap shot=AmbientFoundationTest.draw(root,1920,1080);
            AmbientFoundationTest.capture(shot,"tv-guide");shot.recycle();
        }
    }
    private View direct(String action)throws Exception{
        TextView origin=button(action);
        assertTrue(origin.requestFocusFromTouch());
        assertTrue(origin.performClick());idle();
        AlertDialog dialog=sheet();
        assertTrue(dialog.isShowing());
        View root=dialog.getWindow().getDecorView();
        TextView row=root.findViewWithTag("feature:stream.discovery");
        assertTrue(row.hasFocus());
        assertTrue(row.getText().toString().startsWith("电脑发现　·　已关闭"));
        assertNull(connection());
        assertEquals(OFF,runtime.mode(STREAM_DISCOVERY));
        if(AppleTvStyle.television(app)){
            Bitmap shot=AmbientFoundationTest.draw(root,1920,1080);
            AmbientFoundationTest.capture(shot,"tv-feature");shot.recycle();
        }
        return row;
    }
    @After public void close(){
        if(controller!=null){
            if(sheet()!=null)sheet().dismiss();
            controller.pause().stop().destroy();idle();
            assertNotEquals(IN_USE,runtime.state(STREAM_DISCOVERY));
        }
    }
    private void cancel(int style,String action)throws Exception{
        open(style);
        Map<String,?> before=prefs();
        direct(action);
        AlertDialog first=sheet();
        button(action).performClick();idle();assertSame(first,sheet());
        first.cancel();idle();
        assertNull(sheet());
        assertEquals(DISABLED,runtime.state(STREAM_DISCOVERY));
        assertNull(connection());
        assertTrue(button(action).hasFocus());
        assertEquals(before,prefs());
    }
    @Test public void tvCancelGuide()throws Exception{cancel(AppleTvStyle.TELEVISION,"retry");}
    @Test public void tvCancelAdd()throws Exception{cancel(AppleTvStyle.TELEVISION,"add");}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterGuide()throws Exception{cancel(AppleTvStyle.POSTER,"retry");}
    @Test public void classicAdd()throws Exception{cancel(AppleTvStyle.CLASSIC,"add");}
    private void enable(String action)throws Exception{
        open(AppleTvStyle.TELEVISION);
        Map<String,?> before=prefs();
        View origin=button(action);
        direct(action).performClick();idle();
        assertNull(sheet());
        assertSame(origin,button(action));
        assertTrue(origin.hasFocus());
        assertEquals(ON_DEMAND,runtime.mode(STREAM_DISCOVERY));
        assertEquals(IN_USE,runtime.state(STREAM_DISCOVERY));
        assertNotNull(connection());
        assertEquals("重新搜索",button("retry").getText().toString());
        TextView title=ReflectionHelpers.getField(pane,"title");
        assertEquals("寻找局域网电脑",title.getText().toString());
        assertEquals(before,prefs());
        pane.setVisibility(View.GONE);idle();
        assertNull(connection());assertEquals(IDLE,runtime.state(STREAM_DISCOVERY));
    }
    @Test public void enableFromGuide()throws Exception{enable("retry");}
    @Test public void enableFromAdd()throws Exception{enable("add");}
    @Test public void hiddenPaneDoesNotBindOrRestoreHiddenTab()throws Exception{
        open(AppleTvStyle.TELEVISION);
        View row=direct("retry");
        pane.setVisibility(View.GONE);
        nav.remove("pcstream");
        Map<String,?> hidden=prefs();
        row.performClick();idle();
        assertEquals(ON_DEMAND,runtime.mode(STREAM_DISCOVERY));
        assertNull(connection());
        assertEquals(hidden,prefs());
        assertFalse(nav.pages().contains("pcstream"));
    }
    @Test public void normalFeatureSheetStaysOpenAndHiddenTabStaysHidden()throws Exception{
        open(AppleTvStyle.TELEVISION);
        pane.setVisibility(View.GONE);
        nav.remove("pcstream");
        Map<String,?> hidden=prefs();
        ReflectionHelpers.callInstanceMethod(home,"showFeatures");
        idle();
        View row=sheet().getWindow().getDecorView().findViewWithTag("feature:stream.discovery");
        assertTrue(row.hasFocus());row.performClick();idle();
        assertTrue(sheet().isShowing());assertEquals(ON_DEMAND,runtime.mode(STREAM_DISCOVERY));
        assertNull(connection());assertEquals(hidden,prefs());
    }
    @Test public void failedCommitIdentifiesHostPhone()throws Exception{
        SharedPreferences.Editor failed=(SharedPreferences.Editor)Proxy.newProxyInstance(
            getClass().getClassLoader(),new Class[]{SharedPreferences.Editor.class},
            (proxy,m,args)->m.getName().equals("commit")?false:proxy);
        SharedPreferences store=(SharedPreferences)Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class[]{SharedPreferences.class},(proxy,m,args)->m.getName().equals("edit")?failed:
                m.invoke(app.getSharedPreferences("fake",0),args));
        TvDesktop desktop=new TvDesktop(new ContextWrapper(app){
            @Override public SharedPreferences getSharedPreferences(String s,int mode){return store;}
        });
        Bitmap icon=Bitmap.createBitmap(4,4,Bitmap.Config.ARGB_8888);
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        assertTrue(icon.compress(Bitmap.CompressFormat.PNG,100,bytes));icon.recycle();
        String data=android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
        PhoneSetupConfig.InputError error=assertThrows(PhoneSetupConfig.InputError.class,
            ()->desktop.saveStyle("sample","示例",data));
        assertEquals("保存失败，请检查运行悦伴的手机存储空间",error.getMessage());
    }
    @Test public void invalidIconStillHasSpecificError()throws Exception{
        TvDesktop desktop=new TvDesktop(app);
        assertEquals("图标无效，请重新选择图片",assertThrows(PhoneSetupConfig.InputError.class,
            ()->desktop.saveStyle("sample","示例","abc")).getMessage());
    }
}
