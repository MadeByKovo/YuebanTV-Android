package local.yueban.independent;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/** A single render of the apps sheet. The host owns selection and scroll restoration. */
final class HomeAppsDrawer {
    private final Context context;
    private final LinearLayout panel;
    private final boolean full;
    private final AmbientStyle style;
    private final ResponsiveLayout window;
    private final BiConsumer<View, AmbientControlGlass.Binding> bind;
    final ScrollView scroll;
    final LinearLayout grid;

    HomeAppsDrawer(FrameLayout root, ResponsiveLayout window, boolean portrait, boolean full,
                   AmbientStyle style, Runnable close, BiConsumer<View, AmbientControlGlass.Binding> bind) {
        this.context = root.getContext();
        this.window = window;
        boolean compact = window.mode == ResponsiveLayout.Mode.COMPACT;
        this.full = full;
        this.style = style;
        this.bind = bind;
        FrameLayout layer = root;
        if (style != null) {
            layer = new FrameLayout(context);
            layer.setBackgroundColor(AmbientTokens.drawerDim(style.palette));
            layer.setOnClickListener(v -> close.run());
            root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        } else {
            View dim = new View(context);
            dim.setBackgroundColor(0x52070D14);
            dim.setOnClickListener(v -> close.run());
            root.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        }
        panel = new Sheet(context, !full && !compact);
        panel.setOrientation(LinearLayout.VERTICAL);
        int side = dp(compact || portrait ? 12 : window.narrow() ? 22 : 42);
        panel.setPadding(side, dp(12), side, dp(12));
        int radius = dp(GlassMenu.PANEL_RADIUS);
        if (style == null) {
            GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{GlassMenu.PANEL_TOP, GlassMenu.PANEL_BOTTOM});
            surface.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});
            surface.setStroke(dp(1), GlassMenu.PANEL_EDGE);
            panel.setBackground(surface);
        } else {
            bind.accept(panel, (view, skin) -> view.setBackground(skin.drawerPanel(full ? 0 : radius, full)));
        }
        panel.setElevation(full ? 0 : dp(style == null ? 4 : AmbientTokens.DRAWER_ELEVATION));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -1, Gravity.BOTTOM);
        if (compact) params.topMargin = dp(8);
        panel.setTag("drawer:sheet");
        layer.addView(panel, params);
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, dp(10), 0, dp(24));
        scroll.addView(grid);
    }

    private static final class Sheet extends LinearLayout {
        private final boolean partial;
        Sheet(Context context, boolean partial) {
            super(context);
            this.partial = partial;
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            if (partial && MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
                int height = Math.round(MeasureSpec.getSize(heightSpec) * .78f);
                heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    List<View> header(TextView title, TextView close, TextView edit) {
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        close.setTextSize(14);
        if (style == null) GlassMenu.styleItem(close);
        else {
            bind.accept(title, (view, skin) -> ((TextView)view).setTextColor(skin.ink));
            int radius = AmbientControlGlass.buttonRadius(context);
            bind.accept(close, (view, skin) -> skin.control(view, radius));
            bind.accept(edit, (view, skin) -> skin.control(view, radius));
        }
        close.setTag("apps:close");
        edit.setTag("apps:customize");
        header.addView(edit);
        header.addView(close);
        panel.addView(header);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (full) sizeFullScreen(header, title, edit, close);
        return Arrays.asList(edit, close);
    }

    private void sizeFullScreen(LinearLayout header, TextView title, TextView edit, TextView close) {
        int side = px(DrawerGlass.SIDE), gap = px(AmbientTokens.APP_X);
        int height = px(DrawerGlass.HEADER);
        panel.setPadding(side, px(DrawerGlass.TOP), side, px(DrawerGlass.TOP));
        header.setPadding(gap, 0, gap, 0);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(AmbientTokens.APP_TITLE));
        title.getLayoutParams().height = height;
        for (TextView action : new TextView[]{edit, close}) {
            action.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(AmbientTokens.APP_ACTION));
            action.setPadding(gap, 0, gap, 0);
            action.setMinHeight(0);
            bind.accept(action, (view, skin) -> skin.control(view, height / 2));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, height);
            params.leftMargin = gap;
            action.setLayoutParams(params);
        }
        grid.setPadding(0, px(DrawerGlass.GRID_TOP), 0, px(DrawerGlass.GRID_TOP));
    }

    void reveal(AmbientMotion motion, long duration) {
        if (motion != null) {
            motion.shift(panel, false, style.tokens.px(AmbientTokens.DRAWER_SHIFT), 0,
                    AmbientTokens.Motion.DRAWER.ms, null);
        } else if (duration > 0) {
            panel.setTranslationY(dp(48));
            panel.setAlpha(0f);
            panel.animate().translationY(0).alpha(1).setDuration(duration).start();
        }
    }

    // The library uses the same grid but a different tag prefix. Padding cells never take focus.
    static void rows(LinearLayout content, List<String> ids, String prefix, int columns,
                     int height, int mx, int my, BiFunction<String, String, View> tile,
                     List<List<View>> focusRows) {
        Context context = content.getContext();
        for (int start = 0; start < ids.size(); start += columns) {
            LinearLayout line = new LinearLayout(context);
            line.setClipChildren(false);
            List<View> row = new ArrayList<>();
            for (int col = 0; col < columns; col++) {
                int index = start + col;
                View cell;
                if (index < ids.size()) {
                    String id = ids.get(index);
                    cell = tile.apply(id, prefix + id);
                    row.add(cell);
                } else cell = new View(context);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, height, 1);
                params.setMargins(mx, my, mx, my);
                line.addView(cell, params);
            }
            content.addView(line);
            focusRows.add(row);
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private int px(int value) {
        return Math.max(1, Math.round(value * Math.min(window.availableWidthPx / 1920f,
                window.availableHeightPx / 1080f)));
    }
}
