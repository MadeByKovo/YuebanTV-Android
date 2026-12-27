package local.yueban.independent;

import android.content.*;
import android.content.pm.ApplicationInfo;
import java.io.IOException;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class DesktopHistory264Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private final HomeStore store=new HomeStore(app);
    private final SharedPreferences prefs=app.getSharedPreferences("home",0);
    private final NavigationPreferences nav=new NavigationPreferences(app,true);
    private final DesktopMigration migration=new DesktopMigration(app,nav);
    private final TvDesktop tv=new TvDesktop(app);
    private final List<AppCatalog.Entry> apps=new ArrayList<>();
    private static final String ID="fixture.video/fixture.video.Main", MARKED="\u202a视频\u202c";

    private DesktopLayoutFile layout(String raw)throws Exception {
        return DesktopLayoutFile.parse(raw,nav.options());
    }
    @Test public void copiedLocalLabelsRemainPortableAndPreviewDoesNotWrite()throws Exception {
        SharedPreferences local=app.getSharedPreferences("poster_tv_desktop",0);
        local.edit().putString("name:"+ID,MARKED).putString("name:fixture.empty/Main","\u2066\u2069").commit();
        nav.rename("games","\u2067娱乐\u2069");
        DesktopLayoutFile copy=layout(migration.snapshot());
        assertEquals(Collections.singletonMap(ID,"视频"),copy.aliases);
        assertEquals("娱乐",copy.names.get("games"));
        copy.aliases.put(ID,"新名称");
        DesktopMigration.Plan plan=migration.prepare(copy,false);
        assertEquals(MARKED,tv.alias(ID));
        assertNull(migration.previous());
        assertTrue(migration.apply(plan).contains("已导入"));
        assertEquals("新名称",tv.alias(ID));
        assertEquals("视频",layout(migration.previous()).aliases.get(ID));
        assertTrue(migration.apply(migration.prepare(layout(migration.previous()),true)).contains("已恢复"));
        assertEquals("视频",tv.alias(ID));
        assertEquals("娱乐",nav.displayName("games"));
    }
    @Test public void existingBackupRestoresDespiteLaterPastedText()throws Exception {
        tv.rename(ID,"旧名称");
        DesktopLayoutFile imported=layout(migration.snapshot());
        imported.aliases.put(ID,"新名称");
        migration.apply(migration.prepare(imported,false));
        app.getSharedPreferences("poster_tv_desktop",0).edit().putString("name:"+ID,MARKED).commit();
        DesktopMigration.Plan plan=migration.prepare(layout(migration.previous()),true);
        assertTrue(migration.apply(plan).contains("已恢复"));
        assertEquals("旧名称",tv.alias(ID));
        assertNull(migration.previous());
    }
    @Test public void externalLabelsStillRejectedAndExistingAliasUntouched()throws Exception {
        tv.saveStyle(ID,"保留",null);
        for(String bad:Arrays.asList(MARKED,"\u2066外部\u2069","视频\n外部","视\u202e频","名\u0001称")){
            assertThrows(PhoneSetupConfig.InputError.class,()->tv.saveStyle(ID,bad,null));
            DesktopLayoutFile f=layout(migration.snapshot());
            f.aliases.put(ID,bad);
            assertThrows(IOException.class,()->layout(f.encode()));
            assertEquals("保留",tv.alias(ID));
        }
    }
    @Test public void localRenameKeepsVisibleUnicodeAndRejectsStalePreview()throws Exception {
        tv.rename(ID,MARKED);
        assertEquals("视频",tv.alias(ID));
        DesktopLayoutFile target=layout(migration.snapshot());target.aliases.clear();
        DesktopMigration.Plan plan=migration.prepare(target,false);
        tv.rename(ID,"العربية 🎮");
        assertTrue(migration.apply(plan).contains("重新预览"));
        assertEquals("العربية 🎮",layout(migration.snapshot()).aliases.get(ID));
    }

    private AppCatalog.Entry entry(int n,boolean game){
        String pkg="fixture.app"+n;
        AppCatalog.Entry e=new AppCatalog.Entry(new ComponentName(pkg,pkg+".Main"),pkg,null,null,null,
                game?ApplicationInfo.CATEGORY_GAME:ApplicationInfo.CATEGORY_UNDEFINED);
        apps.add(e);return e;
    }
    private void open(AppCatalog.Entry item){new HomeStore(app).recordLaunch(item,apps);}
    private void ordinary(){for(int n=40;n<52;n++)open(entry(n,false));}
    private PosterGameCatalog recent(){
        PosterGameCatalog.State selection=new PosterGameCatalog.State();selection.filter="recent";
        return new PosterGameCatalog(new GameLibrary(app),selection,apps,new HomeStore(app),
                app.getSharedPreferences("material_game_favorites",0));
    }
    @Test public void priorLaunchRetainsTimestampWhenAddedAfterOpening()throws Exception {
        AppCatalog.Entry a=entry(1,false);
        open(a);
        prefs.edit().putString("recent_times_v1",new JSONObject().put(a.id(),12345L).toString()).commit();
        store.game(a.id());
        assertEquals(12345L,new JSONArray(prefs.getString("recent_games_v1",null)).getJSONArray(0).getLong(1));
        ordinary();
        assertFalse(store.recent().contains(a.id()));
        assertSame(a,recent().apps.get("fixture.app1"));
        assertEquals(12345L,recent().appTime(a));
        store.game(a.id());assertTrue(recent().apps.isEmpty());
        store.game(a.id());assertEquals(12345L,recent().appTime(a));
    }
    @Test public void priorVersionPendingManualSurvivesEviction()throws Exception {
        AppCatalog.Entry a=entry(1,false);
        open(a);
        long original=store.recentTimes().get(a.id());
        prefs.edit().putString("games",new JSONArray().put(a.id()).toString()).putString("recent_games_v1","[]").commit();
        ordinary();
        assertSame(a,recent().apps.get("fixture.app1"));
        assertEquals(original,recent().appTime(a));
    }
    @Test public void unplayedGameNeverInventsLaunchOrDate()throws Exception {
        open(entry(2,true));
        String before=prefs.getString("recent_games_v1",null);
        store.game(entry(1,false).id());
        assertEquals(before,prefs.getString("recent_games_v1",null));
        assertEquals(Collections.singleton("fixture.app2"),recent().apps.keySet());
    }
    @Test public void promotionPreservesChronologyAndHistoryLimit()throws Exception {
        for(int n=0;n<11;n++)open(entry(n,true));
        AppCatalog.Entry manual=entry(20,false);
        open(manual);open(entry(21,true));store.game(manual.id());
        ordinary();
        List<String> ids=new ArrayList<>(recent().apps.keySet());
        assertEquals(12,ids.size());
        assertEquals(Arrays.asList("fixture.app21","fixture.app20","fixture.app10"),ids.subList(0,3));
        assertFalse(ids.contains("fixture.app0"));
    }
    @Test public void oldHistorySeedKeepsOtherGamesAndUnknownDates()throws Exception {
        AppCatalog.Entry old=entry(1,true),manual=entry(2,false);
        prefs.edit().putString("recent",new JSONArray().put(old.id()).put(manual.id()).toString()).commit();
        store.game(manual.id());
        ordinary();
        assertEquals(Arrays.asList("fixture.app1","fixture.app2"),new ArrayList<>(recent().apps.keySet()));
        assertEquals(0L,recent().appTime(manual));
    }
}
