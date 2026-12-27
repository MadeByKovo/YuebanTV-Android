package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class DesktopStyle265Test {
    Context app;
    SharedPreferences prefs;
    PhoneSetupConfig config;
    @Before public void setup(){
        app=RuntimeEnvironment.getApplication();
        prefs=app.getSharedPreferences("home_appearance",0);
        config=new PhoneSetupConfig(app);
    }
    private JSONObject style()throws Exception{return new JSONObject().put("panel","style");}
    private void checkStyles(int row)throws Exception{
        JSONArray list=RemoteHostPanel.handle(app,style()).getJSONArray("options");
        assertEquals(2,list.length());
        for(int pos=0;pos<2;pos++){
            JSONObject option=list.getJSONObject(pos);
            assertEquals(pos==0?"卡片桌面":"极简桌面",option.getString("label"));
            assertEquals(pos==0?"material":"tv_poster",option.getString("id"));
            assertEquals(pos==row,option.getBoolean("selected"));
            assertTrue(option.getBoolean("enabled"));
            int id=AppleTvStyle.styleAt(pos);
            assertEquals(pos,AppleTvStyle.position(id));
            assertEquals(id,AppleTvStyle.parse(option.getString("id")));
        }
        assertEquals(list.getJSONObject(row).getString("id"),config.remoteState().getString("style"));
    }
    @Test public void defaultsEvenWithUnrelatedAppearancePreferences()throws Exception{
        assertEquals(2,AppleTvStyle.selected(app));
        prefs.edit().putInt("unrelated",17).commit();
        checkStyles(1);
        assertEquals(17,prefs.getInt("unrelated",-1));
        assertFalse(prefs.contains("tv_poster"));
        assertFalse(prefs.contains("apple_tv"));
        assertFalse(prefs.contains("material"));
    }
    @Test public void upgradeKeepsAllExplicitSelectionsAndDoesNotRewriteThem()throws Exception{
        for(int old:new int[]{0,1,2}){
            prefs.edit().putBoolean("material",old==0).putBoolean("apple_tv",old!=0)
                    .putBoolean("tv_poster",old==2).commit();
            var before=prefs.getAll();
            checkStyles(old==0?0:1);
            assertEquals(before,prefs.getAll());
        }
        prefs.edit().clear().putBoolean("apple_tv",false).putBoolean("material",false).commit();
        checkStyles(0);
    }
    @Test public void savingNavigationKeepsDormantPosterChoice()throws Exception{
        prefs.edit().putBoolean("material",false).putBoolean("apple_tv",true).putBoolean("tv_poster",false).commit();
        JSONObject state=config.remoteState();
        assertEquals("tv_poster",state.getString("style"));
        config.handle("home",state.put("pages",new JSONArray().put("home").put("games")).put("startup","games"));
        assertEquals("games",config.remoteState().getString("startup"));
        RemoteHostPanel.handle(app,style().put("value","tv_poster"));
        assertTrue(prefs.getBoolean("apple_tv",false));
        assertFalse(prefs.getBoolean("tv_poster",true));
        assertFalse(prefs.getBoolean("material",true));
        checkStyles(1);
    }
    @Test public void stalePosterWritesFailBeforeAnyOtherChange()throws Exception{
        AppleTvStyle.choose(app,AppleTvStyle.CLASSIC);
        JSONObject before=config.remoteState();
        JSONObject request=new JSONObject(before.toString()).put("style","apple")
                .put("startup","games").put("pages",new JSONArray().put("games"))
                .put("reduceMotion",!before.getBoolean("reduceMotion"));
        assertThrows(PhoneSetupConfig.InputError.class,()->config.handle("home",request));
        assertThrows(PhoneSetupConfig.InputError.class,()->RemoteHostPanel.handle(app,style().put("value","apple")));
        assertEquals(-1,AppleTvStyle.position(AppleTvStyle.POSTER));
        AppleTvStyle.choose(app,AppleTvStyle.POSTER);
        checkStyles(0);
        JSONObject after=config.remoteState();
        for(String k:new String[]{"pages","startup","reduceMotion","style"})
            assertEquals(k,before.get(k).toString(),after.get(k).toString());
    }
    @Test public void remoteSwitchUsesStableIdsInBothDirections()throws Exception{
        RemoteHostPanel.handle(app,style().put("value","material"));
        checkStyles(0);
        config.handle("home",config.remoteState().put("style","tv_poster"));
        checkStyles(1);
        assertTrue(prefs.getBoolean("tv_poster",false));
        config.handle("home",config.remoteState().put("style","classic"));
        checkStyles(0);
        RemoteHostPanel.handle(app,style().put("value","tv_poster"));
        checkStyles(1);
    }
}
