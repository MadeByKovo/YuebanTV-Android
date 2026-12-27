package local.yueban.independent;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/** Build one dock. No activity, callbacks or views are retained beyond the render pass. */
final class HomeAppDock {
    private final LinearLayout dock;
    private final boolean overview, cover, compact;
    private final int columns;
    private final List<View> tiles = new ArrayList<>();

    HomeAppDock(Context context, boolean overview, int columns, boolean cover, boolean compact,
                AmbientStyle style) {
        this.overview = overview;
        this.columns = columns;
        this.cover = cover;
        this.compact = compact;
        dock = new LinearLayout(context);
        dock.setOrientation(LinearLayout.VERTICAL);
        if (overview) dock.setTag("home:shortcuts");
        int pad = dp(compact ? 3 : 6);
        dock.setPadding(dp(6), pad, dp(6), pad);
        GradientDrawable glass;
        if (style != null) {
            glass = style.surface(AmbientTokens.translucent(style.palette.glass,
                    style.palette.opacity), Color.TRANSPARENT);
        } else {
            glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x66394450, 0x99212934});
            glass.setCornerRadius(dp(17));
            glass.setStroke(dp(1), 0x26FFFFFF);
        }
        dock.setBackground(glass);
        dock.setClipChildren(false);
        if (overview) dock.setClipToPadding(false);
    }

    private int dp(int n) {
        return Math.round(n * dock.getResources().getDisplayMetrics().density);
    }

    void fill(List<String> ids, int limit, boolean locked, Function<String, View> app,
              Supplier<View> allApps) {
        for (String id : ids) {
            if (tiles.size() == limit) break;
            View tile = app.apply(id);
            if (tile != null) tiles.add(tile);
            else if (locked) tiles.add(new Space(dock.getContext()));
        }
        // A locked row can consist entirely of gaps. Keep an escape to all apps.
        if (!overview || tiles.stream().noneMatch(View::isFocusable)) {
            tiles.removeIf(v -> !v.isFocusable());
            tiles.add(allApps.get());
        }
    }

    void appendTo(LinearLayout body, List<List<View>> focusRows, boolean spacer,
                  TvDockMove move, TextView hint, View.OnClickListener confirm) {
        if (move != null) {
            hint.setTag("home:move");
            hint.setSingleLine(true);
            hint.setTextColor(Color.WHITE);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(dp(18), dp(9), dp(18), dp(9));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.gravity = Gravity.CENTER_HORIZONTAL;
            params.bottomMargin = dp(10);
            body.addView(hint, params);
        } else if (spacer) {
            body.addView(new Space(dock.getContext()), new LinearLayout.LayoutParams(-1, dp(26)));
        }
        for (int start = 0; start < tiles.size(); start += columns) {
            LinearLayout tray = new LinearLayout(dock.getContext());
            tray.setGravity(Gravity.CENTER_VERTICAL);
            tray.setClipChildren(false);
            if (overview) tray.setWeightSum(columns);
            List<View> row = new ArrayList<>();
            for (int i = start; i < Math.min(start + columns, tiles.size()); i++) {
                View item = tiles.get(i);
                if (item instanceof Space) {
                    LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, 1, 1);
                    gap.setMargins(dp(4), 0, dp(4), 0);
                    tray.addView(item, gap);
                } else {
                    addEntry(tray, row, item, cover, compact);
                }
            }
            if (move != null) {
                move.attach(tray, row, hint);
                for (View item : row) {
                    item.setOnClickListener(confirm);
                    item.setOnLongClickListener(null);
                    item.setOnKeyListener(null);
                }
            }
            dock.addView(tray, new LinearLayout.LayoutParams(-1, -2));
            focusRows.add(row);
        }
        body.addView(dock, new LinearLayout.LayoutParams(-1, -2));
    }

    static void addEntry(LinearLayout tray, List<View> row, View tile, boolean cover, boolean compact) {
        View.OnFocusChangeListener original = tile.getOnFocusChangeListener();
        tile.setOnFocusChangeListener((v, on) -> {
            if (original != null) original.onFocusChange(v, on);
            v.invalidate();
        });
        float density = tray.getResources().getDisplayMetrics().density;
        int margin = Math.round(4 * density);
        if (compact) {
            tile.setPadding(margin, 0, margin, 0);
            tile.setMinimumHeight(Math.round(48 * density));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, cover ? Math.round(76 * density) : -2, 1);
        lp.setMargins(margin, margin, margin, margin);
        tray.addView(tile, lp);
        row.add(tile);
    }
}
