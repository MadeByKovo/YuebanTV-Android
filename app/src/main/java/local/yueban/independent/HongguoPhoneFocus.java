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
        List<AccessibilityNodeInfo> icons = root.findAccessibilityNodeInfosByViewId(PACKAGE + ":id/a1d");
        AccessibilityNodeInfo match = null;
        try {
            for (AccessibilityNodeInfo icon : icons) {
                if (!icon.isVisibleToUser()) continue;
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
            if (String.valueOf(cell.getText()).equals(selectedEpisode)) return cell;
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

    private List<AccessibilityNodeInfo> visibleEpisodes(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> cells = new ArrayList<>();
        Rect viewport = portraitGrid(root);
        if (viewport == null) viewport = bounds(root);
        for (String id : new String[]{"jqi", "jje", "js5"}) {
            for (AccessibilityNodeInfo cell : root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/" + id)) {
                if (reachable(cell, viewport)
                        && String.valueOf(cell.getText()).matches("[0-9]+")) cells.add(cell);
                else cell.recycle();
            }
        }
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

    boolean leaveFeedNavigation() {
        if (!feedNavigation || selected == null) return false;
        clear();
        return true;
    }

    void clear() {
        feedNavigation = false;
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

    private static AccessibilityNodeInfo seriesLink(List<AccessibilityNodeInfo> controls, Rect screen, Rect nav) {
        AccessibilityNodeInfo found = null;
        for (AccessibilityNodeInfo n : controls) {
            if (!id(n, "ard") || !n.isClickable()) continue;
            Rect r = bounds(n);
            if (!screen.contains(r) || r.bottom > nav.top || r.centerY() <= screen.centerY()
                    || r.width() < screen.width() / 2) continue;
            if (found != null) return null;
            found = n;
        }
        return found;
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
        selectedEpisode = inEpisodes && !groupRow ? String.valueOf(next.getText()) : null;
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
            List<AccessibilityNodeInfo> controls = new ArrayList<>();
            collect(root, screen, controls);
            boolean feed = false;
            for (AccessibilityNodeInfo n : channels) if ("推荐".equals(label(n))) feed = true;
            for (AccessibilityNodeInfo n : channels)
                if (n.isSelected() || n.isChecked()) { feed = "推荐".equals(label(n)); break; }
            for (int i = controls.size()-1; i >= 0; --i) {
                Rect r = bounds(controls.get(i));
                if ((feed && !feedControl(controls.get(i))) || r.centerY() >= nav.top || r.height() > screen.height() * .75f) controls.remove(i).recycle();
                else for (AccessibilityNodeInfo tab : tabs) {
                    if (r.contains(bounds(tab).centerX(), bounds(tab).centerY())) {
                        controls.remove(i).recycle();
                        break;
                    }
                }
            }
            tabs.addAll(controls);

            int index = tabs.indexOf(selected);
            AccessibilityNodeInfo current = index < 0 ? channels.get(0) : tabs.get(index);
            if (index < 0) {
                for (AccessibilityNodeInfo n : channels) {
                    if (n.isSelected() || n.isChecked()) { current = n; break; }
                    if ("推荐".equals(label(n))) current = n;
                }
                ReturnPoint last = returns.remove(root.getWindowId());
                if (last != null) current = last.match(tabs);
            }
            if (feed && selected == null && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)
                    && service.turnVideoPage(root, key == KeyEvent.KEYCODE_DPAD_DOWN)) return true;
            if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
                // The feed's series action is separate from its title and social actions.
                // Use live bounds only. No tap if the entry is clipped or ambiguous.
                if (feed && (selected == null || (index >= 0 && channels.contains(current)
                        && "推荐".equals(label(current)) && unchanged(current, screen)))) {
                    AccessibilityNodeInfo link = seriesLink(controls, screen, nav);
                    if (link != null && link.getWindowId() == root.getWindowId()) {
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
                    if (!feed) remember(root, outlinedBounds, current);
                    clear();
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
