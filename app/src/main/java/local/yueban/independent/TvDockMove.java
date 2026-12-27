package local.yueban.independent;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A transient preview. Only the owner's explicit confirmation writes the new order. */
final class TvDockMove {
    final String id;
    final List<String> original;
    final List<String> order;
    final boolean locked;
    private final List<Integer> positions = new ArrayList<>();
    private LinearLayout tray;
    private List<View> row;
    private TextView hint;

    TvDockMove(String id, List<String> slots, List<String> visible, boolean locked) {
        this.id = id;
        this.locked = locked;
        for (String entry : visible) positions.add(slots.indexOf(entry));
        original = new ArrayList<>(slots);
        order = new ArrayList<>(slots);
    }

    boolean valid(List<String> slots, List<String> visible, boolean locked) {
        if (this.locked != locked || !original.equals(slots) || visible.size() != positions.size()) return false;
        for (int i = 0; i < positions.size(); i++) {
            if (!original.get(positions.get(i)).equals(visible.get(i))) return false;
        }
        return true;
    }

    void attach(LinearLayout tray, List<View> row, TextView hint) {
        this.tray = tray;
        this.row = row;
        this.hint = hint;
        for (int i = 0; i < row.size(); i++) {
            if (!order.get(positions.get(i)).equals(id)) {
                row.get(i).setAlpha(.55f);
                row.get(i).setFocusable(false);
            }
        }
        updateHint();
    }

    void move(int delta) {
        int from = positions.indexOf(order.indexOf(id));
        int to = from + delta;
        if (tray == null || from < 0 || to < 0 || to >= row.size()) return;
        // Move the neighbour, leaving the focused view attached throughout the key repeat.
        int start = positions.get(from), end = positions.get(to);
        View neighbour = row.get(to);
        tray.removeViewAt(end);
        // Preserve the reserved spaces between apps without detaching the selected tile.
        int selected = tray.indexOfChild(row.get(from));
        for (int remaining = Math.abs(end - start) - 1; remaining > 0; remaining--) {
            View space = tray.getChildAt(selected + delta);
            tray.removeViewAt(selected + delta);
            tray.addView(space, selected);
            selected += delta;
        }
        tray.addView(neighbour, start);
        Collections.swap(row, from, to);
        Collections.swap(order, start, end);
        updateHint();
    }

    private void updateHint() {
        String action = order.equals(original) ? "确定退出" : locked ? "确定保存" : "确定并锁定";
        hint.setText("第 " + (order.indexOf(id) + 1) + " / " + order.size()
                + " 位     ‹  左右移动  ›     " + action + "     返回取消");
    }
}
