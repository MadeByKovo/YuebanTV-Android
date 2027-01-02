package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.graphics.Path;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public final class PhoneRemoteAccessibility extends AccessibilityService {
    static volatile PhoneRemoteAccessibility connected;
    LocalPairPad pairPad;

    // The system switch can remain enabled during a service rebind after an update.
    // Only a live service can handle input outside Yueban.
    static final class Status {
        final boolean bound;
        final Boolean enabled;

        private Status(boolean bound, Boolean enabled) {
            this.bound = bound;
            this.enabled = enabled;
        }

        String label() {
            if (bound) return "已开启";
            if (enabled == null) return "待确认";
            return enabled ? "已开启 · 未连接" : "未开启 · 去设置";
        }
    }

    static Status status(Context app) {
        Boolean enabled = null;
        try {
            String services = Settings.Secure.getString(app.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            ComponentName expected = new ComponentName(app, PhoneRemoteAccessibility.class);
            if (services != null) {
                enabled = false;
                for (String entry : services.split(":")) {
                    if (expected.equals(ComponentName.unflattenFromString(entry))) {
                        enabled = true;
                        break;
                    }
                }
            }
        } catch (SecurityException denied) {
            // A blocked settings read is not evidence that the user disabled the service.
        }
        return new Status(connected != null, enabled);
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = this;
        ads.configure();
        watch.reconnect();
        PhoneRemoteHost.authorizationPanel(this, false);
    }

    @Override public boolean onUnbind(Intent intent) {
        if (pairPad != null) pairPad.close();
        GameCoverCapture.stop();
        RetroSession.disconnected();
        watch.stop();
        panelAction++;
        consumed.clear();
        coverNavigation = null;
        ads.reset();
        douyin.clear();
        hongguo.forget();
        hidePointer();
        if (connected == this) {
            connected = null;
            CoverHost.accessibilityLost();
        }
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if (pairPad != null) pairPad.close();
        GameCoverCapture.stop();
        RetroSession.disconnected();
        watch.stop();
        panelAction++;
        consumed.clear();
        coverNavigation = null;
        ads.reset();
        douyin.clear();
        hongguo.forget();
        hidePointer();
        if (connected == this) {
            connected = null;
            CoverHost.accessibilityLost();
        }
        super.onDestroy();
    }

    private final DouyinPhoneRemote douyin = new DouyinPhoneRemote();
    final HongguoWatch watch=new HongguoWatch(this);
    private final HongguoPhoneFocus hongguo = new HongguoPhoneFocus();

    final HongguoAdSkip ads = new HongguoAdSkip(this);

    void adDismissed() {
        panelAction++;
        hongguo.clear();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        ads.event(event);
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        if (pairPad != null && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && (Build.VERSION.SDK_INT < 33 || event.getDisplayId() <= Display.DEFAULT_DISPLAY))
            pairPad.window(event.getPackageName());
        GameCoverCapture.event(event);
        RetroSession.window(event);
        watch.event(event);
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(event.getPackageName())))
            hongguo.scrolled(this, event.getWindowId());
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            String activity = String.valueOf(event.getClassName());
            if (activity.endsWith("Activity")) playerWindow = (activity.endsWith(".ShortSeriesActivity") ||
                    activity.endsWith(".ShortSeriesLandActivity")) ? event.getWindowId() : -1;
            if (activity.endsWith(".ShortSeriesLandActivity") &&
                    HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(event.getPackageName()))) {
                landWindow = event.getWindowId();
            } else if (activity.endsWith("Activity")) landWindow = -1;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                !getPackageName().contentEquals(String.valueOf(event.getPackageName())) &&
                event.getWindowId() != lastWindow) {
            panelAction++;
            lastWindow = event.getWindowId();
            douyin.clear();
            hongguo.clear();
            if (HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(event.getPackageName())))
                hongguo.recover(this, lastWindow);
        }
    }

    private final android.util.LongSparseArray<HeldKey> consumed = new android.util.LongSparseArray<>();
    private static final class HeldKey {
        final int navigation;
        int retroTicket=-1;
        boolean videoKey;
        final long down;
        long last;
        HeldKey(int key, KeyEvent event) {
            navigation = key;
            down = event.getDownTime();
            last = event.getEventTime();
        }
        boolean repeat(KeyEvent event) {
            if (navigation < KeyEvent.KEYCODE_DPAD_UP || navigation > KeyEvent.KEYCODE_DPAD_RIGHT
                    || event.getDownTime() != down || event.getEventTime() - down < 400
                    || event.getEventTime() - last < 135 || event.isCanceled()) return false;
            last = event.getEventTime();
            return true;
        }
    }
    private int fullscreenDevice = -1;
    private int landWindow = -1;
    private int playerWindow = -1;
    private int lastWindow = -1;

    @Override protected boolean onKeyEvent(KeyEvent event) {
        if(event.getAction()==KeyEvent.ACTION_DOWN){watch.manual();ads.manual();}
        int code = event.getKeyCode();
        boolean fullscreen = code == KeyEvent.KEYCODE_FORWARD_DEL && event.getScanCode() == 111 &&
                event.getDevice() != null && "29fe7920a5ae28870588a7fadafab46966d632a3".equals(event.getDevice().getDescriptor());
        if (fullscreen) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) fullscreenDevice = hongguoForeground() ? event.getDeviceId() : -1;
                return fullscreenDevice == event.getDeviceId();
            }
            if (event.getAction() == KeyEvent.ACTION_UP && fullscreenDevice == event.getDeviceId()) {
                fullscreenDevice = -1;
                if (!event.isCanceled() && hongguoForeground()) {
                    try { openHongguoFullscreen(Display.DEFAULT_DISPLAY); }
                    catch (PhoneSetupConfig.InputError e) {
                        String message = e.getMessage();
                        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
                    }
                }
                return true;
            }
        }
        long identity = ((long)event.getDeviceId() << 32) | (code & 0xffffffffL);
        HeldKey held = consumed.get(identity);
        if (event.getAction() == KeyEvent.ACTION_UP) {
            if (held == null || event.getDownTime() != held.down) return false;
            consumed.remove(identity);
            if(held.retroTicket>=0)RetroSession.release(this,event,held.retroTicket);
            else if (!held.videoKey && event.isCanceled()) hongguo.released(held.navigation);
            return true;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (event.getRepeatCount() > 0) {
            if (held == null || event.getDownTime() != held.down) return false;
            if (!held.videoKey && hongguo.canRepeat() && held.repeat(event)) appKey(held.navigation, null, true);
            return true;
        }
        consumed.remove(identity);
        int mapped = new RemoteProfiles(this).target(RemoteProfiles.identity(event.getDevice()), RemoteProfiles.source(event),
                code, false, getSharedPreferences("split", 0).getInt("switch_key", KeyEvent.KEYCODE_FORWARD_DEL));
        int navigation = mapped == KeyEvent.KEYCODE_ENTER || mapped == KeyEvent.KEYCODE_NUMPAD_ENTER ?
                KeyEvent.KEYCODE_DPAD_CENTER : mapped;
        int ticket=RetroSession.capture(this,event,navigation);
        if(ticket>=0){
            HeldKey back=new HeldKey(navigation,event);
            back.retroTicket=ticket;
            consumed.put(identity,back);
            return true;
        }
        boolean shortcut = navigation == KeyEvent.KEYCODE_MENU || navigation == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || navigation == KeyEvent.KEYCODE_BACK;
        if (!shortcut && (navigation < KeyEvent.KEYCODE_DPAD_UP || navigation > KeyEvent.KEYCODE_DPAD_CENTER)) return false;
        HeldKey press = new HeldKey(navigation, event);
        boolean handled = appKey(navigation, press, false);
        if (handled) consumed.put(identity, press);
        return handled;
    }

    private static android.graphics.Rect screenBounds(AccessibilityNodeInfo root) {
        android.graphics.Rect bounds = new android.graphics.Rect();
        root.getBoundsInScreen(bounds);
        return bounds;
    }

    static boolean episodeGridVisible(AccessibilityNodeInfo root) {
        android.graphics.Rect screen = screenBounds(root);
        java.util.List<AccessibilityNodeInfo> cells = HongguoPhoneFocus.episodeCells(root, screen);
        try { return !cells.isEmpty(); }
        finally { for (AccessibilityNodeInfo cell : cells) cell.recycle(); }
    }

    boolean turnVideoPage(AccessibilityNodeInfo root, boolean next) {
        if (episodeGridVisible(root)) return false;
        android.graphics.Rect screen = new android.graphics.Rect();
        root.getBoundsInScreen(screen);
        android.graphics.Rect area = new android.graphics.Rect();
        java.util.List<AccessibilityNodeInfo> pagers = root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/l0");
        try {
            for (AccessibilityNodeInfo pager : pagers) {
                pager.getBoundsInScreen(area);
                if (pager.isVisibleToUser() && area.intersect(screen) &&
                        area.width() >= screen.width() * .8f && area.height() >= screen.height() * .6f) break;
                area.setEmpty();
            }
        } finally { for (AccessibilityNodeInfo pager : pagers) pager.recycle(); }
        if (area.isEmpty() && landWindow >= 0 && root.getWindowId() == landWindow) area.set(screen);
        return swipeVideoPage(area, next);
    }

    // homeTabs is called after the episode grid, speed sheet and dialog guards.
    boolean swipeVideoPage(android.graphics.Rect area, boolean next) {
        if (area.isEmpty()) return false;
        hongguo.clear();
        float x = area.left + area.width() * .42f;
        float top = area.top + area.height() * .28f, bottom = area.top + area.height() * .72f;
        boolean sent = gesture(Display.DEFAULT_DISPLAY, true, x, next ? bottom : top, x, next ? top : bottom);
        android.util.Log.d("YuebanHongguo", "video page next=" + next + " sent=" + sent);
        return sent;
    }

    private boolean hasVisibleLabel(AccessibilityNodeInfo root, String label) {
        return labelAction(root, label, false);
    }

    private boolean clickLabel(AccessibilityNodeInfo root, String label) {
        return labelAction(root, label, true);
    }

    private boolean labelAction(AccessibilityNodeInfo root, String label, boolean click) {
        android.graphics.Rect screen = screenBounds(root);
        java.util.List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(label);
        try {
            for (AccessibilityNodeInfo node : matches) {
                if (HongguoPhoneFocus.reachable(node, screen) &&
                        (!click || HongguoPhoneFocus.click(node))) {
                    if (click) hongguo.clear();
                    return true;
                }
            }
            return false;
        } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
    }

    private long speedOpenedAt = -1;

    boolean speedSheetExpected() {
        return speedOpenedAt >= 0 && android.os.SystemClock.uptimeMillis() - speedOpenedAt < 60000;
    }

    private boolean openSpeed(AccessibilityNodeInfo root) {
        boolean opened = clickSpeed(root);
        if (opened) speedOpenedAt = android.os.SystemClock.uptimeMillis();
        return opened;
    }

    private boolean clickSpeed(AccessibilityNodeInfo root) {
        if (clickLabel(root, "倍速")) return true;
        for (String id : new String[]{"kvn", "ko7", "i1k"}) {
            java.util.List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/" + id);
            try {
                for (AccessibilityNodeInfo node : matches) {
                    if (HongguoPhoneFocus.reachable(node, screenBounds(root)) && HongguoPhoneFocus.click(node)) {
                        hongguo.clear();
                        return true;
                    }
                }
            } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
        }
        // A player may show only the current rate. Do not choose a random
        // value from a speed sheet, caption or comment.
        if (!seriesPlayer(root)) return false;
        android.graphics.Rect screen = screenBounds(root);
        AccessibilityNodeInfo rate = null;
        try {
            for (String suffix : new String[]{"x", "×", "倍"}) {
                java.util.List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(suffix);
                try {
                    for (AccessibilityNodeInfo node : nodes) {
                        android.graphics.Rect rect = screenBounds(node);
                        if (!HongguoPhoneFocus.reachable(node, screen) || !screen.contains(rect)
                                || node.getWindowId() != root.getWindowId()
                                || (rect.centerY() > screen.top + screen.height()/4
                                    && rect.centerY() < screen.bottom - screen.height()/4)) continue;
                        CharSequence label = node.getText() != null ? node.getText() : node.getContentDescription();
                        if (!String.valueOf(label).trim().matches("[0-9]+([.][0-9]+)?(x|×|倍)")) continue;
                        if (rate != null && !rate.equals(node)) return false;
                        if (rate == null) rate = AccessibilityNodeInfo.obtain(node);
                    }
                } finally { for (AccessibilityNodeInfo n : nodes) n.recycle(); }
            }
            if (rate == null || !clickRateButton(rate, screen)) return false;
            hongguo.clear();
            return true;
        } finally { if (rate != null) rate.recycle(); }
    }

    private static boolean clickRateButton(AccessibilityNodeInfo rate, android.graphics.Rect screen) {
        AccessibilityNodeInfo button = AccessibilityNodeInfo.obtain(rate);
        for (int depth = 0; button != null; depth++) {
            AccessibilityNodeInfo parent = null;
            try {
                android.graphics.Rect rect = screenBounds(button);
                if (!HongguoPhoneFocus.reachable(button, screen) || button.getWindowId() != rate.getWindowId()
                        || !rect.contains(screenBounds(rate)) || rect.width() > screen.width()/2
                        || rect.height() > screen.height()/4 || button.isEditable() || button.isScrollable()) return false;
                if (button.isClickable()) return button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (depth < 2) parent = button.getParent();
            } finally { button.recycle(); }
            button = parent;
        }
        return false;
    }

    private int panelAction;

    private boolean closeLandPanel(AccessibilityNodeInfo root) {
        android.graphics.Rect screen = new android.graphics.Rect();
        root.getBoundsInScreen(screen);
        if (screen.width() <= screen.height() || !episodeGridVisible(root)) return false;
        java.util.List<AccessibilityNodeInfo> titles = root.findAccessibilityNodeInfosByText("选集");
        try {
            for (AccessibilityNodeInfo title : titles) {
                android.graphics.Rect header = new android.graphics.Rect();
                title.getBoundsInScreen(header);
                if (!title.isVisibleToUser() || !"选集".contentEquals(String.valueOf(title.getText()))
                        || header.centerY() > screen.top + screen.height() / 4 || header.centerX() < screen.centerX()) continue;
                AccessibilityNodeInfo parent = title.getParent();
                try {
                    if (parent != null) for (int i = 0; i < parent.getChildCount(); i++) {
                        AccessibilityNodeInfo child = parent.getChild(i);
                        if (child == null) continue;
                        try {
                            android.graphics.Rect r = new android.graphics.Rect();
                            child.getBoundsInScreen(r);
                            if (child.isVisibleToUser() && !r.isEmpty() && r.right <= header.left
                                    && r.top <= header.centerY() && r.bottom > header.centerY()) {
                                if (gesture(Display.DEFAULT_DISPLAY, false, r.exactCenterX(), r.exactCenterY(), 0, 0)) return true;
                            }
                        } finally { child.recycle(); }
                    }
                } finally { if (parent != null) parent.recycle(); }
            }
        } finally { for (AccessibilityNodeInfo title : titles) title.recycle(); }
        return coverNavigation == null && performGlobalAction(GLOBAL_ACTION_BACK);
    }

    void episodeTapped(AccessibilityNodeInfo root) {
        android.graphics.Rect rect = new android.graphics.Rect();
        root.getBoundsInScreen(rect);
        if (rect.width() <= rect.height()) return;
        int ticket = ++panelAction;
        int window = root.getWindowId();
        handler.postDelayed(() -> {
            if (panelAction != ticket) return;
            AccessibilityNodeInfo live = hongguoCallbackRoot(window);
            try {
                if (live != null && live.getWindowId() == window &&
                        HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(live.getPackageName()))) closeLandPanel(live);
            } finally { if (live != null) live.recycle(); }
        }, 480);
    }

    private boolean tapLandEpisodes(AccessibilityNodeInfo root) {
        android.graphics.Rect screen = new android.graphics.Rect();
        root.getBoundsInScreen(screen);
        if (screen.width() <= screen.height()) return false;
        java.util.List<AccessibilityNodeInfo> labels = root.findAccessibilityNodeInfosByText("选集");
        try {
            for (AccessibilityNodeInfo label : labels) {
                android.graphics.Rect rect = new android.graphics.Rect();
                label.getBoundsInScreen(rect);
                if (HongguoPhoneFocus.reachable(label, screen) && rect.intersect(screen) && !rect.isEmpty()) {
                    return gesture(Display.DEFAULT_DISPLAY, false, rect.exactCenterX(), rect.exactCenterY(), 0, 0);
                }
            }
        } finally { for (AccessibilityNodeInfo label : labels) label.recycle(); }
        return false;
    }

    private void revealEpisodes(int window, int attempt) {
        int ticket = panelAction;
        handler.postDelayed(() -> {
            if (ticket != panelAction) return;
            AccessibilityNodeInfo root = hongguoCallbackRoot(window);
            try {
                if (root == null || root.getWindowId() != window ||
                        !HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(root.getPackageName())) || episodeGridVisible(root)) return;
                if (!tapLandEpisodes(root) && attempt < 4) revealEpisodes(window, attempt + 1);
            } finally { if (root != null) root.recycle(); }
        }, 250);
    }

    private boolean hongguoForeground() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        try { return root != null && HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(root.getPackageName())); }
        finally { if (root != null) root.recycle(); }
    }

    private boolean isLand(AccessibilityNodeInfo root) {
        if (root.getWindowId() == landWindow) return true;
        java.util.List<AccessibilityNodeInfo> videos = root.findAccessibilityNodeInfosByViewId("com.phoenix.read:id/i0y");
        android.graphics.Rect bounds = new android.graphics.Rect();
        root.getBoundsInScreen(bounds);
        boolean visibleVideo = false;
        for (AccessibilityNodeInfo video : videos) if (HongguoPhoneFocus.reachable(video, bounds)) visibleVideo = true;
        boolean land = bounds.width() > bounds.height() && (visibleVideo || root.getWindowId() == playerWindow || hasVisibleLabel(root, "选集") || hasVisibleLabel(root, "倍速"));
        for (AccessibilityNodeInfo video : videos) video.recycle();
        return land;
    }

    boolean seriesPlayer(AccessibilityNodeInfo root) {
        int window = root.getWindowId();
        String name = String.valueOf(root.getClassName());
        return window >= 0 && (window == playerWindow || window == landWindow)
                && !name.contains("Dialog") && !name.contains("PopupWindow");
    }

    private boolean playerControls(AccessibilityNodeInfo root) {
        if (hasVisibleLabel(root, "选集") || hasVisibleLabel(root, "全屏观看") || hasVisibleLabel(root, "倍速")) return true;
        android.graphics.Rect screen = screenBounds(root);
        for (String id : new String[]{"kvn", "ko7", "i1k", "i1c", "jnn"}) {
            java.util.List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(HongguoPhoneFocus.PACKAGE + ":id/" + id);
            try {
                for (AccessibilityNodeInfo n : matches) if (HongguoPhoneFocus.reachable(n, screen)) return true;
            } finally { for (AccessibilityNodeInfo n : matches) n.recycle(); }
        }
        return false;
    }

    // A tap makes the cover the active accessibility window. The mirrored
    // app is still on display 0. Never use the global root to find it.
    private Object coverNavigation;

    private AccessibilityNodeInfo coverRoot(int expected) {
        return coverRoot(expected, HongguoPhoneFocus.PACKAGE);
    }

    private AccessibilityNodeInfo coverRoot(int expected, String pkg) {
        if (connected != this || Build.VERSION.SDK_INT < 30) return null;
        AccessibilityNodeInfo root = null;
        try {
            root = CoverFullscreen.top(this, Display.DEFAULT_DISPLAY);
            if (root != null && (expected < 0 || root.getWindowId() == expected)
                    && pkg.equals(String.valueOf(root.getPackageName()))
                    && root.isVisibleToUser() && !screenBounds(root).isEmpty()) return root;
        } catch (RuntimeException disappeared) {
            // The window may close between enumeration and its first read.
        }
        if (root != null) root.recycle();
        return null;
    }

    int coverDouyinWindow(String pkg) {
        if (!DouyinPhoneRemote.supports(pkg)) return -1;
        AccessibilityNodeInfo root = coverRoot(-1, pkg);
        if (root == null) return -1;
        try { return root.getWindowId(); }
        finally { root.recycle(); }
    }

    boolean coverDouyinKey(String pkg, int window, int key) {
        if (window < 0 || !DouyinPhoneRemote.supports(pkg)
                || key < KeyEvent.KEYCODE_DPAD_UP || key > KeyEvent.KEYCODE_DPAD_CENTER) return false;
        AccessibilityNodeInfo root = coverRoot(window, pkg);
        if (root == null) return false;
        try { return douyin.handle(this, root, key); }
        finally { root.recycle(); }
    }

    int coverHongguoWindow() {
        AccessibilityNodeInfo root = coverRoot(-1);
        if (root == null) return -1;
        try { return root.getWindowId(); }
        finally { root.recycle(); }
    }

    boolean coverHongguoKey(Object session, int window, int key) {
        if (window < 0 || key < KeyEvent.KEYCODE_DPAD_UP || key > KeyEvent.KEYCODE_DPAD_CENTER
                || !CoverHost.navigatingHongguo(session)) return false;
        AccessibilityNodeInfo root = coverRoot(window);
        if (root == null) return false;
        try {
            watch.manual();
            coverNavigation = session;
            return routeHongguo(root, key);
        } catch (RuntimeException stale) {
            endCoverNavigation(session);
            return false;
        } finally { root.recycle(); }
    }

    void endCoverNavigation(Object session) {
        if (session == null || session != coverNavigation) return;
        coverNavigation = null;
        panelAction++;
        speedOpenedAt = -1;
        hongguo.clear();
    }

    // Delayed scroll, episode and focus callbacks already check their own
    // generation. Also require the original cover lease and window.
    AccessibilityNodeInfo hongguoCallbackRoot(int window) {
        if (coverNavigation == null) return getRootInActiveWindow();
        if (window < 0 || !CoverHost.navigatingHongguo(coverNavigation)) return null;
        return coverRoot(window);
    }

    private boolean appKey(int key, HeldKey press, boolean repeat) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        try {
            String pkg = String.valueOf(root.getPackageName());
            boolean shortVideo = !repeat && DouyinPhoneRemote.supports(pkg);
            if (!shortVideo && !HongguoPhoneFocus.PACKAGE.equals(pkg)) return false;
            if (Build.VERSION.SDK_INT >= 30) {
                AccessibilityWindowInfo window = root.getWindow();
                if (window == null) return false;
                try { if (window.getDisplayId() != Display.DEFAULT_DISPLAY) return false; }
                finally { window.recycle(); }
            }
            if (shortVideo) {
                if (press != null) press.videoKey = true;
                return douyin.handle(this, root, key);
            }
            return routeHongguo(root, key);
        } finally { root.recycle(); }
    }

    private boolean routeHongguo(AccessibilityNodeInfo root, int key) {
        ads.manual();
        panelAction++;
        boolean grid = episodeGridVisible(root);
        if (key == KeyEvent.KEYCODE_BACK) {
            speedOpenedAt = -1;
            if (!grid && hongguo.leaveFeedNavigation()) return true;
            hongguo.clear();
            hongguo.recover(this, root.getWindowId());
            return grid && isLand(root) && closeLandPanel(root);
        }
        boolean direction = key >= KeyEvent.KEYCODE_DPAD_UP && key <= KeyEvent.KEYCODE_DPAD_CENTER;
        if (grid || hongguo.compactSheet(root)) {
            if (direction) return hongguo.handle(this, root, key);
            return true;
        }
        if (hongguo.overlay(this, root, key)) return true;
        if (direction && hongguo.homeTabs(this, root, key)) return true;
        boolean player = seriesPlayer(root);
        if (player && !hongguo.hasSelection() && direction) {
            // Panels have first refusal above. A visible control bar does not disable shortcuts.
            if (key == KeyEvent.KEYCODE_DPAD_CENTER) key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (turnVideoPage(root, key == KeyEvent.KEYCODE_DPAD_DOWN)) return true;
            } else direction = false;
        }
        if (direction && (!player || playerControls(root) || hongguo.hasSelection()))
            return hongguo.handle(this, root, key);
        if (key == KeyEvent.KEYCODE_MENU || (key == KeyEvent.KEYCODE_DPAD_RIGHT && isLand(root))) {
            if (isLand(root) && !episodeGridVisible(root)) {
                if (tapLandEpisodes(root)) return true;
                android.graphics.Rect area = new android.graphics.Rect();
                root.getBoundsInScreen(area);
                if (!gesture(Display.DEFAULT_DISPLAY, false, area.exactCenterX(), area.exactCenterY(), 0, 0)) return false;
                revealEpisodes(root.getWindowId(), 0);
                return true;
            }
            if (episodeGridVisible(root) || clickLabel(root, "选集")) return true;
            return clickLabel(root, "观看完整");
        }
        if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            if (episodeGridVisible(root) || !(root.getWindowId() == playerWindow ||
                    hasVisibleLabel(root, "观看完整") || hasVisibleLabel(root, "选集"))) return false;
            if (clickLabel(root, "暂停") || clickLabel(root, "继续播放")) return true;
            android.graphics.Rect area = new android.graphics.Rect();
            root.getBoundsInScreen(area);
            return !area.isEmpty() && gesture(Display.DEFAULT_DISPLAY, false, area.exactCenterX(), area.exactCenterY(), 0, 0);
        }
        if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)
            return turnVideoPage(root, key == KeyEvent.KEYCODE_DPAD_DOWN);
        if (key == KeyEvent.KEYCODE_DPAD_LEFT && openSpeed(root)) return true;
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT && clickLabel(root, "选集")) return true;
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || horizontalPlayerKey(key)) {
            android.graphics.Rect area = screenBounds(root);
            if (area.isEmpty() || !gesture(Display.DEFAULT_DISPLAY, false, area.exactCenterX(), area.exactCenterY(), 0, 0))
                return false;
            if (horizontalPlayerKey(key)) revealControl(root.getWindowId(), key, panelAction, 0);
            return true;
        }
        return false;
    }

    private static boolean horizontalPlayerKey(int key) {
        return key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    private void revealControl(int window, int key, int ticket, int attempt) {
        handler.postDelayed(() -> {
            if (ticket != panelAction) return;
            AccessibilityNodeInfo active = hongguoCallbackRoot(window);
            try {
                if (active == null || active.getWindowId() != window ||
                        !HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(active.getPackageName()))
                        || episodeGridVisible(active)) return;
                boolean done = key == KeyEvent.KEYCODE_DPAD_LEFT ? openSpeed(active) : clickLabel(active, "选集");
                if (!done && attempt < 3) revealControl(window, key, ticket, attempt+1);
            } finally { if (active != null) active.recycle(); }
        }, 220);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (pairPad != null) pairPad.resize();
        // The redrawn player may keep its window ID while changing size or density.
        panelAction++;
        consumed.clear();
        coverNavigation = null;
        ads.reset();
        douyin.clear();
        hongguo.forget();
        watch.reconnect();
    }

    @Override public void onInterrupt() {
        if (pairPad != null) pairPad.close();
        GameCoverCapture.stop();
        RetroSession.disconnected();
        watch.stop();
        panelAction++;
        consumed.clear();
        coverNavigation = null;
        ads.reset();
        douyin.clear();
        hongguo.forget();
    }

    private android.view.View pointer;
    private android.view.WindowManager pointerManager;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable hide = this::hidePointer;

    void hidePointer() {
        handler.removeCallbacks(hide);
        if (pointer != null) pointerManager.removeViewImmediate(pointer);
        pointer = null;
    }

    boolean showPointer(int display, int x, int y) {
        if (display != Display.DEFAULT_DISPLAY) return false;
        int diameter = SettingsUi.dp(this, 16);
        android.view.WindowManager.LayoutParams params = new android.view.WindowManager.LayoutParams(
                diameter, diameter, android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT);
        params.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
        params.x = x - diameter / 2;
        params.y = y - diameter / 2;
        if (pointer == null) {
            pointerManager = getSystemService(android.view.WindowManager.class);
            android.view.View dot = new android.view.View(this);
            dot.setBackground(PhoneRemoteInput.pointerDot(this));
            pointerManager.addView(dot, params);
            pointer = dot;
        } else pointerManager.updateViewLayout(pointer, params);
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, 4500);
        return true;
    }

    void insertText(int display, String text) throws PhoneSetupConfig.InputError {
        if (Build.VERSION.SDK_INT < 33)
            throw new PhoneSetupConfig.InputError("其他应用的遥控文字输入需要 Android 13 或更高版本");
        android.accessibilityservice.InputMethod method = getInputMethod();
        android.view.inputmethod.EditorInfo editor = method == null ? null : method.getCurrentInputEditorInfo();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityWindowInfo window = root == null ? null : root.getWindow();
        try {
            if (editor == null || !method.getCurrentInputStarted() || method.getCurrentInputConnection() == null ||
                    window == null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION ||
                    window.getDisplayId() != display || editor.packageName == null ||
                    !editor.packageName.contentEquals(String.valueOf(root.getPackageName())))
                throw new PhoneSetupConfig.InputError("请在主机当前应用中点一下输入框，看到光标后再发送");
            if (PhoneRemoteInput.passwordType(editor.inputType))
                throw new PhoneSetupConfig.InputError("请在主机上输入密码");
            method.getCurrentInputConnection().commitText(text, 1, null);
        } finally {
            if (window != null) window.recycle();
            if (root != null) root.recycle();
        }
    }

    boolean canControlExternalDisplay(int display) {
        if (!BuildConfig.COEXIST_TEST) return true;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityWindowInfo window = root.getWindow();
        try {
            return root.getPackageName() != null && !AppCatalog.protectedBaseline(root.getPackageName())
                    && window != null && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
                    && (Build.VERSION.SDK_INT >= 30 ? window.getDisplayId() == display : display == Display.DEFAULT_DISPLAY);
        } finally {
            if (window != null) window.recycle();
            root.recycle();
        }
    }

    boolean holdVideo(float x, float y) {
        return gesture(Display.DEFAULT_DISPLAY, false, x, y, 0, 0, 650);
    }

    boolean gesture(int display, boolean swipe, float x, float y, float toX, float toY) {
        return gesture(display, swipe, x, y, toX, toY, swipe ? 180 : 40);
    }

    private boolean gesture(int display, boolean swipe, float x, float y, float toX, float toY, int duration) {
        watch.manual();
        ads.manual();
        GestureDescription.Builder builder = new GestureDescription.Builder();
        if (Build.VERSION.SDK_INT >= 30) builder.setDisplayId(display);
        else if (display != Display.DEFAULT_DISPLAY) return false;
        Path path = new Path();
        path.moveTo(x, y);
        if (swipe) path.lineTo(toX, toY);
        builder.addStroke(new GestureDescription.StrokeDescription(path, 0, duration));
        return dispatchGesture(builder.build(), null, null);
    }

    void openHongguoFullscreen(int display) throws PhoneSetupConfig.InputError {
        if (!tryHongguoFullscreen(display, false))
            throw new PhoneSetupConfig.InputError("当前页面没有可用的全屏控件");
    }

    static final class AwaitHongguo extends PhoneSetupConfig.InputError {
        AwaitHongguo() { super("请先打开红果播放页"); }
    }

    // A missing button is distinct from a wrong display, an ambiguous target or a rejected click.
    boolean tryHongguoFullscreen(int display, boolean fromRepair) throws PhoneSetupConfig.InputError {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        try {
            if (root == null || !HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(root.getPackageName())))
                throw new AwaitHongguo();
            if (Build.VERSION.SDK_INT >= 30) {
                AccessibilityWindowInfo window = root.getWindow();
                if (window == null) throw new PhoneSetupConfig.InputError("请先选中红果播放窗口");
                try {
                    if (window.getDisplayId() != display) throw new PhoneSetupConfig.InputError("请在遥控器对应的屏幕打开红果");
                } finally { window.recycle(); }
            } else if (display != Display.DEFAULT_DISPLAY) throw new PhoneSetupConfig.InputError("请在主屏打开红果");
            if (fromRepair && landWindow >= 0 && root.getWindowId() == landWindow) return true;
            java.util.List<AccessibilityNodeInfo> matches =
                    root.findAccessibilityNodeInfosByText("全屏观看");
            try {
                AccessibilityNodeInfo target = null;
                for (AccessibilityNodeInfo node : matches) {
                    if (!HongguoPhoneFocus.reachable(node, screenBounds(root)) ||
                            !("全屏观看".contentEquals(String.valueOf(node.getText())) ||
                              "全屏观看".contentEquals(String.valueOf(node.getContentDescription())))) continue;
                    if (target != null) throw new PhoneSetupConfig.InputError("当前有多个全屏入口，请手动选择");
                    target = node;
                }
                if (target != null) {
                    AccessibilityNodeInfo current = AccessibilityNodeInfo.obtain(target);
                    while (current != null) {
                        AccessibilityNodeInfo parent;
                        try {
                            if (current.isClickable() && current.isEnabled()) {
                                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                                    hongguo.clear();
                                    return true;
                                }
                                break;
                            }
                            parent = current.getParent();
                        } finally { current.recycle(); }
                        current = parent;
                    }
                    throw new PhoneSetupConfig.InputError("当前页面没有可用的全屏控件");
                }
                return false;
            } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
        } finally { if (root != null) root.recycle(); }
    }

    boolean key(int display, int key) {
        watch.manual();
        ads.manual();
        if (display == Display.DEFAULT_DISPLAY && pairPad != null && pairPad.navigate(key)) return true;
        // Global actions lack a display argument. Independent external displays use gestures.
        if (key == KeyEvent.KEYCODE_BACK && RetroSession.phone(this,display)) return true;
        if (display != Display.DEFAULT_DISPLAY) return false;
        if (appKey(key, null, false)) return true;
        if (key == KeyEvent.KEYCODE_BACK) return performGlobalAction(GLOBAL_ACTION_BACK);
        if (Build.VERSION.SDK_INT < 33) return false;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP: return performGlobalAction(GLOBAL_ACTION_DPAD_UP);
            case KeyEvent.KEYCODE_DPAD_DOWN: return performGlobalAction(GLOBAL_ACTION_DPAD_DOWN);
            case KeyEvent.KEYCODE_DPAD_LEFT: return performGlobalAction(GLOBAL_ACTION_DPAD_LEFT);
            case KeyEvent.KEYCODE_DPAD_RIGHT: return performGlobalAction(GLOBAL_ACTION_DPAD_RIGHT);
            case KeyEvent.KEYCODE_DPAD_CENTER: return performGlobalAction(GLOBAL_ACTION_DPAD_CENTER);
            default: return false;
        }
    }
}
