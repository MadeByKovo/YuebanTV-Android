package local.yueban.independent;

import android.graphics.Rect;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/** Resolve candidates against the live foreground page on each remote press. */
final class HongguoPhoneFocus {
    static final String PACKAGE = "com.phoenix.read";
    private AccessibilityNodeInfo selected;
    private View outline;
    private WindowManager windows;

    boolean hasSelection() { return selected != null; }

    private int generation;
    private int pendingEpisode;
    private int queuedDirection;
    private boolean groupRow;
    private String topTab, bottomTab;
    private static final class ReturnPoint {
        final Rect area;
        final String id;
        final int textHash;
        ReturnPoint(Rect rect, AccessibilityNodeInfo item) {
            area = new Rect(rect);
            id = item == null ? null : item.getViewIdResourceName();
            textHash = item == null ? 0 : label(item).hashCode();
        }
        AccessibilityNodeInfo match(List<AccessibilityNodeInfo> items) {
            AccessibilityNodeInfo nearest = null;
            double distance = Double.POSITIVE_INFINITY;
            for (AccessibilityNodeInfo n : items) {
                if (textHash == 0 || !java.util.Objects.equals(id, n.getViewIdResourceName()) || textHash != label(n).hashCode()) continue;
                Rect r = bounds(n);
                double d = Math.hypot(r.centerX()-area.centerX(),r.centerY()-area.centerY());
                if (d < distance) { distance = d; nearest = n; }
            }
            return nearest != null ? nearest : closest(items, area);
        }
    }
    private final java.util.LinkedHashMap<Integer, ReturnPoint> returns = new java.util.LinkedHashMap<>();
    private String selectionId;
    private int selectionText;

    private boolean unchanged(AccessibilityNodeInfo node, Rect screen) {
        return selected != null && node.equals(selected)
                && java.util.Objects.equals(selectionId, node.getViewIdResourceName())
                && selectionText == label(node).hashCode()
                && clippedBounds(node, screen).equals(outlinedBounds);
    }

    void forget() {
        clear();
        returns.clear();
        topTab = bottomTab = null;
    }

    private void remember(AccessibilityNodeInfo root, Rect location, AccessibilityNodeInfo item) {
        returns.put(root.getWindowId(), new ReturnPoint(location, item));
        if (returns.size() > 5) returns.remove(returns.keySet().iterator().next());
    }

    private static String label(AccessibilityNodeInfo n) {
        return String.valueOf(n.getText() != null ? n.getText() : n.getContentDescription());
    }

