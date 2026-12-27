package local.yueban.independent;

import android.content.*;
import android.content.pm.ApplicationInfo;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RecentGames245Test {
    private Context ctx;
    private HomeStore store;
    private SharedPreferences home;
    private GameLibrary library;
    private final List<AppCatalog.Entry> catalog=new ArrayList<>();
    private AppCatalog.Entry entry(String pkg,String activity,boolean game){
        AppCatalog.Entry item=new AppCatalog.Entry(new ComponentName(pkg,pkg+activity),pkg,null,null,null,
                game?ApplicationInfo.CATEGORY_GAME:ApplicationInfo.CATEGORY_UNDEFINED);
        catalog.add(item);
        return item;
    }
    private AppCatalog.Entry game(int n){return entry("fixture.game"+n,".Main",true);}
    private AppCatalog.Entry plain(int n){return entry("fixture.plain"+n,".Main",false);}
    @Before public void setup(){
        ctx=RuntimeEnvironment.getApplication();
        store=new HomeStore(ctx);
        home=ctx.getSharedPreferences("home",0);
        library=new GameLibrary(ctx);
    }
    private void open(AppCatalog.Entry app){store.recordLaunch(app,catalog);}
    private void ordinary(){
        for(int i=0;i<12;i++)new HomeStore(ctx).recordLaunch(plain(i),catalog);
    }
    private PosterGameCatalog recent(GameLibrary.Game... files){
        PosterGameCatalog.State state=new PosterGameCatalog.State();
        state.filter="recent";
        return new PosterGameCatalog(library,state,catalog,new HomeStore(ctx),
                ctx.getSharedPreferences("material_game_favorites",0),Arrays.asList(files));
    }
    @Test public void twelveOrdinaryAppsEvictOnlyHomeEntry(){
        AppCatalog.Entry last=game(1);
        open(last);
        long time=store.recentTimes().get(last.id());
        String before=home.getString("recent_games_v1",null);
        ordinary();
        assertEquals(12,store.recent().size());
        assertEquals(12,store.recentTimes().size());
        assertFalse(store.recent().contains(last.id()));
        assertTrue(store.recent().get(0).startsWith("fixture.plain11/"));
        assertEquals(before,home.getString("recent_games_v1",null));
        assertSame(last,recent().ordered(library).get(0).app);
        assertEquals(time,recent().appTime(last));
    }
    @Test public void thirteenGamesEvictOnlyOldestDistinctPackage() throws Exception {
        for(int i=0;i<13;i++)open(game(i));
        ordinary();
        assertEquals(12,new JSONArray(home.getString("recent_games_v1","[]")).length());
        assertEquals(12,recent().apps.size());
        assertFalse(recent().apps.containsKey("fixture.game0"));
        assertEquals("fixture.game12",recent().apps.keySet().iterator().next());
    }
    @Test public void relaunchPromotesWithoutDuplicatesAcrossAliases(){
        AppCatalog.Entry first=game(1), second=game(2);
        open(first);open(second);open(entry("fixture.game1",".Alias",true));
        ordinary();
        assertEquals(Arrays.asList(first,second),new ArrayList<>(recent().apps.values()));
    }
    @Test public void manualGameSurvivesWithFavoriteAndRespectsRemoval(){
        AppCatalog.Entry manual=plain(42);
        store.game(manual.id());
        recent().toggle(manual);
        open(manual);ordinary();
        assertSame(manual,recent().apps.get("fixture.plain42"));
        store.game(manual.id());
        assertTrue(recent().apps.isEmpty());
        store.game(manual.id());
        assertTrue(recent().favorite(manual));
        assertSame(manual,recent().apps.get("fixture.plain42"));
    }
    @Test public void hiddenAndRemovedEntriesStayOut(){
        AppCatalog.Entry visible=game(1);
        open(visible);open(entry(ClassicGamesSection.PLAYER,".Main",true));
        ordinary();
        assertEquals(Collections.singleton("fixture.game1"),recent().apps.keySet());
        catalog.remove(visible);
        assertTrue(recent().ordered(library).isEmpty());
    }
    @Test public void emulatorAppRetainedWithoutFileLaunch(){
        AppCatalog.Entry emu=entry("com.retroarch",".Main",false);
        open(emu);ordinary();
        assertSame(emu,recent().apps.get("com.retroarch"));
        assertTrue(recent().files.isEmpty());
    }
    @Test public void oldTwelfthGameSeededBeforeFirstOrdinaryLaunch() throws Exception {
        AppCatalog.Entry old=game(1);
        JSONArray ids=new JSONArray();
        for(int i=30;i<41;i++)ids.put(plain(i).id());
        ids.put(old.id());
        home.edit().putString("recent",ids.toString())
                .putString("recent_times_v1",new JSONObject().put(old.id(),12345L).toString()).commit();
        ordinary();
        assertFalse(store.recent().contains(old.id()));
        assertSame(old,recent().apps.get("fixture.game1"));
        assertEquals(12345L,recent().appTime(old));
    }
    @Test public void legacyManualAndEmulatorKeepOrderWithoutInventedTimes(){
        AppCatalog.Entry manual=plain(33), emu=entry("com.retroarch",".Main",false);
        store.game(manual.id());
        home.edit().putString("recent",new JSONArray().put("broken").put(manual.id()).put(emu.id()).toString()).commit();
        assertEquals(Arrays.asList(manual,emu),new ArrayList<>(recent().apps.values()));
        assertFalse(home.contains("recent_games_v1"));
        open(game(4));ordinary();
        List<PosterGameCatalog.Row> rows=recent().ordered(library);
        assertEquals(3,rows.size());
        assertSame(manual,rows.get(1).app);
        assertSame(emu,rows.get(2).app);
        assertEquals(0L,rows.get(1).time);
        assertEquals(0L,rows.get(2).time);
    }
    @Test public void malformedHistoryRecoversOnGameLaunch(){
        AppCatalog.Entry old=game(1);
        home.edit().putString("recent",new JSONArray().put(old.id()).toString())
                .putString("recent_games_v1","{bad").commit();
        assertSame(old,recent().apps.get("fixture.game1"));
        open(game(2));ordinary();
        assertEquals(2,recent().apps.size());
    }
    @Test public void ordinaryOnlyNeverAppearsAsGame(){
        ordinary();
        assertTrue(recent().apps.isEmpty());
        assertEquals("[]",home.getString("recent_games_v1",null));
    }
    @Test public void addingRecentAppManuallyKeepsPriorVisibility(){
        AppCatalog.Entry manual=plain(33);
        open(manual);
        assertTrue(recent().apps.isEmpty());
        store.game(manual.id());
        assertSame(manual,recent().apps.get("fixture.plain33"));
    }
    @Test public void mixedTimelinePreservesFileDatesCountsAndPendingReturn(){
        GameLibrary.Game first=new GameLibrary.Game("r1","早","","Switch","本地游戏",false);
        GameLibrary.Game last=new GameLibrary.Game("retro-12345678-1234-1234-1234-123456789abc","晚","","SFC","RetroArch",false);
        long now=System.currentTimeMillis();
        library.launched(first,now-60000);
        library.launched(last,now+60000);
        SharedPreferences prefs=ctx.getSharedPreferences("game_library",0);
        Map<String,?> before=prefs.getAll();
        AppCatalog.Entry app=game(8);
        open(app);ordinary();
        // The library reconstructs ordinary files from played: keys. Only retro files are supplied separately.
        assertTrue(RetroGames.owned(last.id));
        assertEquals(1,library.visible("all").size());
        List<PosterGameCatalog.Row> rows=recent(last).ordered(library);
        assertEquals(3,rows.size());
        assertSame(last,rows.get(0).file);
        assertSame(app,rows.get(1).app);
        assertEquals(first.id,rows.get(2).file.id);
        assertEquals(now-60000,rows.get(2).time);
        assertEquals(now+60000,rows.get(0).time);
        assertEquals(before,prefs.getAll());
    }
}
