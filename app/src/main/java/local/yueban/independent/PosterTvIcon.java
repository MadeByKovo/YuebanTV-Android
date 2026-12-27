package local.yueban.independent;

import android.graphics.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

/** Keep the artwork at its original aspect ratio. Only the background extends to the frame. */
final class PosterTvIcon extends Drawable {
    private static final int SAMPLE = 80;
    private static final int DARK = 0xff26354b, LIGHT = 0xffedf2f8;
    private final Drawable art;
    private final boolean square;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF content = new RectF(0, 0, 1, 1);
    private final Matrix shaderMatrix = new Matrix();
    private boolean sampled, insetLogo;
    private BitmapShader edges;
    private int alpha = 255;
    private ColorFilter filter;

    PosterTvIcon(Drawable art) { this(art, true); }
    static Drawable banner(Drawable art) { return new PosterTvIcon(art, false); }
    private PosterTvIcon(Drawable art, boolean square) {
        this.art = art;
        this.square = square;
        paint.setColor(DARK);
    }

    @Override public int getIntrinsicWidth() { return square ? 100 : 192; }
    @Override public int getIntrinsicHeight() { return square ? 100 : 108; }
    @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(ColorFilter value) { filter = value; invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    private void render(Canvas canvas, int width, int height) {
        Rect old = art.copyBounds();
        try {
            art.setBounds(0, 0, width, height);
            // Adaptive layers already have a safe zone. Use the card's own mask only.
            if (android.os.Build.VERSION.SDK_INT>=26 && art instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) art;
                if (adaptive.getBackground() != null) adaptive.getBackground().draw(canvas);
                if (adaptive.getForeground() != null) adaptive.getForeground().draw(canvas);
            } else art.draw(canvas);
        } finally { art.setBounds(old); }
    }

    @Override public void draw(Canvas canvas) {
        Rect frame = getBounds();
        if (frame.isEmpty() || alpha == 0) return;
        int iw = art == null ? 0 : art.getIntrinsicWidth();
        int ih = art == null ? 0 : art.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) iw = ih = SAMPLE;
        if (art != null && !sampled) {
            float ratio = SAMPLE / (float)Math.max(iw, ih);
            sample(Math.max(1, Math.round(iw * ratio)), Math.max(1, Math.round(ih * ratio)));
            sampled = true;
        }
        float scale = Math.min(frame.width() / (iw * content.width()), frame.height() / (ih * content.height()));
        if (insetLogo) scale *= .80f;
        float w = iw * scale, h = ih * scale;
        float left = frame.exactCenterX() - content.centerX() * w;
        float top = frame.exactCenterY() - content.centerY() * h;
        if (edges != null) {
            shaderMatrix.setScale(w * content.width() / 2f, h * content.height() / edgeRows);
            shaderMatrix.postTranslate(left + content.left * w, top + content.top * h);
            edges.setLocalMatrix(shaderMatrix);
        }
        int save = canvas.save();
        try {
            RectF box = new RectF(frame);
            if (square) {
                Path clip = new Path();
                float radius = frame.width() * .22f;
                clip.addRoundRect(box, radius, radius, Path.Direction.CW);
                canvas.clipPath(clip);
            } else canvas.clipRect(frame);
            if (alpha != 255 || filter != null) {
                Paint layer = new Paint();
                layer.setAlpha(alpha);
                layer.setColorFilter(filter);
                canvas.saveLayer(box, layer);
            }
            canvas.drawRect(frame, paint);
            if (art != null) {
                canvas.translate(left, top);
                int dw = Math.max(1, Math.round(w)), dh = Math.max(1, Math.round(h));
                canvas.scale(w / dw, h / dh);
                render(canvas, dw, dh);
            }
        } finally { canvas.restoreToCount(save); }
    }

    private int edgeRows;

    // Sample once on first display. Keep only two colors per row, never a full-size card bitmap.
    private void sample(int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[width * height];
        try {
            render(new Canvas(bitmap), width, height);
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        } finally { bitmap.recycle(); }

        int x0 = width, y0 = height, x1 = -1, y1 = -1;
        int opaque = 0, light = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int c = pixels[y * width + x];
                if (Color.alpha(c) < 32) continue;
                x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                if (Color.alpha(c) < 235) continue;
                opaque++;
                if (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c) > 1420) light++;
            }
        }
        if (x1 < x0 || y1 < y0) return;
        content.set(x0/(float)width, y0/(float)height, (x1+1f)/width, (y1+1f)/height);
        int cols = x1 - x0 + 1;
        edgeRows = y1 - y0 + 1;
        int[] strip = new int[edgeRows * 2];
        int fullRows = 0, first = -1, contrast = 0;
        for (int y = y0; y <= y1; y++) {
            int base = y * width;
            int l = x0, r = x1;
            while (l <= r && Color.alpha(pixels[base+l]) < 245) l++;
            while (r >= l && Color.alpha(pixels[base+r]) < 245) r--;
            if (l > r) continue;
            if (r - l + 1 >= cols * .8f) fullRows++;
            int row = (y - y0) * 2;
            if (first < 0) first = row;
            strip[row] = pixels[base+l] | Color.BLACK;
            strip[row+1] = pixels[base+r] | Color.BLACK;
            for (int x = l; x <= r; x++) {
                int c = pixels[base+x], edge = strip[row + (x > (l+r)/2 ? 1 : 0)];
                if (Color.alpha(c) >= 235 && Math.abs(Color.red(c)-Color.red(edge))
                        + Math.abs(Color.green(c)-Color.green(edge))
                        + Math.abs(Color.blue(c)-Color.blue(edge)) > 100) contrast++;
            }
        }
        // A cutout or a solid glyph has no reliable backing. Don't merge it with its own color.
        if (first < 0 || opaque < cols * edgeRows * .70f || fullRows < edgeRows * .5f
                || (contrast < opaque * .01f && opaque < cols * edgeRows * .95f)) {
            paint.setColor(light * 2 >= opaque ? DARK : LIGHT);
            insetLogo = true;
            return;
        }
        for (int row = 0; row < strip.length; row += 2) {
            if (strip[row] != 0) continue;
            int copy = row < first ? first : row - 2;
            strip[row] = strip[copy];
            strip[row+1] = strip[copy+1];
        }
        Bitmap colors = Bitmap.createBitmap(strip, 2, edgeRows, Bitmap.Config.ARGB_8888);
        edges = new BitmapShader(colors, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        paint.setShader(edges);
    }
}
