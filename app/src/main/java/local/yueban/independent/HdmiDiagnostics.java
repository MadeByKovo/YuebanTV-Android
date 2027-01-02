package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.WindowInsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** On-demand only. No control connection, preference writes, or display overrides. */
final class HdmiDiagnostics {
    private HdmiDiagnostics() {}
    private static String previous;
    private static long sampledAt, lastSeen;

    static boolean wired(Display d) {
        if (!DeviceCapabilities.wiredMirror(d)) return false;
        String type = d.toString();
        return !type.contains("type WIFI") && !type.contains("type VIRTUAL") && !type.contains("type OVERLAY");
    }

    static synchronized void disconnected() { previous = null; }

    // Keep no Display, Activity, physical identifier or history. The web sheet refreshes every 5 s.
    private static synchronized boolean stable(String key) {
        long now = SystemClock.elapsedRealtime();
        boolean expired = now - lastSeen > 8000;
        lastSeen = now;
        if (!key.equals(previous) || expired) {
            previous = key;
            sampledAt = now;
            return false;
        }
        return now - sampledAt >= 300;
    }

    private static String hz(Display.Mode m) {
        float f = m.getRefreshRate();
        if (!Float.isFinite(f) || f <= 0) return "刷新率未知";
        // 60.000004 on SM-F731N is a driver float. Keep the raw value for matching only.
        return java.math.BigDecimal.valueOf(f).setScale(3,java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString() + " Hz";
    }

    static String label(Display.Mode m) {
        return m.getPhysicalWidth() + " × " + m.getPhysicalHeight() + " · " + hz(m);
    }

    private static int count(Display.Mode[] modes, String value) {
        int n = 0;
        for (Display.Mode m : modes) if (MirrorSettings.signature(m).equals(value)) n++;
        return n;
    }

    private static String saved(String value, Display.Mode[] modes, String actual) {
        if ("auto".equals(value)) return "自动匹配";
        if ("system".equals(value)) return "跟随系统";
        int n = count(modes,value);
        if (n == 0) {
            String old = value.matches("[0-9]{1,5}x[0-9]{1,5}@[0-9]{1,4}(\\.[0-9]{1,8})?")
                    ? value.replace("x"," × ").replace("@"," · ") + " Hz" : "";
            return "手选 " + old + "（当前不可用）";
        }
        for (Display.Mode m : modes) if (MirrorSettings.signature(m).equals(value))
            return "手选 " + label(m) + (n > 1 ? "（同档无法区分）" : actual.equals(value) ? "" : "（与当前不同）");
        return "未知";
    }

    private static String edges(Insets i) {
        return i.left + " / " + i.top + " / " + i.right + " / " + i.bottom;
    }

    private static String window(Activity owner) {
        if (owner == null || owner.isDestroyed() || owner.isFinishing() || Build.VERSION.SDK_INT < 30)
            return "悦伴窗口避让未知";
        View root = owner.getWindow().peekDecorView();
        if (root == null || root.getDisplay() == null || root.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY
                || root.getWidth() <= 0 || root.getHeight() <= 0) return "主屏窗口避让未知";
        WindowInsets in = root.getRootWindowInsets();
        if (in == null) return "主屏窗口避让未知";
        Rect safe = ResponsiveLayout.obscuredEdges(owner,in);
        return "主屏窗口 " + root.getWidth() + " × " + root.getHeight()
            + "（左 / 上 / 右 / 下，像素）\n系统栏 " + edges(in.getInsets(WindowInsets.Type.systemBars()))
            + "\n挖孔 " + edges(in.getInsets(WindowInsets.Type.displayCutout()))
            + "\n手势 " + edges(in.getInsets(WindowInsets.Type.mandatorySystemGestures()))
            + "\n布局避让 " + safe.left + " / " + safe.top + " / " + safe.right + " / " + safe.bottom;
    }

    // Remote requests run on a worker. Only read the view hierarchy on the UI thread.
    static JSONObject read(Context context, Display d) {
        if (!wired(d)) return null;
        int id = d.getDisplayId();
        FutureTask<JSONObject> task = new FutureTask<>(() -> {
            DisplayManager manager = context.getSystemService(DisplayManager.class);
            Display live = manager == null ? null : manager.getDisplay(id);
            if (!d.isValid() || !wired(live)) return null;
            Activity owner = context instanceof Activity ? (Activity) context : PhoneRemoteInput.hdmiOwner();
            return sample(context, manager, live, owner);
        });
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) task.run();
            else new Handler(Looper.getMainLooper()).post(task);
            return task.get(450,TimeUnit.MILLISECONDS);
        } catch (Exception unavailable) {
            task.cancel(false);
            if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
            return null;
        }
    }

    private static JSONObject sample(Context context, DisplayManager manager, Display d, Activity owner) throws Exception {
        Display.Mode mode = d.getMode();
        Display.Mode[] modes = d.getSupportedModes();
        String actual = MirrorSettings.signature(mode);
        String pref = context.getSharedPreferences("mirror_output",0).getString(MirrorSettings.key(d),"auto");
        ArrayList<String> timings = new ArrayList<>();
        LinkedHashMap<String,ArrayList<String>> groups = new LinkedHashMap<>();
        for (Display.Mode m : modes) {
            timings.add(m.getModeId() + "/" + MirrorSettings.signature(m));
            String size = m.getPhysicalWidth() + " × " + m.getPhysicalHeight();
            if (!groups.containsKey(size)) groups.put(size,new ArrayList<>());
            groups.get(size).add(hz(m));
        }
        Collections.sort(timings);
        StringBuilder rates = new StringBuilder();
        for (String size : groups.keySet())
            rates.append(size).append(" · ").append(String.join("、",groups.get(size))).append('\n');

        DisplayRoute inventory=DisplayRoute.read(context);
        int outputs=inventory.id()==d.getDisplayId()?1:0;
        boolean independent = PhoneRemoteInput.coverReady(d.getDisplayId());
        int rotation = d.getRotation();
        Display primary = manager.getDisplay(Display.DEFAULT_DISPLAY);
        DisplayMetrics metrics = new DisplayMetrics();
        if (primary != null) primary.getRealMetrics(metrics);
        int w = metrics.widthPixels, h = metrics.heightPixels;
        String canvas = w > 0 && h > 0 ? "主屏画布 " + w + " × " + h + " · " + metrics.densityDpi + " DPI" : "主屏画布未知";
        String path = outputs != 1 ? "多屏，目标待核对" : independent ? "独立显示" :
                CoverSession.active() ? "合盖双屏" : d.getState() == Display.STATE_OFF ? "有线外屏（逻辑关闭）" : "有线外屏";
        String route = path + " · 方向 " + rotation * 90 + "°";
        boolean unique = count(modes,actual) == 1;
        boolean checking = !stable(d.getDisplayId() + "|" + mode.getModeId() + "|" + actual + "|" + pref + "|"
                + timings + "|" + d.getState() + "|" + route + "|" + canvas + "|" + (primary == null ? -1 : primary.getRotation()));
        String hint;
        if (independent || outputs != 1) hint = "请在电视信息页核对目标，主屏画布仅供参考。";
        else if (checking) hint = "正在核对输出，请保持连接。";
        else if (!unique || (!"auto".equals(pref) && !"system".equals(pref) && count(modes,pref) != 1))
            hint = "档位无法唯一匹配，请核对电视信息页和支持列表。";
        else if ("system".equals(pref)) hint = "已选择跟随系统，请在电视信息页核对信号。";
        else if (!"auto".equals(pref) && !actual.equals(pref)) hint = "手选档位与当前读数不一致，请核对电视收到的信号。";
        else if (MirrorSettings.coolingDown(d.getDisplayId(),SystemClock.elapsedRealtime()))
            hint = "上次切换未完成，请先核对当前信号。";
        else hint = suggest(mode,modes,rotation,w,h);
        return new JSONObject().put("actual",actual).put("unique",unique && outputs == 1 && !independent).put("checking",checking)
                .put("current","当前输出 " + label(mode)).put("saved","已保存 " + saved(pref,modes,actual))
                .put("canvas",canvas).put("route",route).put("hint",hint).put("window",window(owner))
                .put("rates",rates.toString().trim()).put("note","系统首选、合成区域未知。实际信号以电视信息页为准。");
    }

    private static String suggest(Display.Mode mode, Display.Mode[] modes, int rotation, int w, int h) {
        int x = mode.getPhysicalWidth(), y = mode.getPhysicalHeight();
        // A conditional comparison only. Never infer a 16:9 panel from the largest timing.
        if (x == 4096 && y == 2160 && rotation == 0) {
            Display.Mode choice = HdmiAdvice.recommend(mode,modes,16.0/9,true,Collections.emptySet());
            if (choice != null) return "仅当电视为 16∶9 且有黑边时，可对照 " + label(choice) + "。";
        }
        if (w <= 0 || h <= 0 || (x == 720 && (y == 480 || y == 576)) || (x == 1024 && y == 768))
            return "请用画面校准核对四边和圆形。";
        double target = rotation % 2 == 0 ? (double)x / y : (double)y / x;
        return Math.abs((double)w / h / target - 1) <= 0.005
                ? "画布与输出比例一致。如有黑边，请用画面校准核对四边。"
                : "画布与输出比例不同。若在镜像，请先核对外接屏方向。";
    }

    static String text(JSONObject data, boolean ready, boolean rechecked) {
        if (data == null) return "暂时读不到 HDMI 输出，请检查连接后重试。";
        String hint = rechecked && data.optBoolean("checking") ? "输出仍在协商，请稍后刷新。" : data.optString("hint");
        return data.optString("current") + "\n" + data.optString("saved") + "\n" + data.optString("canvas")
                + "\n" + hint + (ready ? "" : "\n仅查看。切换需 Android 11 或更新系统并完成无线调试配对。")
                + "\n\n" + data.optString("route") + "\n" + data.optString("window")
                + "\n" + data.optString("note") + "\n\n支持的信号\n" + data.optString("rates");
    }
}
