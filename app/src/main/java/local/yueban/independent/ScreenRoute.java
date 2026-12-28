package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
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
        // During the fold handoff and for the entire concurrent session the
        // existing display-0 task is the HDMI source, including after Back.
        if (CoverSession.mirroring() && target(context)==Display.DEFAULT_DISPLAY) return null;
        if(CoverExtension.supportedDevice(Build.MODEL) && CoverExtension.enabled(context)
                && CoverExtension.installed(context)!=null){
            // Samsung marks the small internal display as FLAG_PRESENTATION too.
            Display wired=CoverHost.television(context);
            if(DeviceCapabilities.isPresentation(wired))return wired;
            Display candidate=DeviceCapabilities.presentationDisplay(context);
            return candidate!=null && candidate.getDisplayId()==CoverExtension.COVER?null:candidate;
        }
        return DeviceCapabilities.presentationDisplay(context);
    }

    private static int pairingDisplay = Display.INVALID_DISPLAY;

    static boolean takePairingRequest(Activity home) {
        if (target(home) != pairingDisplay || pairingDisplay == Display.INVALID_DISPLAY) return false;
        pairingDisplay = Display.INVALID_DISPLAY;
        return true;
    }

    /** Some phones mirror the primary task or disallow activities on their presentation display. */
    static boolean openTelevisionHome(Activity activity, Display television) {
        if (CoverSession.mirroring() && target(activity)==Display.DEFAULT_DISPLAY) return false;
        if (!DeviceCapabilities.canOpenHome(activity, television))
            return false;
        Intent intent = new Intent(activity, HomeActivity.class)
                .putExtra("tv_route_attempted", television.getDisplayId())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        int displayId = television.getDisplayId();
        try {
            ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId);
            activity.startActivity(intent, options.toBundle());
            if (activity instanceof PhonePairActivity) pairingDisplay = displayId;
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
