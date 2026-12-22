package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import java.io.IOException;

/** Legacy entry points retained for source compatibility. Panel recovery is
 * owned by SharedHdmiRecovery; the only control transport is wireless ADB. */
final class DisplayHelper {
    static void registerPanel(Context context) {}
    static boolean ready() { return false; }
    static void activate(Activity activity) { HongguoDisplay.showWirelessPairing(activity); }
    interface Request { String run(IDisplayHelper helper) throws Exception; }
    static void execute(Context context, int displayId, int modeId) throws IOException {
        throw new IOException("请使用无线调试");
    }
    static void call(Context context, Request request) throws IOException {
        throw new IOException("请使用无线调试");
    }
}
