package local.yueban.independent;

import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Transitions start from the current rendered values, including during key repeats. */
final class MaterialMotion {
    private static final DecelerateInterpolator EASE = new DecelerateInterpolator(1.4f);
    final int level;
    MaterialMotion(int preference, boolean enabled) {
        level = enabled ? preference : 0;
    }
    int time(int standard, int enhanced) {
        return level == 0 ? 0 : level == 2 ? enhanced : standard;
    }
    void focus(View view, boolean selected, boolean large, boolean icon) {
        float scale = 1f;
        if (selected && level != 0) {
            if (icon) scale = level == 2 ? 1.15f : 1.12f;
            else if (large) scale = level == 2 ? 1.035f : 1.02f;
            else scale = level == 2 ? 1.075f : 1.06f;
        }
        view.animate().cancel();
        if (level == 0) { view.setScaleX(1); view.setScaleY(1); return; }
        view.animate().scaleX(scale).scaleY(scale).setInterpolator(EASE).setDuration(time(180,210));
    }
    void page(View page,int distance) {
        page.animate().cancel();
        page.setTranslationX(level == 0 ? 0 : distance);
        page.setAlpha(level == 0 ? 1f : .72f);
        if(level != 0) page.animate().translationX(0).alpha(1).setInterpolator(EASE).setDuration(time(220,250));
    }
}
