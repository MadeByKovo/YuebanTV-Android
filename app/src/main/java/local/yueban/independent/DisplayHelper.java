package local.yueban.independent;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.widget.Toast;
import java.io.IOException;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;

final class DisplayHelper {
    private static boolean panelRegistered;
    static synchronized void registerPanel(Context activity) {
        if (panelRegistered || BuildConfig.COEXIST_TEST) return;
        panelRegistered = true;
        Context app = activity.getApplicationContext();
        Runnable start = () -> {
            if (ready()) new Thread(() -> {
                try { execute(app, -2, -1); }
                catch (Exception e) { android.util.Log.w("YuebanPanel", "HDMI monitor unavailable", e); }
            }, "HdmiPanelStart").start();
        };
        Shizuku.addBinderReceivedListenerSticky(start::run);
        Shizuku.addRequestPermissionResultListener((code, result) -> {
            if (result == PackageManager.PERMISSION_GRANTED) start.run();
        });
    }

    static boolean ready() {
        return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
    }
    static void activate(Activity activity) {
        Context context = activity.getApplicationContext();
        if (!OfflineComponents.hasShizuku(context)) {
            Toast.makeText(activity, BuildConfig.USER_MANAGED_THIRD_PARTY_APPS ? OfflineComponents.MANAGER_GUIDANCE
                    : "请先在手机遥控的「无线调试与显示助手」安装 Shizuku",Toast.LENGTH_LONG).show();
            return;
        }
        new Thread(() -> {
            try {
                if (!Shizuku.pingBinder()) {
                    WirelessDiscovery discovery = new WirelessDiscovery(context);
                    try (WirelessAdbClient client = new WirelessAdbClient(context, true)) {
                        ArrayBlockingQueue<Integer> ports = new ArrayBlockingQueue<>(1);
                        discovery.start(false, ports::offer);
                        Integer port = ports.poll(8, TimeUnit.SECONDS);
                        if (port == null) throw new IOException("请先开启无线调试");
                        client.connectAndStart(port);
                    } finally { discovery.close(); }
                    for (int i=0; i<50 && !Shizuku.pingBinder(); i++) Thread.sleep(100);
                }
                if (!Shizuku.pingBinder()) throw new IOException("请打开 Shizuku 并启动服务");
                activity.runOnUiThread(() -> {
                    if (ready()) Toast.makeText(activity,"显示助手已激活",Toast.LENGTH_LONG).show();
                    else Shizuku.requestPermission(731);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> Toast.makeText(activity,"激活未完成："+e.getMessage(),Toast.LENGTH_LONG).show());
            }
        }, "DisplayActivation").start();
    }
    static void execute(Context context, int displayId, int modeId) throws Exception {
        call(context, helper -> displayId == -2 ? helper.watchPanel() : displayId == -1
                ? helper.hongguo() : helper.mirror(displayId, modeId));
    }
    interface Request { String run(IDisplayHelper helper) throws Exception; }

    static void call(Context context, Request request) throws Exception {
        ArrayBlockingQueue<IBinder> connected = new ArrayBlockingQueue<>(1);
        ServiceConnection connection = new ServiceConnection() {
            public void onServiceConnected(ComponentName name, IBinder binder) { connected.offer(binder); }
            public void onServiceDisconnected(ComponentName name) {}
        };
        Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(new ComponentName(context,DisplayUserService.class))
                .daemon(false).processNameSuffix("display").version(16);
        Shizuku.bindUserService(args,connection);
        try {
            IBinder binder = connected.poll(10,TimeUnit.SECONDS);
            if (binder == null) throw new IOException("显示助手未响应");
            IDisplayHelper helper = IDisplayHelper.Stub.asInterface(binder);
            String error = request.run(helper);
            if (!error.isEmpty()) throw new IOException(error);
        } finally { Shizuku.unbindUserService(args,connection,false); }
    }
}