    private static boolean horizontal(int key) {
        return key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    private static boolean sameRow(Rect a, Rect b) {
        return Math.abs(a.centerY() - b.centerY()) * 2 < Math.min(a.height(), b.height());
    }

    private static AccessibilityNodeInfo closest(List<AccessibilityNodeInfo> items, Rect reference) {
        AccessibilityNodeInfo best = items.get(0);
        if (reference == null) return best;
        double score = Double.POSITIVE_INFINITY;
        for (AccessibilityNodeInfo item : items) {
            Rect b = bounds(item);
            double d = Math.hypot(b.centerX() - reference.centerX(), b.centerY() - reference.centerY());
            if (d < score) { score = d; best = item; }
        }
        return best;
    }

    // Move in screen space. Episode IDs and child order can be sparse, reversed or recycled.
    private static AccessibilityNodeInfo adjacent(List<AccessibilityNodeInfo> items, Rect origin, int key) {
        AccessibilityNodeInfo best = null;
        double score = Double.POSITIVE_INFINITY;
        for (AccessibilityNodeInfo item : items) {
            double d = distance(origin, bounds(item), key);
            if (d < score) { score = d; best = item; }
        }
        return best;
    }
    private String selectedEpisode;
    private Rect outlinedBounds;
    private boolean inEpisodes;
    private final android.os.Handler scrollHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable afterScroll;

    void scrolled(PhoneRemoteAccessibility service, int window) {
        if (!inEpisodes || groupRow || pendingEpisode != 0 || selected == null || selected.getWindowId() != window) return;
        if (outline != null) outline.setVisibility(View.INVISIBLE);
        if (afterScroll != null) scrollHandler.removeCallbacks(afterScroll);
        int ticket = generation;
        afterScroll = () -> {
            if (ticket != generation || pendingEpisode != 0) return;
            AccessibilityNodeInfo root = service.hongguoCallbackRoot(window);
            try {
                if (root == null || root.getWindowId() != window) { clear(); return; }
                List<AccessibilityNodeInfo> cells = visibleEpisodes(root);
                try {
                    if (cells.isEmpty()) { clear(); return; }
                    highlight(service, root, anchor(cells));
                } finally { for (AccessibilityNodeInfo cell : cells) cell.recycle(); }
            } finally { if (root != null) root.recycle(); }
        };
        scrollHandler.postDelayed(afterScroll, 150);
    }

    // Red Fruit 7.4.3.64 exposes the now-playing icon separately from the number.
    // Match it only to a single visible cell, without assuming a fixed column count.
    private AccessibilityNodeInfo playingCell(AccessibilityNodeInfo root, List<AccessibilityNodeInfo> cells) {
        if (outlinedBounds != null || selectedEpisode != null) return null;
        List<AccessibilityNodeInfo> icons = new ArrayList<>(root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/a1d"));
        if (bounds(root).width() > bounds(root).height())
            icons.addAll(root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/a1i"));
        AccessibilityNodeInfo match = null;
        try {
            for (AccessibilityNodeInfo icon : icons) {
                if (!icon.isVisibleToUser() || icon.getWindowId() != root.getWindowId()
                        || !PACKAGE.contentEquals(String.valueOf(icon.getPackageName()))) continue;
                Rect mark = bounds(icon);
                if (mark.isEmpty()) continue;
                for (AccessibilityNodeInfo cell : cells) if (bounds(cell).contains(mark.centerX(), mark.centerY())) {
                    if (match != null && !match.equals(cell)) return null;
                    match = cell;
                }
            }
            return match;
        } finally { for (AccessibilityNodeInfo icon : icons) icon.recycle(); }
    }

    private AccessibilityNodeInfo anchor(List<AccessibilityNodeInfo> cells) {
        AccessibilityNodeInfo closest = cells.get(0);
        double best = Double.POSITIVE_INFINITY;
        for (AccessibilityNodeInfo cell : cells) {
            if (label(cell).equals(selectedEpisode)) return cell;
            if (outlinedBounds == null) {
                if (cell.isSelected() || cell.isChecked()) return cell;
            } else {
                Rect rect = bounds(cell);
                double d = Math.hypot(rect.centerX()-outlinedBounds.centerX(), rect.centerY()-outlinedBounds.centerY());
                if (d < best) { best = d; closest = cell; }
            }
        }
        return closest;
    }

    // Old players expose dedicated episode ids. For a renamed grid require
    // a heading AND an aligned run of consecutive numbers below it. Like
    // counters, chapter ranges and a lone "选集" action are not a picker.
    private static void gatherNumbers(AccessibilityNodeInfo n, Rect area, int window, boolean side,
                                      List<AccessibilityNodeInfo> cells) {
        if (n.getWindowId() != window || !PACKAGE.contentEquals(String.valueOf(n.getPackageName()))) return;
        if (reachable(n, area) && (side ? label(n) : String.valueOf(n.getText())).matches("[1-9][0-9]{0,3}")
                && area.contains(bounds(n))) {
            cells.add(AccessibilityNodeInfo.obtain(n));
            return;
        }
        for (int i = 0, count = n.getChildCount(); i < count; i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child == null) continue;
            try { gatherNumbers(child, area, window, side, cells); } finally { child.recycle(); }
        }
    }

    private static boolean neighbors(AccessibilityNodeInfo a, AccessibilityNodeInfo b) {
        Rect left = bounds(a), right = bounds(b);
        return sameRow(left, right) && right.left >= left.right
                && Math.min(left.height(), right.height()) * 2 >= Math.max(left.height(), right.height())
                && Integer.parseInt(label(b)) == Integer.parseInt(label(a)) + 1;
    }

    // A two-column drawer has no run of three in one row. Require two
    // consecutive, aligned pairs in the right panel, never a vertical counter strip.
    private static boolean pairedRows(List<AccessibilityNodeInfo> cells, int i) {
        if (i < 3) return false;
        AccessibilityNodeInfo a = cells.get(i-3), b = cells.get(i-2), c = cells.get(i-1), d = cells.get(i);
        if (!neighbors(a, b) || !neighbors(c, d) || bounds(c).top < bounds(a).bottom
                || Integer.parseInt(label(c)) != Integer.parseInt(label(b)) + 1) return false;
        for (int k = i-3; k < i; k++) {
            if (!java.util.Objects.equals(cells.get(k).getViewIdResourceName(), d.getViewIdResourceName())) return false;
        }
        return Math.abs(bounds(a).centerX()-bounds(c).centerX()) < bounds(a).width()/2
                && Math.abs(bounds(b).centerX()-bounds(d).centerX()) < bounds(b).width()/2;
    }

    private static void discoverGrid(AccessibilityNodeInfo root, Rect viewport, List<AccessibilityNodeInfo> cells) {
        List<AccessibilityNodeInfo> headers = root.findAccessibilityNodeInfosByText("选集");
        Rect header = null;
        try {
            for (AccessibilityNodeInfo n : headers) {
                if (!reachable(n, viewport) || n.getWindowId() != root.getWindowId()
                        || !PACKAGE.contentEquals(String.valueOf(n.getPackageName()))) continue;
                Rect r = bounds(n);
                String title = label(n).trim();
                if (!"选集".equals(title) && !(viewport.width() > viewport.height()
                        && r.centerX() > viewport.centerX() && title.matches("选集 *[（(]?共?[0-9]{1,4}集[）)]?"))) continue;
                if (r.bottom >= viewport.bottom - viewport.height() / 6) continue;
                if (header != null && !header.equals(r)) return;
                header = r;
            }
        } finally { for (AccessibilityNodeInfo n : headers) n.recycle(); }
        if (header == null) return;
        Rect area = new Rect(viewport);
        area.top = header.bottom;
        boolean side = viewport.width() > viewport.height() && header.centerX() > viewport.centerX();
        if (side) area.left = viewport.centerX();
        gatherNumbers(root, area, root.getWindowId(), side, cells);
        retainGrid(cells, side);
    }

    private static void retainGrid(List<AccessibilityNodeInfo> cells, boolean side) {
        cells.sort(java.util.Comparator.comparingInt((AccessibilityNodeInfo n) -> bounds(n).top)
                .thenComparingInt(n -> bounds(n).left));
        AccessibilityNodeInfo sample = null;
        for (int i = 2; i < cells.size(); i++) {
            if (side && pairedRows(cells, i)) {
                sample = cells.get(i);
                break;
            }
            if (neighbors(cells.get(i-2), cells.get(i-1)) && neighbors(cells.get(i-1), cells.get(i))) {
                AccessibilityNodeInfo mid = cells.get(i-1);
                if (java.util.Objects.equals(mid.getViewIdResourceName(), cells.get(i-2).getViewIdResourceName())
                        && java.util.Objects.equals(mid.getViewIdResourceName(), cells.get(i).getViewIdResourceName())) {
                    sample = mid;
                    break;
                }
            }
        }
        for (int i = cells.size()-1; i >= 0; i--) {
            AccessibilityNodeInfo cell = cells.get(i);
            if (sample == null || !java.util.Objects.equals(sample.getViewIdResourceName(), cell.getViewIdResourceName())
                    || !java.util.Objects.equals(sample.getClassName(), cell.getClassName())
                    || Math.abs(bounds(cell).height() - bounds(sample).height()) > bounds(sample).height()/2)
                cells.remove(i).recycle();
        }
    }

    // In 7.5.2.32 the landscape list (hqs) and its number cells (jsl) can
    // be queried independently of the toolbar and the "选集" text index.
    private static void landscapeEpisodes(AccessibilityNodeInfo root, Rect screen, List<AccessibilityNodeInfo> cells) {
        if (screen.width() <= screen.height()) return;
        List<AccessibilityNodeInfo> lists = root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/hqs");
        try {
            AccessibilityNodeInfo drawer = null;
            for (AccessibilityNodeInfo list : lists) {
                Rect box = bounds(list);
                if (list.getWindowId() != root.getWindowId() || !reachable(list, screen)
                        || !PACKAGE.contentEquals(String.valueOf(list.getPackageName()))
                        || box.centerX() <= screen.centerX() || box.height() < screen.height()/4) continue;
                if (drawer != null) return;
                drawer = list;
            }
            // A flattened accessibility tree can omit the RecyclerView.
            // With no list boundary require a grid of consecutive numbers.
            Rect area = drawer == null ? new Rect(screen) : clippedBounds(drawer, screen);
            if (drawer == null) area.left = screen.centerX();
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/jsl")) {
                if (n.getWindowId() == root.getWindowId() && PACKAGE.contentEquals(String.valueOf(n.getPackageName()))
                        && reachable(n, area) && label(n).matches("[0-9]{1,4}")) cells.add(n);
                else n.recycle();
            }
            if (drawer == null && !cells.isEmpty()) retainGrid(cells, true);
        } finally { for (AccessibilityNodeInfo list : lists) list.recycle(); }
    }

    static List<AccessibilityNodeInfo> episodeCells(AccessibilityNodeInfo root, Rect viewport) {
        List<AccessibilityNodeInfo> cells = new ArrayList<>();
        landscapeEpisodes(root, viewport, cells);
        if (!cells.isEmpty()) return cells;
        for (String id : new String[]{"jqi", "jje", "js5"}) {
            for (AccessibilityNodeInfo cell : root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/" + id)) {
                if (reachable(cell, viewport) && String.valueOf(cell.getText()).matches("[0-9]+")) cells.add(cell);
                else cell.recycle();
            }
        }
        if (cells.isEmpty()) discoverGrid(root, viewport, cells);
        return cells;
    }

    private List<AccessibilityNodeInfo> visibleEpisodes(AccessibilityNodeInfo root) {
        Rect viewport = portraitGrid(root);
        if (viewport == null) viewport = bounds(root);
        // The header can be above the scrolling viewport.
        List<AccessibilityNodeInfo> cells = episodeCells(root, bounds(root));
        int tallest = 0;
        for (AccessibilityNodeInfo cell : cells) tallest = Math.max(tallest, bounds(cell).height());
        for (int i = cells.size() - 1; i >= 0; i--) {
            Rect rect = bounds(cells.get(i));
            Rect shown = clippedBounds(cells.get(i), viewport);
            if (shown.height() < tallest * .85f || shown.width() < rect.width() * .85f) cells.remove(i).recycle();
        }
        return cells;
    }

    private boolean feedNavigation;
    // A second OK can arrive while the old tab still owns the visible episode.
    private String switchingTo;
    private long switchStarted;
    private int switchWindow;

    boolean leaveFeedNavigation() {
        if (!feedNavigation || selected == null) return false;
        clear();
        return true;
    }

    void clear() {
        feedNavigation = false;
        switchingTo = null;
        generation++;
        inEpisodes = false;
        queuedDirection = 0;
        groupRow = false;
        outlinedBounds = null;
        if (afterScroll != null) scrollHandler.removeCallbacks(afterScroll);
        pendingEpisode = 0;
        selectedEpisode = null;
        selectionId = null;
        selectionText = 0;
        if (selected != null) selected.recycle();
        selected = null;
        if (outline != null) windows.removeViewImmediate(outline);
        outline = null;
    }

    static boolean click(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = AccessibilityNodeInfo.obtain(node);
        while (current != null) {
            AccessibilityNodeInfo parent;
            try {
                if (current.isEnabled() && current.isClickable() &&
                        current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                parent = current.getParent();
            } finally { current.recycle(); }
            current = parent;
        }
        return false;
    }

    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect rect = new Rect();
        node.getBoundsInScreen(rect);
        return rect;
    }

    // Bounds and gestures are in screen coordinates, including a letterboxed window's offset.
    static boolean reachable(AccessibilityNodeInfo node, Rect window) {
        if (!node.isVisibleToUser() || !node.isEnabled()) return false;
        Rect r = bounds(node);
        return !r.isEmpty() && window.contains(r.centerX(), r.centerY());
    }

    private static Rect clippedBounds(AccessibilityNodeInfo node, Rect viewport) {
        Rect r = bounds(node);
        if (!r.intersect(viewport)) r.setEmpty();
        return r;
    }

    private static void collect(AccessibilityNodeInfo node, Rect viewport, List<AccessibilityNodeInfo> items) {
        if (reachable(node, viewport) && (node.isClickable() || node.isEditable()) && !(bounds(node).width() >= viewport.width() * .95f
                && bounds(node).height() >= viewport.height() * .8f)) items.add(AccessibilityNodeInfo.obtain(node));
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try { collect(child, viewport, items); } finally { child.recycle(); }
        }
    }

