package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import java.util.concurrent.atomic.AtomicBoolean;

final class HongguoDisplay {
    private static final AtomicBoolean running = new AtomicBoolean();

    // Only the explicitly selected repair entry can start a cold launch. Ordinary launch,
    // the physical key and the web remote never call the display helper.
    static void start(Activity activity) {
        Context context = activity.getApplicationContext();
        if (!running.compareAndSet(false, true)) return;
        PhoneRemoteAccessibility service = PhoneRemoteAccessibility.connected;
        if (service == null) {
            repair(context);
            return;
        }
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(HongguoPhoneFocus.PACKAGE);
            if (launch == null) {
                finish(context, "找不到红果启动入口");
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            activity.startActivity(launch, android.app.ActivityOptions.makeBasic()
                    .setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
            probe(context, service, 0, 0);
        } catch (RuntimeException failure) {
            finish(context, "无法在主屏打开红果");
        }
    }

    // Let the resumed player populate its controls. Only consecutive successful reads
    // of a Hongguo window without the native control count towards a cold restart.
    private static void probe(Context context, PhoneRemoteAccessibility service, int attempt, int misses) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (PhoneRemoteAccessibility.connected != service) {
                finish(context, "应用遥控已断开，请重试");
                return;
            }
            try {
                if (service.tryHongguoFullscreen(Display.DEFAULT_DISPLAY, true)) {
                    running.set(false);
                } else if (misses >= 4) {
                    repair(context);
                } else {
                    probe(context, service, attempt + 1, misses + 1);
                }
            } catch (PhoneSetupConfig.InputError e) {
                if (misses == 0 && attempt < 8 && e instanceof PhoneRemoteAccessibility.AwaitHongguo)
                    probe(context, service, attempt + 1, 0);
                else finish(context, e.getMessage());
            } catch (RuntimeException failure) {
                finish(context, "无法确认红果播放窗口，请重试");
            }
        }, 300);
    }

    private static void finish(Context context, String message) {
        running.set(false);
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }

    private static void repair(Context context) {
        if (Build.VERSION.SDK_INT < 30) {
            finish(context, "本机无线配对需要 Android 11 或更高版本");
            return;
        }
        if (!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(context)) {
            finish(context, "请先在手机遥控的「主机设置」中完成无线调试配对");
            return;
        }
        Toast.makeText(context, "正在重开红果，启动后自动恢复画面比例", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String message;
            try {
                MirrorSettings.repairHongguo(context);
                message = "请打开横版剧集，点「全屏观看」";
            } catch (PhoneSetupConfig.InputError e) {
                message = e.getMessage();
            } catch (Exception | LinkageError failure) {
                message = "适配未完成，请检查显示比例和无线调试连接";
            }
            String result = message;
            new Handler(Looper.getMainLooper()).post(() -> finish(context, result));
        }, "HongguoDisplay").start();
    }

    static void pairFromRemote(Context context, int port, String code) throws PhoneSetupConfig.InputError {
        if (Build.VERSION.SDK_INT < 30)
            throw new PhoneSetupConfig.InputError("无线调试配对需要 Android 11 或更新版本");
        if (port < 1 || port > 65535 || !code.matches("[0-9]{6}"))
            throw new PhoneSetupConfig.InputError("请输入配对窗口的端口和六位配对码");
        if (!running.compareAndSet(false,true))
            throw new PhoneSetupConfig.InputError("正在配对或适配，请稍后重试");
        try (WirelessAdbClient client = new WirelessAdbClient(context)) {
            if (!client.pair(port,code)) throw new java.io.IOException();
        } catch (Exception | LinkageError failure) {
            throw new PhoneSetupConfig.InputError("配对失败。请保持主机配对窗口打开，并使用该窗口最新的端口及配对码。");
        } finally {
            running.set(false);
        }
    }

    static void showWirelessPairing(Activity activity) {
        showWirelessPairing(activity,null);
    }

    static void showWirelessPairing(Activity activity,Runnable completed) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText port = numberField(activity, form, "配对端口");
        EditText code = numberField(activity, form, "六位配对码");
        code.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        android.app.AlertDialog dialog = SettingsUi.dialog(activity).setTitle("无线调试配对")
            .setMessage("让悦伴与系统设置分屏，保持配对码窗口打开。填入弹窗里的端口和六位码。也可在遥控手机的主机配置中心选择「无线调试配对」。")
            .setView(form).setPositiveButton("配对", null).setNeutralButton("打开设置", null)
            .setNegativeButton("取消", null).show();
        if (dialog.findViewById(android.R.id.content).findViewWithTag("tv:popup") != null) {
            PairingKeypad.bind(activity, dialog, port, code);
        }
        dialog.getButton(-3).setOnClickListener(v -> {
            if(LocalPairPad.open(activity)){dialog.dismiss();return;}
            try {
                // Keep the ordinary settings dialog's established developer-options
                // route. A dedicated wireless page is used only by the guided pad.
                Intent settings=new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
                activity.startActivity(settings);
                if(!activity.isInMultiWindowMode())Toast.makeText(activity,
                        "如果未分屏，请从最近任务将悦伴与设置分屏，或用遥控手机填写。",Toast.LENGTH_LONG).show();
            }
            catch (RuntimeException unavailable) { Toast.makeText(activity,"请手动打开开发者选项",Toast.LENGTH_LONG).show(); }
        });
        dialog.getButton(-1).setOnClickListener(v -> {
            final int number;
            String secret = code.getText().toString();
            try {
                number = Integer.parseInt(port.getText().toString());
                WirelessAdbClient.validatePort(number);
                WirelessAdbClient.validateCode(secret);
            } catch (IllegalArgumentException invalid) {
                Toast.makeText(activity,"请检查端口和六位配对码",Toast.LENGTH_LONG).show();
                return;
            }
            if (!running.compareAndSet(false,true)) return;
            dialog.dismiss();
            Context context = activity.getApplicationContext();
            new Thread(() -> {
                boolean paired = false;
                try (WirelessAdbClient client = new WirelessAdbClient(context)) {
                    paired = client.pair(number,secret);
                    if (paired) SharedHdmiPairing.enable(context);
                } catch (Exception | LinkageError unavailable) {
                    // The system may expire a code while the user switches windows.
                } finally { running.set(false); }
                final boolean success = paired;
                if(completed!=null)activity.runOnUiThread(completed);
                activity.runOnUiThread(() -> Toast.makeText(context, success ?
                    "悦伴无线调试配对成功" : "配对未完成，请核对系统配对码及端口", Toast.LENGTH_LONG).show());
            }, "HongguoPair").start();
        });
    }

    private static EditText numberField(Activity activity, LinearLayout form, String hint) {
        EditText field = new EditText(activity);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        form.addView(field);
        return field;
    }
}
