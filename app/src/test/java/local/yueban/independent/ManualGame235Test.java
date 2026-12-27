package local.yueban.independent;

import android.content.*;
import android.content.pm.ApplicationInfo;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class ManualGame235Test {
    private Context context;
    private HomeStore store;
    private AppCatalog.Entry plain;
    private static final String PKG="fixture.manual";
    private AppCatalog.Entry entry(String pkg,String suffix,int category){
        return new AppCatalog.Entry(new ComponentName(pkg,pkg+suffix),pkg,null,null,null,category);
    }
    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();
        store=new HomeStore(context);
        plain=entry(PKG,".Main",ApplicationInfo.CATEGORY_UNDEFINED);
    }
    private PosterGameCatalog catalog(String filter,AppCatalog.Entry... visible){
        PosterGameCatalog.State state=new PosterGameCatalog.State();
        state.filter=filter;
        return new PosterGameCatalog(new GameLibrary(context),state,Arrays.asList(visible),
            new HomeStore(context),context.getSharedPreferences("material_game_favorites",0));
    }
    @Test public void manualMembershipSurvivesReloadAndRemoval(){
        assertFalse(SectionApps.matchesGame(plain));
        assertTrue(catalog("all",plain).allApps.isEmpty());
        store.game(plain.id());
        for(String filter:new String[]{"all","local"}){
            PosterGameCatalog c=catalog(filter,plain,plain);
            assertSame(filter,plain,c.apps.get(PKG));
            assertEquals(1,c.ordered(new GameLibrary(context)).size());
        }
        for(String filter:new String[]{"Switch","emulator","favorites","recent"}){
            PosterGameCatalog c=catalog(filter,plain);
            assertSame(filter,plain,c.allApps.get(PKG));
            assertTrue(filter,c.apps.isEmpty());
        }
        store.game(plain.id());
        for(String filter:PosterGameCatalog.KEYS)assertTrue(filter,catalog(filter,plain).allApps.isEmpty());
    }
    @Test public void exactVisibleComponentOnly(){
        store.game(plain.id());
        AppCatalog.Entry sibling=entry(PKG,".Other",ApplicationInfo.CATEGORY_UNDEFINED);
        assertTrue(catalog("all").allApps.isEmpty());
        assertTrue(catalog("all",null,sibling).allApps.isEmpty());
        assertSame(plain,catalog("local",sibling,plain).apps.get(PKG));
    }
    @Test public void hiddenPlayerStaysHidden(){
        AppCatalog.Entry player=entry(ClassicGamesSection.PLAYER,".Main",ApplicationInfo.CATEGORY_GAME);
        store.game(player.id());
        assertTrue(catalog("all",player).allApps.isEmpty());
    }
    @Test public void autoGamesKeepTheirSourcesAndNeverDuplicate(){
        AppCatalog.Entry game=entry("fixture.auto",".Main",ApplicationInfo.CATEGORY_GAME);
        AppCatalog.Entry emulator=entry("com.retroarch",".Main",ApplicationInfo.CATEGORY_UNDEFINED);
        for(int i=0;i<3;i++){
            assertEquals(2,catalog("all",game,emulator,plain).apps.size());
            assertEquals(Collections.singleton("fixture.auto"),catalog("local",game,emulator).apps.keySet());
            assertEquals(Collections.singleton("com.retroarch"),catalog("emulator",game,emulator).apps.keySet());
            if(i<2){store.game(game.id());store.game(emulator.id());}
        }
    }
    @Test public void removingDoesNotEraseHistoryOrChangeMediaAndPins(){
        store.media(plain.id());
        List<String> before=store.pins();
        store.game(plain.id());
        catalog("all",plain).toggle(plain);
        store.recordLaunch(plain.id());
        for(String filter:new String[]{"favorites","recent"})assertSame(plain,catalog(filter,plain).apps.get(PKG));
        store.game(plain.id());
        for(String filter:new String[]{"favorites","recent"})assertTrue(catalog(filter,plain).apps.isEmpty());
        assertTrue(catalog("all",plain).favorite(plain));
        assertTrue(store.recent().contains(plain.id()));
        assertTrue(store.media().contains(plain.id()));
        assertEquals(before,store.pins());
    }
}
