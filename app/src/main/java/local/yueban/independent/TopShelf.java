package local.yueban.independent;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** A wide artwork stage. Text sits on a local scrim so bright artwork remains readable. */
final class TopShelf {
    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static ImageView mount(LinearLayout parent, LinearLayout copy, int height, boolean games) {
        Context c = parent.getContext();
        FrameLayout stage = new FrameLayout(c);
        stage.setBackground(AppleTvStyle.glass(c));
        stage.setClipToOutline(true);
        stage.addView(new Ribbon(c, games), new FrameLayout.LayoutParams(-1, -1));
        ImageView artwork = new ImageView(c);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stage.addView(artwork, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xE00B0C13, 0x8A10101A, 0x1306080A}));
        stage.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        copy.setBackground(null);
        copy.setGravity(Gravity.BOTTOM);
        int inset = dp(c, 16);
        copy.setPadding(inset, inset, inset, inset);
        stage.addView(copy, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        parent.addView(stage, new LinearLayout.LayoutParams(-1, dp(c, height)));
        return artwork;
    }

    private static final class Ribbon extends View {
        private final boolean games;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Ribbon(Context c, boolean games) { super(c); this.games = games; }
        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            canvas.drawColor(games ? 0xFF16394D : 0xFF301E52);
            for (int i = 0; i < 3; i++) {
                float offset = i * h * .16f;
                Path path = new Path();
                path.moveTo(0, h);
                path.cubicTo(w*.40f, h*.25f-offset, w*.70f, h*1.25f-offset, w, -h*.10f-offset);
                path.lineTo(w, h); path.close();
                paint.setShader(new LinearGradient(0, h, w, offset,
                        games ? 0xFF185389 : 0xFF6944A1, games ? 0xFF72E6C2 : 0xFFFF987F,
                        Shader.TileMode.CLAMP));
                paint.setAlpha(125 + i*36);
                canvas.drawPath(path, paint);
            }
        }
    }
}
