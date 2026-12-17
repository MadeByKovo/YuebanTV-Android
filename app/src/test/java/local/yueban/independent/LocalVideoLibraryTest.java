package local.yueban.independent;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class LocalVideoLibraryTest {
    @Test public void legacyProgressResumesOnlyUnfinishedLocalVideos() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        LocalVideoLibrary library = new LocalVideoLibrary(app);
        String active = "local:active";
        String done = "local:done";
        JSONArray videos = new JSONArray().put(movie(active)).put(movie(done)).put(movie("local:fresh"))
                .put(movie("webdav:configured"));
        new LocalMediaStore(app).commit(null, null, videos, new JSONObject());
        app.getSharedPreferences(LocalVideoLibrary.PLAYBACK, 0).edit()
                .putLong(active + ":position", 11000)
                .putLong(active + ":updated", 100)
                .putLong(done + ":updated", 200)
                .putBoolean(done + ":completed", true).commit();

        List<LocalVideoLibrary.Item> catalog = library.all();
        List<LocalVideoLibrary.Item> recent = LocalVideoLibrary.recent(catalog);
        assertEquals(3, catalog.size());
        assertEquals(2, recent.size());
        assertEquals(done, recent.get(0).id);
        List<LocalVideoLibrary.Item> queued = LocalVideoLibrary.continuing(recent);
        assertEquals(1, queued.size());
        assertEquals(active, queued.get(0).id);
        assertEquals(11000L, queued.get(0).position);
        library.toggleFavorite(queued.get(0));
        assertTrue(new LocalVideoLibrary(app).favorite(queued.get(0)));
    }

    @Test public void noProgressHidesContinueAndDoesNotResetCloudRecentKeys() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("quark_media", 0).edit().putString("recent", "[\"movie:legacy\"]").commit();
        String id = "local:first";
        new LocalMediaStore(app).commit(null, null, new JSONArray().put(movie(id)), new JSONObject());
        LocalVideoLibrary library = new LocalVideoLibrary(app);
        library.opened(id);
        assertTrue(LocalVideoLibrary.continuing(LocalVideoLibrary.recent(library.all())).isEmpty());
        assertEquals("[\"movie:local:first\",\"movie:legacy\"]",
                app.getSharedPreferences("quark_media", 0).getString("recent", ""));
    }

    private JSONObject movie(String id) throws Exception {
        return new JSONObject().put("kind", "movie").put("id", id).put("title", id);
    }
}
