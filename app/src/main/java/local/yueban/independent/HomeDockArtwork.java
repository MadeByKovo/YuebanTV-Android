package local.yueban.independent;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/** Prepare adaptive foregrounds without mutating icons shared with the catalog. */
final class HomeDockArtwork {
    private HomeDockArtwork() {}

    static Drawable foreground(Resources resources, Drawable artwork) {
        if (Build.VERSION.SDK_INT < 26 || !(artwork instanceof AdaptiveIconDrawable)) return artwork;
        Drawable layer = ((AdaptiveIconDrawable) artwork).getForeground();
        if (layer == null || layer.getConstantState() == null) return artwork;
        layer = layer.getConstantState().newDrawable(resources).mutate();
        final int side = 96;
        Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Bitmap mark = null;
        try {
            layer.setBounds(0, 0, side, side);
            layer.draw(new Canvas(bitmap));
            Rect bounds = new Rect(side, side, 0, 0);
            int visible = 0, legible = 0;
            // Three KiB of scratch space, no retained icon or full-size pixel array.
            final int rows = 8;
            int[] strip = new int[side * rows];
            for (int y = 0; y < side; y++) {
                int line = y % rows;
                if (line == 0) bitmap.getPixels(strip, 0, side, 0, y, side, Math.min(rows, side - y));
                for (int x = 0; x < side; x++) {
                    int pixel = strip[line * side + x];
                    if (Color.alpha(pixel) < 64) continue;
                    bounds.left = Math.min(bounds.left, x);
                    bounds.top = Math.min(bounds.top, y);
                    bounds.right = Math.max(bounds.right, x + 1);
                    bounds.bottom = Math.max(bounds.bottom, y + 1);
                    visible++;
                    if (Color.luminance(pixel) > 0.13f) legible++;
                }
            }
            // Keep the original artwork for empty, dark or solid rectangular foregrounds.
            if (visible < 48 || legible < visible / 3 || visible > side * side * 0.88f)
                return artwork;
            mark = Bitmap.createBitmap(bitmap, bounds.left, bounds.top, bounds.width(), bounds.height());
            return new BitmapDrawable(resources, mark);
        } finally {
            if (bitmap != mark) bitmap.recycle();
        }
    }
}
