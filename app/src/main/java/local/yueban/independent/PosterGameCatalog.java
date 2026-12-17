package local.yueban.independent;

import android.content.SharedPreferences;
import java.util.*;

/** The poster filters are per page. They never change the saved platform on other desktops. */
final class PosterGameCatalog {
    static final String[] KEYS={"all","local","emulator","Switch","favorites","recent"};
    static final String[] NAMES={"全部","本机游戏","模拟器","Switch","我的收藏","最近使用"};
    static final String[] TV_KEYS={"all","recent","favorites","local","emulator","Switch"};
    static final String[] TV_NAMES={"全部","最近","收藏","本机游戏","模拟器","Switch"};
    static final class State {
        String filter;
        boolean grid;
        final Map<String,String> anchors=new HashMap<>();
        String card;
    }
    final State state;
    final String filter;
    final List<GameLibrary.Game> files=new ArrayList<>();
    final Map<String,AppCatalog.Entry> apps=new LinkedHashMap<>();
    final List<GameLibrary.Game> available;
    final GameLibrary.Game initial;
    private final SharedPreferences favorites;
    final Map<String,AppCatalog.Entry> allApps=new LinkedHashMap<>();
    private final Map<String,Long> appTimes=new HashMap<>();
    static final class Row {
        final GameLibrary.Game file;
        final AppCatalog.Entry app;
        final long time;
        Row(GameLibrary.Game file,AppCatalog.Entry app,long time){this.file=file;this.app=app;this.time=time;}
    }
    List<Row> ordered(GameLibrary library){
        List<Row> result=new ArrayList<>(files.size()+apps.size());
        boolean history="recent".equals(filter);
        for(GameLibrary.Game file:files)result.add(new Row(file,null,history?library.played(file):0));
        for(AppCatalog.Entry app:apps.values())result.add(new Row(null,app,appTime(app)));
        if(history)result.sort(Comparator.comparingLong((Row row)->row.time).reversed());
        return result;
    }
    long appTime(AppCatalog.Entry app){return appTimes.getOrDefault(pkg(app),0L);}

    PosterGameCatalog(GameLibrary library,State state,List<AppCatalog.Entry> visible,
                      HomeStore store, SharedPreferences favorites){
        this(library,state,visible,store,favorites,Collections.emptyList());
    }
    PosterGameCatalog(GameLibrary library,State state,List<AppCatalog.Entry> visible,
                      HomeStore store,SharedPreferences favorites,List<GameLibrary.Game> retro){
        this(library,state,visible,store,favorites,retro,null);
    }
    PosterGameCatalog(GameLibrary library,State state,List<AppCatalog.Entry> visible,
                      HomeStore store,SharedPreferences favorites,List<GameLibrary.Game> retro,GameSection wide){
        this.state=state;
        this.favorites=favorites;
        filter=state.filter==null?library.filter():state.filter;
        available=library.visible("all");
        initial=wide==null?null:library.posterInitial(available);
        if(wide!=null)wide.localize(available);
        available.addAll(retro);
        for(GameLibrary.Game file:available){
            if("all".equals(filter)||filter.equals(file.platform)
                    ||"favorites".equals(filter)&&library.favorite(file)
                    ||"recent".equals(filter)&&library.played(file)>0)files.add(file);
        }
        if("recent".equals(filter))files.sort(Comparator.comparingLong(library::played).reversed());

        for(AppCatalog.Entry app:visible)if(app!=null && MaterialGames.visibleGame(app))
            allApps.putIfAbsent(pkg(app),app);
        if("recent".equals(filter)){
            Map<String,Long> timestamps=store.recentTimes();
            for(String id:store.recent()){
                android.content.ComponentName c=android.content.ComponentName.unflattenFromString(id);
                if(c==null)continue;
                String key=c.getPackageName();
                if(!allApps.containsKey(key)||apps.containsKey(key))continue;
                apps.put(key,allApps.get(key));
                appTimes.put(key,timestamps.getOrDefault(id,0L));
            }
        }else for(AppCatalog.Entry app:allApps.values()){
            boolean emulator=SectionApps.isEmulator(pkg(app));
            if("all".equals(filter)||"local".equals(filter)&&!emulator
                    ||"emulator".equals(filter)&&emulator||"favorites".equals(filter)&&favorite(app))
                apps.put(pkg(app),app);
        }
    }
    static String pkg(AppCatalog.Entry app){return app.component.getPackageName();}
    static String tag(AppCatalog.Entry app){return "game:card:app:"+pkg(app);}
    boolean favorite(AppCatalog.Entry app){return favorites.getBoolean(pkg(app),false);}
    void toggle(AppCatalog.Entry app){favorites.edit().putBoolean(pkg(app),!favorite(app)).apply();}
    String name(){
        for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(filter))return NAMES[i];
        return filter;
    }
    String empty(){
        switch(filter){
            case "Switch":return "尚未添加 Switch 游戏";
            case "local":return "暂无本机游戏";
            case "emulator":return "暂无模拟器";
            case "favorites":return "暂无收藏";
            case "recent":return "暂无使用记录";
            case "all":return "暂无游戏";
            default:return "这个分类还没有游戏";
        }
    }
    void remember(String tag){
        state.card=tag;
        state.anchors.put(filter,tag);
    }
}
