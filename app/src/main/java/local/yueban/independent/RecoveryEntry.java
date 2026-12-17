package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Toast;
import java.lang.ref.WeakReference;

/** This escape route must never depend on the failing controller provider or shell bridge. */
final class RecoveryEntry {
    private static WeakReference<AlertDialog> failureDialog = new WeakReference<>(null);
    static final String BACKGROUND_HINT = "控制连接未响应，请打开悦伴 → 设置 → 连接状态与恢复";

    static Activity activity(Context context) {
        for (int depth=0; context instanceof ContextWrapper && depth<12; depth++) {
            if (context instanceof Activity) return (Activity) context;
            Context next=((ContextWrapper)context).getBaseContext();
            if (next==context) break;
            context=next;
        }
        return null;
    }

    static Intent intent() {
        return new Intent().setComponent(new ComponentName("local.coverpanel", "local.coverpanel.ControlCenterActivity"))
            .putExtra("page", "recover").putExtra("repair", true);
    }

    static void failed(Context application, Activity activity) {
        if (activity==null || activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()) {
            Toast.makeText(application, BACKGROUND_HINT, Toast.LENGTH_LONG).show();
            return;
        }
        AlertDialog previous=failureDialog.get();
        if (previous!=null && previous.isShowing()) return;
        try {
            AlertDialog dialog=RemoteInput.dialog(activity)
                .setTitle("应用暂时无法打开")
                .setMessage("副屏控制没有响应。可以重新连接后台服务；如有权限关闭，恢复页面会带你到对应的系统设置。恢复后请再次打开应用。")
                .setNegativeButton("暂不恢复", null)
                .setPositiveButton("恢复控制", (d,w)->open(activity)).create();
            failureDialog=new WeakReference<>(dialog);
            dialog.show();
        } catch (WindowManager.BadTokenException | IllegalStateException unavailable) {
            Toast.makeText(application, BACKGROUND_HINT, Toast.LENGTH_LONG).show();
        }
    }

    static void open(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        try {
            activity.startActivity(intent());
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            RemoteInput.dialog(activity).setTitle("副屏控制暂时无法打开")
                .setMessage("请在系统应用信息中检查“副屏控制”是否已安装、是否被停用。恢复页面不需要先建立控制连接。")
                .setNegativeButton("返回", null)
                .setPositiveButton("查看应用信息", (d,w)->openAppSettings(activity)).show();
        }
    }

    static void openAppSettings(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:local.coverpanel")));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(activity, "请在手机系统设置 → 应用中检查副屏控制", Toast.LENGTH_LONG).show();
        }
    }
}
