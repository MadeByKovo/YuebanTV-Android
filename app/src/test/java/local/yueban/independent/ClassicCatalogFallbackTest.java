package local.yueban.independent;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import android.view.View;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class ClassicCatalogFallbackTest {
    private Activity activity;
    private ClassicGamesSection section;
    private LinearLayout body;

    @Before public void prepare() {
        activity=Robolectric.buildActivity(Activity.class).setup().get();
        body=new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        activity.setContentView(body);
        section=new ClassicGamesSection(activity);
    }

    private JSONObject game(String id,String name) throws Exception {
        return new JSONObject().put("image",id).put("title",name).put("platform","SFC");
    }

    private void render(JSONArray catalog) throws Exception {
        section.loadCatalog(activity.getAssets(),catalog);
        section.render(body,new ArrayList<>(),(view,id)->view.setTag(id),()->{});
    }

    private void renderLegacyLandscape(JSONArray catalog) throws Exception {
        section.loadCatalog(activity.getAssets(),catalog);
        section.renderLandscape(body,new ArrayList<>());
    }

    @Test @Config(sdk=33,qualifiers="w960dp-h540dp-land-mdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void landscapeUsesCartridgeDeck() throws Exception {
        render(new JSONArray().put(game("s1","样例一")));
        assertNotNull(body.findViewWithTag("classic:deck"));
    }

    private GridView grid() { return body.findViewWithTag("classic:grid"); }

    private String image(int position) {
        return ((JSONObject)grid().getItemAtPosition(position)).optString("image");
    }

    @Test @Config(qualifiers="w360dp-h780dp-port-mdpi")
    public void missingImagesKeepGameIdentityAndSharePlaceholder() throws Exception {
        render(new JSONArray().put(game("absent.webp","第一项")).put(game("missing.webp","第二项")));
        GridView list=grid();
        android.graphics.Bitmap[] bitmaps=new android.graphics.Bitmap[2];
        for(int i=0;i<2;i++){
            LinearLayout tile=(LinearLayout)list.getAdapter().getView(i,null,list);
            android.widget.ImageView cover=(android.widget.ImageView)tile.getChildAt(0);
            assertEquals(image(i),cover.getTag());
            bitmaps[i]=((android.graphics.drawable.BitmapDrawable)cover.getDrawable()).getBitmap();
        }
        assertSame(bitmaps[0],bitmaps[1]);
        assertEquals(160,bitmaps[0].getWidth());
        assertEquals(90,bitmaps[0].getHeight());
    }

    @Test public void savedGameAssociationsMetadataAndHistoryRemainReadable() throws Exception {
        SharedPreferences old=activity.getSharedPreferences("game_library",0);
        old.edit().putString("discovered","[{'id':'local-fixture','title':'原名'}]")
                .putString("uri:local-fixture","content://fixture/document/game")
                .putString("metadata:local-fixture","{'title':'自定义名称','overview':'原创简介','manual':true}")
                .putBoolean("favorite:local-fixture",true).putLong("played:local-fixture",450L)
                .putLong("launch_count:local-fixture",2L).putString("selected","local-fixture").apply();
        java.util.Map<String,?> original=old.getAll();
        GameLibrary library=new GameLibrary(activity);
        GameLibrary.Game game=library.selected();
        assertEquals("local-fixture",game.id);
        assertEquals("自定义名称",game.title);
        assertEquals("原创简介",library.overview(game));
        assertTrue(library.favorite(game));
        assertEquals(450L,library.played(game));
        assertEquals("content://fixture/document/game",library.uri(game));
        assertEquals(2L,library.exportSaved().getJSONObject("source").getLong("launch_count:local-fixture"));
        assertEquals(original,old.getAll());
    }

    @Test @Config(qualifiers="w360dp-h780dp-port-mdpi")
    public void portraitUsesFirstNonemptyPlatformWithoutCuratedOrEmptyTabs() throws Exception {
        render(new JSONArray().put(game("s1","样例一")));
        assertNull(body.findViewWithTag("classic:精选"));
        assertNull(body.findViewWithTag("classic:FC"));
        assertNull(body.findViewWithTag("classic:MD"));
        View platform=body.findViewWithTag("classic:SFC");
        assertTrue(platform.isSelected());
        assertEquals(1,grid().getCount());
        assertEquals("s1",image(0));
        assertTrue(section.enterFromTab(platform,KeyEvent.KEYCODE_DPAD_DOWN));
        assertTrue(grid().hasFocus());
    }

    @Test @Config(qualifiers="w360dp-h780dp-port-mdpi")
    public void emptyInstalledCatalogHasExplanationAndNoEmptyGrid() throws Exception {
        render(new JSONArray());
        assertEquals("添加配置", ((TextView) body.findViewWithTag("classic:add-configuration")).getText().toString());
        assertNull(grid());
        assertTrue(body.hasFocusable());
    }

    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi")
    public void platformBypassesHiddenPicksAndPreservesSavedRankingAndFavorites() throws Exception {
        SharedPreferences prefs=activity.getSharedPreferences("classic_games",0);
        prefs.edit().putInt("launches:s2",3).putBoolean("fav:s1",true)
                .putLong("played:s2",250L).putLong("played:s1",100L).apply();
        renderLegacyLandscape(new JSONArray().put(game("s3","同名")).put(game("s2","同名")).put(game("s1","同名")));
        View sfc=body.findViewWithTag("classic:SFC");
        assertTrue(sfc.performClick());
        assertEquals(View.GONE,body.findViewWithTag("classic:picks").getVisibility());
        assertEquals(View.GONE,body.findViewWithTag("classic:FC").getVisibility());
        assertTrue(section.enterFromTab(sfc,KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(grid().hasFocus());
        assertTrue(body.findViewWithTag("classic:sort:1").performClick());
        assertEquals("s2",image(0));
        assertEquals("s1",image(1));
        assertEquals("s3",image(2));
        assertTrue(body.findViewWithTag("classic:我的收藏").performClick());
        assertEquals(1,grid().getCount());
        assertEquals("s1",image(0));
        assertTrue(body.findViewWithTag("classic:最近游玩").performClick());
        assertEquals(2,grid().getCount());
        assertEquals("s2",image(0));
        assertEquals("s1",image(1));
    }

    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi")
    public void emptyFavoritesCanBrowseAvailableGamesWithNoFcCatalog() throws Exception {
        renderLegacyLandscape(new JSONArray().put(game("s1","样例一")));
        assertTrue(body.findViewWithTag("classic:我的收藏").performClick());
        assertFalse(grid().isFocusable());
        TextView discover=body.findViewWithTag("classic:discover");
        assertEquals("浏览全部游戏",discover.getText().toString());
        assertTrue(discover.isShown());
        assertTrue(discover.performClick());
        assertTrue(grid().hasFocus());
        assertEquals("s1",image(0));
    }

    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi")
    public void emptyCatalogHasNoActionToUnreachableGameOrPick() throws Exception {
        render(new JSONArray());
        assertNotNull(body.findViewWithTag("classic:add-configuration"));
        assertNull(body.findViewWithTag("classic:discover"));
        assertNull(body.findViewWithTag("classic:picks"));
        assertNull(body.findViewWithTag("classic:play"));
        assertNull(grid());
    }
}
