package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.view.Display;

final class ScreenRoute {
    static Display display(Activity activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Display current = activity.getDisplay();
                if (current != null) return current;
            } catch (UnsupportedOperationException noAssociatedDisplay) {
                // The activity window still has an associated WindowManager on these contexts.
            }
        }
        return activity.getWindowManager().getDefaultDisplay();
    }

    static int target(Context context) {
        return context instanceof Activity ? display((Activity)context).getDisplayId() : Display.DEFAULT_DISPLAY;
    }

    static boolean cover(Activity activity) {
        return false;
    }

    static Display television(Context context) {
        if (CoverSession.mirroring()) return null;
        return DisplayRoute.read(context).television();
    }

    static boolean openTelevisionHome(Activity activity, Display television) {
        return television!=null && DisplaySession.request(activity,television.getDisplayId(),
                activity.getWindow().peekDecorView(),null);
    }
}
