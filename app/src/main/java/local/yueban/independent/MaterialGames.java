package local.yueban.independent;

import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/** Embed only the game content. The classic desktop still owns navigation and theme. */
final class MaterialGames {
    private final HomeActivity activity;
    private final MaterialHome home;
    private final GameSection games;
    private final CoverGameShelf coverShelf;
    MaterialGames(MaterialHome home,LinearLayout host,boolean portrait,int railWidth){
        this.home=home;
        activity=(HomeActivity)home.getContext();
        games=activity.gameSection();
        ResponsiveLayout window=ResponsiveLayout.from(activity);
        int padding=home.px(MaterialStyle.PAD)*2;
        int w=window.availableWidthPx-padding-(portrait?0:railWidth);
        int h=window.availableHeightPx-padding-home.px(MaterialHome.HEADER_HEIGHT+(portrait?MaterialHome.COMPACT_NAV:0));
        AmbientStyle style=AmbientStyle.classicGame(activity,Math.max(1,w),Math.max(1,h),!home.motion,home.style);
        boolean hasEmulator=home.apps.stream().anyMatch(app->visibleGame(app) && emulator(app));
        if(home.cover!=null){
            games.beginClassic(style,home.position.gameState,hasEmulator?this::configure:null);
            coverShelf=new CoverGameShelf(activity,home,host,games);
        }else{
            coverShelf=null;
            games.renderClassic(host,style,home.position.gameState,hasEmulator?this::configure:null);
        }
    }
    boolean restore(){return games.restoreLaunchFocus(home);}
    boolean move(View from,int key){return coverShelf!=null?coverShelf.move(from,key):games.posterMove(from,key);}
    boolean backToCategory(){
        if(!(home.findFocus() instanceof PosterGameList.Line))return false;
        if(coverShelf!=null)return coverShelf.category.requestFocusFromTouch();
        View tab=home.findViewWithTag("game:category:"+games.posterState.filter);
        return tab!=null && tab.requestFocusFromTouch();
    }
    static boolean visibleShortcut(AppCatalog.Entry app){
        return NavigationPreferences.MATERIAL_CLASSICS_ENABLED || !ClassicGamesSection.PLAYER.equals(pkg(app));
    }
    static boolean visibleGame(AppCatalog.Entry app){
        return visibleShortcut(app) && SectionApps.matchesGame(app);
    }
    private static String pkg(AppCatalog.Entry app){return app.component.getPackageName();}
    private static boolean emulator(AppCatalog.Entry app){
        return SectionApps.isEmulator(pkg(app));
    }

    private void configure(){
        java.util.Map<String,AppCatalog.Entry> entries=new java.util.LinkedHashMap<>();
        for(AppCatalog.Entry app:home.apps)if(visibleGame(app))entries.putIfAbsent(pkg(app),app);
        List<AppCatalog.Entry> installed=new ArrayList<>();
        for(AppCatalog.Entry app:entries.values())if(emulator(app))installed.add(app);
        String[] names=new String[installed.size()];
        for(int i=0;i<names.length;i++)names[i]="打开 "+installed.get(i).title;
        SettingsUi.dialog(activity).setTitle("在模拟器内配置").setItems(names,(dialog,index)->home.launch.accept(installed.get(index).id()))
                .setNegativeButton("返回",null).show();
    }
}
