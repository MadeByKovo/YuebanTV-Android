package local.yueban.independent;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

final class AppleTvStyle {
    private AppleTvStyle() {}

    static final int CLASSIC=0, POSTER=1;
    static final String[] NAMES={"经典桌面","海报桌面"};
    // Keep the existing Material wire ID and preferences. Old classic and fresh
    // installs have neither flag set. Both use the same classic desktop now.
    static int selected(Context context) {
        android.content.SharedPreferences prefs=context.getSharedPreferences("home_appearance",0);
        return !prefs.getBoolean("material",false) && prefs.getBoolean("apple_tv",false) ? POSTER : CLASSIC;
    }
    static String label(Context context){return NAMES[selected(context)];}
    static String wireId(int index){return index==POSTER?"apple":"material";}
    static int parse(String id){
        if("apple".equals(id))return POSTER;
        if("material".equals(id)||"classic".equals(id))return CLASSIC;
        return -1;
    }
    static void choose(Context context,int index) {
        if(index!=CLASSIC && index!=POSTER)return;
        context.getSharedPreferences("home_appearance",0).edit()
                .putBoolean("apple_tv",index==POSTER).putBoolean("material",index==CLASSIC).apply();
    }
    static boolean enabled(Context context) { return selected(context)==POSTER; }
    static boolean classic(Context context) { return selected(context)==CLASSIC; }

    static boolean portrait(android.app.Activity activity) {
        if (!enabled(activity) || ScreenRoute.cover(activity)) return false;
        ResponsiveLayout layout=ResponsiveLayout.from(activity);
        return layout.height>layout.width;
    }

    static void select(Context context, boolean enabled) {
        choose(context,enabled?POSTER:CLASSIC);
    }

    static GradientDrawable glass(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xC14B4965, 0xB0222739});
        surface.setCornerRadius(24 * density);
        surface.setStroke(Math.max(1, Math.round(density)), 0x44FFFFFF);
        return surface;
    }
}
