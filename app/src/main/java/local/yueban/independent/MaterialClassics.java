package local.yueban.independent;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
/** Material's platform browser. Title counts and drill-downs use the cartridge deck's catalog. */
final class MaterialClassics {
    private final MaterialHome home;
    private final MaterialStyle style;
    private final HomeActivity activity;

    MaterialClassics(MaterialHome home, LinearLayout host) {
        this.home = home;
        this.style = home.style;
        activity = (HomeActivity) home.getContext();
        ClassicGamesSection catalog = new ClassicGamesSection(activity);
        host.setPadding(home.px(6), 0, home.px(6), home.px(5));
        heading(host, "游戏平台");
        LinearLayout systems = row(host, 0, 2.6f);
        for (int i=0; i<ClassicDeck.SYSTEM.length; i++) {
            String system = ClassicDeck.SYSTEM[i];
            int tint = MaterialStyle.platformTint(i);
            LinearLayout card = home.column();
            home.pad(card, 16);
            systems.addView(card, home.cell(0, -1, 1));
            MaterialHardware hardware=new MaterialHardware(activity,i,style);
            card.addView(hardware, new LinearLayout.LayoutParams(-1, 0, 1));
            TextView title = home.label(ClassicDeck.NAMES[i], home.tv.dim(25,32), style.text);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(title);
            int count;
            try { count=catalog.count(system); } catch(Exception unavailable){ count=-1; }
            card.addView(home.label(count < 0 ? "暂时无法读取" : count == 0 ? "当前目录为空" : count+" 款游戏", home.tv.dim(16,20), style.secondary));
            home.bind(card, "classic-platform-"+system, ()->open(system,"全部游戏"), style.tile(tint));
            View.OnFocusChangeListener original = card.getOnFocusChangeListener();
            card.setOnFocusChangeListener((v,on)->{
                original.onFocusChange(v,on);
                if(on) home.position.classicPlatform=system;
                boolean lifted=on&&home.motion&&home.tv.effect>0;
                float scale=lifted?(home.tv.effect==2?1.05f:1.025f):1f;
                hardware.animate().cancel();
                hardware.animate().scaleX(scale).scaleY(scale)
                        .translationY(lifted?-home.px(home.tv.effect==2?4:2):0)
                        .setDuration(home.transitions.time(180,210));
            });
        }
        heading(host, "收藏与记录");
        LinearLayout links = row(host, 0, .85f);
        shortcut(links, "favorites", "我的收藏", "收藏", "♡");
        shortcut(links, "recent", "最近玩过", "最近玩过", "◷");
        shortcut(links, "all", "全部游戏", "全部游戏", "▦");
        shortcut(links, "search", "搜索", "搜索", "⌕");

        LinearLayout banner = new LinearLayout(activity);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(home.px(20),0,home.px(20),0);
        LinearLayout.LayoutParams bannerLayout=home.cell(-1,home.px(home.tv.dim(86,110)),0);
        // Reserve half the extra focused width on either side of this full-width card.
        int focusInset=home.px(MaterialStyle.PAD);
        bannerLayout.leftMargin=focusInset;
        bannerLayout.rightMargin=focusInset;
        host.addView(banner,bannerLayout);
        MaterialSymbol cartridge = new MaterialSymbol("classic",style.ink(1),style.tile(1),style.page,true);
        android.widget.ImageView badge = new android.widget.ImageView(activity);
        badge.setImageDrawable(cartridge);
        banner.addView(badge,new LinearLayout.LayoutParams(home.px(48),home.px(52)));
        LinearLayout copy = home.column();
        copy.setPadding(home.px(18),0,0,0);
        banner.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        TextView wordmark = home.label("YUEBAN CLASSICS",24,style.ink(1));
        wordmark.setTypeface(Typeface.DEFAULT_BOLD);
        copy.addView(wordmark);
        copy.addView(home.label("沉浸式卡带台",15,style.secondary));
        TextView enter = home.label("进入卡带台  ›",home.tv.dim(17,22),style.text);
        banner.addView(enter);
        home.bind(banner, "classic-deck", ()->open(home.position.classicPlatform,"卡带台"),style.tile(1));
    }

    private void heading(LinearLayout host,String label) {
        TextView text=home.label(label,MaterialStyle.SECTION,style.text);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        host.addView(text,new LinearLayout.LayoutParams(-1,home.px(40)));
    }

    private LinearLayout row(LinearLayout host,int height,float weight) {
        LinearLayout row=new LinearLayout(activity);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        host.addView(row,new LinearLayout.LayoutParams(-1,height,weight));
        return row;
    }

    private void open(String system,String destination) {
        activity.openMaterialDeck(system,destination);
    }

    private void shortcut(LinearLayout row,String id,String label,String destination,String icon) {
        LinearLayout item = new LinearLayout(activity);
        item.setGravity(Gravity.CENTER);
        TextView mark=home.label(icon,25,style.icon);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(mark);
        TextView caption=home.label(label,home.tv.dim(18,22),style.text);
        caption.setPadding(home.px(9),0,0,0);
        item.addView(caption);
        row.addView(item,home.cell(0,-1,1));
        home.bind(item,"classic-"+id,()->open(home.position.classicPlatform,destination),style.card);
    }

}
