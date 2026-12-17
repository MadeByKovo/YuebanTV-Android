package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.HashSet;

final class GamepadMapping {
    private static final String GAME = "com.tencent.tmgp.sgame";
    private static final int[] KEYS = {KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1};
    private static final String[] LABELS = {"A · 普攻", "X · 一技能", "LB · 二技能", "RB · 三技能"};
    private static final int[] X = {90, 76, 81, 89};
    private static final int[] Y = {84, 85, 67, 54};
    private final HashSet<String> held = new HashSet<>();

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("gamepad_sgame", Context.MODE_PRIVATE);
    }

    static void settings(Activity activity) {
        SharedPreferences p = prefs(activity);
        String[] items = new String[LABELS.length + 2];
        items[0] = "王者荣耀映射　" + (p.getBoolean("enabled", false) ? "已开启" : "已关闭");
        items[1] = "系统无障碍设置 · 启用悦伴分屏控制";
        for (int i = 0; i < LABELS.length; i++) {
            items[i+2] = LABELS[i] + "　" + p.getInt("x"+i, X[i]) + "% / " + p.getInt("y"+i, Y[i]) + "%";
        }
        new AlertDialog.Builder(activity).setTitle("手柄按键映射").setItems(items, (dialog, index) -> {
            if (index == 0) {
                p.edit().putBoolean("enabled", !p.getBoolean("enabled", false)).apply();
                settings(activity);
            } else if (index == 1) {
                activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } else {
                edit(activity, index-2);
            }
        }).setNegativeButton("关闭", null).show();
    }

    private static SeekBar axis(Activity a, LinearLayout layout, String name, int value) {
        TextView label = new TextView(a);
        layout.addView(label);
        SeekBar bar = new SeekBar(a);
        bar.setMax(100);
        bar.setProgress(value);
        label.setText(name + "　" + value + "%");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b,int v,boolean user){label.setText(name + "　" + v + "%");}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        layout.addView(bar);
        return bar;
    }

    private static void edit(Activity a, int i) {
        SharedPreferences p = prefs(a);
        LinearLayout layout = new LinearLayout(a);
        layout.setOrientation(LinearLayout.VERTICAL);
        SeekBar x = axis(a, layout, "距游戏窗口左侧", p.getInt("x"+i, X[i]));
        SeekBar y = axis(a, layout, "距游戏窗口顶部", p.getInt("y"+i, Y[i]));
        new AlertDialog.Builder(a).setTitle(LABELS[i]).setView(layout)
                .setPositiveButton("保存", (d,w)->{
                    p.edit().putInt("x"+i,x.getProgress()).putInt("y"+i,y.getProgress()).apply();
                    settings(a);
                }).setNegativeButton("返回", (d,w)->settings(a)).show();
    }

    boolean handle(AccessibilityService service, KeyEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_GAMEPAD)) return false;
        String press = event.getDeviceId()+"/"+event.getKeyCode()+"/"+event.getDownTime();
        if (event.getAction() == KeyEvent.ACTION_UP) return held.remove(press);
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (event.getRepeatCount() != 0) return held.contains(press);
        int index = 0;
        while (index < KEYS.length && KEYS[index] != event.getKeyCode()) index++;
        if (index == KEYS.length || !prefs(service).getBoolean("enabled", false)) return false;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        try {
            if (!GAME.contentEquals(String.valueOf(root.getPackageName()))) return false;
            AccessibilityWindowInfo window = root.getWindow();
            if (window == null) return false;
            try {
                Rect bounds = new Rect();
                window.getBoundsInScreen(bounds);
                if (!window.isFocused() || bounds.isEmpty()) return false;
                SharedPreferences p = prefs(service);
                Path point = new Path();
                point.moveTo(bounds.left + (bounds.width()-1)*p.getInt("x"+index,X[index])/100f,
                        bounds.top + (bounds.height()-1)*p.getInt("y"+index,Y[index])/100f);
                GestureDescription.Builder tap = new GestureDescription.Builder();
                if (Build.VERSION.SDK_INT >= 30) tap.setDisplayId(window.getDisplayId());
                tap.addStroke(new GestureDescription.StrokeDescription(point,0,32));
                if (!service.dispatchGesture(tap.build(), null, null)) return false;
                held.add(press);
                return true;
            } finally { window.recycle(); }
        } finally { root.recycle(); }
    }
}
