package local.yueban.independent;

import android.content.Context;
import android.os.Build;
import android.view.Display;

/**
 * Compatibility of the signed panel's display contract, never evidence of a
 * physical hinge, a source task or permission to override the device state.
 * The privileged side independently checks the live Samsung protocol.
 */
final class SamsungCoverCapabilities {
    private SamsungCoverCapabilities() {}

    static boolean protocol(DisplayRoute route) {
        return Build.VERSION.SDK_INT>=30 && !BuildConfig.COEXIST_TEST
                && route.localDisplay(Display.DEFAULT_DISPLAY)!=null
                && route.localDisplay(CoverExtension.COVER)!=null;
    }

    static boolean protocol(Context context) {
        return protocol(DisplayRoute.read(context));
    }

    static Display panel(Context context) {
        DisplayRoute route=DisplayRoute.read(context);
        return protocol(route) && route.local(CoverExtension.COVER)
                ? route.localDisplay(CoverExtension.COVER) : null;
    }

    // The logical sink can sleep while the physical television mirrors the
    // source. A label alone cannot authorize a write, even for a known phone.
    static boolean output(Context context,int id) {
        return id>CoverExtension.COVER && output(DisplayRoute.read(context),id);
    }

    static boolean output(DisplayRoute route,int id) {
        return id>CoverExtension.COVER && protocol(route) && route.id()==id && route.mirror()!=null;
    }

    static String describe(Context context) {
        DisplayRoute route=DisplayRoute.read(context);
        if (!protocol(route)) return "未确认双本地屏，保留通用选屏";
        if (route.ambiguous() || route.mirror()==null) return "双本地屏，未确认唯一镜像输出";
        return "屏幕角色匹配，系统状态、窗口和授权须另行核对";
    }
}
