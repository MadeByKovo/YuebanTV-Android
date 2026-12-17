package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;

/** Material-only sizes in 1280 x 720 layout units, converted by the display host. */
final class MaterialTv {
    final int size, effect;
    private MaterialTv(int size, int effect) {
        this.size = Math.max(0, Math.min(3, size));
        this.effect = Math.max(0, Math.min(2, effect));
    }
    static MaterialTv read(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("material_home", Context.MODE_PRIVATE);
        return new MaterialTv(prefs.getInt("tv_size", 0), prefs.getInt("tv_effect", 1));
    }
    int dim(int compact, int large) {
        if (size == 0) return compact;
        if (size == 2) return large;
        return Math.round(compact + (large - compact) * (size == 1 ? .5f : 1.25f));
    }
    int columns(int width, int minWidth) {
        int limit = size == 0 ? 9 : size == 1 ? 8 : size == 2 ? 6 : 5;
        return Math.max(1, Math.min(limit, width / Math.max(1, minWidth)));
    }
}
