package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ExistingInstallationDataTest {
    @Test public void migratingNavigationAndBackingUpKeepLegacyUserChoices() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences game = context.getSharedPreferences("game_library", 0);
        game.edit().putString("selected", "local-demo")
                .putString("discovered", "[{\"id\":\"local-demo\",\"title\":\"Local demo\"}]")
                .putString("metadata:local-demo", "{\"manual\":true,\"title\":\"Edited demo\"}")
                .putBoolean("favorite:local-demo", true).putLong("played:local-demo", 152L)
                .putString("uri:local-demo", "content://fixture/demo").commit();
        SharedPreferences drawer = context.getSharedPreferences("cover_drawer", 0);
        Set<String> packages = Collections.singleton("test.temporarily.absent");
        drawer.edit().putStringSet("packages", packages).commit();
        File wallpaper = new File(VideoWallpapers.directory(context), "legacy.mp4");
        byte[] fixture = {11, 27};
        Files.write(wallpaper.toPath(), fixture);
        context.getSharedPreferences("home_scenes", 0).edit()
                .putString("uploaded_video", wallpaper.getName()).putBoolean("aerial", true).commit();
        context.getSharedPreferences(NavigationPreferences.STORE, 0).edit()
                .putString("pages", "games,streaming,home").putString("startup", "streaming").commit();

        NavigationPreferences navigation = new NavigationPreferences(context);
        LibraryBackup.ensure(context);
        assertEquals(Arrays.asList("games", "home"), navigation.pages());
        assertEquals("home", navigation.startup());
        GameLibrary library = new GameLibrary(context);
        GameLibrary.Game selected = library.selected();
        assertEquals("local-demo", selected.id);
        assertEquals("Edited demo", selected.title);
        assertTrue(library.favorite(selected));
        assertEquals(152L, library.played(selected));
        assertEquals("content://fixture/demo", library.uri(selected));
        assertEquals(packages, drawer.getStringSet("packages", null));
        assertEquals(wallpaper, VideoWallpapers.current(context));
        assertArrayEquals(fixture, Files.readAllBytes(wallpaper.toPath()));
    }
}
