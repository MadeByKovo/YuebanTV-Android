package local.yueban.independent;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The page owns its selection and actions. Artwork alone extends outside its safe content area. */
final class AmbientImmersive extends FrameLayout {
    final LinearLayout content;
    final ImageView artwork;
    private final Activity host;
    private final FrameLayout field;
    private final AmbientStyle style;
    private final Picture picture;
    private final boolean classic;
    private String selection;
    private final int[] stageOrigin = new int[2], fieldOrigin = new int[2];
    private boolean listMode;
    void listMode() {
        listMode=true;
        field.removeView(picture);
        content.addView(picture,new LinearLayout.LayoutParams(-1,style.tokens.px(AmbientTokens.LIST_PREVIEW)));
        picture.setVisibility(GONE);
    }
    private int artTop, artBottom;

    AmbientImmersive(Activity host, AmbientStyle style, boolean classic) {
        super(host);
        this.host = host;
        this.classic = classic;
        field = new FrameLayout(host);
        this.style = style;
        picture = new Picture(style);
        artwork = picture;
        field.addView(picture, -1, -1);
        content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        addView(content, new LayoutParams(-1, -1, Gravity.START));
    }

    void select(String key) {
        String next = key == null ? null : (classic ? "classic/" : "game/") + key;
        if (java.util.Objects.equals(next, selection)) return;
        selection = next;
        if (key == null) picture.setImageDrawable(null);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        boolean compact = width < 600 * getResources().getDisplayMetrics().density ||
                getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_PORTRAIT;
        content.getLayoutParams().width = listMode ? -1 : Math.round(width * (compact ?
                AmbientTokens.IMMERSIVE_COMPACT_COPY_WIDTH : AmbientTokens.IMMERSIVE_COPY_WIDTH));
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!classic || field.getParent() == this || getHeight() <= 0) return;
        // This slot is allocated between the actual toolbar and the shelf's focus clearance.
        getLocationInWindow(stageOrigin);
        field.getLocationInWindow(fieldOrigin);
        int slotTop = stageOrigin[1] - fieldOrigin[1];
        int slotBottom = slotTop + getHeight();
        if (artTop != slotTop || artBottom != slotBottom) {
            artTop = slotTop;
            artBottom = slotBottom;
            picture.refreshGeometry();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        FrameLayout slot = host instanceof HomeActivity ? ((HomeActivity) host).immersiveBackdrop() : null;
        if (slot != null) {
            if(!listMode)slot.addView(field, -1, -1);
            style.showGallery(true);
        }
        else addView(field, 0, new LayoutParams(-1, -1));
    }

    @Override protected void onDetachedFromWindow() {
        style.showGallery(false);
        if (field.getParent() instanceof FrameLayout) ((FrameLayout) field.getParent()).removeView(field);
        super.onDetachedFromWindow();
    }

    static void action(AmbientStyle style, TextView button, boolean primary) {
        action(style, button, button, primary);
    }

    static void action(AmbientStyle style, View target, TextView caption, boolean primary) {
        AmbientTokens.Palette palette = style.palette;
        int ink = palette.textPrimary;
        int[] focus = {android.R.attr.state_focused};
        int[] press = {android.R.attr.state_pressed};
        int[] selected = {android.R.attr.state_selected};
        int[] disabled = {-android.R.attr.state_enabled};
        int[] idle = {};
        StateListDrawable background = new StateListDrawable();
        background.addState(disabled, style.surface(Color.TRANSPARENT, 0));
        background.addState(press, style.surface(palette.selectedIndicator, palette.focusEdge));
        background.addState(focus, style.surface(ink, palette.focusEdge));
        background.addState(selected, style.surface(palette.surfaceRaised, palette.selectedIndicator));
        background.addState(idle, style.surface(primary ? palette.surfaceRaised : Color.TRANSPARENT, 0));
        target.setBackground(background);
        if (caption != target) caption.setDuplicateParentStateEnabled(true);
        caption.setTextColor(new ColorStateList(new int[][]{disabled, press, focus, idle},
                new int[]{style.galleryMuted(), palette.surfaceRaised, palette.surfaceRaised, ink}));
    }

