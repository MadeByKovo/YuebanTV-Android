package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad",shadows=TvPoster227Test.WindowFocusShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class DesktopTransfer256Test {
    private final String a="com.one/com.one.Main",b="com.two/com.two.Main";
    private final Uri uri=Uri.parse("content://documents/desktop.json");
    private Context ctx;
    private TvDesktop tv;
    private DesktopMigration store;
    private NavigationPreferences nav;
    private ActivityController<HomeActivity> controller;
    private HomeActivity home;

    @Before public void setup(){
        ctx=RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
        nav=new NavigationPreferences(ctx,true);
        tv=new TvDesktop(ctx);
        store=new DesktopMigration(ctx,nav);
    }
    @After public void close(){if(controller!=null)controller.pause().stop().destroy();}
    private String image(){
        Bitmap bitmap=Bitmap.createBitmap(40,32,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.GREEN);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes));
        bitmap.recycle();
        return android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
    }
    private DesktopLayoutFile parse(String raw)throws Exception{return DesktopLayoutFile.parse(raw,nav.options());}
    private DesktopLayoutFile sample()throws Exception {
        DesktopLayoutFile f=new DesktopLayoutFile();
        f.pages.addAll(Arrays.asList("library","home"));f.start="library";
        f.names.put("library","放映室");
        f.count=5;f.slots.addAll(Arrays.asList(b,a));
        f.aliases.put(a,"家中电视");f.icons.put(a,image());
        return parse(f.encode());
    }
    private void reject(String raw)throws Exception {
        String before=store.snapshot();
        assertThrows(IOException.class,()->parse(raw));
        assertEquals(before,store.snapshot());assertNull(store.previous());
    }
    @Test public void roundTripUndoRetainsFolderHiddenPinsAndStyle()throws Exception {
        DrawerFolders groups=new DrawerFolders(ctx);groups.enable(true);
        groups.assign("视频",Arrays.asList(a,b),new boolean[]{true,true});
        HomeStore pins=new HomeStore(ctx);pins.pins(Arrays.asList(a,b));
        tv.hide(a,true);tv.shape(2);tv.rename(b,"旧名称");tv.count(7);
        String before=store.snapshot();
        DesktopLayoutFile f=sample();
        DesktopMigration.Plan plan=store.prepare(f,false);
        assertEquals(before,store.snapshot());assertNull(store.previous());
        assertTrue(store.apply(plan).startsWith("桌面已导入"));
        assertEquals(f.encode(),store.snapshot());assertEquals("放映室",nav.displayName("library"));
        assertEquals(5,tv.count());assertEquals(Arrays.asList(b,a),tv.slots());
        assertEquals("家中电视",tv.alias(a));assertEquals(f.icons.get(a),tv.encodedIcon(a));
        assertEquals(2,tv.shape());assertTrue(tv.hidden(a));assertEquals("视频",groups.group(a));
        assertEquals(Arrays.asList(a,b),pins.pins());
        DesktopMigration again=new DesktopMigration(ctx,new NavigationPreferences(ctx,true));
        assertEquals(before,again.previous());
        assertTrue(again.apply(again.prepare(parse(again.previous()),true)).startsWith("已恢复"));
        assertNull(again.previous());assertEquals(before,again.snapshot());assertFalse(tv.locked());
        assertEquals("旧名称",tv.alias(b));assertFalse(tv.customIcon(a));assertEquals("视频",groups.group(b));
    }
    @Test public void onlyAllowedDataIsExported()throws Exception {
        for(String pref:Arrays.asList("poster_tv_desktop","home","home_navigation","drawer_groups_v1","desktop_transfer","phone_remote"))
            ctx.getSharedPreferences(pref,0).edit().putString("token","NEVER_COPY").putString("account","NEVER_COPY")
                    .putString("pairing","NEVER_COPY").putString("permission","NEVER_COPY").apply();
        tv.hide("hidden.id/Hidden",true);tv.rename(a,"中文");tv.lock(Arrays.asList(a,b));
        String data=store.snapshot();assertFalse(data.contains("NEVER_COPY"));assertFalse(data.contains("hidden.id"));
        assertEquals(8,new JSONObject(data).length());assertEquals(data,parse(data).encode());
        assertEquals("中文",parse(data).aliases.get(a));
    }
    @Test public void stalePreviewAndRepeatDoNotOverwritePhoneEdits()throws Exception {
        DesktopMigration.Plan p=store.prepare(sample(),false);
        tv.rename(a,"手机改名");assertTrue(store.apply(p).contains("重新预览"));assertNull(store.previous());
        assertEquals("手机改名",tv.alias(a));assertFalse(tv.locked());
        p=store.prepare(sample(),false);nav.rename("home","新栏目");
        assertTrue(store.apply(p).contains("重新预览"));assertEquals("新栏目",nav.displayName("home"));
        p=store.prepare(sample(),false);store.apply(p);
        assertTrue(store.apply(p).contains("重新预览"));
        assertTrue(store.apply(store.prepare(sample(),false)).contains("相同"));
        assertNotNull(store.previous());
    }
    @Test public void preserveHiddenClassicAndUnlockedDeviceCount()throws Exception {
        SharedPreferences saved=ctx.getSharedPreferences("home_navigation",0);
        saved.edit().putString("pages","home,classic,library").putString("startup","classic").apply();
        tv.count(8);tv.lock(Arrays.asList(a,b));
        DesktopLayoutFile f=sample();f.slots.clear();f.start="home";
        store.apply(store.prepare(f,false));
        assertEquals(8,tv.count());assertFalse(tv.locked());assertEquals(f.pages,nav.pages());
        assertEquals("home",nav.startup());assertTrue(saved.getString("pages","").contains("classic"));
        assertEquals("classic",saved.getString("startup",""));
    }
    @Test public void missingAndHiddenAreDistinguishedInPreview()throws Exception {
        DesktopMigration.Plan p=store.prepare(sample(),false);
        String text=DesktopTransfer.describe(p,Collections.singletonMap(a,"应用甲"),Collections.singleton(a));
        assertTrue(text.contains("缺少 1"));assertTrue(text.contains("未安装 · com.two"));
        assertTrue(text.contains("应用甲（本机隐藏）"));assertTrue(text.contains("家中电视"));
        assertTrue(text.contains("放映室"));assertTrue(text.contains("5 个位置"));
        assertTrue(text.contains("自选图"));assertFalse(text.contains(p.target.icons.get(a)));
        assertEquals(p.before,store.snapshot());
    }
    @Test public void malformedUnknownAndDuplicateValuesFailClosed()throws Exception {
        String raw=sample().encode();
        for(String bad:new String[]{"",raw+"{}",raw.substring(0,raw.length()-2),new JSONObject(raw).put("format","yueban.desktop/2").toString(),
            "{\"start\":\"library\","+raw.substring(1),new JSONObject(raw).put("auth","x").toString(),
            new JSONObject(raw).put("start","games").toString(),new JSONObject(raw).put("count","5").toString(),
            new JSONObject(raw).put("count",9).toString(),new JSONObject(raw).put("pages",new JSONArray()).toString(),
            new JSONObject(raw).put("pages",new JSONArray(Arrays.asList("classic","library"))).toString(),
            new JSONObject(raw).put("slots",new JSONArray(Arrays.asList(a,a))).toString(),
            new JSONObject(raw).put("slots",new JSONArray(Arrays.asList("file:///bad"))).toString(),
            new JSONObject(raw).put("aliases",new JSONObject().put(a,"第一行\n第二行")).toString(),
            new JSONObject(raw).put("icons",new JSONObject().put(a,"invalid")).toString()}){assertNotEquals(raw,bad);reject(bad);}
    }
    @Test public void sizeEncodingAndImageLimits()throws Exception {
        assertThrows(IOException.class,()->DesktopLayoutFile.read(new ByteArrayInputStream(new byte[DesktopLayoutFile.LIMIT+1]),nav.options()));
        assertThrows(IOException.class,()->DesktopLayoutFile.read(new ByteArrayInputStream(new byte[]{-1,-2}),nav.options()));
        DesktopLayoutFile f=sample();
        String icon=f.icons.get(a);for(int i=0;i<24;i++)f.icons.put("pkg."+i+"/Main",icon);
        reject(f.encode());f.icons.remove(a);assertEquals(24,parse(f.encode()).icons.size());
        f.aliases.put(a,"1234567890123456789012345");reject(f.encode());
    }
    private void waitUi()throws Exception{
        java.lang.reflect.Field field=HomeActivity.class.getDeclaredField("worker");field.setAccessible(true);
        for(int i=0;i<3;i++){
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ((ExecutorService)field.get(home)).submit(()->{}).get(12,TimeUnit.SECONDS);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void launch()throws Exception{
        new HomeStore(ctx).reduceMotion(true);
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(ctx,HomeActivity.class);
        controller=Robolectric.buildActivity(HomeActivity.class,intent).setup().visible().windowFocusChanged(true);
        home=controller.get();waitUi();
    }
    private AlertDialog latest()throws Exception{
        waitUi();AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();assertTrue(dialog.isShowing());
        View panel=dialog.getWindow().getDecorView();
        panel.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.AT_MOST));
        panel.layout(0,0,panel.getMeasuredWidth(),panel.getMeasuredHeight());
        return dialog;
    }
    private AlertDialog menu()throws Exception {
        java.lang.reflect.Method m=HomeActivity.class.getDeclaredMethod("openShortSettings",String.class);
        m.setAccessible(true);m.invoke(home,"dock");waitUi();
        Dialog sheet=ShadowDialog.getLatestDialog();
        View root=sheet.getWindow().getDecorView();assertNotNull(root.findViewWithTag("sheet:应用文件夹"));
        assertTrue(root.findViewWithTag("sheet:桌面迁移").performClick());
        return latest();
    }
    private void choose(AlertDialog d,int index)throws Exception{
        ListView items=d.getListView();assertTrue(items.performItemClick(items.getChildAt(index),index,items.getItemIdAtPosition(index)));waitUi();
    }
    private void send(int code,int result,Uri source)throws Exception{
        home.onActivityResult(code,result,source==null?null:new Intent().setData(source));waitUi();
    }
    private ShadowActivity.IntentForResult picker(int code){
        ShadowActivity.IntentForResult choice;
        while((choice=Shadows.shadowOf(home).getNextStartedActivityForResult())!=null)if(choice.requestCode==code)return choice;
        throw new AssertionError("no picker");
    }
    @Test public void realSettingsEntryExportAndPickerCancellation()throws Exception{
        launch();String before=store.snapshot();
        AlertDialog first=menu();assertEquals(2,first.getListView().getCount());choose(first,0);
        assertTrue(latest().getButton(-1).performClick());waitUi();
        Intent out=picker(DesktopTransfer.EXPORT).intent;assertEquals(Intent.ACTION_CREATE_DOCUMENT,out.getAction());
        assertEquals("application/json",out.getType());assertTrue(out.hasCategory(Intent.CATEGORY_OPENABLE));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        Shadows.shadowOf(home.getContentResolver()).registerOutputStream(uri,bytes);
        send(DesktopTransfer.EXPORT,Activity.RESULT_OK,uri);assertEquals(before,bytes.toString("UTF-8"));
        choose(menu(),1);Intent in=picker(DesktopTransfer.IMPORT).intent;assertEquals(Intent.ACTION_OPEN_DOCUMENT,in.getAction());
        send(DesktopTransfer.IMPORT,Activity.RESULT_CANCELED,null);assertEquals(before,store.snapshot());assertNull(store.previous());
    }
    @Test public void realPreviewCancelConfirmUndoAndLongList()throws Exception{
        launch();String before=store.snapshot();
        DesktopLayoutFile f=sample();for(int i=0;i<48;i++)f.aliases.put("pkg."+i+"/Main","示例"+i);
        byte[] data=f.encode().getBytes(StandardCharsets.UTF_8);
        Shadows.shadowOf(home.getContentResolver()).registerInputStreamSupplier(uri,()->new ByteArrayInputStream(data));
        send(DesktopTransfer.IMPORT,Activity.RESULT_OK,uri);AlertDialog d=latest();
        assertEquals(before,store.snapshot());assertNull(store.previous());
        assertEquals("确认导入",d.getButton(-1).getText().toString());
        assertTrue(d.getButton(-2).hasFocus());
        View view=d.findViewById(android.R.id.message);assertTrue(((TextView)view).getText().toString().contains("缺少"));
        while(!(view instanceof ScrollView))view=(View)view.getParent();
        assertTrue(view.canScrollVertically(1));d.dispatchKeyEvent(new KeyEvent(0,KeyEvent.KEYCODE_DPAD_DOWN));assertTrue(view.getScrollY()>0);
        d.getButton(-2).performClick();waitUi();assertEquals(before,store.snapshot());assertNull(store.previous());
        send(DesktopTransfer.IMPORT,Activity.RESULT_OK,uri);latest().getButton(-1).performClick();waitUi();
        assertEquals(f.encode(),store.snapshot());assertEquals(before,store.previous());
        AlertDialog again=menu();assertEquals(3,again.getListView().getCount());choose(again,2);
        assertEquals("确认恢复",latest().getButton(-1).getText().toString());
        latest().getButton(-1).performClick();waitUi();assertEquals(before,store.snapshot());assertNull(store.previous());
    }
    @Test public void rejectedDocumentNeverOpensConfirmationOrChangesState()throws Exception{
        launch();String before=store.snapshot();
        send(DesktopTransfer.IMPORT,Activity.RESULT_OK,Uri.parse("file:///tmp/blocked"));
        assertTrue(ShadowToast.getTextOfLatestToast().contains("无法访问"));
        Shadows.shadowOf(home.getContentResolver()).registerInputStream(uri,new ByteArrayInputStream(new byte[]{1,2,3}));
        send(DesktopTransfer.IMPORT,Activity.RESULT_OK,uri);
        assertTrue(ShadowToast.getTextOfLatestToast().contains("无法读取"));assertEquals(before,store.snapshot());assertNull(store.previous());
    }
}
