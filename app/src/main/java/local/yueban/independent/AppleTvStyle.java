package local.yueban.independent;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

final class AppleTvStyle {
    private AppleTvStyle() {}

    static final int CLASSIC=0, POSTER=1, TELEVISION=2;
    // Rows can change while the saved and remote style IDs must stay stable.
    private static final String[] LABELS={"卡片桌面","海报桌面","极简桌面"};
    private static final int[] ALL={CLASSIC,POSTER,TELEVISION};
    private static final int[] VISIBLE={CLASSIC,TELEVISION};
    private static int[] choices(){return PosterDesktop.available()?ALL:VISIBLE;}
    static int styleAt(int row){return choices()[row];}
    static int position(int style){
        int[] ids=choices();
        for(int i=0;i<ids.length;i++)if(ids[i]==style)return i;
        return -1;
    }
    static String[] names(){
        int[] ids=choices();
        String[] labels=new String[ids.length];
        for(int i=0;i<ids.length;i++)labels[i]=LABELS[ids[i]];
        return labels;
    }
    static int selected(Context context) {
        android.content.SharedPreferences prefs=context.getSharedPreferences("home_appearance",0);
        if (prefs.getBoolean("tv_poster",false)) return TELEVISION;
        if (prefs.getBoolean("material",false)) return CLASSIC;
        if (prefs.getBoolean("apple_tv",false)) return PosterDesktop.available()?POSTER:TELEVISION;
        // Older versions stored an explicit classic choice with both flags false.
        return prefs.contains("apple_tv") || prefs.contains("material") || prefs.contains("tv_poster")
                ? CLASSIC : TELEVISION;
    }
    static String label(Context context){return LABELS[selected(context)];}
    static String wireId(int index){return index==TELEVISION?"tv_poster":index==POSTER?"apple":"material";}
    static int parse(String id){
        if("tv_poster".equals(id))return TELEVISION;
        if("apple".equals(id) && PosterDesktop.available())return POSTER;
        if("material".equals(id)||"classic".equals(id))return CLASSIC;
        return -1;
    }
    static void choose(Context context,int index) {
        if(position(index)<0)return;
        context.getSharedPreferences("home_appearance",0).edit()
                .putBoolean("tv_poster",index==TELEVISION)
                .putBoolean("apple_tv",index!=CLASSIC).putBoolean("material",index==CLASSIC).apply();
    }
    static boolean enabled(Context context) { return selected(context)!=CLASSIC; }
    static boolean television(Context context) { return selected(context)==TELEVISION; }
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