    /** Consumes the last bitmap delivered by the host loader, including its transition wrapper. */
    private final class Picture extends ImageView {
        private final AmbientStyle style;
        private Layer current, outgoing;
        private Drawable delivery;
        private float progress = 1;

        Picture(AmbientStyle style) {
            super(host);
            this.style = style;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        // The backdrop is a fixed window-sized canvas. Source dimensions do not remeasure the page.
        @Override public Drawable getDrawable() { return delivery; }

        @Override public void setImageBitmap(Bitmap bitmap) {
            setImageDrawable(bitmap == null ? null : new BitmapDrawable(getResources(), bitmap));
        }

        @Override public void setImageDrawable(Drawable drawable) {
            delivery = drawable;
            if (style == null) return;
            Drawable last = drawable;
            if (last instanceof TransitionDrawable) {
                TransitionDrawable fade = (TransitionDrawable) last;
                last = fade.getDrawable(fade.getNumberOfLayers() - 1);
            }
            Bitmap bitmap = last instanceof BitmapDrawable ? ((BitmapDrawable) last).getBitmap() : null;
            if(listMode) {
                super.setImageDrawable(bitmap==null ? null : last);
                setScaleType(ScaleType.FIT_START);
                setVisibility(bitmap==null ? GONE : VISIBLE);
                return;
            }
            if (bitmap == (current == null ? null : current.bitmap)) return;
            // On a rapid change, keep whichever of the two images is actually more visible.
            if (outgoing == null || progress >= .5f) outgoing = current;
            current = bitmap == null ? null : new Layer(bitmap, classic, getWidth(), getHeight());
            // Only the picture cross-fades. Loading, missing and stale images cannot
            // replace the system wallpaper or change any colors outside the preview.
            if (!isAttachedToWindow() || style.motion.instant()) {
                style.motion.cancel(this);
                outgoing = null;
                progress = 1;
                invalidate();
                return;
            }
            progress = 0;
            style.motion.run(this, AmbientTokens.Motion.HERO.ms, fraction -> {
                progress = fraction;
                invalidate();
            }, () -> outgoing = null);
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            refreshGeometry();
        }

        void refreshGeometry() {
            if (current != null) current.layout(getWidth(), getHeight());
            if (outgoing != null) outgoing.layout(getWidth(), getHeight());
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if(listMode){super.onDraw(canvas);return;}
            if (outgoing != null) outgoing.draw(canvas, 1 - progress);
            if (current != null) current.draw(canvas, progress);
        }

        @Override protected void onDetachedFromWindow() {
            style.motion.cancel(this);
            outgoing = null;
            progress = 1;
            super.onDetachedFromWindow();
        }
    }

    /** Cache the artwork transform and edge masks across animation frames. */
    private final class Layer {
        final Bitmap bitmap;
        private final boolean classic;
        private final RectF dst = new RectF();
        private final Paint paint = new Paint();
        private Paint verticalMask;
        Layer(Bitmap bitmap, boolean classic, int width, int height) {
            this.bitmap = bitmap;
            this.classic = classic;
            paint.setFilterBitmap(!classic);
            layout(width, height);
        }

