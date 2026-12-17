package local.yueban.independent;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/** Colors only. Uses the existing artwork and wallpaper deliveries on the UI thread. */
final class AmbientEnvironment {
    private final AmbientMotion motion;
    private final AmbientTokens.Environment tone;
    private final LruCache<String, Sample> colors;
    private final GradientDrawable shade;
    private final int[] visible;
    private int[] target;
    private String selection;
    private Integer artwork;
    private Integer wallpaper;

    AmbientEnvironment(View view, AmbientMotion motion, AmbientTokens.Environment tone,
                       LruCache<String, Sample> colors) {
        this.motion = motion;
        this.tone = tone;
        this.colors = colors;
        visible = stops(tone, null);
        target = visible.clone();
        shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, visible);
        view.setBackground(shade);
    }

    void select(String key) {
        selection = key;
        Sample cached = key == null ? null : colors.get(key);
        // Keep the current scene until its successor has actually arrived.
        if (tone == AmbientTokens.Environment.CONTENT && cached == null) return;
        artwork = cached == null ? null : cached.color;
        update();
    }

    void artwork(String key, Bitmap image) {
        if (key == null || !key.equals(selection)) return;
        artwork = cachedColor(key, image);
        update();
    }

    void wallpaper(String key, Bitmap image) {
        wallpaper = cachedColor(key, image);
        update();
    }

    private Integer cachedColor(String key, Bitmap image) {
        if (image == null) return null;
        Sample cached = colors.get(key);
        if (cached != null && cached.image.get() == image) return cached.color;
        Integer color = sample(image);
        colors.put(key, new Sample(image, color));
        return color;
    }

    private void update() {
        int[] next = stops(tone, artwork == null ? wallpaper : artwork);
        if (Arrays.equals(next, target)) return;
        target = next;
        int[] start = visible.clone();
        motion.run(shade, AmbientTokens.Motion.ENVIRONMENT.ms, fraction -> {
            for (int i = 0; i < visible.length; i++) {
                visible[i] = blend(start[i], next[i], fraction);
            }
            shade.setColors(visible);
        }, null);
    }

    static int[] stops(AmbientTokens.Environment tone, Integer source) {
        if (source == null) return new int[]{tone.top, tone.middle, tone.bottom};
        float[] hsv = new float[3];
        Color.colorToHSV(source, hsv);
        hsv[1] = Math.min(hsv[1], tone.saturation);
        hsv[2] = tone.value;
        int softened = Color.HSVToColor(hsv);
        return new int[]{
                blend(tone.top, softened, AmbientTokens.ENVIRONMENT_TOP_ART),
                blend(tone.middle, softened, AmbientTokens.ENVIRONMENT_MIDDLE_ART),
                blend(tone.bottom, softened, AmbientTokens.ENVIRONMENT_BOTTOM_ART)
        };
    }

    private static int blend(int from, int to, float fraction) {
        return Color.rgb(
                Math.round(AmbientMotion.mix(Color.red(from), Color.red(to), fraction)),
                Math.round(AmbientMotion.mix(Color.green(from), Color.green(to), fraction)),
                Math.round(AmbientMotion.mix(Color.blue(from), Color.blue(to), fraction)));
    }

    static Integer sample(Bitmap image) {
        if (image.isRecycled() || image.getConfig() == Bitmap.Config.HARDWARE) return null;
        int red = 0, green = 0, blue = 0, weightSum = 0;
        int columns = Math.min(image.getWidth(), AmbientTokens.ENVIRONMENT_COLUMNS);
        int rows = Math.min(image.getHeight(), AmbientTokens.ENVIRONMENT_ROWS);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                int pixel = image.getPixel((2 * x + 1) * image.getWidth() / (2 * columns),
                        (2 * y + 1) * image.getHeight() / (2 * rows));
                if (Color.alpha(pixel) < 128) continue;
                int r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
                int high = Math.max(r, Math.max(g, b));
                int low = Math.min(r, Math.min(g, b));
                if (high < 24 || low > 236) continue;
                int weight = 1 + (high - low) / 48;
                red += r * weight;
                green += g * weight;
                blue += b * weight;
                weightSum += weight;
            }
        }
        return weightSum == 0 ? null : Color.rgb(red / weightSum, green / weightSum, blue / weightSum);
    }

    static final class Sample {
        final WeakReference<Bitmap> image;
        final Integer color;

        Sample(Bitmap image, Integer color) {
            this.image = new WeakReference<>(image);
            this.color = color;
        }
    }
}
