package local.yueban.independent;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;
import java.util.regex.Pattern;

/** Opt-in, local only. No node survives a sampling pass. All callbacks run on the main thread. */
final class HongguoAdSkip {
    private static final String PREFS = "hongguo_ad_controls";
    private static final int CONTENT = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
    private static final String PKG = HongguoPhoneFocus.PACKAGE;
    private final PhoneRemoteAccessibility service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable probe = this::sample;
    private boolean listening, queued, waitingReward;
    private int window = -1, retries;
    private long quietUntil, clearAfter;
    private String pending;
    private Action attempted;

    HongguoAdSkip(PhoneRemoteAccessibility service) { this.service = service; }

    static boolean enabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("skip", false);
    }

    static void enable(Context context, boolean value) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("skip", value).apply();
        PhoneRemoteAccessibility live = PhoneRemoteAccessibility.connected;
        if (live != null) live.ads.configure();
    }

    void configure() {
        reset();
        boolean wasListening = listening;
        listening = enabled(service);
        if (!wasListening && !listening) return;
        try {
            AccessibilityServiceInfo info = service.getServiceInfo();
            if (info == null) return;
            int before = info.eventTypes;
            info.eventTypes = listening ? before | CONTENT : before & ~CONTENT;
            if (info.eventTypes != before) service.setServiceInfo(info);
        } catch (RuntimeException detached) {
            // Rebind reapplies the preference. Window and scroll events still work.
        }
    }

    void reset() {
        main.removeCallbacks(probe);
        queued = waitingReward = false;
        window = -1;
        clearAfter = 0;
        retries = 0;
        pending = null;
        attempted = null;
    }

    void manual() {
        if (!listening) return;
        main.removeCallbacks(probe);
        queued = false;
        pending = null;
        quietUntil = SystemClock.uptimeMillis() + 1200;
    }

    void event(AccessibilityEvent e) {
        if (!listening || (Build.VERSION.SDK_INT >= 33 && e.getDisplayId() > Display.DEFAULT_DISPLAY)) return;
        if (!PKG.contentEquals(String.valueOf(e.getPackageName()))) {
            if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) reset();
            return;
        }
        int id = e.getWindowId();
        if (id < 0) return;
        if (window != id) { reset(); window = id; }
        schedule(200);
    }

    private void schedule(long delay) {
        if (!queued) {
            queued = true;
            main.postDelayed(probe, Math.max(delay, quietUntil - SystemClock.uptimeMillis()));
        }
    }

    private void sample() {
        queued = false;
        if (!listening || service != PhoneRemoteAccessibility.connected) return;
        AccessibilityNodeInfo root = null;
        Page page = new Page();
        try {
            if (!service.getSystemService(PowerManager.class).isInteractive()
                    || service.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                pending = null;
                return;
            }
            // On a folded phone the active window may be the cover remote.
            root = Build.VERSION.SDK_INT >= 30 ? CoverFullscreen.top(service, Display.DEFAULT_DISPLAY)
                    : service.getRootInActiveWindow();
            if (root == null || root.getWindowId() != window || !belongs(root) || !root.isVisibleToUser()) {
                pending = null;
                return;
            }
            root.getBoundsInScreen(page.screen);
            if (page.screen.isEmpty()) { pending = null; return; }
            // Most content changes are playback ticks. Avoid walking the tree on those.
            if (waitingReward || has(root, "广") || has(root, "奖") || has(root, "解锁")) {
                page.visit(root, 0, null, 0, null);
            }
            if (page.reward && (page.ad || page.adText || page.control)) waitingReward = true;
            if (page.blocked) { pending = null; clearAfter = 0; return; }
            if (!page.ad && !page.adText && !(waitingReward && (page.reward || page.complete || page.timer || page.control))) {
                // A blank frame during an ad transition is not a fresh ad.
                pending = null;
                if (attempted != null || waitingReward) {
                    long now = SystemClock.uptimeMillis();
                    if (clearAfter == 0) clearAfter = now + 1500;
                    if (now < clearAfter) { schedule(clearAfter - now); return; }
                }
                attempted = null;
                waitingReward = false;
                retries = 0;
                clearAfter = 0;
                return;
            }
            clearAfter = 0;
            Action action = page.action(waitingReward);
            if (action == null) {
                pending = null;
                if ((page.timer || waitingReward || page.disabled) && retries++ < 60) schedule(900);
                return;
            }
            // One action per ad, except a separate close stage after a skip.
            if (attempted != null && !(attempted == Action.SKIP && action == Action.CLOSE)) return;
            String key = action + ":" + page.screen + ":" + page.target + ":" + page.label;
            if (!key.equals(pending)) {
                pending = key;
                schedule(180);
                return;
            }
            pending = null;
            attempted = action;
            quietUntil = SystemClock.uptimeMillis() + 900;
            if (action == Action.SWIPE) service.swipeVideoPage(page.target, true);
            else if (page.button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) service.adDismissed();
            schedule(900);
        } catch (RuntimeException stale) {
            pending = null;
        } finally {
            if (page.button != null) page.button.recycle();
            if (root != null) root.recycle();
        }
    }

    private boolean belongs(AccessibilityNodeInfo n) {
        return n.getWindowId() == window && PKG.contentEquals(String.valueOf(n.getPackageName()));
    }

    private static boolean has(AccessibilityNodeInfo root, String word) {
        List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByText(word);
        for (AccessibilityNodeInfo hit : hits) hit.recycle();
        return !hits.isEmpty();
    }

    private enum Action { SKIP, CLOSE, SWIPE }
    private static final Pattern SPACE = Pattern.compile("[\\s　]+");
    private static final Pattern SUFFIX = Pattern.compile("[,，]?(?:按钮|button)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIMER = Pattern.compile("\\d+(?:秒|[sS])|\\d+:\\d{2}|跳过[（(]?\\d+|\\d+后跳过|倒计时");
    private static final Pattern LOCK = Pattern.compile("奖励|解锁|激励|再看|看完广告|继续观看|放弃观看|领取金币|获得金币|看广告得");
    private static final Pattern DONE = Pattern.compile("奖励已发放|已获得奖励|奖励已到账|已解锁(?:本集|下一集)?|解锁成功|广告(?:已播放完毕|播放完成|播放完毕|已结束)");
    private static final Pattern DANGER = Pattern.compile("权限|允许访问|是否允许|确认下载|继续下载|确认安装|确认支付|购买|付费|支付|开通会员|订阅|充值|同意并|隐私政策|跳过片头|跳过片尾");
    private static final Pattern SERIES = Pattern.compile("第\\d+集|共\\d+集|选集|观看完整短剧|评论区|倍速|全屏观看");

    private static String label(CharSequence raw) {
        if (raw == null) return "";
        return SUFFIX.matcher(SPACE.matcher(raw).replaceAll("")).replaceFirst("");
    }

    private final class Page {
        final Rect screen = new Rect(), target = new Rect();
        boolean blocked, ad, adText, reward, complete, timer, control, disabled, home, channel, drama;
        int markerGroup, buttonGroup;
        int count, markers, offers;
        Rect markerPage, offerPage;
        String label;
        AccessibilityNodeInfo button;
        Action kind;

        Action action(boolean locked) {
            if (markers > 1 || timer || disabled || (locked && (!complete || reward))) return null;
            if (button != null) {
                if (locked && kind != Action.CLOSE) return null;
                if (label.contains("广告") || (complete && kind == Action.CLOSE && (locked || adText))) return kind;
                return markers == 1 && markerGroup == buttonGroup && !drama ? kind : null;
            }
            if (!locked && !complete && !control && !drama && home && channel && markers == 1 && offers == 1
                    && markerPage != null && markerPage == offerPage) {
                target.set(markerPage);
                return Action.SWIPE;
            }
            return null;
        }

        void visit(AccessibilityNodeInfo n, int depth, AccessibilityNodeInfo parent, int group, Rect pager) {
            if (blocked || !n.isVisibleToUser()) return;
            if (++count > 200 || depth > 28 || !belongs(n) || n.isEditable() || n.isPassword()) {
                blocked = true;
                return;
            }
            Rect bounds = new Rect();
            n.getBoundsInScreen(bounds);
            if (!bounds.isEmpty() && !Rect.intersects(screen, bounds)) return;
            String cls = String.valueOf(n.getClassName());
            if (cls.contains("Dialog") || cls.contains("Popup")) drama = true;
            if (n.isScrollable() && cls.contains("Pager") && bounds.intersect(screen)
                    && bounds.width() >= screen.width() * .8 && bounds.height() >= screen.height() * .65) {
                pager = bounds;
            }
            String text = label(n.getText()), desc = label(n.getContentDescription());
            inspect(n, parent, group, bounds, pager, text, text.equals(desc) ? "" : desc);
            if (!desc.equals(text)) inspect(n, parent, group, bounds, pager, desc, text);
            int size = n.getChildCount();
            int own = count;
            if (size > 200 - count) blocked = true;
            for (int i = 0; !blocked && i < size; i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child == null) { blocked = true; break; }
                try { visit(child, depth + 1, n, own, pager); }
                finally { child.recycle(); }
            }
        }

        void inspect(AccessibilityNodeInfo n, AccessibilityNodeInfo parent, int group, Rect bounds, Rect pager,
                     String value, String other) {
            if (value.isEmpty()) return;
            if (DANGER.matcher(value).find()) blocked = true;
            if (value.contains("广告")) adText = true;
            if (value.contains("跳过") || value.contains("关闭")) control = true;
            if (DONE.matcher(value).matches()) {
                if (bounds.isEmpty() || !screen.contains(bounds)) blocked = true;
                else complete = true;
            }
            else if (LOCK.matcher(value).find()) reward = true;
            if (TIMER.matcher(value).find() || (value.length() <= 2 && value.chars().allMatch(Character::isDigit)))
                timer = true;
            if (SERIES.matcher(value).find()) drama = true;
            if (bounds.isEmpty() || !screen.contains(bounds)) return;
            switch (value) {
                case "首页" -> home = true;
                case "推荐", "漫剧" -> channel |= n.isSelected();
                case "广告", "商业广告", "广告推广" -> {
                    ad = true; markers++; markerGroup = group;
                    if (pager != null && pager.contains(bounds)) markerPage = pager;
                }
                case "立即下载", "查看详情", "了解更多", "立即体验", "去看看" -> {
                    if (n.isClickable() && n.isEnabled() && pager != null && pager.contains(bounds)) { offers++; offerPage = pager; }
                }
                case "跳过", "跳过广告", "广告跳过", "关闭广告", "关闭" -> {
                    if (value.contains("广告")) ad = true;
                    if (!other.isEmpty() || button != null || !n.isEnabled() || n.getChildCount() != 0) {
                        disabled = true;
                        return;
                    }
                    AccessibilityNodeInfo click = n;
                    // Only an unlabelled, single-child wrapper may stand in for the button.
                    if (!n.isClickable() && parent != null && parent.getChildCount() == 1
                            && label(parent.getText()).isEmpty() && label(parent.getContentDescription()).isEmpty())
                        click = parent;
                    Rect box = new Rect();
                    click.getBoundsInScreen(box);
                    if (!click.isClickable() || !click.isEnabled() || !box.contains(bounds) || !screen.contains(box)
                            || box.width() > screen.width() * .45 || box.height() > screen.height() * .24) {
                        disabled = true;
                        return;
                    }
                    kind = value.startsWith("关闭") ? Action.CLOSE : Action.SKIP;
                    button = AccessibilityNodeInfo.obtain(click);
                    target.set(box);
                    label = value;
                    buttonGroup = group;
                }
            }
        }
    }
}