        void layout(int width, int height) {
            if (width <= 0 || height <= 0) return;
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            boolean landscape = width > height;
            boolean wide = !classic && w >= h * AmbientTokens.IMMERSIVE_WIDE_ASPECT && w >= width / 3;
            float areaWidth = width * (wide ? AmbientTokens.IMMERSIVE_ART_WIDTH : AmbientTokens.IMMERSIVE_OBJECT_WIDTH);
            float areaHeight = height * (wide ? AmbientTokens.IMMERSIVE_ART_HEIGHT : AmbientTokens.IMMERSIVE_OBJECT_HEIGHT);
            if (wide && landscape) areaHeight = Math.max(areaHeight, 2 * height * AmbientTokens.IMMERSIVE_ART_CENTER_Y);
            float scale = wide ? Math.max(areaWidth / w, areaHeight / h) : Math.min(areaWidth / w, areaHeight / h);
            float centerY = height * (landscape ? AmbientTokens.IMMERSIVE_ART_CENTER_Y : .29f);
            if (classic) {
                if (landscape) centerY = height * AmbientTokens.CLASSIC_HERO_CENTER_Y;
                float cap = Math.min(width * AmbientTokens.CLASSIC_HERO_MAX_WIDTH / w,
                        height * AmbientTokens.CLASSIC_HERO_MAX_HEIGHT / h);
                if (landscape && artBottom > artTop) {
                    float topLimit = Math.max(0, artTop);
                    float bottomLimit = Math.min(height, artBottom);
                    if (bottomLimit > topLimit) {
                        centerY = (topLimit + bottomLimit) / 2;
                        float band = bottomLimit - topLimit;
                        float inset = Math.min(band / 8, height * AmbientTokens.CLASSIC_HERO_CLEARANCE);
                        cap = Math.min(cap, (band - 2 * inset) / h);
                    }
                }
                float fit = Math.min(cap, width * AmbientTokens.CLASSIC_HERO_WIDTH / w);
                int integer = Math.min((int) Math.floor(cap), Math.round(fit));
                scale = integer >= 1 && integer * w >= width * AmbientTokens.CLASSIC_HERO_MIN_WIDTH
                        ? integer : fit;
            }
            float right = wide ? width : width * AmbientTokens.IMMERSIVE_ART_CENTER_X + w * scale / 2;
            float left = right - w * scale, top = centerY - h * scale / 2;
            if (classic) { left = Math.round(left); top = Math.round(top); }
            dst.set(left, top, left + w * scale, top + h * scale);
            verticalMask = null;
            if (!wide) {
                paint.setShader(null);
                return;
            }
            BitmapShader image = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix transform = new Matrix();
            transform.setScale(scale, scale);
            transform.postTranslate(dst.left, dst.top);
            image.setLocalMatrix(transform);
            int transparent = Color.TRANSPARENT, opaque = Color.WHITE;
            Shader across = new LinearGradient(width * AmbientTokens.MASK_TEXT_START, 0,
                    width * AmbientTokens.MASK_TEXT_END, 0,
                    new int[]{transparent, 0x18ffffff, 0x9fffffff, opaque},
                    new float[]{0, .24f, .68f, 1}, Shader.TileMode.CLAMP);
            float endY = Math.min(height * AmbientTokens.MASK_SHELF_END, dst.bottom);
            Shader down = new LinearGradient(0, 0, 0, endY,
                    new int[]{transparent, transparent, opaque, opaque, transparent},
                    new float[]{0, height * AmbientTokens.MASK_NAV_END / endY,
                            height * AmbientTokens.MASK_FULL_COLOR_START / endY,
                            height * AmbientTokens.MASK_SHELF_START / endY, 1}, Shader.TileMode.CLAMP);
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                Shader mask = new ComposeShader(across, down, PorterDuff.Mode.DST_IN);
                paint.setShader(new ComposeShader(image, mask, PorterDuff.Mode.DST_IN));
            } else {
                // Older GPUs support only one ComposeShader level. Apply the second mask to the art layer.
                paint.setShader(new ComposeShader(image, across, PorterDuff.Mode.DST_IN));
                verticalMask = new Paint();
                verticalMask.setShader(down);
                verticalMask.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            }
        }

        void draw(Canvas canvas, float alpha) {
            if (dst.isEmpty() || alpha <= 0) return;
            paint.setAlpha(Math.round(255 * alpha));
            if (verticalMask != null) {
                int layer = canvas.saveLayer(dst, null);
                canvas.drawRect(dst, paint);
                canvas.drawRect(dst, verticalMask);
                canvas.restoreToCount(layer);
            } else if (paint.getShader() != null) canvas.drawRect(dst, paint);
            else canvas.drawBitmap(bitmap, null, dst, paint);
        }
    }
}
