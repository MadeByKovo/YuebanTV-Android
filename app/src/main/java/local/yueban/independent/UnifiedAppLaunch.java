package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

/** Launch a user-selected application on the screen showing Yueban. */
final class UnifiedAppLaunch {
    interface Done { void finished(boolean ok); }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AppLaunchGate GATE = new AppLaunchGate();

    static void open(Context context, ComponentName component, Done done) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> open(context, component, done));
            return;
        }
        if (component == null || AppCatalog.protectedBaseline(component.getPackageName()) || !GATE.enter(false, SystemClock.elapsedRealtime())) {
            if (done != null) done.finished(false);
            return;
        }
        boolean launched = false;
        try {
            ActivityInfo info = context.getPackageManager().getActivityInfo(component, 0);
            if (!info.exported || !info.enabled) throw new SecurityException();
            Intent launch = new Intent(Intent.ACTION_MAIN).setComponent(component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            Activity owner = NativeAppLaunch.activity(context);
            if (owner instanceof HomeActivity && ((HomeActivity)owner).projected != null) {
                Toast.makeText(owner, "当前 HDMI 不允许在电视上打开其他应用", Toast.LENGTH_SHORT).show();
            } else if (owner != null) {
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setLaunchDisplayId(ScreenRoute.target(owner));
                owner.startActivity(launch, options.toBundle());
            } else {
                context.startActivity(launch);
            }
            launched = !(owner instanceof HomeActivity && ((HomeActivity)owner).projected != null);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            Toast.makeText(context, "无法打开所选应用，请检查安装状态和系统显示设置。", Toast.LENGTH_SHORT).show();
        } finally {
            GATE.finish(launched, SystemClock.elapsedRealtime());
        }
        if (done != null) done.finished(launched);
    }
}
