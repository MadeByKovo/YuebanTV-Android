package local.yueban.independent;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/** Launch and navigate the actual television home using simulated apps and keys. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",
        shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HiddenFamily263Test {
    private static final String[] TITLES={"相册","音乐","电视直播","相机","天气","电影","电台","日历"};
    private final Context context=RuntimeEnvironment.getApplication();
    private final FamilyMode mode=new FamilyMode(context);
    private final HomeStore home=new HomeStore(context);
    private final TvDesktop desktop=new TvDesktop(context);
    private ActivityController<HomeActivity> controller;
    private HomeActivity activity;
    private int width=1920,height=1080;

    private String id(int n){
        String pkg="fixture.tv.family"+n;
        return new ComponentName(pkg,pkg+".Main").flattenToString();
    }

    @Before public void setup(){
        ReflectionHelpers.setStaticField(PhoneRemoteHost.class,"instance",null);
        AppleTvStyle.choose(context,AppleTvStyle.TELEVISION);
        home.reduceMotion(true);
        for(int n=0;n<TITLES.length;n++){
            ComponentName component=ComponentName.unflattenFromString(id(n));
            ActivityInfo a=new ActivityInfo();
            a.packageName=component.getPackageName();
            a.name=component.getClassName();
            a.exported=a.enabled=true;
            a.applicationInfo=new ApplicationInfo();
            a.applicationInfo.packageName=a.packageName;
            a.applicationInfo.enabled=true;
            PackageInfo pkg=new PackageInfo();
            pkg.applicationInfo=a.applicationInfo;
            pkg.packageName=a.packageName;
            pkg.activities=new ActivityInfo[]{a};
            shadowOf(context.getPackageManager()).installPackage(pkg);
            ResolveInfo info=new ResolveInfo();
            info.activityInfo=a;
            info.nonLocalizedLabel=TITLES[n];
            shadowOf(context.getPackageManager()).addResolveInfoForIntent(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),info);
        }
        home.pins(Arrays.asList(id(6),id(5),id(4),id(3),id(2),id(1)));
    }
    private void activate(boolean larger,int... indices){
        LinkedHashSet<String> selection=new LinkedHashSet<>();
        for(int n:indices)selection.add(id(n));
        List<AppCatalog.Entry> catalog=AppCatalog.read(context);
        assertTrue(mode.activate(catalog,selection,larger));
        assertEquals(selection.size(),mode.selected(catalog).size());
    }
    private void start(Bundle state)throws Exception{
        assertFalse(FamilyMode.visible());
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(context,HomeActivity.class);
        controller=Robolectric.buildActivity(HomeActivity.class,intent).create(state).start().resume().visible().windowFocusChanged(true);
        activity=controller.get();
        settle();
    }
    @After public void close(){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        if(d!=null && d.isShowing())d.dismiss();
        if(controller!=null)controller.pause().stop().destroy();
    }
    private View decor(){return activity.getWindow().getDecorView();}
    private void settle()throws Exception{
        ExecutorService worker=ReflectionHelpers.getField(activity,"worker");
        for(int i=0;i<3;i++){
            shadowOf(Looper.getMainLooper()).idle();
            worker.submit(()->{}).get(5,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            decor().measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            decor().layout(0,0,width,height);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }
    private void key(int code)throws Exception{
        long t=SystemClock.uptimeMillis();
        activity.dispatchKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,code,0));
        activity.dispatchKeyEvent(new KeyEvent(t,t+1,KeyEvent.ACTION_UP,code,0));
        shadowOf(Looper.getMainLooper()).idleFor(80,TimeUnit.MILLISECONDS);
        settle();
    }
    private View tag(String name){return decor().findViewWithTag(name);}
    private View visible(String name){
        View item=tag(name);
        assertNotNull(name,item);
        assertTrue(name,item.isShown() && item.getGlobalVisibleRect(new Rect()));
        return item;
    }
    private String focused(){
        assertNotNull(activity.getCurrentFocus());
        return String.valueOf(activity.getCurrentFocus().getTag());
    }
    private Map<String,?> profile(){
        return context.getSharedPreferences("tv_family_mode",Context.MODE_PRIVATE).getAll();
    }
    private void hidden(){
        assertNull(ReflectionHelpers.getField(activity,"familyMode"));
        assertNull(tag("family:root"));
        assertNull(tag("family:edit"));
        assertNull(tag("family:exit"));
        assertNull(tag("setting:family"));
    }
    @Test public void enabledProfileLeftUntouchedOnHomeAndRecreation()throws Exception{
        activate(true,4,1,3);
        assertTrue(mode.enabled() && mode.larger());
        Map<String,?> saved=profile();
        desktop.lock(home.pins());
        List<String> slots=desktop.slots(),pins=home.pins();
        start(null);
        visible("home:shortcuts");
        hidden();
        controller.recreate();
        activity=controller.get();
        settle();
        visible("home:shortcuts");
        hidden();
        assertEquals(saved,profile());
        assertEquals(slots,desktop.slots());
        assertEquals(pins,home.pins());
    }
    @Test public void suspendedFamilyHomeRespectsRegularStartupAndOrder()throws Exception{
        NavigationPreferences nav=new NavigationPreferences(context);
        nav.move("library",-1);
        nav.startup("library");
        List<String> pages=nav.pages();
        activate(false,0,1);
        Map<String,?> saved=profile();
        Bundle state=new Bundle();
        state.putString("familyFocus","family:edit");
        state.putString("page","home");
        start(state);
        assertEquals("library",ReflectionHelpers.getField(activity,"page"));
        assertEquals(pages,nav.pages());
        assertEquals("library",nav.startup());
        hidden();
        assertEquals(saved,profile());
    }
    @Test public void regularHomeStateWithoutFamilyFocusStillRestores()throws Exception{
        NavigationPreferences nav=new NavigationPreferences(context);
        nav.startup("library");
        Bundle state=new Bundle();
        state.putString("page","home");
        start(state);
        visible("home:shortcuts");
        hidden();
        assertEquals("library",nav.startup());
        assertTrue(profile().isEmpty());
    }
    private void rows(){
        TvPosterSettings hub=ReflectionHelpers.getField(activity,"settingsHub");
        String[] ids={"interface-style","apps","dock","visibility","navigation","overview-info","controls"};
        assertEquals(ids.length,hub.items.size());
        for(int i=0;i<ids.length;i++)assertEquals("setting:"+ids[i],hub.items.get(i).getTag());
        hidden();
    }
    @Test public void originalRowsReachableWithNoEditorOrBlankSlot()throws Exception{
        start(null);
        ReflectionHelpers.callInstanceMethod(activity,"go",from(String.class,"settings"));
        settle();
        rows();
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("setting:interface-style",focused());
        for(int i=0;i<6;i++)key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("setting:controls",focused());
        AlertDialog previous=ShadowAlertDialog.getLatestAlertDialog();
        assertNull(ReflectionHelpers.callInstanceMethod(activity,"hubValue",from(String.class,"family")));
        ReflectionHelpers.callInstanceMethod(activity,"hubAction",from(String.class,"family"));
        settle();
        assertSame(previous,ShadowAlertDialog.getLatestAlertDialog());
        assertEquals("setting:controls",focused());
        assertTrue(profile().isEmpty());
        hidden();
    }
    private void restoredSettings(String fromRow)throws Exception{
        activate(true,2,5);
        Map<String,?> saved=profile();
        Bundle s=new Bundle(),state=new Bundle();
        s.putInt("hub.group",0);
        s.putString("hub.item.0",fromRow);
        s.putInt("hub.item.0.offset",9999);
        s.putBoolean("hub.content",true);
        state.putBundle("settingsState",s);
        state.putString("page","settings");
        start(state);
        rows();
        shadowOf(Looper.getMainLooper()).idleFor(250,TimeUnit.MILLISECONDS);
        settle();
        assertEquals("setting:interface-style",focused());
        visible("setting:interface-style");
        Bundle restored=ReflectionHelpers.getField(activity,"settingsState");
        assertEquals("interface-style",restored.getString("hub.item.0"));
        if("family".equals(fromRow))assertNotEquals(9999,restored.getInt("hub.item.0.offset"));
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("setting:apps",focused());
        assertEquals(saved,profile());
    }
    @Test public void restoredWideSettingsControl()throws Exception{
        restoredSettings("interface-style");
    }
    @Test public void restoredWideSettingsDropWithdrawnRowAndOffset()throws Exception{
        restoredSettings("family");
    }
    @Test @Config(qualifiers="zh-rCN-w400dp-h860dp-port-xhdpi-notouch-dpad")
    public void restoredPortraitSettingsDropWithdrawnRowAndOffset()throws Exception{
        width=800;height=1720;
        restoredSettings("family");
    }
}
