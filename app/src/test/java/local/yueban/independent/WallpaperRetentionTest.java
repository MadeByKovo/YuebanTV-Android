package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.widget.ImageView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi")
public class WallpaperRetentionTest {
    @Test public void sourceOnlyBuildKeepsImageVisibleWithoutCreatingAVideoPlayer() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        if (context.getResources().getIdentifier("aerial_original", "raw", context.getPackageName()) != 0) {
            // A private build can supply a local optional video.
            try (java.io.InputStream clip = context.getResources().openRawResource(context.getResources().getIdentifier(
                    "aerial_original", "raw", context.getPackageName()))) { assertTrue(clip.read() >= 0); }
            return;
        }
        AerialWallpaper view = new AerialWallpaper(context, 370L);
        view.layout(0, 0, 960, 540);
        Field player = AerialWallpaper.class.getDeclaredField("player");
        player.setAccessible(true);
        assertNull(player.get(view));
        assertEquals(0f, view.getAlpha(), 0f);
        view.setPlaybackActive(false);
        assertEquals(370L, view.stop());
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void bothDesktopStylesKeepFixedImageAndVideoSelectionDespiteRetiredScenePreferences() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        HomeStore store = new HomeStore(context);
        File photo = new File(context.getFilesDir(), "fixed.png");
        Bitmap sample = Bitmap.createBitmap(12, 8, Bitmap.Config.ARGB_8888);
        try (FileOutputStream out = new FileOutputStream(photo)) {
            assertTrue(sample.compress(Bitmap.CompressFormat.PNG, 100, out));
        } finally {
            sample.recycle();
        }
        store.pictures(Collections.singletonList(photo.getPath()));
        store.background(photo.getPath());
        context.getSharedPreferences("home",0).edit().putBoolean("slideshow",true).commit();
        SharedPreferences scenes = context.getSharedPreferences("home_scenes",0);
        scenes.edit().putBoolean("enabled",true).putBoolean("slideshow",true).putInt("video_scene",2).commit();
        new NavigationPreferences(context).replace(Collections.singletonList("home"),"home");
        Method video = HomeActivity.class.getDeclaredMethod("videoHome");
        video.setAccessible(true);
        Field image = HomeActivity.class.getDeclaredField("wallpaper");
        image.setAccessible(true);
        for (boolean apple : new boolean[]{false,true}) {
            AppleTvStyle.select(context, apple);
            scenes.edit().putBoolean("aerial",false).commit();
            ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class).create();
            try {
                HomeActivity activity = controller.get();
                if(apple)assertEquals(photo.getPath(), ((ImageView)image.get(activity)).getTag());
                else {
                    MaterialWallpaper.Source source=new MaterialWallpaper.Source(context,store);
                    assertEquals(photo.getPath(),source.picture);
                    assertNull(source.video);
                    assertNotNull(activity.getWindow().getDecorView().findViewWithTag("material:container"));
                }
                assertEquals(false,video.invoke(activity));
                scenes.edit().putBoolean("aerial",true).commit();
                assertEquals(apple,video.invoke(activity));
                assertEquals(2,AerialWallpaper.selection(context));
                assertEquals(photo.getPath(),store.background());
            } finally {
                controller.destroy();
            }
        }
    }
}
