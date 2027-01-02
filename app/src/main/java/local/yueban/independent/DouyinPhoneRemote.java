package local.yueban.independent;

import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;
import java.util.function.Predicate;

import static android.view.KeyEvent.*;

/** Only route keys on a verified video, comment list or speed menu. No cached nodes. */
final class DouyinPhoneRemote {
    static final String MOBILE = "com.ss.android.ugc.aweme.mobile";
    static boolean supports(String pkg) {
        return MOBILE.equals(pkg) || "com.ss.android.ugc.aweme".equals(pkg);
    }

    private long blockedUntil;
    private View outline;
    private WindowManager manager;
    private int option, menuWindow = -1;
    private Rect highlighted;
    private final Runnable dismiss = this::clear;

    void clear() {
        if (outline != null) {
            outline.removeCallbacks(dismiss);
            try { manager.removeViewImmediate(outline); } catch (IllegalArgumentException gone) { }
        }
        outline = null;
        highlighted = null;
        menuWindow = -1;
        manager = null;
    }

    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        return b;
    }
    private static String label(AccessibilityNodeInfo node) {
        CharSequence d = node.getContentDescription();
        return String.valueOf(d == null ? node.getText() : d).trim();
    }

    // Use indexed queries rather than walking hundreds of children on every key.
    private static final class Page implements AutoCloseable {
        final AccessibilityNodeInfo root;
        final String pkg;
        final Rect frame;
        final int window;
        final java.util.ArrayList<AccessibilityNodeInfo> owned = new java.util.ArrayList<>();
        boolean ambiguous;
        Page(AccessibilityNodeInfo root) {
            this.root = root;
            pkg = String.valueOf(root.getPackageName());
            frame = bounds(root);
            window = root.getWindowId();
        }
        boolean visible(AccessibilityNodeInfo n) {
            Rect area = bounds(n);
            return n.getWindowId() == window && pkg.contentEquals(String.valueOf(n.getPackageName()))
                    && n.isVisibleToUser() && n.isEnabled() && frame.contains(area) && !area.isEmpty();
        }
        AccessibilityNodeInfo one(String id, String text, Predicate<AccessibilityNodeInfo> match) {
            List<AccessibilityNodeInfo> hits = id != null
                    ? root.findAccessibilityNodeInfosByViewId(pkg + ":id/" + id)
                    : root.findAccessibilityNodeInfosByText(text);
            owned.addAll(hits);
            AccessibilityNodeInfo result = null;
            for (AccessibilityNodeInfo n : hits) {
                if (!visible(n) || !match.test(n)) continue;
                if (result != null) { ambiguous = true; return null; }
                result = n;
            }
            return result;
        }
        AccessibilityNodeInfo id(String id) { return one(id, null, n -> true); }
        boolean rail(AccessibilityNodeInfo n) {
            Rect b = bounds(n);
            return n.isClickable() && b.centerX() > frame.left + .72f * frame.width()
                    && b.width() < frame.width()/3 && b.height() < frame.height()/4;
        }
        boolean coversVideo(AccessibilityNodeInfo n) {
            Rect b = bounds(n);
            return b.width() >= .85f * frame.width() && b.height() >= .72f * frame.height();
        }
        @Override public void close() { for (AccessibilityNodeInfo n : owned) n.recycle(); }
    }

    boolean handle(PhoneRemoteAccessibility service, AccessibilityNodeInfo root, int key) {
        if (key == KEYCODE_BACK) { clear(); return false; } // Native back closes one sheet.
        try (Page p = new Page(root)) {
            if (!supports(p.pkg) || !root.isVisibleToUser() || p.window < 0 || p.frame.isEmpty()) return false;
            AccessibilityNodeInfo input = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (input != null) {
                try { if (input.isEditable() || input.isPassword()) { clear(); return false; } }
                finally { input.recycle(); }
            }
            if (p.id("mgr") != null || p.ambiguous) {
                AccessibilityNodeInfo speed = p.one("wuh", null, n -> "倍速".equals(label(n)));
                if (speed != null && !p.ambiguous) return speedMenu(service, p, speed, key);
                clear();
                return false;
            }
            clear();
            // The video pager and a full-window mgg remain visible behind comments.
            AccessibilityNodeInfo list = p.id("r2z");
            AccessibilityNodeInfo close = p.one("back_btn", null, n -> label(n).startsWith("关闭"));
            if (list != null || close != null || p.ambiguous) {
                if (p.ambiguous || list == null || close == null || bounds(close).bottom > bounds(list).top
                        || !String.valueOf(list.getClassName()).endsWith("RecyclerView")) return false;
                if (key == KEYCODE_DPAD_UP || key == KEYCODE_DPAD_DOWN) {
                    // Never fall through to paging the feed, even at the list boundary.
                    list.performAction(key == KEYCODE_DPAD_DOWN ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                            : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
                }
                return true;
            }
            return feed(service, p, key);
        } catch (RuntimeException stale) {
            clear();
            return false;
        }
    }

    private boolean feed(PhoneRemoteAccessibility service, Page p, int key) {
        AccessibilityNodeInfo pager = p.one("viewpager", null, n -> "视频".equals(label(n))
                && n.isScrollable() && p.coversVideo(n));
        if (pager == null || p.ambiguous) return false;
        if (p.one(null, "登录", n -> n.isClickable() && label(n).contains("登录")) != null
                || p.one(null, "支付", n -> n.isClickable() && label(n).contains("支付")) != null
                || p.one(null, "购买", n -> n.isClickable() && label(n).contains("购买")) != null
                || p.ambiguous) return false;
        AccessibilityNodeInfo comment = p.one("cws", null, n -> p.rail(n) && label(n).startsWith("评论"));
        if (comment == null) comment = p.one(null, "评论", n -> p.rail(n) && label(n).startsWith("评论") && label(n).endsWith("按钮"));
        AccessibilityNodeInfo like = p.one("egu", null, n -> p.rail(n) && (label(n).contains("喜欢") || label(n).contains("点赞")));
        if (like == null) like = p.one(null, "点赞", n -> p.rail(n) && label(n).contains("点赞") && label(n).endsWith("按钮"));
        if (p.ambiguous || comment == null || like == null || bounds(comment).top < bounds(like).bottom
                || Math.abs(bounds(comment).centerX()-bounds(like).centerX()) > bounds(comment).width()/2) return false;
        if (p.one(null, "直播", n -> label(n).matches("(进入直播间|直播中|正在直播|点击进入直播间)(，按钮)?")) != null
                || p.id("w68") != null || p.ambiguous) return false;
        AccessibilityNodeInfo player = p.one("mgg", null, n -> p.coversVideo(n) && n.isClickable()
                && label(n).matches("(播放|暂停|继续播放)视频[，,]?按钮"));
        if (player == null && !p.ambiguous) {
            player = p.one(null, "视频", n -> p.coversVideo(n) && n.isClickable()
                    && label(n).matches("(播放|暂停|继续播放)视频[，,]?按钮"));
        }
        if (player == null || p.ambiguous) return false;
        long now = SystemClock.uptimeMillis();
        if (now < blockedUntil) return true;
        Rect v = bounds(pager);
        if (!v.intersect(bounds(player))) return false;
        float x = v.left + v.width() * .43f;
        float y = v.top + v.height() * .43f;
        switch (key) {
            case KEYCODE_DPAD_UP:
            case KEYCODE_DPAD_DOWN:
                float top = v.top + .28f * v.height(), bottom = v.top + .70f * v.height();
                boolean next = key == KEYCODE_DPAD_DOWN;
                blockedUntil = now + 400;
                service.gesture(0, true, x, next ? bottom : top, x, next ? top : bottom);
                return true;
            case KEYCODE_MEDIA_PLAY_PAUSE:
            case KEYCODE_DPAD_CENTER:
                // One tap only. Repeated confirms must not become a double-tap like.
                blockedUntil = now + 550;
                service.gesture(0, false, x, y, 0, 0);
                return true;
            case KEYCODE_DPAD_RIGHT:
                blockedUntil = now + 400;
                if (!comment.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    Rect r = bounds(comment);
                    service.gesture(0, false, r.exactCenterX(), r.exactCenterY(), 0, 0);
                }
                return true;
            case KEYCODE_DPAD_LEFT:
                blockedUntil = now + 850;
                service.holdVideo(x, y);
                return true;
            case KEYCODE_MENU:
                AccessibilityNodeInfo entry = p.one(null, "选集", n -> n.isClickable() && "选集".equals(label(n)));
                if (entry == null) entry = p.one(null, "合集", n -> n.isClickable() && "合集".equals(label(n)));
                return !p.ambiguous && entry != null && entry.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            default: return false;
        }
    }

    // This build draws six unlabelled choices inside a single native row.
    // Only calibrate the measured row. Another build/layout keeps touch control.
    private boolean speedMenu(PhoneRemoteAccessibility service, Page p, AccessibilityNodeInfo speed, int key) {
        Rect title = bounds(speed);
        AccessibilityNodeInfo background = p.one("dzv", null, n -> bounds(n).contains(title));
        if (background == null || p.ambiguous || !MOBILE.equals(p.pkg)) { clear(); return false; }
        Rect row = bounds(background);
        if (p.frame.width() != 789 || row.left-p.frame.left != 32 || row.width() != 725 || row.height() != 104 || title.left-row.left != 96
                || title.width() != 60 || title.centerY() != row.centerY() || !calibrated(service)) {
            clear();
            return false;
        }
        if (SystemClock.uptimeMillis() < blockedUntil) return true;
        if (menuWindow != p.window) { clear(); option = 1; }
        int delta = key == KEYCODE_DPAD_LEFT || key == KEYCODE_DPAD_UP ? -1
                : key == KEYCODE_DPAD_RIGHT || key == KEYCODE_DPAD_DOWN ? 1 : 0;
        if (delta == 0 && key != KEYCODE_DPAD_CENTER) return true;
        option = Math.max(0, Math.min(5, option + delta));
        Rect slot = new Rect(row.left + 195 + 83*option, row.top+16,
                row.left + 278 + 83*option, row.bottom-16);
        if (key == KEYCODE_DPAD_CENTER && slot.equals(highlighted) && outline != null && outline.isShown()) {
            clear();
            blockedUntil = SystemClock.uptimeMillis()+500;
            service.gesture(0, false, slot.exactCenterX(), slot.exactCenterY(), 0, 0);
        } else show(service, slot, p.window);
        return true;
    }
    private boolean calibrated(PhoneRemoteAccessibility service) {
        try {
            android.content.pm.PackageInfo info = service.getPackageManager().getPackageInfo(MOBILE, 0);
            return "32.2.6".equals(info.versionName) && info.versionCode == 320206;
        } catch (PackageManager.NameNotFoundException missing) { return false; }
    }
    private void show(PhoneRemoteAccessibility service, Rect b, int window) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(b.width(), b.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = b.left;
        params.y = b.top;
        if (Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(0);
        if (outline == null) {
            manager = service.getSystemService(WindowManager.class);
            outline = new View(service);
            GradientDrawable border = new GradientDrawable();
            border.setColor(0x182998ff);
            border.setStroke(SettingsUi.dp(service, 3), 0xff2998ff);
            outline.setBackground(border);
            manager.addView(outline, params);
        } else manager.updateViewLayout(outline, params);
        outline.removeCallbacks(dismiss);
        outline.postDelayed(dismiss, 8000);
        highlighted = b;
        menuWindow = window;
    }
}
