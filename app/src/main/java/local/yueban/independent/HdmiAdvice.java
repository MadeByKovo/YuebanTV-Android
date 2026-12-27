package local.yueban.independent;

import android.view.Display;
import java.util.Set;

/** One advisory result from the current sink's timings. Never applies or remembers a mode. */
final class HdmiAdvice {
    private HdmiAdvice() {}

    // The caller supplies a verified signal-space ratio (0 if unknown), after any rotation.
    // requestChange means an observed mismatch or an explicit request, never just a reconnect.
    static Display.Mode recommend(Display.Mode current, Display.Mode[] supported, double targetRatio,
                                  boolean requestChange, Set<String> excluded) {
        if (!requestChange || !Double.isFinite(targetRatio) || targetRatio <= 0
                || supported == null || !valid(current) || ambiguousPixels(current)) return null;
        boolean wideTv = size(current,4096,2160) && fits(16.0 / 9, targetRatio);
        boolean aligned = fits(ratio(current), targetRatio);
        if (aligned && (current.getRefreshRate() >= 50 || size(current,4096,2160))) return null;

        Display.Mode best = null;
        for (Display.Mode m : supported) {
            if (!valid(m) || ambiguousPixels(m) || !fits(ratio(m),targetRatio)) continue;
            if (excluded != null && excluded.contains(MirrorSettings.signature(m))) continue;
            // A capability list alone does not establish that a new 8K signal will work.
            if (pixels(m) > 4096L * 2160) continue;
            if (wideTv && !size(m,3840,2160) && !size(m,1920,1080)) continue;
            if (aligned && m.getRefreshRate() < 50) continue;
            if (best == null || better(m,best,current,wideTv)) best = m;
        }
        if (best == null) return null;
        // Equal timings can designate different modes. Do not break the tie by list order or ID.
        String signature = MirrorSettings.signature(best);
        int matches = 0;
        for (Display.Mode m : supported)
            if (m != null && signature.equals(MirrorSettings.signature(m)) && ++matches > 1) return null;
        return best;
    }

    private static boolean valid(Display.Mode m) {
        return m != null && m.getPhysicalWidth() > 0 && m.getPhysicalHeight() > 0
                && Float.isFinite(m.getRefreshRate()) && m.getRefreshRate() > 0;
    }

    private static boolean size(Display.Mode m, int w, int h) {
        return m.getPhysicalWidth() == w && m.getPhysicalHeight() == h;
    }

    private static boolean ambiguousPixels(Display.Mode m) {
        // SD and legacy plasma timings can encode different panel shapes. Leave those to calibration.
        return size(m,720,480) || size(m,720,576) || size(m,1024,768);
    }

    private static long pixels(Display.Mode m) {
        return (long)m.getPhysicalWidth() * m.getPhysicalHeight();
    }

    private static double ratio(Display.Mode m) {
        return (double)m.getPhysicalWidth() / m.getPhysicalHeight();
    }

    private static boolean fits(double actual, double target) {
        return Math.abs(actual - target) <= target * 0.005 + Math.ulp(target);
    }

    private static boolean better(Display.Mode a, Display.Mode b, Display.Mode current, boolean wideTv) {
        float x = a.getRefreshRate(), y = b.getRefreshRate();
        // The specific 4096-on-a-16:9-TV check tries real UHD before falling back to 1080p.
        if (wideTv && pixels(a) != pixels(b)) return pixels(a) > pixels(b);
        if ((x >= 50) != (y >= 50)) return x >= 50;
        if (pixels(a) != pixels(b)) return pixels(a) > pixels(b);
        if ((x == current.getRefreshRate()) != (y == current.getRefreshRate())) return x == current.getRefreshRate();
        if (Math.abs(x - 60) != Math.abs(y - 60)) return Math.abs(x - 60) < Math.abs(y - 60);
        if (x != y) return x < y;
        return a.getPhysicalWidth() > b.getPhysicalWidth();
    }
}
