package local.yueban.independent;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.View;

import org.robolectric.RuntimeEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public final class AmbientEnvironmentTest {
    @Test public void artworkKeepsHueAndCannotDarkenLightThemes() {
        for (AmbientTokens.Palette palette : AmbientTokens.Palette.values()) {
            boolean dark = palette == AmbientTokens.Palette.MIDNIGHT;
            AmbientTokens.Environment tone = dark ? AmbientTokens.Environment.DARK : AmbientTokens.Environment.LIGHT;
            for (int hue = 0; hue < 360; hue += 5) {
                int color = Color.HSVToColor(new float[]{hue, 1, 1});
                for (int stop : AmbientEnvironment.stops(tone, color)) {
                    assertTrue(contrast(palette.textPrimary, stop) >= 4.5);
                    assertTrue(palette + " secondary text at hue " + hue,
                            contrast(palette.textSecondary, stop) >= 4.5);
                    assertTrue(contrast(palette.focusRing, stop) >= 3);
                    assertTrue(dark ? Color.luminance(stop) < .1
                            : Color.luminance(stop) > .55);
                    float[] hsv = new float[3];
                    Color.colorToHSV(stop, hsv);
                    assertTrue(hsv[1] <= tone.saturation);
                }
            }
            int red = AmbientEnvironment.stops(tone, Color.RED)[0];
            int blue = AmbientEnvironment.stops(tone, Color.BLUE)[0];
            assertTrue(Color.red(red) > Color.blue(red));
            assertTrue(Color.blue(blue) > Color.red(blue));
        }
    }

    @Test public void currentArtworkOverridesWallpaperAndLateArtworkCannotWin() {
        Context context = RuntimeEnvironment.getApplication();
        AmbientTokens.Palette palette = AmbientTokens.Palette.MIDNIGHT;
        AmbientMotion motion = new AmbientMotion(new AmbientTokens(context, palette, 1920, 1080), true);
        LruCache<String, AmbientEnvironment.Sample> cache = new LruCache<>(8);
        View view = new View(context);
        AmbientTokens.Environment tone = AmbientTokens.Environment.DARK;
        AmbientEnvironment environment = new AmbientEnvironment(view, motion, tone, cache);
        GradientDrawable drawable = (GradientDrawable) view.getBackground();
        assertArrayEquals(AmbientEnvironment.stops(tone, null), drawable.getColors());

        Bitmap blue = solid(Color.BLUE);
        Bitmap red = solid(Color.RED);
        environment.wallpaper("wallpaper", blue);
        environment.select("game:one");
        environment.artwork("game:one", red);
        assertArrayEquals(AmbientEnvironment.stops(tone, Color.RED), drawable.getColors());
        environment.select("game:two");
        environment.artwork("game:one", solid(Color.GREEN));
        assertArrayEquals(AmbientEnvironment.stops(tone, Color.BLUE), drawable.getColors());
        environment.select("game:one");
        assertArrayEquals(AmbientEnvironment.stops(tone, Color.RED), drawable.getColors());
        environment.artwork("game:one", null);
        assertArrayEquals(AmbientEnvironment.stops(tone, Color.BLUE), drawable.getColors());
        motion.close();
    }

    @Test public void emptyAndUninformativeArtworkFallsBack() {
        assertNull(AmbientEnvironment.sample(solid(Color.TRANSPARENT)));
        assertNull(AmbientEnvironment.sample(solid(Color.WHITE)));
        assertNull(AmbientEnvironment.sample(solid(Color.BLACK)));
        assertEquals(Integer.valueOf(0xffbf7342), AmbientEnvironment.sample(solid(0xffbf7342)));
    }

    private static double contrast(int foreground, int background) {
        double a = Color.luminance(foreground) + .05;
        double b = Color.luminance(background) + .05;
        return Math.max(a, b) / Math.min(a, b);
    }

    private static Bitmap solid(int color) {
        Bitmap image = Bitmap.createBitmap(48, 24, Bitmap.Config.ARGB_8888);
        image.eraseColor(color);
        return image;
    }
}
