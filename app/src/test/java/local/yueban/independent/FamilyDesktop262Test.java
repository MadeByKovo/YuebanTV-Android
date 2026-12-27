package local.yueban.independent;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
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
        shadows={TvPoster227Test.WindowFocusShadow.class, FamilyDesktop262Test.VisibleProfile.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class FamilyDesktop262Test {
    // Exercise the retained 262 UI in isolation. HiddenFamily263Test checks the shipped setting.
    @org.robolectric.annotation.Implements(value=FamilyMode.class,isInAndroidSdk=false)
    public static class VisibleProfile {
        @org.robolectric.annotation.Implementation protected static boolean visible(){return true;}
    }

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
    private String app(int n){return "family:app:"+id(n);}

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
    private void start()throws Exception{
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(context,HomeActivity.class);
        controller=Robolectric.buildActivity(HomeActivity.class,intent).setup().visible().windowFocusChanged(true);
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
    private TextView label(View v){
        if(v instanceof TextView && ((TextView)v).getText().length()>0)return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView text=label(group.getChildAt(i));
                if(text!=null)return text;
            }
        }
        return null;
    }
    private void capture(String name)throws Exception{
        String output=System.getenv("O");
        if(output==null || output.isEmpty())return;
        File folder=new File(output,"family-preview");
        assertTrue(folder.mkdirs() || folder.isDirectory());
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try(FileOutputStream file=new FileOutputStream(new File(folder,name+".png"))){
            decor().draw(new Canvas(bitmap));
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,file));
        }finally{bitmap.recycle();}
    }
    private AlertDialog dialog(String title)throws Exception{
        settle();
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);
        assertTrue(d.isShowing());
        ArrayList<View> matches=new ArrayList<>();
        d.getWindow().getDecorView().findViewsWithText(matches,title,View.FIND_VIEWS_WITH_TEXT);
        assertTrue(title,matches.stream().anyMatch(v->v instanceof TextView &&
                title.contentEquals(((TextView)v).getText())));
        assertNotNull(d.getListView());
        return d;
    }
    private void choose(AlertDialog d,int index){
        ListView rows=d.getListView();
        assertTrue(rows.performItemClick(rows.getChildAt(index-rows.getFirstVisiblePosition()),
                index,rows.getItemIdAtPosition(index)));
    }
    private void button(AlertDialog d,int which,String text)throws Exception{
        assertEquals(text,d.getButton(which).getText().toString());
        assertTrue(d.getButton(which).performClick());
        settle();
    }
    private AlertDialog changeFamilyDraft()throws Exception{
        AlertDialog editor=dialog("长辈模式");
        ListView rows=editor.getListView();
        assertTrue(rows.getItemAtPosition(0).toString().startsWith("选择应用"));
        String size=rows.getItemAtPosition(1).toString();
        assertTrue(size.contains("字号"));
        choose(editor,0);
        AlertDialog picker=dialog("选择应用");
        ListView apps=picker.getListView();
        assertEquals(ListView.CHOICE_MODE_MULTIPLE,apps.getChoiceMode());
        if(!apps.isItemChecked(0))choose(picker,0);
        assertTrue(apps.isItemChecked(0));
        button(picker,AlertDialog.BUTTON_POSITIVE,"确定");
        choose(dialog("长辈模式"),1);
        editor=dialog("长辈模式");
        assertNotEquals(size,editor.getListView().getItemAtPosition(1).toString());
        assertFalse(mode.enabled());
        assertFalse(mode.larger());
        assertTrue(mode.selected(AppCatalog.read(context)).isEmpty());
        return editor;
    }

    @Test public void defaultOffAndReachableFromFirstSettingsCategory()throws Exception{
        start();
        assertFalse(mode.enabled());
        assertNull(tag("family:root"));
        visible("home:shortcuts");
        ReflectionHelpers.callInstanceMethod(activity,"go",from(String.class,"settings"));
        settle();
        assertEquals("settings:category:0",focused());
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("setting:interface-style",focused());
        TvPosterSettings hub=ReflectionHelpers.getField(activity,"settingsHub");
        for(int i=1;i<hub.items.size() && !"setting:family".equals(focused());i++)key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("setting:family",focused());
        assertTrue(visible("setting:family").performClick());
        button(changeFamilyDraft(),AlertDialog.BUTTON_NEGATIVE,"取消");
        assertFalse(mode.enabled());
        assertFalse(mode.larger());
        assertTrue(mode.selected(AppCatalog.read(context)).isEmpty());
        assertNull(tag("family:root"));
    }

    @Test public void hubDraftAppliesSelectedAppsAndSizeImmediatelyOnEnable()throws Exception{
        start();
        ReflectionHelpers.callInstanceMethod(activity,"hubAction",from(String.class,"family"));
        button(changeFamilyDraft(),AlertDialog.BUTTON_POSITIVE,"开启");
        assertTrue(mode.enabled());
        assertTrue(mode.larger());
        List<AppCatalog.Entry> selection=mode.selected(AppCatalog.read(context));
        assertFalse(selection.isEmpty());
        visible("family:root");
        for(AppCatalog.Entry entry:selection)visible("family:app:"+entry.id());
        assertEquals("family:app:"+selection.get(0).id(),focused());
    }

    @Test public void focusLaunchBackAndExitLeaveOriginalDesktopUntouched()throws Exception{
        NavigationPreferences nav=new NavigationPreferences(context);
        nav.move("library",-1);
        nav.startup("home");
        List<String> pages=new ArrayList<>(nav.pages());
        desktop.lock(home.pins());
        List<String> locked=desktop.slots(),pins=home.pins();
        home.recordLaunch(id(7));
        List<String> recent=home.recent();
        Map<String,Long> times=home.recentTimes();
        activate(false,2,0,1,3,4,5);
        start();
        visible("family:root");
        visible("family:edit");
        visible("family:exit");
        assertNull(tag("home:shortcuts"));
        assertNull(tag(app(7)));
        assertEquals(app(2),focused());
        capture("landscape");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(app(0),focused());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        Intent launch=shadowOf(activity).getNextStartedActivity();
        assertNotNull(launch);
        assertEquals(ComponentName.unflattenFromString(id(0)),launch.getComponent());
        assertNull(shadowOf(activity).getNextStartedActivity());
        controller.pause().stop().restart().start().resume().visible().windowFocusChanged(true);
        settle();
        visible("family:root");
        key(KeyEvent.KEYCODE_BACK);
        assertTrue(mode.enabled());
        assertEquals("family:exit",focused());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(mode.enabled());
        assertNull(tag("family:root"));
        visible("home:shortcuts");
        assertEquals(pages,nav.pages());
        assertEquals("home",nav.startup());
        assertEquals(locked,desktop.slots());
        assertEquals(pins,home.pins());
        assertEquals(recent,home.recent());
        assertEquals(times,home.recentTimes());
    }

    @Test public void recreationUsesProfileSizeWithoutChangingGlobalScale()throws Exception{
        activate(false,2,0,1,3,4,5);
        int scale=ScreenPreferences.scale(context);
        start();
        float size=label(visible(app(2))).getTextSize();
        activate(true,2,0,1,3,4,5);
        controller.recreate();
        activity=controller.get();
        settle();
        assertEquals(app(2),focused());
        TextView title=label(visible(app(2)));
        assertNotNull(title);
        assertTrue(title.getTextSize()>size);
        assertEquals(scale,ScreenPreferences.scale(context));
        visible("family:edit");
        visible("family:exit");
        capture("larger");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(app(0),focused());
        width=1080;height=1920;
        RuntimeEnvironment.setQualifiers("zh-rCN-w540dp-h960dp-port-xhdpi-notouch-dpad");
        activity.onConfigurationChanged(activity.getResources().getConfiguration());
        settle();
        assertEquals(app(0),focused());
        visible("family:edit");
        visible("family:exit");
        assertEquals(scale,ScreenPreferences.scale(context));
    }

    @Test public void twoFullRowsScrollToLastAndBackWithStableFocus()throws Exception{
        activate(true,0,1,2,3,4,5,6,7);
        start();
        View sixth=visible(app(5));
        Rect bounds=new Rect();
        assertTrue(sixth.getGlobalVisibleRect(bounds));
        assertEquals(sixth.getHeight(),bounds.height());
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(app(5),focused());
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(app(7),focused());
        View last=visible(app(7));
        assertTrue(last.getGlobalVisibleRect(bounds));
        assertEquals(last.getHeight(),bounds.height());
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(app(7),focused());
        assertNull(tag("apps:open"));
        key(KeyEvent.KEYCODE_BACK);
        assertEquals("family:exit",focused());
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals("family:edit",focused());
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(app(0),focused());
        visible(app(0));
    }

    @Test public void editingActiveProfilePreservesCancelledChecksAndCanSaveByRemote()throws Exception{
        activate(true,2,1);
        start();
        key(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("family:edit",focused());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        choose(dialog("长辈模式"),0);
        AlertDialog picker=dialog("选择应用");
        ListView list=picker.getListView();
        assertEquals(2,list.getCheckedItemCount());
        choose(picker,0);
        picker.cancel();
        AlertDialog editor=dialog("长辈模式");
        assertTrue(editor.getListView().getItemAtPosition(0).toString().contains("2 个"));
        choose(editor,1);
        editor=dialog("长辈模式");
        assertTrue(mode.larger());
        assertTrue(editor.getListView().requestFocusFromTouch());
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(editor.getButton(AlertDialog.BUTTON_POSITIVE).isFocused());
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
        settle();
        assertTrue(mode.enabled());
        assertFalse(mode.larger());
        assertEquals(app(2),focused());
        visible(app(1));
        assertEquals(2,mode.selected(AppCatalog.read(context)).size());
    }

    @Test public void unavailableSelectionDoesNotFallBackToRegularPinsOrTrapUser()throws Exception{
        activate(true,2);
        desktop.hide(id(2),true);
        start();
        visible("family:root");
        assertNull(tag(app(2)));
        assertNull(tag(app(6)));
        visible("family:edit");
        assertTrue(visible("family:exit").performClick());
        settle();
        assertFalse(mode.enabled());
        assertNull(tag("family:root"));
        visible("home:shortcuts");
        assertTrue(desktop.hidden(id(2)));
    }

    @Test @Config(qualifiers="zh-rCN-w400dp-h860dp-port-xhdpi")
    public void portraitKeepsActionsAndRestoresNonDefaultStartup()throws Exception{
        width=800;height=1720;
        NavigationPreferences nav=new NavigationPreferences(context);
        nav.startup("library");
        activate(true,2,0,1,3,4,5,6,7);
        start();
        visible("family:root");
        visible(app(2));
        visible("family:edit");
        visible("family:exit");
        capture("portrait");
        assertTrue(visible("family:exit").performClick());
        settle();
        assertEquals("library",nav.startup());
        assertEquals("library",ReflectionHelpers.getField(activity,"page"));
        assertNull(tag("family:root"));
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void televisionProfileStaysOutOfOtherStyles()throws Exception{
        activate(true,2,0);
        AppleTvStyle.choose(context,AppleTvStyle.POSTER);
        start();
        assertNull(tag("family:root"));
        assertNull(tag("family:exit"));
        assertTrue(mode.enabled());
        AppleTvStyle.choose(context,AppleTvStyle.CLASSIC);
        ReflectionHelpers.callInstanceMethod(activity,"render");
        settle();
        assertNull(tag("family:root"));
        assertNull(tag("family:exit"));
        assertTrue(mode.enabled());
    }
}
