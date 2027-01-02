package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Application;
import java.util.function.BooleanSupplier;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inspector.WindowInspector;
import android.widget.EditText;

import org.json.JSONObject;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class PhoneRemoteInput {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<Window> WINDOWS = Collections.newSetFromMap(new WeakHashMap<>());
    // Multiple displays can have resumed activities simultaneously. The phone
    // remote follows content, never the concurrent cover-only controller.
    private static final Map<Activity, Boolean> ACTIVITIES = new WeakHashMap<>();
    private static Activity resumed;
    private static int contentDisplay = Display.DEFAULT_DISPLAY;
    // An interrupted controller handoff must not grant accessibility or HOME
    // commands access to a previously unrelated local task.
    private static boolean awaitingContent;

    static void install(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            public void onActivityResumed(Activity activity) {
                ACTIVITIES.put(activity, true);
                if (SamsungCoverInput.controller(activity)) {
                    if (SamsungCoverInput.replacesContent(activity, contentDisplay)) {
                        contentDisplay = SamsungCoverInput.SOURCE;
                        resumed = televisionActivity(contentDisplay, false);
                        awaitingContent = resumed == null;
                    }
                    return;
                }
                awaitingContent = false;
                resumed = activity;
                contentDisplay = activity.getWindowManager().getDefaultDisplay().getDisplayId();
                if(contentDisplay==Display.DEFAULT_DISPLAY)LocalPairPad.returned();
            }
            public void onActivityPaused(Activity activity) {
                ACTIVITIES.put(activity, false);
                if (resumed == activity) resumed = null;
            }
            public void onActivityDestroyed(Activity activity) {
                ACTIVITIES.remove(activity);
                if (resumed == activity) resumed = null;
            }
            public void onActivityCreated(Activity activity, Bundle state) {}
            public void onActivityStarted(Activity activity) {}
            public void onActivityStopped(Activity activity) {}
            public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
        });
    }

    static void trackWindow(Window window) {
        WINDOWS.add(window);
    }

    private static View focusedWindow(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        View own = activity.getWindow().getDecorView();
        if (focusedOnDisplay(own, contentDisplay)) return own;
        if (Build.VERSION.SDK_INT >= 29) {
            List<View> roots = WindowInspector.getGlobalWindowViews();
            for (int index = roots.size() - 1; index >= 0; index--) {
                View root = roots.get(index);
                if (focusedOnDisplay(root, contentDisplay)) return root;
            }
        } else {
            for (Window window : WINDOWS) {
                View root = window.peekDecorView();
                if (focusedOnDisplay(root, contentDisplay)) return root;
            }
        }
        return null;
    }

    private static boolean focusedOnDisplay(View root, int id) {
        return root != null && root.hasWindowFocus() && root.getDisplay() != null
                && root.getDisplay().getDisplayId() == id;
    }

    private static boolean television(Context context, int id) {
        if (Build.VERSION.SDK_INT < 30 || id < 0) return false;
        DisplayRoute route = DisplayRoute.read(context);
        return CoverHost.independent(route, id);
    }

    static Activity televisionActivity(int id, boolean homeOnly) {
        Activity fallback = null;
        for (Map.Entry<Activity, Boolean> entry : ACTIVITIES.entrySet()) {
            Activity a = entry.getKey();
            if (a == null || SamsungCoverInput.controller(a) || a.isFinishing() || a.isDestroyed()
                    || (homeOnly && !(a instanceof HomeActivity))) continue;
            View decor = a.getWindow().peekDecorView();
            Display attached = decor == null ? null : decor.getDisplay();
            if (attached == null || attached.getDisplayId() != id || ScreenRoute.target(a) != id) continue;
            if (!entry.getValue() || !decor.isShown() || decor.getWindowVisibility() != View.VISIBLE) {
                // A stopped home can own the TV task behind a player, never its keys.
                if (homeOnly && fallback == null) fallback = a;
                continue;
            }
            if (a.hasWindowFocus()) return a;
            if (fallback == null || a instanceof HomeActivity) fallback = a;
        }
        return fallback;
    }

    private static View televisionWindow(Activity owner, int id) {
        return televisionWindow(owner.getWindow().getDecorView(), id, owner instanceof HomeActivity);
    }

    static View televisionWindow(View decor, int id, boolean allowUnfocused) {
        // A focused TV dialog takes precedence over the home behind it. The
        // resumed TV home can still navigate when the cover itself has focus.
        List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i = roots.size() - 1; i >= 0; i--) {
            View root = roots.get(i);
            if (root != decor && root.isShown() && focusedOnDisplay(root, id)) return root;
        }
        return allowUnfocused || decor.hasWindowFocus() ? decor : null;
    }

    private static View presentationWindow(HomeActivity home, View layer, int id) {
        // The activity owns the cover task, but only the Presentation decor can
        // receive TV input. Never dispatch to the activity's own window here.
        if (home == null || layer == null || id <= Display.DEFAULT_DISPLAY
                || !Boolean.TRUE.equals(ACTIVITIES.get(home)) || home.isFinishing() || home.isDestroyed()
                || !layer.isAttachedToWindow() || !layer.isShown() || layer.getWindowVisibility() != View.VISIBLE
                || CoverSession.mirroring()) return null;
        // A live in-app Presentation proves a destination even when the ROM
        // omits the wired type. It cannot authorize a task, shell key or HOME.
        Display sink=DisplayRoute.read(home).television();
        CoverTv projected=home.projected;
        if(sink==null || sink.getDisplayId()!=id || projected==null || projected.home!=home
                || projected.id!=id || !projected.isShowing()
                || projected.getWindow().peekDecorView()!=layer.getRootView())return null;
        View decor = layer.getRootView();
        Display actual = decor.getDisplay();
        if (decor == home.getWindow().peekDecorView() || actual == null || !actual.isValid()
                || actual.getDisplayId() != id) return null;
        View top=televisionWindow(decor,id,true);
        // With the controller focused on the cover, neither TV window may
        // have system focus. Never send dialog keys through to the home.
        if(top==decor && home.projected!=null && home.projected.id==id){
            View panel=home.projected.quickRoot();
            if(panel!=null)return panel.isShown() && panel.getWindowVisibility()==View.VISIBLE && panel.getDisplay()!=null
                    && panel.getDisplay().getDisplayId()==id?panel:null;
        }
        return top;
    }

    // For an on-demand HDMI read only. Never pass the Activity to a worker.
    static Activity hdmiOwner() {
        return Looper.myLooper() == Looper.getMainLooper() ? resumed : null;
    }

    static boolean coverReady(int displayId) {
        if (Looper.myLooper() != Looper.getMainLooper() || displayId < 0)
            return false;
        HomeActivity host = CoverHost.tvHome(displayId);
        View layer = CoverHost.tvRoot(displayId);
        if (host != null || layer != null) return presentationWindow(host, layer, displayId) != null;
        Activity owner = televisionActivity(displayId, false);
        return owner != null && television(owner, displayId) && televisionWindow(owner, displayId) != null;
    }

    // In production canControlExternalDisplay alone does not check which window
    // owns global accessibility actions. Never send them to the cover controller.
    private static boolean externalTarget(PhoneRemoteAccessibility service, int id) {
        if (!service.canControlExternalDisplay(id)) return false;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityWindowInfo window = null;
        try {
            window = root.getWindow();
            CharSequence pkg = root.getPackageName();
            return window != null && window.isActive() && window.isFocused()
                    && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
                    && window.getDisplayId() == id && pkg != null
                    && !service.getPackageName().contentEquals(pkg) && !CoverExtension.PKG.contentEquals(pkg);
        } finally {
            if (window != null) window.recycle();
            root.recycle();
        }
    }

    static void coverKey(Context context, int displayId, int action) throws PhoneSetupConfig.InputError {
        String key = CoverBridge.command(action);
        if (key == null || Looper.myLooper() != Looper.getMainLooper() || displayId<=Display.DEFAULT_DISPLAY)
            throw error("请确认电视已连接并打开悦伴");
        PhoneSetupConfig.requireUnlocked(context);
        HomeActivity host = CoverHost.tvHome(displayId);
        View layer = CoverHost.tvRoot(displayId);
        if (host != null || layer != null) {
            View target = presentationWindow(host, layer, displayId);
            if (target == null) throw error("电视当前窗口无法响应此按键");
            if (target == layer) host.prepareTvInput(layer);
            boolean handled = "home".equals(key) ? CoverHost.homeKey(displayId)
                    : press(target, keyCode(key), target == layer ? host.projected : null);
            if (!handled) {
                android.util.Log.w("YuebanCover", "Unconsumed TV key " + key + " display=" + displayId
                        + " focus=" + (target.findFocus()!=null) + " touch=" + target.isInTouchMode());
                throw error("电视当前窗口无法响应此按键");
            }
            return;
        }
        if (!television(context,displayId)) throw error("请确认电视已连接并打开悦伴");
        Activity owner = televisionActivity(displayId, false);
        PhoneRemoteAccessibility service = PhoneRemoteAccessibility.connected;
        if ("home".equals(key)) {
            Activity home = televisionActivity(displayId, true);
            Activity source = home != null ? home : owner;
            Intent intent = new Intent(context, HomeActivity.class)
                    .putExtra("tv_route_attempted", displayId);
            Bundle options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle();
            if (source != null) {
                // Stay in the existing TV task. NEW_TASK alone can select the cover
                // activity by affinity and move it to the television.
                intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                source.startActivity(intent, options);
            } else {
                if (service == null || !externalTarget(service, displayId))
                    throw error("请先在电视上打开悦伴");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
                service.startActivity(intent, options);
            }
            return;
        }
        int code = keyCode(key);
        if (owner == null) {
            if (service == null) throw externalPermission();
            if (!externalTarget(service, displayId) || !service.key(displayId, code))
                throw error("电视当前窗口无法响应此按键");
            return;
        }
        View target = televisionWindow(owner, displayId);
        if (target == null || !press(target, code))
            throw error("电视当前窗口无法响应此按键");
    }

    static void execute(Context context, JSONObject command) throws PhoneSetupConfig.InputError {
        execute(context, command, () -> true);
    }

    static void execute(Context context, JSONObject command, BooleanSupplier current)
            throws PhoneSetupConfig.InputError {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            perform(context, command, current);
            return;
        }
        FutureTask<Void> task = new FutureTask<>(() -> { perform(context, command, current); return null; });
        MAIN.post(task);
        try {
            task.get(3, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof SecurityException) throw (SecurityException) failed.getCause();
            if (failed.getCause() instanceof PhoneSetupConfig.InputError)
                throw (PhoneSetupConfig.InputError) failed.getCause();
            throw error("当前页面暂时无法操作");
        } catch (InterruptedException | TimeoutException busy) {
            task.cancel(false);
            MAIN.removeCallbacks(task);
            if (busy instanceof InterruptedException) Thread.currentThread().interrupt();
            throw error("主机正忙，请稍后重试");
        }
    }

    private static void perform(Context context, JSONObject command, BooleanSupplier current)
            throws PhoneSetupConfig.InputError {
        // A command can sit in the main queue while the remote disconnects or the host locks.
        if (!current.getAsBoolean()) throw new SecurityException();
        PhoneSetupConfig.requireUnlocked(context);
        Display d = context.getSystemService(DisplayManager.class).getDisplay(contentDisplay);
        if (d == null || !d.isValid() || awaitingContent)
            throw error("内容显示屏已断开，请重新打开悦伴");
        PhoneRemoteAccessibility service = PhoneRemoteAccessibility.connected;
        View root = focusedWindow(resumed);
        String action = command.optString("action", "");
        boolean desktopSetting = "interface-style".equals(action) || "launcher".equals(action)
                || "home-orientation".equals(action) || "mirror-picture".equals(action)
                || "wallpaper-panel".equals(action) || "audio-picker".equals(action)
                || "media-volume".equals(action);
        if ("home".equals(action) || desktopSetting) {
            Context launcher = root == null ? service : resumed;
            if (launcher == null) throw externalPermission();
            Intent home = new Intent(launcher, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (desktopSetting) home.putExtra("remote_action", action);
            ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(contentDisplay);
            launcher.startActivity(home, options.toBundle());
            return;
        }
        if ("gameCover".equals(action)) {
            if (service == null) throw externalPermission();
            GameCoverCapture.manual(command.optString("session",""),contentDisplay,current);
            return;
        }
        if (root == null && service != null && !service.canControlExternalDisplay(contentDisplay))
            throw error("请先在目标屏幕打开测试应用或其他可操作应用");
        if ("hongguoFullscreen".equals(action)) {
            if (root != null) throw error("请先打开红果播放页");
            if (service == null) throw externalPermission();
            service.openHongguoFullscreen(contentDisplay);
            return;
        }
        if ("text".equals(action)) {
            Object value = command.opt("text");
            if (!(value instanceof String) || ((String)value).length() > 512)
                throw error("每次最多输入 512 个字符");
            View focus = root == null ? null : root.findFocus();
            if (!(focus instanceof EditText)) {
                if (service == null) {
                    if (root == null) throw externalPermission();
                    throw error("请在主机当前应用中点一下输入框，看到光标后再发送");
                }
                service.insertText(contentDisplay, (String)value);
                return;
            }
            EditText edit = (EditText) focus;
            if (!edit.isEnabled()) throw error("当前文本框不可编辑");
            if (edit.getTransformationMethod() instanceof PasswordTransformationMethod || passwordType(edit.getInputType()))
                throw error("请在主机上输入密码");
            int start = edit.getSelectionStart(), end = edit.getSelectionEnd();
            if (start < 0 || end < 0) start = end = edit.length();
            edit.getText().replace(Math.min(start, end), Math.max(start, end), (String)value);
            return;
        }
        if ("pointer".equals(action)) {
            Point size = new Point();
            d.getRealSize(size);
            int x = Math.round(coordinate(command, "x", size.x));
            int y = Math.round(coordinate(command, "y", size.y));
            if (root != null) {
                if (service != null) service.hidePointer();
                showPointer(root, x, y);
            } else if (service == null) throw externalPermission();
            else if (!service.showPointer(contentDisplay,x,y)) throw error("当前显示屏无法显示指针");
            return;
        }
        if ("tap".equals(action) || "swipe".equals(action)) {
            Point size = new Point();
            d.getRealSize(size);
            float x = coordinate(command, "x", size.x), y = coordinate(command, "y", size.y);
            boolean swipe = "swipe".equals(action);
            float toX = swipe ? coordinate(command, "toX", size.x) : x;
            float toY = swipe ? coordinate(command, "toY", size.y) : y;
            if (root != null) {
                int[] offset = new int[2];
                root.getLocationOnScreen(offset);
                if (!touch(root, swipe, x-offset[0], y-offset[1], toX-offset[0], toY-offset[1]))
                    throw error("请在当前窗口可操作的区域内点击或滑动");
            } else {
                if (service == null) throw externalPermission();
                if (!service.gesture(contentDisplay, swipe, x, y, toX, toY))
                    throw error("当前显示屏暂时无法执行手势");
            }
            return;
        }
        int key = keyCode(action);
        if (root != null) {
            boolean previous=handsetKey;
            handsetKey=true;
            try {
                if (!press(root, key)) throw error("当前界面没有响应此按键");
            } finally { handsetKey=previous; }
        } else {
            if (service == null) throw externalPermission();
            if (!service.key(contentDisplay, key))
                throw error("当前屏幕不支持此按键，请使用触控区或返回悦伴主页");
        }
    }

    static boolean passwordType(int type) {
        int category = type & InputType.TYPE_MASK_CLASS;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        return (category == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                || (category == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD));
    }

    static final class AccessibilityRequired extends PhoneSetupConfig.InputError {
        AccessibilityRequired() { super("操作其他应用前，请在主机辅助功能中开启“悦伴手机遥控”"); }
    }

    private static AccessibilityRequired externalPermission() {
        return new AccessibilityRequired();
    }

    private static PhoneSetupConfig.InputError error(String message) {
        return new PhoneSetupConfig.InputError(message);
    }

    static float coordinate(JSONObject input, String name, int size) throws PhoneSetupConfig.InputError {
        Object raw = input.opt(name);
        if (!(raw instanceof Number) || size < 1) throw error("触控坐标无效");
        double value = ((Number)raw).doubleValue();
        if (!Double.isFinite(value) || value < 0 || value > 1) throw error("触控坐标无效");
        return (float)(value * (size - 1));
    }

    static int keyCode(String action) throws PhoneSetupConfig.InputError {
        switch (action) {
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ok": return KeyEvent.KEYCODE_DPAD_CENTER;
            case "back": return KeyEvent.KEYCODE_BACK;
            default: throw error("未知的遥控按键");
        }
    }

    static android.graphics.drawable.GradientDrawable pointerDot(Context context) {
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(0xEFBBF7E5);
        dot.setStroke(SettingsUi.dp(context, 2), 0xFF254E45);
        return dot;
    }

    private static View pointerRoot;
    private static android.graphics.drawable.Drawable marker;
    private static final Runnable clearMarker = () -> {
        if (pointerRoot != null) pointerRoot.getOverlay().remove(marker);
        pointerRoot = null;
        marker = null;
    };

    static void showPointer(View root, int x, int y) {
        if (root != pointerRoot) {
            clearMarker.run();
            pointerRoot = root;
            marker = pointerDot(root.getContext());
            root.getOverlay().add(marker);
        }
        int[] offset = new int[2];
        root.getLocationOnScreen(offset);
        int radius = SettingsUi.dp(root.getContext(), 8);
        x -= offset[0];
        y -= offset[1];
        marker.setBounds(x-radius, y-radius, x+radius, y+radius);
        MAIN.removeCallbacks(clearMarker);
        MAIN.postDelayed(clearMarker, 4500);
    }

    // Only the paired web controller goes through perform(). The cover and
    // generic key helpers also use press(), but cannot validate a phone.
    private static boolean handsetKey;
    static boolean fromHandset() { return handsetKey && dispatchingKey; }
    private static boolean dispatchingKey;

    static boolean dispatchingKey() { return dispatchingKey; }

    static boolean press(View root, int key) {
        return press(root,key,null);
    }

    private static boolean press(View root, int key, CoverTv tv) {
        long time = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0, 0,
                -1, 0, 0, InputDevice.SOURCE_DPAD);
        boolean handled;
        dispatchingKey = true;
        try {
            KeyEvent up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP);
            if(tv!=null) {
                handled=tv.dispatchKeyEvent(down);
                handled|=tv.dispatchKeyEvent(up);
            } else {
                handled=root.dispatchKeyEvent(down);
                handled|=root.dispatchKeyEvent(up);
            }
        } finally { dispatchingKey = false; }
        if (handled) return true;
        // Direct window dispatch skips ViewRootImpl's final directional focus search.
        int direction;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP: direction = View.FOCUS_UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: direction = View.FOCUS_DOWN; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: direction = View.FOCUS_LEFT; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: direction = View.FOCUS_RIGHT; break;
            default: return false;
        }
        View focus = root.findFocus();
        View next = focus == null ? null : focus.focusSearch(direction);
        return next == null ? root.requestFocus(direction) : next.requestFocusFromTouch();
    }

    static boolean touch(View root, boolean swipe, float x, float y, float toX, float toY) {
        if (x < 0 || x >= root.getWidth() || y < 0 || y >= root.getHeight()) return false;
        long end = SystemClock.uptimeMillis(), start = Math.max(0, end - (swipe ? 180 : 30));
        boolean handled = motion(root, start, start, MotionEvent.ACTION_DOWN, x, y);
        if (swipe) {
            for (int step = 1; step <= 6; step++) {
                float fraction = step / 6f;
                handled |= motion(root, start, start + Math.round((end - start) * fraction),
                        MotionEvent.ACTION_MOVE, x + (toX - x) * fraction, y + (toY - y) * fraction);
            }
        }
        return motion(root, start, end, MotionEvent.ACTION_UP, toX, toY) || handled;
    }

    private static boolean motion(View root, long start, long time, int type, float x, float y) {
        MotionEvent event = MotionEvent.obtain(start, time, type, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { return root.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }
}