    private static boolean id(AccessibilityNodeInfo n, String suffix) {
        return (PACKAGE + ":id/" + suffix).equals(n.getViewIdResourceName());
    }

    private static boolean fullScreenButton(AccessibilityNodeInfo n) {
        return id(n, "jsx") || "全屏观看".equals(label(n)) || "全屏".equals(label(n));
    }

    private static boolean feedControl(AccessibilityNodeInfo n) {
        return id(n, "ard") || id(n, "hww") || "搜索".equals(label(n))
                || "观看完整".equals(label(n)) || fullScreenButton(n);
    }

    private static boolean playbackControl(AccessibilityNodeInfo n) {
        String text = label(n);
        return fullScreenButton(n) || id(n, "i7s") || id(n, "kkz") || id(n, "i0y") || id(n, "kvn")
                || id(n, "ko7") || id(n, "i1k") || "选集".equals(text)
                || "倍速".equals(text) || text.matches("[0-9]+([.][0-9]+)?(x|×|倍速?)")
                || "播放".equals(text) || "暂停".equals(text) || "继续播放".equals(text);
    }

    // Filter only the short-series player, never search results, episode sheets or dialogs.
    private static void restrictPlayer(PhoneRemoteAccessibility service, AccessibilityNodeInfo root,
                                       List<AccessibilityNodeInfo> items) {
        if (!service.seriesPlayer(root)) return;
        for (int i = items.size()-1; i >= 0; i--)
            if (!playbackControl(items.get(i))) items.remove(i).recycle();
    }

    // The clickable wrapper can be renamed, and Android may omit its
    // non-interactive parents. Use either the series container or the
    // visible action/episode text within this row. Never tap by position alone.
    private static final java.util.regex.Pattern SERIES_ACTION = java.util.regex.Pattern.compile(
            "(?:观看完整(?:短剧|剧集|版)?|看全集|看全剧|观看全集|进入剧集|查看全集|.*(?:共|全|更新至|第)\\s*[0-9]{1,4}\\s*集(?:[ ·|｜/，,].{0,24})?)");

