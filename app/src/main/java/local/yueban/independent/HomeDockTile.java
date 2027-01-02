package local.yueban.independent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import android.widget.TextView;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.util.function.BooleanSupplier;

/** Draw the focus border over the first child. The host still owns navigation. */
final class HomeDockTile extends LinearLayout {
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int corner;
    private final boolean homeCard;
    private final BooleanSupplier obscured;

    HomeDockTile(Context context, int corner, boolean homeCard, int ink, BooleanSupplier obscured) {
        super(context);
        this.corner = corner;
        this.homeCard = homeCard;
        this.obscured = obscured;
        outline.setColor(ink);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(dp(2));
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    void ring(int color) {
        outline.setColor(color);
        invalidate();
    }

    void shadow(int radius, int lift) {
        outline.setShadowLayer(radius, 0, lift, 0x63253648);
        invalidate();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!isFocused() || !hasWindowFocus() || obscured.getAsBoolean()) return;
        View face = getChildAt(0);
        if (face == null) return;
        float stroke = outline.getStrokeWidth();
        float offset = dp(1) + stroke / 2f;
        if (homeCard) {
            int ink = outline.getColor();
            outline.setColor(0x68000000);
            outline.setStrokeWidth(stroke + dp(2));
            border(canvas, face, offset);
            outline.setStrokeWidth(stroke);
            outline.setColor(ink);
        }
        border(canvas, face, offset);
    }

    private void border(Canvas canvas, View face, float offset) {
        float radius = corner + offset;
        canvas.drawRoundRect(face.getLeft() - offset, face.getTop() - offset,
                face.getRight() + offset, face.getBottom() + offset, radius, radius, outline);
    }

    /** The face is the first child. Its bounds also define the focus ring. */
    FrameLayout addFace(Drawable artwork, Drawable banner, int faceShape, boolean gridArtwork,
                        int iconSize, int surface) {
        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(banner != null ? banner : HomeDockArtwork.foreground(getResources(), artwork));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.TRANSPARENT);
        mask.setCornerRadius(dp(9));
        icon.setBackground(mask);
        icon.setClipToOutline(true);
        icon.setScaleX(1.15f);
        icon.setScaleY(1.15f);

        setBackgroundColor(Color.TRANSPARENT);
        FrameLayout face = gridArtwork ? new Face(getContext(), faceShape) : new FrameLayout(getContext());
        GradientDrawable dark = new GradientDrawable();
        dark.setColor(surface);
        dark.setCornerRadius(corner);
        face.setBackground(dark);
        face.setClipToOutline(true);
        if (banner != null) {
            if (faceShape != 0 && artwork != null) icon.setImageDrawable(new PosterTvIcon(artwork));
            icon.setBackground(null);
            icon.setClipToOutline(false);
            icon.setScaleX(1f);
            icon.setScaleY(1f);
            icon.setScaleType(gridArtwork ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
            face.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        } else {
            face.addView(icon, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        }
        addView(face, new LinearLayout.LayoutParams(-1, gridArtwork ? -2 : dp(48)));
        return face;
    }

    /** A positive label size selects the immersive drawer's pixel-based typography. */
    void addCaption(TextView name, boolean cover, int labelPx, int captionPx) {
        if (homeCard) {
            name.setTextColor(0xfff6f8ff);
            name.setShadowLayer(dp(3), 0, dp(1), 0xd0000000);
            View.OnFocusChangeListener previous = getOnFocusChangeListener();
            setOnFocusChangeListener((v, on) -> {
                if (previous != null) previous.onFocusChange(v, on);
                name.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                name.setTextColor(on ? Color.WHITE : 0xffedf0f6);
            });
        }
        if (cover) name.setIncludeFontPadding(false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(cover ? 2 : 4), dp(cover ? 6 : 3), dp(cover ? 2 : 4), 0);
        if (labelPx > 0) {
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, labelPx);
            name.setPadding(0, captionPx, 0, 0);
            name.setIncludeFontPadding(false);
        }
        addView(name, new LinearLayout.LayoutParams(-1, -2));
    }

    static final class Face extends FrameLayout {
        private final int shape;
        // Native outlines clip hardware layers. Also clip into the same rounded face
        // on software surfaces (some cover displays and accessibility captures).
        private android.graphics.Path minimalClip;
        void minimalCorners(){
            if(minimalClip==null)minimalClip=new android.graphics.Path();
            if(getWidth()>0)updateCorners(getWidth(),getHeight());
        }
        private void updateCorners(int w,int h){
            float radius=shape==2?h*.5f:shape==1?h*.22f:w*.12f;
            if(getBackground() instanceof GradientDrawable)
                ((GradientDrawable)getBackground()).setCornerRadius(radius);
            minimalClip.reset();
            minimalClip.addRoundRect(0,0,w,h,radius,radius,android.graphics.Path.Direction.CW);
        }
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){
            super.onSizeChanged(w,h,ow,oh);
            if(minimalClip!=null)updateCorners(w,h);
        }
        @Override protected void dispatchDraw(Canvas canvas){
            if(minimalClip==null || canvas.isHardwareAccelerated()){super.dispatchDraw(canvas);return;}
            int save=canvas.save();
            canvas.clipPath(minimalClip);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }

        Face(Context context, int shape) {
            super(context);
            this.shape = shape;
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            if (shape != 0) {
                int cap = Math.max(1, Math.round(getResources().getDisplayMetrics().heightPixels * .185f));
                int exact = MeasureSpec.makeMeasureSpec(Math.min(width, cap), MeasureSpec.EXACTLY);
                super.onMeasure(exact, exact);
            } else {
                int height = Math.round(width * 9f / 16f);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
        }
    }
}
