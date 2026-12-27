package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class PhoneOrder246Test {
    Context app;
    PhoneSetupConfig config;
    HomeStore home;
    TvDesktop desk;
    List<String> ids=new ArrayList<>(), moved=new ArrayList<>();
    @Before public void start(){
        app=RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(app,2);
        config=new PhoneSetupConfig(app);
        home=new HomeStore(app);
        desk=new TvDesktop(app);
        List<ResolveInfo> launchers=new ArrayList<>();
        for(int i=0;i<7;i++){
            String name="local.order"+i;
            ResolveInfo r=new ResolveInfo();
            ActivityInfo a=r.activityInfo=new ActivityInfo();
            a.applicationInfo=new ApplicationInfo();
            a.packageName=a.applicationInfo.packageName=name;
            a.name=name+".Main";
            a.enabled=a.exported=true;
            r.nonLocalizedLabel=name;
            launchers.add(r);
            ids.add(new ComponentName(name,a.name).flattenToString());
        }
        Shadows.shadowOf(app.getPackageManager()).setResolveInfosForIntent(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),launchers);
        home.pins(ids);
        moved.addAll(ids);
        moved.add(0,moved.remove(5));
    }
    JSONObject order()throws Exception{return config.remoteState().getJSONObject("order");}
    JSONObject draft()throws Exception{return new JSONObject().put("pins",new JSONArray(moved)).put("version",order().getString("version"));}
    JSONObject art()throws Exception{return new JSONObject().put("id",moved.get(0)).put("name","客厅");}
    String icon(int color){
        Bitmap bitmap=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG,100,data);
        bitmap.recycle();
        return Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP);
    }
    void reject(JSONObject data)throws Exception{
        try{config.saveApps(data,true);fail();}catch(PhoneSetupConfig.InputError expected){}
    }
    @Test public void autoSixthToFirstWithArtReopens()throws Exception{
        assertFalse(order().getBoolean("locked"));
        JSONObject result=config.saveApps(draft().put("appearance",art().put("icon",icon(Color.RED))),true);
        JSONObject fresh=new PhoneSetupConfig(app).remoteState();
        assertEquals(result.getString("version"),fresh.getJSONObject("order").getString("version"));
        assertEquals(new JSONArray(moved).toString(),fresh.getJSONArray("pins").toString());
        assertEquals("客厅",new TvDesktop(app).alias(moved.get(0)));
        assertTrue(desk.customIcon(moved.get(0)));
        JSONObject images=config.handle("appIcons",new JSONObject().put("ids",new JSONArray().put(moved.get(0))));
        assertTrue(images.getJSONObject("icons").getString(moved.get(0)).startsWith("data:image/png;base64,"));
    }
    @Test public void lockedDefaultKeepsOrder()throws Exception{
        desk.lock(ids);
        config.handle("apps",draft());
        assertEquals(ids.subList(0,6),desk.slots());
        assertEquals(moved,home.pins());
    }
    @Test public void lockedSyncPreservesGaps()throws Exception{
        List<String> locked=new ArrayList<>(ids.subList(0,6));
        locked.set(2,"missing/app");
        desk.lock(locked);
        desk.hide(ids.get(1),true);
        assertTrue(order().getJSONArray("slots").isNull(1));
        assertTrue(order().getJSONArray("slots").isNull(2));
        config.saveApps(draft().put("positions",new JSONArray(Arrays.asList(ids.get(5),ids.get(0),ids.get(3),ids.get(4)))),true);
        assertEquals(Arrays.asList(ids.get(5),ids.get(1),"missing/app",ids.get(0),ids.get(3),ids.get(4)),desk.slots());
        assertTrue(desk.locked());
    }
    @Test public void staleTvPinsRejectEntireEdit()throws Exception{
        JSONObject data=draft().put("appearance",art());
        home.pins(ids.subList(0,3));
        reject(data);
        assertEquals(ids.subList(0,3),home.pins());
        assertEquals("",desk.alias(moved.get(0)));
    }
    @Test public void lockAndPositionConflicts()throws Exception{
        JSONObject data=draft();desk.lock(ids);reject(data);
        data=draft();desk.reorder(moved.subList(0,6));reject(data);
        data=draft();desk.unlock();reject(data);
        assertEquals(ids,home.pins());
    }
    @Test public void staleAppearanceAndIconChange()throws Exception{
        JSONObject data=draft();
        desk.rename(ids.get(1),"新名称");
        reject(data);
        desk.saveStyle(ids.get(1),"新名称",icon(Color.RED));
        data=draft();
        desk.saveStyle(ids.get(1),"新名称",icon(Color.BLUE));
        reject(data);
        try{config.appStyle(art().put("version",data.getString("version")));fail();}catch(PhoneSetupConfig.InputError expected){}
        assertEquals(ids,home.pins());
    }
    @Test public void illegalReplacementsAndDuplicates()throws Exception{
        desk.lock(ids);
        reject(draft().put("positions",new JSONArray(ids.subList(1,7))));
        reject(draft().put("positions",new JSONArray(ids.subList(0,5)).put(ids.get(0))));
        reject(draft().put("positions",new JSONArray(ids.subList(0,5))));
        reject(new JSONObject().put("pins",new JSONArray()).put("positions",new JSONArray(ids.subList(0,6))));
        assertEquals(ids,home.pins());assertEquals(ids.subList(0,6),desk.slots());
    }
    @Test public void onlyPairedCanIncludeAppearance()throws Exception{
        try{config.handle("apps",draft().put("appearance",art()));fail();}catch(PhoneSetupConfig.InputError expected){}
        reject(draft().put("appearance",art().put("icon","malformed")));
        assertEquals(ids,home.pins());
    }
    @Test public void fallbackHonorsMediaAndHidden()throws Exception{
        home.media(ids.get(6));desk.hide(ids.get(0),true);
        JSONArray fallback=order().getJSONArray("fallback");
        assertEquals(ids.get(6),fallback.getString(0));
        assertFalse(fallback.toString().contains("local.order0"));
        assertEquals(6,fallback.length());
    }
    @Test public void iconRequestIsBoundedAndScoped()throws Exception{
        for(JSONArray bad:Arrays.asList(new JSONArray().put("unknown"),new JSONArray(ids).put(ids.get(0)),
                new JSONArray(ids).put("a").put("b").put("c").put("d"))){
            try{config.handle("appIcons",new JSONObject().put("ids",bad));fail();}catch(PhoneSetupConfig.InputError expected){}
        }
    }
    @Test public void otherStyleLeavesTvAlone()throws Exception{
        desk.lock(ids);
        JSONObject data=draft();AppleTvStyle.choose(app,0);reject(data);
        assertFalse(order().has("slots"));
        reject(draft().put("positions",new JSONArray(ids.subList(0,6))));
        config.handle("apps",draft());
        assertEquals(moved,home.pins());
        assertEquals(ids.subList(0,6),desk.slots());
    }
    @Test public void bothPagesBundleOrderScriptUnderCsp()throws Exception{
        for(String name:Arrays.asList("phone-setup.html","phone-remote.html")){
            String html=PhoneSetupServer.orderPage(app,name);
            assertTrue(html.contains("const phoneOrder="));
            assertFalse(html.contains("<!--PHONE_ORDER-->"));
            assertTrue(PhoneSetupServer.scriptPolicy(html.getBytes("UTF-8")).split(" ").length>=2);
        }
    }
}