    private static boolean seriesText(AccessibilityNodeInfo n, Rect row, int window, int depth) {
        if (n.getWindowId() != window || !n.isVisibleToUser()
                || !PACKAGE.contentEquals(String.valueOf(n.getPackageName()))) return false;
        if (row.contains(bounds(n)) && (SERIES_ACTION.matcher(String.valueOf(n.getText()).trim()).matches()
                || SERIES_ACTION.matcher(String.valueOf(n.getContentDescription()).trim()).matches())) return true;
        if (depth == 0) return false;
        for (int i = 0, count = n.getChildCount(); i < count; i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child == null) continue;
            try { if (seriesText(child, row, window, depth-1)) return true; }
            finally { child.recycle(); }
        }
        return false;
    }

    private static boolean seriesEntry(AccessibilityNodeInfo n, Rect screen, Rect nav, int window,
                                       boolean allowText) {
        Rect r = bounds(n);
        if (!n.isClickable() || n.isEditable() || n.isScrollable() || n.isCheckable()
                || !screen.contains(r) || r.bottom > nav.top || r.centerY() <= screen.centerY()
                || r.width() < screen.width() / 2 || r.height() > screen.height() / 4) return false;
        if (n.getWindowId() != window || !PACKAGE.contentEquals(String.valueOf(n.getPackageName()))) return false;
        if (id(n, "ard")) return true; // legacy, often has no text
        if (nav.top - r.bottom > screen.height() / 8) return false;
        AccessibilityNodeInfo p = n.getParent();
        for (int depth = 0; p != null; depth++) {
            AccessibilityNodeInfo next = null;
            try {
                if (p.getWindowId() != window) return false;
                if (!bounds(p).contains(r)) break;
                if (id(p, "bottom_relate_series_container")) return p.isVisibleToUser();
                if (depth < 2 && bounds(p).height() <= screen.height()/4) next = p.getParent();
            } finally { p.recycle(); }
            p = next;
        }
        return allowText && seriesText(n, r, window, 6);
    }

    private static double distance(Rect from, Rect to, int key) {
        int dx = to.centerX() - from.centerX(), dy = to.centerY() - from.centerY();
        boolean horizontal = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
        int forward = horizontal ? dx : dy;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_UP) forward = -forward;
        if (forward <= 0) return Double.POSITIVE_INFINITY;
        if (horizontal) {
            if (!sameRow(from, to)) return Double.POSITIVE_INFINITY;
            return forward + Math.abs(dy) * .25;
        }
        if (sameRow(from, to)) return Double.POSITIVE_INFINITY;
        // Compare edge gaps before centres so a tall search result remains reachable.
        int gap = Math.max(0, key == KeyEvent.KEYCODE_DPAD_DOWN ? to.top - from.bottom : from.top - to.bottom);
        int lateral = Math.max(0, Math.max(to.left - from.right, from.left - to.right));
        return gap * 4.0 + lateral + Math.abs(dx) * .35 + forward * .05;
    }

    boolean compactSheet(AccessibilityNodeInfo root) {
        Rect screen = bounds(root);
        if (screen.height() <= screen.width()) return false;
        List<AccessibilityNodeInfo> footers = root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/jkp");
        try {
            for (AccessibilityNodeInfo footer : footers) {
                if (!footer.isVisibleToUser() || !Rect.intersects(screen, bounds(footer))) continue;
                Rect grid = portraitGrid(root);
                return grid == null || grid.height() < screen.height() / 4;
            }
        } finally { for (AccessibilityNodeInfo footer : footers) footer.recycle(); }
        return false;
    }

    boolean handle(PhoneRemoteAccessibility service, AccessibilityNodeInfo root, int key) {
        if (key != KeyEvent.KEYCODE_DPAD_CENTER && (key < KeyEvent.KEYCODE_DPAD_UP || key > KeyEvent.KEYCODE_DPAD_RIGHT)) return false;
        List<AccessibilityNodeInfo> items = new ArrayList<>();
        try {
            if (pendingEpisode != 0) {
                if (key != KeyEvent.KEYCODE_DPAD_CENTER) queuedDirection = key;
                return true;
            }
            if (compactSheet(root)) {
                Rect screen = bounds(root);
                if (service.gesture(android.view.Display.DEFAULT_DISPLAY, true, screen.exactCenterX(),
                        screen.top + screen.height() * .82f, screen.exactCenterX(), screen.top + screen.height() * .26f)) {
                    clear();
                    inEpisodes = true;
                    pendingEpisode = -1;
                    restoreEpisode(service, root.getWindowId(), -1, ++generation, 0);
                }
                return true;
            }
            items.addAll(visibleEpisodes(root));
            if (!items.isEmpty()) {
                if (!inEpisodes) { clear(); inEpisodes = true; }
                items.sort(java.util.Comparator.comparingInt((AccessibilityNodeInfo n) -> bounds(n).top)
                        .thenComparingInt(n -> bounds(n).left));
                if (groupRow && groups(service, root, items, key)) return true;
                int index = -1;
                for (int i = 0; i < items.size(); i++) {
                    if (label(items.get(i)).equals(selectedEpisode)) { index = i; break; }
                }
                if (index < 0) {
                    AccessibilityNodeInfo playing = playingCell(root, items);
                    AccessibilityNodeInfo start = playing != null ? playing : anchor(items);
                    boolean initial = selected == null && (playing != null || start.isSelected() || start.isChecked());
                    highlight(service, root, start);
                    if (!initial || key == KeyEvent.KEYCODE_DPAD_CENTER) return true;
                    index = items.indexOf(start);
                }
                AccessibilityNodeInfo current = items.get(index);
                if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
                    Rect list = portraitGrid(root);
                    Rect rect = clippedBounds(current, list == null ? bounds(root) : list);
                    if (rect.isEmpty()) { clear(); return true; }
                    if (outline == null || outline.getVisibility() != View.VISIBLE || !rect.equals(outlinedBounds)) {
                        highlight(service, root, current);
                        return true;
                    }
                    if (service.gesture(android.view.Display.DEFAULT_DISPLAY, false, rect.exactCenterX(), rect.exactCenterY(), 0, 0)) {
                        clear();
                        service.episodeTapped(root);
                    }
                    return true;
                }
                AccessibilityNodeInfo next = adjacent(items, bounds(current), key);
                if (next != null) {
                    highlight(service, root, next);
                    return true;
                }
                if (horizontal(key)) return true;
                int delta = key == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
                if (delta < 0 && !canScrollBack(current) && groups(service, root, items, key)) return true;
                Rect viewport = portraitGrid(root);
                AccessibilityNodeInfo parent = current.getParent();
                while (parent != null) {
                    AccessibilityNodeInfo ancestor;
                    try {
                        // The portrait sheet nests the vertical episode list inside another pager.
                        // Scroll inside this list and reacquire the next visible row by position.
                        if ("com.phoenix.read:id/dev".equals(parent.getViewIdResourceName()) &&
                                bounds(root).height() > bounds(root).width()) {
                            Rect list = viewport != null ? viewport : bounds(parent);
                            float y = list.bottom - Math.min(35, list.height() / 6);
                            boolean compact = list.height() < bounds(root).height() * .35f;
                            float travel = compact ? bounds(root).height() * .48f : bounds(current).width() * 1.6f;
                            float end = delta > 0 ? Math.max(bounds(root).top + 1, y - travel) : y;
                            float start = delta > 0 ? y : Math.max(list.top + 4, y - travel);
                            if (service.gesture(android.view.Display.DEFAULT_DISPLAY, true, list.exactCenterX(),
                                    start, list.exactCenterX(), end)) {
                                beginScroll(service, root, key);
                                return true;
                            }
                        }
                        if (parent.isScrollable() && parent.performAction(delta > 0 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD :
                                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                            beginScroll(service, root, key);
                            return true;
                        }
                        ancestor = parent.getParent();
                    } finally { parent.recycle(); }
                    parent = ancestor;
                }
                return true;
            }
            if (PhoneRemoteAccessibility.episodeGridVisible(root)) return true;
            if (inEpisodes) clear();
            collect(root, bounds(root), items);
            restrictPlayer(service, root, items);
            items.sort((a,b) -> {
                Rect first = bounds(a), second = bounds(b);
                int row = Integer.compare(first.top, second.top);
                return row == 0 ? Integer.compare(first.left, second.left) : row;
            });
            if (items.isEmpty()) { clear(); return false; }
            return navigate(service, root, items, key);
        } finally {
            for (AccessibilityNodeInfo item : items) item.recycle();
        }
    }

    private static boolean canScrollBack(AccessibilityNodeInfo cell) {
        AccessibilityNodeInfo parent = cell.getParent();
        while (parent != null) {
            AccessibilityNodeInfo next;
            try {
                if (parent.isScrollable() || (PACKAGE + ":id/dev").equals(parent.getViewIdResourceName())) {
                    return (parent.getActions() & AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) != 0;
                }
                next = parent.getParent();
            } finally { parent.recycle(); }
            parent = next;
        }
        return false;
    }

    private boolean groups(PhoneRemoteAccessibility service, AccessibilityNodeInfo root,
                           List<AccessibilityNodeInfo> cells, int key) {
        List<AccessibilityNodeInfo> groups = new ArrayList<>();
        try {
            Rect screen = bounds(root);
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/h6f")) {
                if (reachable(n, screen) && bounds(n).bottom <= bounds(cells.get(0)).centerY()) groups.add(n);
                else n.recycle();
            }
            if (groups.isEmpty()) { groupRow = false; return false; }
            if (groupRow && key == KeyEvent.KEYCODE_DPAD_DOWN) {
                groupRow = false;
                AccessibilityNodeInfo next = adjacent(cells, outlinedBounds, key);
                highlight(service, root, next == null ? anchor(cells) : next);
                return true;
            }
            AccessibilityNodeInfo next = closest(groups, outlinedBounds);
            if (groupRow) {
                if (key == KeyEvent.KEYCODE_DPAD_CENTER && unchanged(next, screen)) {
                    if (click(next)) clear();
                    return true;
                }
                AccessibilityNodeInfo side = horizontal(key) ? adjacent(groups, bounds(next), key) : null;
                if (side != null) next = side;
            }
            groupRow = true;
            highlight(service, root, next);
            return true;
        } finally { for (AccessibilityNodeInfo n : groups) n.recycle(); }
    }

    private boolean navigate(PhoneRemoteAccessibility service, AccessibilityNodeInfo root,
                             List<AccessibilityNodeInfo> items, int key) {
        int index = items.indexOf(selected);
        ReturnPoint last = returns.remove(root.getWindowId());
        AccessibilityNodeInfo current = index >= 0 ? items.get(index)
                : last != null ? last.match(items) : closest(items, outlinedBounds);
        if (index >= 0 && key == KeyEvent.KEYCODE_DPAD_CENTER) {
            if (!unchanged(current, bounds(root))) {
                highlight(service, root, current);
                return true;
            }
            if (click(current)) {
                remember(root, outlinedBounds, current);
                clear();
            }
            return true;
        }
        if (index >= 0) {
            AccessibilityNodeInfo next = adjacent(items, bounds(current), key);
            if (next != null) current = next;
            else {
                AccessibilityNodeInfo parent = current.getParent();
                while (parent != null) {
                    boolean forward = key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_RIGHT;
                    Rect area = bounds(parent);
                    boolean axis = horizontal(key) ? area.height() <= bounds(current).height() * 2
                            : area.height() > bounds(current).height();
                    boolean scrolled = axis && parent.isScrollable() && parent.performAction(forward ?
                            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
                    AccessibilityNodeInfo ancestor = scrolled ? null : parent.getParent();
                    parent.recycle();
                    if (scrolled) {
                        remember(root, bounds(current), null);
                        clear();
                        recover(service, root.getWindowId());
                        return true;
                    }
                    parent = ancestor;
                }
            }
        }
        highlight(service, root, current);
        return true;
    }

    void recover(PhoneRemoteAccessibility service, int window) {
        if (!returns.containsKey(window)) return;
        int ticket = generation;
        scrollHandler.postDelayed(() -> {
            if (ticket != generation || selected != null || !returns.containsKey(window)) return;
            AccessibilityNodeInfo root = service.hongguoCallbackRoot(window);
            List<AccessibilityNodeInfo> items = new ArrayList<>();
            try {
                if (root == null || root.getWindowId() != window || !PACKAGE.contentEquals(String.valueOf(root.getPackageName()))
                        || PhoneRemoteAccessibility.episodeGridVisible(root)) return;
                collect(root, bounds(root), items);
                restrictPlayer(service, root, items);
                if (!items.isEmpty()) highlight(service, root, returns.remove(window).match(items));
            } finally {
                for (AccessibilityNodeInfo item : items) item.recycle();
                if (root != null) root.recycle();
            }
        }, 220);
    }

    private Rect portraitGrid(AccessibilityNodeInfo root) {
        if (bounds(root).width() >= bounds(root).height()) return null;
        List<AccessibilityNodeInfo> grids = root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/dev");
        List<AccessibilityNodeInfo> footers = root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/jkp");
        try {
            for (AccessibilityNodeInfo grid : grids) {
                if (!grid.isVisibleToUser()) continue;
                Rect rect = bounds(grid);
                if (!rect.intersect(bounds(root))) continue;
                for (AccessibilityNodeInfo footer : footers) {
                    Rect bar = bounds(footer);
                    if (footer.isVisibleToUser() && Rect.intersects(rect, bar) && bar.top > rect.top)
                        rect.bottom = Math.min(rect.bottom, bar.top);
                }
                if (!rect.isEmpty()) return rect;
            }
            return null;
        } finally {
            for (AccessibilityNodeInfo grid : grids) grid.recycle();
            for (AccessibilityNodeInfo footer : footers) footer.recycle();
        }
    }

    private void beginScroll(PhoneRemoteAccessibility service, AccessibilityNodeInfo root, int key) {
        pendingEpisode = key;
        if (outline != null) outline.setVisibility(View.INVISIBLE);
        restoreEpisode(service, root.getWindowId(), key, ++generation, 0);
    }

    private void restoreEpisode(PhoneRemoteAccessibility service, int window, int key, int ticket, int attempt) {
        scrollHandler.postDelayed(() -> {
            if (ticket != generation) return;
            AccessibilityNodeInfo root = service.hongguoCallbackRoot(window);
            try {
                if (root == null || root.getWindowId() != window ||
                        !PACKAGE.contentEquals(String.valueOf(root.getPackageName()))) { clear(); return; }
                List<AccessibilityNodeInfo> cells = visibleEpisodes(root);
                try {
                    AccessibilityNodeInfo target = null;
                    if (!cells.isEmpty()) {
                        AccessibilityNodeInfo prior = null;
                        for (AccessibilityNodeInfo n : cells) if (label(n).equals(selectedEpisode)) prior = n;
                        if (prior != null && key > 0) target = adjacent(cells, bounds(prior), key);
                        if (prior == null || attempt >= 5) {
                            target = playingCell(root, cells);
                            if (target == null) target = anchor(cells);
                        }
                    }
                    if (target != null) {
                        pendingEpisode = 0;
                        highlight(service, root, target);
                        int queued = queuedDirection;
                        queuedDirection = 0;
                        if (queued != 0) handle(service, root, queued);
                    } else if (attempt < 5) restoreEpisode(service, window, key, ticket, attempt + 1);
                    else clear();
                } finally { for (AccessibilityNodeInfo cell : cells) cell.recycle(); }
            } finally { if (root != null) root.recycle(); }
        }, attempt == 0 ? 330 : 100);
    }

    private void highlight(PhoneRemoteAccessibility service, AccessibilityNodeInfo root, AccessibilityNodeInfo next) {
        if (selected != null) selected.recycle();
        selected = AccessibilityNodeInfo.obtain(next);
        selectionId = next.getViewIdResourceName();
        selectionText = label(next).hashCode();
        selectedEpisode = inEpisodes && !groupRow ? label(next) : null;
        Rect grid = inEpisodes && !groupRow ? portraitGrid(root) : null;
        Rect rect = clippedBounds(next, grid == null ? bounds(root) : grid);
        if (rect.isEmpty()) { clear(); return; }
        outlinedBounds = new Rect(rect);
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(rect.width(), rect.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.LEFT;
        layout.x = rect.left;
        layout.y = rect.top;
        if (Build.VERSION.SDK_INT >= 30) layout.setFitInsetsTypes(0);
        if (outline == null) {
            windows = service.getSystemService(WindowManager.class);
            outline = new View(service);
            GradientDrawable border = new GradientDrawable();
            border.setColor(0x182998ff);
            border.setStroke(SettingsUi.dp(service, 3), 0xff2998ff);
            outline.setBackground(border);
            windows.addView(outline, layout);
        } else windows.updateViewLayout(outline, layout);
        outline.setVisibility(View.VISIBLE);
    }

    // Choose the outermost row with at least two peers, excluding stray content labels.
    private static void retainRow(List<AccessibilityNodeInfo> nodes, boolean bottom) {
        Rect anchor = null;
        for (AccessibilityNodeInfo candidate : nodes) {
            Rect r = bounds(candidate);
            if (anchor != null && (bottom ? r.centerY() <= anchor.centerY() : r.centerY() >= anchor.centerY())) continue;
            for (AccessibilityNodeInfo peer : nodes) {
                Rect p = bounds(peer);
                if (p.centerX() != r.centerX() && p.top <= r.centerY() && p.bottom > r.centerY()) {
                    anchor = r;
                    break;
                }
            }
        }
        for (int i=nodes.size()-1; i>=0; i--) {
            Rect r = bounds(nodes.get(i));
            if (anchor == null || r.top > anchor.centerY() || r.bottom <= anchor.centerY())
                nodes.remove(i).recycle();
        }
    }

    // Some versions expose selection on the clickable tab enclosing the text.
    // Do not inherit selection from the row or the page behind it.
    private static boolean activeTab(AccessibilityNodeInfo tab) {
        if (tab.isSelected() || tab.isChecked()) return true;
        Rect text = bounds(tab);
        AccessibilityNodeInfo p = tab.getParent();
        for (int depth = 0; p != null; depth++) {
            AccessibilityNodeInfo next = null;
            try {
                Rect r = bounds(p);
                if (p.getWindowId() != tab.getWindowId() || !p.isVisibleToUser()
                        || !r.contains(text.centerX(), text.centerY())
                        || r.height() > 2 * text.height() || r.width() > 2 * text.width()) break;
                if (p.isSelected() || p.isChecked()) return true;
                if (p.isClickable() || depth >= 2) break;
                next = p.getParent();
            } finally { p.recycle(); }
            p = next;
        }
        return false;
    }

    // Use the same visible, window-relative area for recognition and dispatch.
    // Preloaded pages can be in the tree but outside the foreground window.
    private static Rect feedArea(AccessibilityNodeInfo pager, Rect screen, Rect nav, int window) {
        if (pager.getWindowId() != window || !reachable(pager, screen)
                || !PACKAGE.contentEquals(String.valueOf(pager.getPackageName()))) return null;
        Rect r = clippedBounds(pager, screen);
        return r.width() >= screen.width() * .8f && r.height() >= screen.height() * .6f
                && r.bottom >= nav.top - screen.height()/8 ? r : null;
    }

    private static Rect videoFeed(AccessibilityNodeInfo root, Rect screen, Rect nav) {
        int window = root.getWindowId();
        List<AccessibilityNodeInfo> pagers = root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/l0");
        try {
            for (AccessibilityNodeInfo pager : pagers) {
                Rect area = feedArea(pager, screen, nav, window);
                if (area != null) return area;
            }
        } finally { for (AccessibilityNodeInfo pager : pagers) pager.recycle(); }
        // If the id changed, only use a pager enclosing the visible series bar.
        // Reject the outer horizontal channel pager spanning the whole window.
        List<AccessibilityNodeInfo> bars = root.findAccessibilityNodeInfosByViewId(
                PACKAGE + ":id/bottom_relate_series_container");
        try {
            for (AccessibilityNodeInfo bar : bars) {
                if (bar.getWindowId() != window || !reachable(bar, screen)) continue;
                Rect row = bounds(bar);
                if (!screen.contains(row) || row.bottom > nav.top || row.width() < screen.width()/2
                        || nav.top - row.bottom > screen.height()/8) continue;
                AccessibilityNodeInfo p = bar.getParent();
                for (int depth = 0; p != null; depth++) {
                    AccessibilityNodeInfo next = null;
                    try {
                        if (p.getWindowId() != window) break;
                        if (p.isScrollable() && String.valueOf(p.getClassName()).contains("ViewPager")) {
                            Rect area = feedArea(p, screen, nav, window);
                            if (area != null && area.bottom <= nav.top && area.contains(row)) return area;
                        }
                        if (depth < 15) next = p.getParent();
                    } finally { p.recycle(); }
                    p = next;
                }
            }
            return null;
        } finally { for (AccessibilityNodeInfo bar : bars) bar.recycle(); }
    }

    boolean homeTabs(PhoneRemoteAccessibility service, AccessibilityNodeInfo root, int key) {
        List<AccessibilityNodeInfo> tabs = new ArrayList<>();
        Rect screen = bounds(root);
        try {
            for (String label : new String[]{"首页", "剧场", "我的"}) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                    if (reachable(node, screen) &&
                            (label.contentEquals(String.valueOf(node.getText())) ||
                             label.contentEquals(String.valueOf(node.getContentDescription())))) tabs.add(node);
                    else node.recycle();
                }
            }
            retainRow(tabs, true);
            if (tabs.size() < 2) return false;
            Rect nav = bounds(tabs.get(0));
            tabs.sort((a,b) -> Integer.compare(bounds(a).left, bounds(b).left));
            List<AccessibilityNodeInfo> channels = new ArrayList<>();
            for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/cx")) {
                Rect rect = bounds(node);
                if (reachable(node, screen) && node.getText() != null && rect.bottom <= nav.top) channels.add(node);
                else node.recycle();
            }
            retainRow(channels, false);
            if (channels.size() < 2) {
                for (AccessibilityNodeInfo channel : channels) channel.recycle();
                channels.clear();
                // Some releases rename the shared tab id. Discover it from
                // the actual top-row label rather than enumerating versions.
                List<AccessibilityNodeInfo> anchors = root.findAccessibilityNodeInfosByText("推荐");
                try {
                    for (AccessibilityNodeInfo anchor : anchors) {
                        String channelId = anchor.getViewIdResourceName();
                        Rect row = bounds(anchor);
                        if (channelId == null || !channelId.startsWith(PACKAGE + ":id/")
                                || !reachable(anchor, screen) || !"推荐".equals(label(anchor))
                                || row.centerY() > screen.top + screen.height()/4) continue;
                        for (AccessibilityNodeInfo peer : root.findAccessibilityNodeInfosByViewId(channelId)) {
                            if (reachable(peer, screen) && peer.getWindowId() == root.getWindowId()
                                    && peer.getText() != null && sameRow(row, bounds(peer))) channels.add(peer);
                            else peer.recycle();
                        }
                        retainRow(channels, false);
                        if (channels.size() >= 2) break;
                        for (AccessibilityNodeInfo peer : channels) peer.recycle();
                        channels.clear();
                    }
                } finally { for (AccessibilityNodeInfo anchor : anchors) anchor.recycle(); }
            }
            if (channels.isEmpty()) {
                for (String label : new String[]{"关注", "漫剧", "真人剧", "推荐"}) {
                    for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                        Rect rect = bounds(node);
                        if (reachable(node, screen) && rect.bottom <= nav.top &&
                                label.contentEquals(String.valueOf(node.getText()))) channels.add(node);
                        else node.recycle();
                    }
                }
                retainRow(channels, false);
            }
            if (channels.size() < 2) {
                for (AccessibilityNodeInfo channel : channels) channel.recycle();
                return false;
            }
            channels.sort((a,b) -> Integer.compare(bounds(a).left, bounds(b).left));
            tabs.addAll(channels);
            int bottomCount = tabs.size() - channels.size();
            List<AccessibilityNodeInfo> lower = new ArrayList<>(tabs.subList(0, bottomCount));
            AccessibilityNodeInfo active = null, recommended = null;
            boolean conflict = false;
            for (AccessibilityNodeInfo tab : channels) {
                if ("推荐".equals(label(tab))) recommended = tab;
                if (activeTab(tab)) {
                    if (active != null) conflict = true;
                    active = tab;
                }
            }
            boolean confirm = key == KeyEvent.KEYCODE_DPAD_CENTER;
            boolean vertical = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
            if (switchingTo != null) {
                long elapsed = android.os.SystemClock.uptimeMillis() - switchStarted;
                if ((confirm || vertical) && selected == null && switchWindow == root.getWindowId()
                        && (active == null ? elapsed < 200 : !switchingTo.equals(label(active)) && elapsed < 800))
                    return true;
                switchingTo = null;
            }
            // Never infer the active channel from the remote outline. A real series
            // container works even if a newer release renames its video pager.
            boolean eligible = !conflict && (active == null || !"关注".equals(label(active)));
            boolean direct = confirm && eligible;
            boolean recommendedFeed = !conflict && recommended != null && (active == null || active == recommended);
            Rect pager = eligible && (vertical || !recommendedFeed) ? videoFeed(root, screen, nav) : null;
            boolean feed = recommendedFeed || pager != null;
            // A highlighted different tab, search button, or bottom control is
            // explicit navigation. An outline on the playing channel can page.
            if (vertical && pager != null && (selected == null || (active != null && unchanged(active, screen)))) {
                service.swipeVideoPage(pager, key == KeyEvent.KEYCODE_DPAD_DOWN);
                return true; // A rejected gesture must not also move focus.
            }
            // Paging has no focus target. Avoid walking the entire feed on every swipe.
            List<AccessibilityNodeInfo> controls = new ArrayList<>();
            collect(root, screen, controls);
            AccessibilityNodeInfo link = null;
            boolean ambiguous = false;
            for (int i = controls.size()-1; i >= 0; --i) {
                Rect r = bounds(controls.get(i));
                AccessibilityNodeInfo item = controls.get(i);
                boolean entry = (feed || direct) && seriesEntry(item, screen, nav, root.getWindowId(), feed);
                if ((feed && !entry && !feedControl(item)) || r.centerY() >= nav.top || r.height() > screen.height() * .75f) {
                    controls.remove(i).recycle();
                    continue;
                }
                boolean overlaps = false;
                for (AccessibilityNodeInfo tab : tabs) {
                    if (r.contains(bounds(tab).centerX(), bounds(tab).centerY())) {
                        overlaps = true;
                        break;
                    }
                }
                if (overlaps) controls.remove(i).recycle();
                else if (entry) {
                    if (link == null) link = item;
                    else ambiguous = true;
                }
            }
            tabs.addAll(controls);

            int index = tabs.indexOf(selected);
            AccessibilityNodeInfo current = index < 0 ? channels.get(0) : tabs.get(index);
            if (index < 0) {
                if (active != null) current = active;
                else if (recommended != null) current = recommended;
                ReturnPoint last = returns.remove(root.getWindowId());
                if (last != null) current = last.match(tabs);
            }
            if (confirm) {
                // The feed's series action is separate from its title and social actions.
                // Use live bounds only. No tap if the entry is clipped or ambiguous.
                if (direct && (selected == null || (index >= 0 && current == active
                        && unchanged(current, screen)))) {
                    if (ambiguous) return true;
                    if (link != null) {
                        Rect r = bounds(link);
                        if (link.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                || service.gesture(android.view.Display.DEFAULT_DISPLAY, false,
                                        r.exactCenterX(), r.exactCenterY(), 0, 0)) {
                            clear();
                            return true;
                        }
                    }
                }
                if (index < 0 || !unchanged(current, screen)) {
                    highlight(service, root, current);
                } else if (click(current)) {
                    boolean changeChannel = channels.contains(current) && current != active;
                    if (!feed && !changeChannel) remember(root, outlinedBounds, current);
                    clear();
                    if (changeChannel) {
                        switchingTo = label(current);
                        switchWindow = root.getWindowId();
                        switchStarted = android.os.SystemClock.uptimeMillis();
                    }
                }
                return true;
            }
            boolean upper = channels.contains(current), bottom = lower.contains(current);
            List<AccessibilityNodeInfo> pool = horizontal(key) && bottom ? lower : tabs;
            AccessibilityNodeInfo next = adjacent(pool, bounds(current), key);
            if (next == null) next = current;
            if (!horizontal(key) && next != current) {
                String saved = lower.contains(next) ? bottomTab : channels.contains(next) ? topTab : null;
                if (saved != null) for (AccessibilityNodeInfo n : lower.contains(next) ? lower : channels)
                    if (saved.equals(label(n))) { next = n; break; }
            }
            if (upper) topTab = label(current);
            if (bottom) bottomTab = label(current);
            highlight(service, root, next);
            feedNavigation = feed;
            return true;
        } finally { for (AccessibilityNodeInfo tab : tabs) tab.recycle(); }
    }

    // Virtual text nodes in the speed sheet can be absent from Android's text index.
    private static void speedRows(AccessibilityNodeInfo node, Rect screen, List<AccessibilityNodeInfo> rows) {
        if (reachable(node, screen) && label(node).trim().matches("[0-9]+([.][0-9]+)?(x|×|倍速?)")) {
            rows.add(AccessibilityNodeInfo.obtain(node));
            return;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try { speedRows(child, screen, rows); } finally { child.recycle(); }
        }
    }

    boolean overlay(PhoneRemoteAccessibility service, AccessibilityNodeInfo root, int key) {
        boolean direction = key >= KeyEvent.KEYCODE_DPAD_UP && key <= KeyEvent.KEYCODE_DPAD_CENTER;
        String name = String.valueOf(root.getClassName());
        boolean modal = name.contains("Dialog") || name.contains("PopupWindow");
        // A speed chooser can share its activity with the player behind it.
        List<AccessibilityNodeInfo> options = new ArrayList<>();
        try {
            Rect screen = bounds(root);
            for (String suffix : new String[]{"x", "倍", "×"}) {
                for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(suffix)) {
                    if (reachable(n, screen) && label(n).matches("[0-9]+([.][0-9]+)?(x|×|倍速?)")
                            && !options.contains(n)) options.add(n);
                    else n.recycle();
                }
            }
            if (options.size() < 2 && (modal || service.speedSheetExpected())) {
                for (AccessibilityNodeInfo n : options) n.recycle();
                options.clear();
                speedRows(root, screen, options);
            }
            if (options.size() >= 2) {
                if (direction) {
                    if (inEpisodes) clear();
                    options.sort(java.util.Comparator.comparingInt((AccessibilityNodeInfo n) -> bounds(n).top)
                            .thenComparingInt(n -> bounds(n).left));
                    navigate(service, root, options, key);
                    if (key == KeyEvent.KEYCODE_DPAD_CENTER && selected == null)
                        returns.remove(root.getWindowId());
                }
                return true;
            }
            if (!modal) return false;
            if (direction) handle(service, root, key);
            return true;
        } finally { for (AccessibilityNodeInfo item : options) item.recycle(); }
    }

    void released(int direction) {
        if (queuedDirection == direction) queuedDirection = 0;
    }

    boolean canRepeat() {
        return selected != null && pendingEpisode == 0 && outline != null && outline.getVisibility() == View.VISIBLE;
    }

}
