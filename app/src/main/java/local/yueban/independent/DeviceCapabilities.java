package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.provider.Settings;
import android.view.Display;

/** Query current Android capabilities at use time to account for display and package changes. */
final class DeviceCapabilities {
    private DeviceCapabilities() {}

    static boolean isPresentation(Display display) {
        if (display == null || !display.isValid() || display.getDisplayId() == Display.DEFAULT_DISPLAY
                || display.getState() == Display.STATE_OFF) return false;
        int flags = display.getFlags();
        return (flags & Display.FLAG_PRESENTATION) != 0 && (flags & Display.FLAG_PRIVATE) == 0;
    }

    static boolean isHdmi(Display display) {
        return isPresentation(display) && wiredMirror(display);
    }

    static boolean simulatedOutput(String info) {
        return info.contains("type VIRTUAL") || info.contains("type OVERLAY");
    }

    static Display presentationDisplay(Context context) {
        Display d = DisplayRoute.read(context).settings();
        return isPresentation(d) ? d : null;
    }

    private static boolean builtInPanel(Display display) {
        if (Build.VERSION.SDK_INT >= 31 && display.getDeviceProductInfo() != null
                && display.getDeviceProductInfo().getConnectionToSinkType()
                == android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN) return true;
        String info = display.toString();
        return info.contains("type INTERNAL") || info.contains("type BUILT_IN");
    }

    private static boolean publicSecondary(Display display) {
        return display != null && display.isValid() && display.getDisplayId() != Display.DEFAULT_DISPLAY
                && (display.getFlags() & (Display.FLAG_PRESENTATION | Display.FLAG_PRIVATE)) == Display.FLAG_PRESENTATION
                && !builtInPanel(display);
    }

    // In mirror mode One UI can mark the logical HDMI display OFF while the wired sink is active.
    static boolean wiredMirror(Display display) {
        if (display==null || !display.isValid()) return false;
        try {
            DisplayRoute.Port p = new DisplayRoute.Port(display,null);
            return p.presentation && p.cable();
        } catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    // Observation only. Never select a destination or relax wiredMirror() on this evidence.
    static boolean coverWireHint(Display d) {
        if (d == null || d.getDisplayId() <= CoverExtension.COVER || !d.isValid()
                || (d.getFlags() & Display.FLAG_PRIVATE) != 0 || builtInPanel(d)) return false;
        String text = d.toString();
        // A user-editable name alone cannot establish a pre-fold cable insertion.
        if (text.contains("type VIRTUAL") || text.contains("type WIFI") || text.contains("type OVERLAY"))
            return false;
        return wiredProduct(d) || text.contains("type EXTERNAL") || text.contains("type HDMI");
    }

    private static boolean wiredProduct(Display display) {
        if (Build.VERSION.SDK_INT >= 31 && display.getDeviceProductInfo() != null) {
            int connection = display.getDeviceProductInfo().getConnectionToSinkType();
            if (connection == android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_DIRECT
                    || connection == android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE) return true;
        }
        return false;
    }

    static boolean hasWiredConnection(Display display) {
        if (wiredProduct(display)) return true;
        String info = display.toString();
        return "HDMI".equalsIgnoreCase(display.getName()) || info.contains("type EXTERNAL") || info.contains("type HDMI");
    }

    // A check only starts the existing panel watcher. Its shell-side EXTERNAL test
    // still decides whether to power down the physical panel, never these flags.
    static boolean panelCheckCandidate(Display display) {
        if (!publicSecondary(display)) return false;
        if (hasWiredConnection(display)) return true;
        int protectedOutput = Display.FLAG_SECURE | Display.FLAG_SUPPORTS_PROTECTED_BUFFERS;
        if ((display.getFlags() & protectedOutput) != protectedOutput) return false;
        // Some framework versions omit the display type and product information.
        String description = display.toString();
        return !description.contains("type VIRTUAL") && !description.contains("type WIFI")
                && !description.contains("type OVERLAY");
    }

    // A mirror sink need not be a valid window destination. Leave activity launch
    // and window layout on the stricter presentationDisplay path.
    static boolean mirrorTarget(Display display) {
        return wiredMirror(display) || (isPresentation(display) && !builtInPanel(display));
    }

    static Display settingsMirror(Context context) {
        return DisplayRoute.read(context).settings();
    }

    static Display mirrorDisplay(Context context) {
        return DisplayRoute.read(context).mirror();
    }

    static boolean hasPhysicalPresentation(Context context) {
        return DisplayRoute.read(context).physicalPresentation();
    }

    static boolean canOpenHome(Activity activity, Display target) {
        if (!isPresentation(target) || !activity.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)) return false;
        if (Build.VERSION.SDK_INT < 29) return true;
        ActivityManager manager = activity.getSystemService(ActivityManager.class);
        try {
            return manager != null && manager.isActivityStartAllowedOnDisplay(activity,
                    target.getDisplayId(), new Intent(activity, HomeActivity.class));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static boolean hasHongguo(Context context) {
        try {
            return context.getPackageManager().getApplicationInfo(HongguoPhoneFocus.PACKAGE, 0).enabled;
        } catch (PackageManager.NameNotFoundException unavailable) {
            return false;
        }
    }

    static boolean hasStorageSettings(Context context) {
        return new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                .resolveActivity(context.getPackageManager()) != null;
    }
}
