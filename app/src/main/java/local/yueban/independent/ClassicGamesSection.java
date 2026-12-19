package local.yueban.independent;

import android.app.Activity;
import android.content.*;
import android.content.res.AssetManager;
import android.net.Uri;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class ClassicGamesSection {
    static final String DOWNLOAD_UNAVAILABLE = "经典游戏伴侣暂未开放下载。已安装兼容伴侣的用户可在收藏台浏览和启动 FC、SFC、MD 游戏。只用悦伴桌面可跳过。";
    static final String PLAYER="local.flipbox.lemuroidcn";
    private static final String[] PLATFORMS={"FC","SFC","MD"};
    private static final String FEATURED="精选";
    private static final String[] TABS={FEATURED,"FC","SFC","MD"};
    private final Map<String,String> tags=new HashMap<>();
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Map<String,List<JSONObject>> catalog=new HashMap<>();
    private final LruCache<String,Bitmap> art=new LruCache<String,Bitmap>(4096){
        protected int sizeOf(String key,Bitmap image){return Math.max(1,image.getByteCount()/1024);}
    };
    // The shelf and the hero can request the same image in the same frame.
    private final Map<String,List<Consumer<Bitmap>>> pendingArt=new HashMap<>();
    private volatile int artPage;
    private int cacheGeneration;
    void trimMemory(int level) {
        if (GameImageLoader.trimCache(art, level)) cacheGeneration++;
    }
    private AssetManager assets;
    private Map<String, ?> loadedTrees;
    private long loadedCompanion = Long.MIN_VALUE;
    private String platform;
    private ClassicDeck deck;
    private PosterContent poster;
    private GridView grid;
    private LinearLayout tabs;
    private Runnable beforeLaunch;
    enum Area { PICKS, GRID, BANNER }
    private ReturnPoint returning;
    private boolean touchInput;
    private Area bannerArea=Area.PICKS;

    static final class ReturnPoint {
        final String platform,game,gridAnchor;
        final Area source,list;
        final boolean touch;
        final int gridTop,railScroll;

        ReturnPoint(String platform,String game,Area source,Area list,boolean touch,
                    String gridAnchor,int gridTop,int railScroll){
            this.platform=platform;this.game=game;this.source=source;this.list=list;
            this.touch=touch;this.gridAnchor=gridAnchor;this.gridTop=gridTop;this.railScroll=railScroll;
        }

        static int find(List<JSONObject> entries,String id){
            for(int i=0;i<entries.size();i++)if(id.equals(entries.get(i).optString("image")))return i;
            return -1;
        }
    }
    private List<JSONObject> games;
    ClassicGamesSection(Activity activity){
        this.activity=activity;
        prefs=activity.getSharedPreferences("classic_games",0);
        platform=FEATURED;
        order=Math.max(0,Math.min(2,prefs.getInt("catalog_sort",0)));
    }
    static void addNavigationOnce(Activity a){
        SharedPreferences prefs=a.getSharedPreferences("classic_games",0);
        if(prefs.getBoolean("navigation_added",false))return;
        new NavigationPreferences(a).add("classic");
        prefs.edit().putBoolean("navigation_added",true).apply();
    }
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    static boolean hasLegacyCatalog(Context context) {
        SharedPreferences saved = context.getSharedPreferences("classic_games", 0);
        if (saved.getBoolean("legacy_catalog", false) || saved.getAll().keySet().stream()
                .anyMatch(key -> key.startsWith("fav:") && !key.startsWith("fav:local:")
                        || key.startsWith("played:") && !key.startsWith("played:local:"))) return true;
        for (String id : SIDE) {
            String cover = saved.getString("cover:" + id, "");
            if (!cover.isEmpty() && !cover.startsWith("local:")) return true;
        }
        return false;
    }

    private void load() throws Exception {
        if (assets != null && loadedTrees == null) return;
        Map<String, ?> trees = activity.getSharedPreferences("classic_user_catalog", 0).getAll();
        long companion = -1;
        if (hasLegacyCatalog(activity)) {
            try { companion = activity.getPackageManager().getPackageInfo(PLAYER, 0).lastUpdateTime; }
            catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        }
        if (assets != null && trees.equals(loadedTrees) && companion == loadedCompanion) return;
        JSONArray entries = new JSONArray();
        AssetManager source = activity.getAssets();
        if (companion >= 0) {
            try {
                source = activity.createPackageContext(PLAYER, 0).getAssets();
                try (InputStream in = source.open("games.json"); Scanner reader = new Scanner(in, "UTF-8")) {
                    entries = new JSONArray(reader.useDelimiter("\\A").next());
                }
            } catch (Exception unavailable) {
                android.util.Log.w("YuebanClassic", "Legacy catalog is unavailable", unavailable);
            }
        }
        for (JSONObject game : ClassicUserCatalog.all(activity)) entries.put(game);
        loadCatalog(source, entries);
        loadedTrees = trees;
        loadedCompanion = companion;
    }

    private String configurationLabel() {
        return activity instanceof HomeActivity ? ((HomeActivity) activity).gameSection().configurationLabel() : "添加配置";
    }

    private void configure() {
        if (activity instanceof HomeActivity) ((HomeActivity) activity).gameSection().addConfiguration();
    }

    void loadCatalog(AssetManager source,JSONArray entries) throws Exception {
        tags.clear();
        added.clear();
        for(String p:PLATFORMS)catalog.put(p,new ArrayList<>());
        for(int i=0;i<entries.length();i++){
            JSONObject game=entries.getJSONObject(i);
            List<JSONObject> list=catalog.get(game.optString("platform"));
            if(list!=null)list.add(game);
        }
        Map<String,JSONObject> byImage=new HashMap<>();
        for(List<JSONObject> list:catalog.values())for(JSONObject game:list)byImage.put(game.optString("image"),game);
        List<JSONObject> featured=new ArrayList<>();
        try(InputStream in=activity.getAssets().open("classic-featured.json");Scanner reader=new Scanner(in,"UTF-8")){
            JSONArray picks=new JSONArray(reader.useDelimiter("\\A").next());
            for(int i=0;i<picks.length();i++){
                JSONObject pick=picks.getJSONObject(i);
                String key=pick.getString("image");
                JSONObject game=byImage.get(key);
                if(game!=null){featured.add(game);tags.put(key,pick.getString("tag"));}
            }
        } catch (java.io.FileNotFoundException absent) {
            // A curated list is optional. The installed application still supplies every platform catalog.
        }
        SharedPreferences dates=activity.getSharedPreferences("classic_catalog_dates",0);
        Map<String,?> known=dates.getAll();
        SharedPreferences.Editor update=dates.edit();
        long now=System.currentTimeMillis();
        for(String image:byImage.keySet()){
            long date=known.get(image) instanceof Long?(Long)known.get(image):now;
            added.put(image,date);
            if(!known.containsKey(image))update.putLong(image,date);
        }
        update.apply();
        catalog.put(FEATURED,featured);
        assets=source;
    }
    int count(String id) throws Exception {
        load();
        return catalog.get(id).size();
    }
    private String materialDestination;
    void fromMaterial(String id,String destination){
        choosePlatform(id);
        materialDestination=destination;
    }
    void choosePlatform(String id){
        platform=id;
        if(poster!=null)poster.choose(id);
        prefs.edit().putString("deck.system",id).apply();
    }

    void render(LinearLayout body,List<List<View>> rows,BiConsumer<View,String> style,Runnable beforeLaunch){
        this.beforeLaunch=beforeLaunch;
        try {
            load();
        } catch (Exception e) {
            body.addView(label("暂时无法读取经典游戏，已保留原资料", 16));
            configurationButton(body, rows, style);
            return;
        }
        AmbientStyle ambient=AmbientStyle.from(activity);
        if (catalog.values().stream().allMatch(List::isEmpty)) {
            if (ambient == null) {
                body.addView(label("经典游戏", 20));
                configurationButton(body, rows, style);
            } else {
                LinearLayout header = new LinearLayout(activity);
                header.setGravity(Gravity.CENTER_VERTICAL);
                header.addView(ambient.components.channelTitle("经典游戏"), new LinearLayout.LayoutParams(0,-2,1));
                TextView configure = configurationButton(header, rows, style);
                ambient.components.browseButton(configure,false);
                AmbientImmersive.action(ambient, configure, true);
                body.addView(header);
                AmbientImmersive empty = new AmbientImmersive(activity, ambient, true);
                empty.select(null);
                empty.content.addView(ambient.components.text("暂无经典游戏", AmbientTokens.HERO_TITLE,
                        AmbientTokens.TITLE_WEIGHT, ambient.palette.textPrimary));
                body.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
            }
            return;
        }
        if(ambient!=null){
            deck=null;
            if(poster==null)poster=new PosterContent(ambient,style);
            poster.build(body,rows,ambient);
            return;
        }
        poster=null;
        ResponsiveLayout layout=ResponsiveLayout.from(activity);
        if (layout.width>layout.height && layout.mode!=ResponsiveLayout.Mode.COMPACT) {
            if(returning!=null)platform=returning.platform;
            if(!personal() && !allGamesPage() && catalog.get(platform).isEmpty())platform=FEATURED;
            picks=null;
            deck=new ClassicDeck(activity,catalog,prefs,searchSession,this::bindArt,g->launchGame(g,Area.BANNER));
            body.addView(deck,new LinearLayout.LayoutParams(-1,0,1));
            rows.add(Collections.singletonList(deck));
            if(materialDestination!=null){
                String destination=materialDestination;
                materialDestination=null;
                ClassicDeck target=deck;
                target.post(()->{if(target==deck && target.isAttachedToWindow())target.fromMaterial(destination);});
            }
            configurationButton(body, rows, style);
            return;
        }
        deck=null;
        picks=null;
        List<String> available=new ArrayList<>();
        for(String id:TABS)if(!catalog.get(id).isEmpty())available.add(id);
        if(available.isEmpty()){
            TextView message=new TextView(activity);
            message.setText("暂无可浏览的经典游戏");
            body.addView(message);
            return;
        }
        if(!available.contains(platform))platform=available.get(0);
        tabs=new LinearLayout(activity);List<View> buttons=new ArrayList<>();
        for(String p:available){
            Button b=new Button(activity);b.setText(p);style.accept(b,"classic:"+p);
            b.setOnClickListener(v->{platform=p;showPlatform();});
            tabs.addView(b,new LinearLayout.LayoutParams(0,dp(42),1));buttons.add(b);
        }
        rows.add(buttons);body.addView(tabs);
        grid=new GridView(activity);grid.setTag("classic:grid");grid.setColumnWidth(dp(Math.round(102*Math.max(1f,layout.fontScale))));grid.setNumColumns(GridView.AUTO_FIT);
        grid.setHorizontalSpacing(dp(5));grid.setVerticalSpacing(dp(5));grid.setFocusableInTouchMode(true);
        GradientDrawable cursor = new GradientDrawable();
        cursor.setCornerRadius(dp(6));
        cursor.setColor(0x254FA9FF);
        cursor.setStroke(dp(3), 0xFFF1F7FF);
        grid.setSelector(cursor);
        grid.setDrawSelectorOnTop(true);
        body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        rows.add(Collections.singletonList(grid));grid.setOnItemClickListener((parent,view,pos,id)->launch(pos));
        showPlatform();
        configurationButton(body, rows, style);
    }
    private TextView configurationButton(LinearLayout body, List<List<View>> rows, BiConsumer<View,String> style) {
        AmbientStyle ambient = AmbientStyle.from(activity);
        String label = configurationLabel();
        TextView button = ambient == null ? new Button(activity) : ambient.components.text(
                label, AmbientTokens.LABEL, AmbientTokens.NORMAL_WEIGHT, ambient.browseInk());
        button.setText(label);
        style.accept(button, "classic:add-configuration");
        button.setOnClickListener(view -> configure());
        body.addView(button, new LinearLayout.LayoutParams(-2, -2));
        rows.add(Collections.singletonList(button));
        return button;
    }

    private static final String FAVORITES="我的收藏", RECENT="最近游玩";
    private static final String[] SIDE={FEATURED,"FC","SFC","MD",FAVORITES,RECENT};
    private boolean personal(){return FAVORITES.equals(platform)||RECENT.equals(platform);}
    private TextView picksHeading,play,discover;
    private final Map<String,Long> added=new HashMap<>();
    private static final String[] SORT={"名称","常玩","最新"};
    private static final String[] GENRES={"全部类型","动作","射击","角色扮演","格斗","益智","体育","策略","赛车"};
    private static final String[] CODES={"","ACT","STG","RPG","FTG","PUZ","SPG","SLG","RAC"};
    private int genre,order;
    private LinearLayout sortBar;
    private final List<View> sortButtons=new ArrayList<>();
    private PickRail picks;
    private TextView heroName, heroFacts, count, favorite;
    private JSONObject featured;
    private List<JSONObject> recommendations;
    private Bitmap placeholder;
    private static final java.util.concurrent.ExecutorService images=java.util.concurrent.Executors.newFixedThreadPool(2);

    private TextView label(String text,int size) {
        TextView view=new TextView(activity);
        view.setText(text);view.setTextSize(size);view.setTextColor(0xfff3f3f6);
        view.setGravity(Gravity.CENTER_VERTICAL);view.setSingleLine();
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return view;
    }
    private GradientDrawable surface(int color,int border) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color);d.setCornerRadius(dp(9));
        if(border!=0)d.setStroke(dp(2),border);
        return d;
    }
    private enum Theme {
        FC(0xff411f2c,0xfff9ead5,0xffffce8d), DEFAULT(0xff172439,0xfff1f1f5,0xfff5c690);
        final int base,ink,accent;
        Theme(int base,int ink,int accent){this.base=base;this.ink=ink;this.accent=accent;}
    }
    private LinearLayout cartridgeRail;
    private FrameLayout pageBanner;
    private boolean allGamesPage(){return FEATURED.equals(platform);}
    private Theme theme(){return "FC".equals(platform)?Theme.FC:Theme.DEFAULT;}
    private void skinCard(View tile,boolean focused){
        tile.setBackground(surface(focused?theme().base:0xff1c2435,focused?theme().accent:0));
        float scale=focused?1.045f:1;
        tile.animate().scaleX(scale).scaleY(scale).translationZ(focused?dp(4):0).setDuration(140);
    }
    private void prepareCover(ImageView cover){
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff313342,0xff151a27}));
    }
    private TextView control(String name,String tag,Runnable action) {
        TextView v=label(name,15);v.setGravity(Gravity.CENTER);v.setFocusable(true);
        v.setDefaultFocusHighlightEnabled(false);v.setTag(tag);v.setPadding(dp(6),0,dp(6),0);
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},surface(0xff8b4b36,0xffffdfaa));
        states.addState(new int[]{android.R.attr.state_selected},surface(0xff343244,0));
        states.addState(new int[0],surface(0xff192237,0));v.setBackground(states);
        v.setOnClickListener(x->{v.requestFocusFromTouch();action.run();});return v;
    }
    void renderLandscape(LinearLayout body,List<List<View>> rows) {
        LinearLayout layout=new LinearLayout(activity);layout.setBackgroundColor(0xff090f20);
        body.addView(layout,new LinearLayout.LayoutParams(-1,0,1));
        tabs=new LinearLayout(activity);tabs.setOrientation(1);tabs.setPadding(dp(6),dp(8),dp(6),0);
        tabs.setBackground(surface(0xff141d31,0));layout.addView(tabs,dp(136),-1);
        String[] names={"全部游戏","FC 红白机","SFC 超任","MD 世嘉","我的收藏","最近游玩"};
        int[] icons={R.drawable.classic_side_collection,R.drawable.classic_side_fc,R.drawable.classic_side_sfc,
                R.drawable.classic_side_md,R.drawable.classic_side_favorite,R.drawable.classic_side_recent};
        List<View> platforms=new ArrayList<>();
        for(int i=0;i<SIDE.length;i++){
            String id=SIDE[i];TextView v=control(names[i],"classic:"+id,()->{platform=id;populateLandscape();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(39));lp.bottomMargin=dp(6);
            if(i==4)lp.topMargin=dp(20);
            v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);v.setPadding(dp(6),0,dp(4),0);
            v.setCompoundDrawablesRelativeWithIntrinsicBounds(icons[i],0,0,0);
            v.setCompoundDrawablePadding(dp(6));
            if(catalog.containsKey(id) && !FEATURED.equals(id)){v.setSingleLine(false);v.setTextSize(13);v.setText(names[i]+"\n"+catalog.get(id).size()+" 款");if(catalog.get(id).isEmpty())v.setVisibility(View.GONE);}
            tabs.addView(v,lp);platforms.add(v);
        }
        rows.add(platforms);
        LinearLayout main=new LinearLayout(activity);main.setOrientation(1);main.setPadding(dp(10),0,0,0);
        layout.addView(main,new LinearLayout.LayoutParams(0,-1,1));
        FrameLayout banner=new FrameLayout(activity);pageBanner=banner;banner.setBackground(surface(0xff192947,0xff354562));banner.setClipToOutline(true);
        main.addView(banner,new LinearLayout.LayoutParams(-1,0,3.8f));
        LinearLayout face=new LinearLayout(activity);face.setOrientation(1);
        banner.addView(face,new FrameLayout.LayoutParams(-1,-1));
        cartridgeRail=new LinearLayout(activity);cartridgeRail.setGravity(Gravity.CENTER);
        cartridgeRail.setBackgroundResource(R.drawable.cartridge_panel);
        cartridgeRail.setPadding(dp(20),dp(7),dp(20),dp(7));
        face.addView(cartridgeRail,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout info=new LinearLayout(activity);info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(dp(8),0,dp(8),0);info.setBackgroundColor(0xffead9bf);
        face.addView(info,new LinearLayout.LayoutParams(-1,dp(38)));
        heroName=label("",24);heroName.setTypeface(Typeface.DEFAULT_BOLD);
        heroName.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);heroName.setMarqueeRepeatLimit(-1);heroName.setSelected(true);
        info.addView(heroName,new LinearLayout.LayoutParams(0,-2,1));
        heroFacts=label("",12);heroFacts.setPadding(0,0,dp(10),0);info.addView(heroFacts);
        LinearLayout actions=new LinearLayout(activity);info.addView(actions);
        play=control("▶ 开始游戏","classic:play",()->{if(featured!=null)launchGame(featured,Area.BANNER);});
        favorite=control("☆ 收藏","classic:favorite",()->toggleFavorite(featured));
        discover=control("浏览全部游戏","classic:discover",this::openAllGames);
        actions.addView(play,dp(104),dp(32));LinearLayout.LayoutParams favoriteSize=new LinearLayout.LayoutParams(dp(84),dp(32));favoriteSize.leftMargin=dp(6);actions.addView(favorite,favoriteSize);
        actions.addView(discover,dp(134),dp(32));
        rows.add(Arrays.asList(play,favorite,discover));
        picksHeading=label("精选游戏",15);picksHeading.setTypeface(Typeface.DEFAULT_BOLD);main.addView(picksHeading,-1,dp(23));picks=new PickRail();picks.setTag("classic:picks");
        main.addView(picks,new LinearLayout.LayoutParams(-1,0,1.55f));rows.add(Collections.singletonList(picks));
        LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);main.addView(header,-1,dp(38));
        count=label("",17);count.setTypeface(Typeface.DEFAULT_BOLD);header.addView(count,new LinearLayout.LayoutParams(0,-1,1));
        sortBar=new LinearLayout(activity);header.addView(sortBar);sortButtons.clear();
        for(int i=0;i<SORT.length;i++){
            final int index=i;
            TextView choice=control(SORT[i],"classic:sort:"+i,()->{order=index;prefs.edit().putInt("catalog_sort",order).apply();populateLandscape();grid.setSelection(0);});
            sortBar.addView(choice,dp(46),dp(28));sortButtons.add(choice);
        }
        TextView filter=control("▽ 筛选","classic:filter",this::chooseGenre);
        sortBar.addView(filter,dp(78),dp(28));sortButtons.add(filter);
        rows.add(new ArrayList<>(sortButtons));
        grid=gameGrid();grid.setTag("classic:grid");
        main.addView(grid,new LinearLayout.LayoutParams(-1,0,3));rows.add(Collections.singletonList(grid));
        populateLandscape();
    }
    private GridView gameGrid(){
        GridView view=new GridView(activity);view.setNumColumns(GridView.AUTO_FIT);view.setColumnWidth(dp(Math.round(115*Math.max(1f,ResponsiveLayout.from(activity).fontScale))));view.setHorizontalSpacing(dp(4));view.setVerticalSpacing(dp(5));
        view.setFocusableInTouchMode(true);view.setDefaultFocusHighlightEnabled(false);view.setDrawSelectorOnTop(true);
        android.graphics.drawable.StateListDrawable cursor=new android.graphics.drawable.StateListDrawable();
        cursor.addState(new int[]{android.R.attr.state_window_focused,android.R.attr.state_focused},surface(0x20ffd079,0xffffd079));
        cursor.addState(new int[0],surface(0,0));view.setSelector(cursor);
        view.setOnFocusChangeListener((v,has)->{view.post(()->{
            Object item=view.getSelectedItem();if(returning==null && grid==view && view.hasFocus() && item instanceof JSONObject){bannerArea=Area.GRID;highlight((JSONObject)item);}
        });});
        view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(b-t!=ob-ot && view.getAdapter() instanceof Cards)view.post(()->{
                if(view.isAttachedToWindow())((Cards)view.getAdapter()).notifyDataSetChanged();
            });
        });
        view.setOnItemLongClickListener((parent,v,pos,id)->{
            JSONObject game=(JSONObject)parent.getItemAtPosition(pos);
            toggleFavorite(game);
            Toast.makeText(activity,prefs.getBoolean("fav:"+game.optString("image"),false)?"已加入收藏":"已取消收藏",Toast.LENGTH_SHORT).show();
            return true;
        });
        view.setOnItemClickListener((parent,v,pos,id)->launchGame((JSONObject)parent.getItemAtPosition(pos),Area.GRID));
        view.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View v,int pos,long id){if(returning==null && grid==view && parent.hasFocus()){bannerArea=Area.GRID;highlight((JSONObject)parent.getItemAtPosition(pos));}}
            public void onNothingSelected(AdapterView<?> parent){}
        });
        return view;
    }
    private final class PickRail extends HorizontalScrollView {
        final LinearLayout strip=new LinearLayout(activity);
        int index;
        PickRail(){
            super(activity);
            setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);setHorizontalScrollBarEnabled(false);
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            strip.setGravity(Gravity.CENTER_VERTICAL);strip.setClipChildren(false);
            addView(strip);
            setOnFocusChangeListener((v,f)->select(index));
        }
        void populate(){
            index=0;scrollTo(0,0);strip.removeAllViews();
            for(int i=0;i<recommendations.size();i++){
                final int position=i;
                LinearLayout tile=new LinearLayout(activity);tile.setOrientation(1);
                tile.setPadding(dp(4),dp(4),dp(4),dp(4));
                ImageView cover=new ImageView(activity);prepareCover(cover);
                tile.addView(cover,new LinearLayout.LayoutParams(-1,0,1));
                TextView name=label(recommendations.get(i).optString("title"),14);tile.addView(name,-1,dp(22));
                tile.setOnClickListener(v->{select(position);launchGame(recommendations.get(position),Area.PICKS);});
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(114),-1);
                size.setMargins(dp(4),dp(3),dp(4),dp(3));strip.addView(tile,size);
                tile.setBackground(surface(0xff192239,0));
            }
            post(this::loadVisible);
        }
        @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){super.onScrollChanged(x,y,oldX,oldY);loadVisible();}
        void loadVisible(){
            if(strip==null)return;
            for(int i=0;i<strip.getChildCount();i++){
                LinearLayout tile=(LinearLayout)strip.getChildAt(i);
                if(tile.getRight()<getScrollX() || tile.getLeft()>getScrollX()+getWidth())continue;
                ImageView cover=(ImageView)tile.getChildAt(0);
                String key=recommendations.get(i).optString("image");
                if(!key.equals(cover.getTag()))bindArt(cover,key);
            }
        }
        void select(int position){
            if(strip.getChildCount()==0)return;
            View old=strip.getChildAt(index);skinCard(old,false);
            index=Math.max(0,Math.min(strip.getChildCount()-1,position));
            View tile=strip.getChildAt(index);
            if(hasFocus()){
                skinCard(tile,true);
                int left=tile.getLeft()-dp(4),right=tile.getRight()+dp(4)-getWidth();
                if(left<getScrollX())scrollTo(left,0);else if(right>getScrollX())scrollTo(right,0);
                if(returning==null && picks==this){bannerArea=Area.PICKS;highlight(recommendations.get(index));}
            }
        }
        @Override public boolean onKeyDown(int key,KeyEvent e){
            if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT){select(index+(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1));return true;}
            if(key==KeyEvent.KEYCODE_DPAD_CENTER || key==KeyEvent.KEYCODE_ENTER){
                if(e.getRepeatCount()==0 && !recommendations.isEmpty())launchGame(recommendations.get(index),Area.PICKS);return true;
            }
            return super.onKeyDown(key,e);
        }
    }
    private void bindArt(ImageView target,String key) {
        bindArt(target, key, false);
    }

    private void bindArt(ImageView target,String key,boolean neutral) {
        if(key.equals(target.getTag()))return;
        if(placeholder==null){
            placeholder=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(placeholder);canvas.drawColor(0xff111d34);
            Paint paint=new Paint();paint.setColor(0xff344661);
            canvas.drawRoundRect(40,26,120,65,6,6,paint);
            paint.setColor(0xff111827);canvas.drawRect(52,43,71,49,paint);canvas.drawRect(59,36,65,56,paint);
            paint.setColor(0xffef7151);canvas.drawCircle(95,49,5,paint);canvas.drawCircle(106,42,5,paint);
        }
        target.setTag(key);
        int epoch=GameImageLoader.shelfRequest(art);
        boolean cache=FeatureRuntime.get(activity).mode(FeatureRuntime.Feature.GAME_ART_CACHE)!=FeatureRuntime.Mode.OFF;
        Bitmap cached=cache?art.get(key):null;
        if(cached!=null || key.isEmpty() || key.startsWith("local:")){
            displayArt(target,cached,neutral);
            return;
        }
        // A new hero is on the way. Keep the last delivered frame for the crossfade.
        boolean hero=poster!=null && poster.immersive!=null && target==poster.immersive.artwork;
        if(!hero)displayArt(target,null,neutral);
        Consumer<Bitmap> deliver=image->{
            if(key.equals(target.getTag()))displayArt(target,image,neutral);
        };
        List<Consumer<Bitmap>> waiting=pendingArt.get(key);
        if(waiting!=null){waiting.add(deliver);return;}
        waiting=new ArrayList<>();
        waiting.add(deliver);
        pendingArt.put(key,waiting);
        AssetManager source = assets;
        int page = artPage, generation = cacheGeneration;
        images.execute(()->{
            if (page != artPage) return;
            Bitmap decoded=null;
            boolean exhausted=false;
            try(InputStream in=source.open(key)){decoded=BitmapFactory.decodeStream(in);}
            catch(IOException ignored){}
            catch(OutOfMemoryError unavailable){exhausted=true;}
            if (page != artPage) return;
            boolean visible=false;
            if(decoded!=null)for(int y=1;y<16 && !visible;y++)for(int x=1;x<16 && !visible;x++){
                int pixel=decoded.getPixel(decoded.getWidth()*x/16,decoded.getHeight()*y/16);
                visible=Color.alpha(pixel)>32 && Math.max(Color.red(pixel),Math.max(Color.green(pixel),Color.blue(pixel)))>24;
            }
            Bitmap result=visible?decoded:placeholder;
            boolean outOfMemory=exhausted;
            activity.runOnUiThread(()->{
                if (page != artPage) return;
                List<Consumer<Bitmap>> listeners=pendingArt.remove(key);
                if (listeners == null) return;
                // A transient allocation failure must not cache a missing cover.
                if (outOfMemory) trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);
                else if (cache && generation == cacheGeneration && GameImageLoader.currentCache(epoch))
                    art.put(key,result);
                for(Consumer<Bitmap> listener:listeners)listener.accept(result);
            });
        });
    }
    private void displayArt(ImageView target, Bitmap image, boolean neutral) {
        target.setImageBitmap(image == null || image == placeholder ? (neutral ? null : placeholder) : image);
        if (target.getDrawable() != null) target.getDrawable().setFilterBitmap(false);
    }

    private void displayCartridges(JSONObject selected){
        List<JSONObject> shelf=games.contains(selected)?games:recommendations;
        int at=shelf.indexOf(selected);
        cartridgeRail.removeAllViews();
        if(at<0)return;
        int[] colors={0xffcb962f,0xff4386ae,0xffba926c,0xffaa4842,0xff63905b,0xff87678c,0xff595362};
        for(int offset=-2;offset<=2;offset++){
            int index=at+offset;
            if(shelf.size()>=5)index=Math.floorMod(index,shelf.size());
            boolean center=offset==0;
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-1,center?1.55f:1f);
            cell.setMargins(dp(3),dp(center?0:12),dp(3),dp(center?0:8));
            if(index<0||index>=shelf.size()){cartridgeRail.addView(new View(activity),cell);continue;}
            JSONObject game=shelf.get(index);
            LinearLayout shell=new LinearLayout(activity);shell.setOrientation(1);
            android.graphics.drawable.Drawable plastic=activity.getDrawable(R.drawable.cartridge_red).mutate();
            if(!center){
                int color=colors[Math.floorMod(game.optString("image").hashCode(),colors.length)];
                android.graphics.ColorMatrix gray=new android.graphics.ColorMatrix();gray.setSaturation(0);
                android.graphics.ColorMatrix tint=new android.graphics.ColorMatrix();
                tint.setScale(Color.red(color)/128f,Color.green(color)/128f,Color.blue(color)/128f,1);
                gray.postConcat(tint);plastic.setColorFilter(new android.graphics.ColorMatrixColorFilter(gray));
            }
            shell.setBackground(plastic);shell.setPadding(dp(center?14:9),dp(8),dp(center?14:9),dp(13));
            TextView title=label(game.optString("title"),center?16:12);
            title.setTextColor(0xff422c20);title.setBackgroundColor(0xffefddc5);title.setPadding(dp(3),0,0,0);
            shell.addView(title,-1,-2);
            ImageView art=new ImageView(activity);art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            shell.addView(art,new LinearLayout.LayoutParams(-1,0,1));bindArt(art,game.optString("image"));
            shell.setContentDescription(game.optString("title"));
            shell.setOnClickListener(v->{if(center)launchGame(game,Area.BANNER);else highlight(game);});
            cartridgeRail.addView(shell,cell);
        }
    }
    private void highlight(JSONObject game){
        featured=game;heroName.setText(game.optString("title"));String image=game.optString("image");
        displayCartridges(game);
        String tag=tags.getOrDefault(image,"");
        int launches=prefs.getInt("launches:"+image,0);
        String status=launches>0?"已启动 "+launches+" 次":"尚无启动记录";
        heroFacts.setText(GameCenterUi.facts(game.optString("platform"), tag)+"  |  "+status);
        favorite.setText(prefs.getBoolean("fav:"+image,false)?"★ 已收藏":"☆ 收藏");
    }
    private void openAllGames(){
        platform=FEATURED;
        genre=0;
        populateLandscape();
        if(!games.isEmpty())focusGrid();
    }
    private void persistFavoriteToggle(JSONObject game){
        String key="fav:"+game.optString("image");
        prefs.edit().putBoolean(key,!prefs.getBoolean(key,false)).apply();
    }

    private void toggleFavorite(JSONObject game){
        if(game==null)return;
        persistFavoriteToggle(game);
        if(FAVORITES.equals(platform)){
            populateLandscape();
            if(games.isEmpty())discover.requestFocusFromTouch();
        }else highlight(game);
    }
    boolean backToCategory(View current){
        if(poster!=null)return poster.back();
        if(deck!=null && deck.isShown() && deck.closeDrawer())return true;
        if(picks==null || current==null || !grid.isShown() || current.getParent()==tabs)return false;
        if(current!=grid && current!=picks && current!=play && current!=favorite
                && current!=discover && !sortButtons.contains(current))return false;
        return tabs.getChildAt(Arrays.asList(SIDE).indexOf(platform)).requestFocusFromTouch();
    }
    private void chooseGenre(){
        SettingsUi.dialog(activity).setTitle("按游戏类型筛选").setSingleChoiceItems(GENRES,genre,(dialog,index)->{
            genre=index;dialog.dismiss();populateLandscape();grid.setSelection(0);
        }).setNegativeButton("返回",null).show();
    }
    private void sortCatalog(){
        if(genre!=0){
            String token="["+CODES[genre]+"]";
            games.removeIf(game->!game.optString("indexedTitle").toUpperCase(Locale.ROOT).contains(token));
        }
        java.text.Collator collation=java.text.Collator.getInstance(Locale.CHINA);
        Comparator<JSONObject> alphabetical=Comparator.<JSONObject,String>comparing(g->g.optString("title"),collation)
                .thenComparing(g->g.optString("image"));
        Map<String,?> stats=prefs.getAll();
        Comparator<JSONObject> ranking=alphabetical;
        if(order==1){
            Map<String,Integer> rank=new HashMap<>();
            for(JSONObject pick:catalog.get(FEATURED))rank.put(pick.optString("image"),rank.size());
            ranking=Comparator.<JSONObject>comparingInt(g->(stats.get("launches:"+g.optString("image")) instanceof Integer?(Integer)stats.get("launches:"+g.optString("image")):0)).reversed()
                    .thenComparingInt(g->rank.getOrDefault(g.optString("image"),Integer.MAX_VALUE)).thenComparing(alphabetical);
        }else if(order==2){
            ranking=Comparator.<JSONObject>comparingLong(g->added.get(g.optString("image"))).reversed().thenComparing(alphabetical);
        }
        games.sort(ranking);
    }
    private void populateLandscape(){
        heroName.setTextColor(0xff592824);heroFacts.setTextColor(0xff563c2d);
        games=new ArrayList<>();
        if(personal()){
            Map<String,?> saved=prefs.getAll();
            LinkedHashSet<String> legacy=new LinkedHashSet<>();
            for(String tab:TABS)legacy.add(prefs.getString("cover:"+tab,""));
            for(String p:PLATFORMS)for(JSONObject game:catalog.get(p)){
                String image=game.optString("image");
                if(FAVORITES.equals(platform)?Boolean.TRUE.equals(saved.get("fav:"+image)):
                        saved.containsKey("played:"+image)||legacy.contains(image))games.add(game);
            }
            if(RECENT.equals(platform))games.sort((a,b)->Long.compare(
                    prefs.getLong("played:"+b.optString("image"),0),prefs.getLong("played:"+a.optString("image"),0)));
        } else for(String p:PLATFORMS)if(platform.equals(FEATURED)||platform.equals(p))games.addAll(catalog.get(p));
        recommendations=new ArrayList<>();
        for(JSONObject game:catalog.get(FEATURED))if(platform.equals(game.optString("platform"))){
            recommendations.add(game);
        }
        for(int i=0;i<SIDE.length;i++)tabs.getChildAt(i).setSelected(platform.equals(SIDE[i]));
        LinearLayout.LayoutParams bannerSize=(LinearLayout.LayoutParams)pageBanner.getLayoutParams();
        bannerSize.weight=allGamesPage()?2.6f:2.8f;pageBanner.setLayoutParams(bannerSize);
        picksHeading.setVisibility(recommendations.isEmpty()?View.GONE:View.VISIBLE);
        picks.setVisibility(picksHeading.getVisibility());
        sortBar.setVisibility(personal()?View.GONE:View.VISIBLE);
        if(!personal())sortCatalog();
        for(int i=0;i<3;i++)sortButtons.get(i).setSelected(i==order);
        TextView filter=(TextView)sortButtons.get(3);filter.setSelected(genre!=0);filter.setText(genre==0?"▽ 筛选":"▽ "+GENRES[genre]);
        String pageName=allGamesPage()?"全部游戏":((TextView)tabs.getChildAt(Arrays.asList(SIDE).indexOf(platform))).getText().toString().split("\n")[0];
        count.setText(pageName+"  （"+games.size()+" 款）");
        play.setVisibility(games.isEmpty() && recommendations.isEmpty()?View.GONE:View.VISIBLE);favorite.setVisibility(play.getVisibility());
        boolean hasPlatformGames=false;
        for(String id:PLATFORMS)if(!catalog.get(id).isEmpty())hasPlatformGames=true;
        discover.setVisibility(personal() && games.isEmpty() && hasPlatformGames?View.VISIBLE:View.GONE);
        grid.setFocusable(!games.isEmpty());
        grid.setFocusableInTouchMode(!games.isEmpty());
        if(games.isEmpty() && recommendations.isEmpty()){featured=null;heroName.setText(FAVORITES.equals(platform)?"还没有收藏的游戏":RECENT.equals(platform)?"还没有游玩记录":"暂无匹配游戏");heroFacts.setText("");cartridgeRail.removeAllViews();}
        grid.setAdapter(new Cards(games));picks.populate();
        if(returning!=null && applyReturnPoint())return;
        int pos=remembered();if(pos>=0){for(int i=0;i<recommendations.size();i++)if(recommendations.get(i)==games.get(pos))picks.index=i;grid.setSelection(pos);highlight(games.get(pos));}
        else if(!recommendations.isEmpty())highlight(recommendations.get(0));
        else if(!games.isEmpty())highlight(games.get(0));

    }
    private boolean applyReturnPoint(){
        ReturnPoint point=returning;
        int card=ReturnPoint.find(games,point.game);
        int pick=ReturnPoint.find(recommendations,point.game);
        if(card<0 && pick<0){returning=null;return false;}
        bannerArea=point.list;
        highlight(card>=0?games.get(card):recommendations.get(pick));
        if(pick>=0)picks.index=pick;
        int anchor=ReturnPoint.find(games,point.gridAnchor);
        if(point.list==Area.GRID && card>=0)grid.setSelectionFromTop(card,point.gridTop);
        else if(anchor>=0)grid.setSelectionFromTop(anchor,point.gridTop);
        return true;
    }

    private final ClassicSearch.Session searchSession=new ClassicSearch.Session();
    private String deckReturnFocus;
    boolean restoreLaunchFocus(){
        if(poster!=null && poster.restore())return true;
        if(deck!=null && searchSession.resume){
            ClassicDeck target=deck;
            target.post(()->{if(target==deck && target.isAttachedToWindow() && searchSession.resume)target.openSearch();});
            return true;
        }
        if(deck!=null && deckReturnFocus!=null){
            ClassicDeck target=deck;
            target.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
                public boolean onPreDraw(){
                    if(deckReturnFocus==null || target!=deck){
                        target.getViewTreeObserver().removeOnPreDrawListener(this);
                        return true;
                    }
                    View control=target.findViewWithTag(deckReturnFocus);
                    if(control!=null){
                        target.getViewTreeObserver().removeOnPreDrawListener(this);
                        control.requestFocusFromTouch();
                    }
                    return true;
                }
            });
            return true;
        }
        ReturnPoint point=returning;
        if(point==null || picks==null)return false;
        PickRail rail=picks;
        rail.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            public boolean onPreDraw(){
                rail.getViewTreeObserver().removeOnPreDrawListener(this);
                if(returning==point && rail==picks){
                    rail.scrollTo(point.railScroll,0);
                    if(!point.touch)sourceView(point).requestFocus();
                }
                return true;
            }
        });
        return true;
    }

    private View sourceView(ReturnPoint point){
        if(point.source==Area.BANNER)return play;
        return point.source==Area.PICKS?picks:grid;
    }

    void onTouchInput(){deckReturnFocus=null;touchInput=true;returning=null;}

    void onNavigationInput(){
        deckReturnFocus=null;
        touchInput=false;
        if(returning!=null && picks!=null){
            ReturnPoint point=returning;
            if(point.touch)sourceView(point).requestFocusFromTouch();
            returning=null;
        }
    }

    boolean enterFromTab(View current, int key) {
        if(deck!=null && deck.isShown())return deck.navigate(current,key);
        if (picks != null && current != null) {
            if(key==KeyEvent.KEYCODE_DPAD_DOWN && "nav:classic".equals(current.getTag()))
                return tabs.getChildAt(Arrays.asList(SIDE).indexOf(platform)).requestFocus();
            if(current.getParent()==tabs){
                int index=tabs.indexOfChild(current);
                if(key==KeyEvent.KEYCODE_DPAD_RIGHT){
                    if(!platform.equals(SIDE[index])){platform=SIDE[index];populateLandscape();}
                    if(picks.isShown()){
                        picks.requestFocusFromTouch();
                        picks.select(picks.index);
                    }else if(!games.isEmpty())focusGrid();
                    else if(discover.isShown())discover.requestFocusFromTouch();
                    else if(sortBar.isShown())sortButtons.get(order).requestFocus();
                    return true;
                }
                if(key==KeyEvent.KEYCODE_DPAD_DOWN || (key==KeyEvent.KEYCODE_DPAD_UP && index>0)){
                    int step=key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1; for(int i=index+step;i>=0 && i<SIDE.length;i+=step){if(tabs.getChildAt(i).getVisibility()==View.VISIBLE){if(!platform.equals(SIDE[i])){platform=SIDE[i];populateLandscape();}tabs.getChildAt(i).requestFocus();break;}}return true;
                }
            }
            if(current==discover && key==KeyEvent.KEYCODE_DPAD_LEFT)return backToCategory(current);
            if(current==play && key==KeyEvent.KEYCODE_DPAD_LEFT)return backToCategory(current);
            if(sortButtons.indexOf(current)==0 && key==KeyEvent.KEYCODE_DPAD_LEFT)return backToCategory(current);
            if((current==play||current==favorite) && key==KeyEvent.KEYCODE_DPAD_DOWN && !personal()){
                if(picks.isShown())return picks.requestFocus();
                return sortButtons.get(order).requestFocus();
            }
            if((current==play||current==favorite) && key==KeyEvent.KEYCODE_DPAD_DOWN && personal()){
                if(!games.isEmpty())focusGrid();
                return true;
            }
            if(current==picks && key==KeyEvent.KEYCODE_DPAD_UP)return play.requestFocus();
            if(current==picks && key==KeyEvent.KEYCODE_DPAD_DOWN)return sortButtons.get(order).requestFocus();
            if(sortButtons.contains(current)){
                if(key==KeyEvent.KEYCODE_DPAD_DOWN){if(!games.isEmpty())focusGrid();return true;}
                if(key==KeyEvent.KEYCODE_DPAD_UP)return picks.isShown()?picks.requestFocus():play.requestFocus();
            }
            if(current==picks && key==KeyEvent.KEYCODE_DPAD_LEFT && picks.index<=0){tabs.getChildAt(Arrays.asList(SIDE).indexOf(platform)).requestFocus();return true;}
            if(current==grid && key==KeyEvent.KEYCODE_DPAD_LEFT && grid.getSelectedItemPosition()%Math.max(1,grid.getNumColumns())==0)return tabs.getChildAt(Arrays.asList(SIDE).indexOf(platform)).requestFocus();
            if(current==grid && personal()){
                if(key==KeyEvent.KEYCODE_DPAD_UP && grid.getSelectedItemPosition()<grid.getNumColumns())return play.requestFocus();
                return false;
            }
            if(current==grid && key==KeyEvent.KEYCODE_DPAD_UP && grid.getSelectedItemPosition()<grid.getNumColumns()){return sortButtons.get(order).requestFocus();}
        }
        if (key != KeyEvent.KEYCODE_DPAD_DOWN || current == null || current.getParent() != tabs
                || games == null || games.isEmpty()) return false;
        focusGrid();
        return true;
    }
    private void focusGrid() {
        int selected = grid.getSelectedItemPosition();
        grid.requestFocusFromTouch();
        grid.setSelection(selected >= 0 ? selected : Math.max(0, remembered()));
    }
    private void showPlatform(){
        games=catalog.get(platform);
        for(int i=0;i<tabs.getChildCount();i++){
            Button button=(Button)tabs.getChildAt(i);
            button.setSelected(platform.contentEquals(button.getText()));
        }
        grid.setAdapter(new Cards());
        int position=remembered();
        if(position>=0)grid.setSelection(position);
    }
    private int remembered(){
        String key=prefs.getString("cover:"+platform,"");
        for(int i=0;i<games.size();i++)if(key.equals(games.get(i).optString("image")))return i;
        return -1;
    }
    private void launch(int pos){
        launchGame(games.get(pos),Area.GRID);
    }
    private boolean launchGame(JSONObject game,Area source){
        String key=game.optString("image");
        if(picks!=null){
            Area list=source==Area.BANNER?bannerArea:source;
            int first=grid.getFirstVisiblePosition();
            int card=ReturnPoint.find(games,key);
            int child=list==Area.GRID && card>=0?card-first:0;
            View anchor=grid.getChildAt(child);
            String firstId=first>=0 && first<games.size()?games.get(first).optString("image"):"";
            returning=new ReturnPoint(platform,key,source,list,touchInput,firstId,
                    anchor==null?0:anchor.getTop()-grid.getPaddingTop(),picks.getScrollX());
            highlight(game);
        }
        String uri = game.optString("uri");
        Uri file = uri.isEmpty() ? null : Uri.parse(uri);
        EmulatorCompatibility.Result result = new EmulatorCompatibility(activity).launch(activity,
                game.optString("platform"), file, file == null && !key.startsWith("local:") ? key : null,
                () -> {}, () -> prefs.edit().putLong("played:" + key, System.currentTimeMillis())
                        .putInt("launches:" + key, prefs.getInt("launches:" + key, 0) + 1).apply());
        if (result == EmulatorCompatibility.Result.UNAVAILABLE) { returning = null; return false; }
        beforeLaunch.run();
        if (deck != null) deckReturnFocus = deck.isFocused() ? "classic:deck" : "classic:deckStart";
        prefs.edit().putString("cover:" + platform, key).apply();
        return true;
    }
    /** B.5 content-space shell over the original companion catalog and launch actions. */
    void detachPosterViews() {
        if (poster != null && poster.host != null) poster.detachViews();
        if (!pendingArt.isEmpty()) {
            // A later visit can request the same key while the old decode is finishing.
            artPage++;
            pendingArt.clear();
        }
    }

    private final class PosterContent {
        private static final int SHELF_LIMIT=24;
        private AmbientStyle ambient;
        private final BiConsumer<View,String> focusStyle;
        private List<List<View>> navigationRows;
        private LinearLayout host, screen;
        private String section="", system, selected="", returnFocus="", opener="";
        private String gridSelection="", gridAnchor="", returningGridGame="";
        private int shelfOffset, gridOffset;
        private List<JSONObject> resultEntries=Collections.emptyList();
        private TextView hero, facts, description, favoriteButton;
        private AmbientImmersive immersive;
        private HorizontalScrollView shelfView;
        private GridView results;
        private GameCenterUi gameUi;
        private List<AmbientComponents.Item> cards=new ArrayList<>();

        PosterContent(AmbientStyle ambient,BiConsumer<View,String> focusStyle) {
            this.ambient=ambient;
            this.focusStyle=focusStyle;
            String saved=Arrays.asList(PLATFORMS).contains(platform)?platform:prefs.getString("deck.system","FC");
            system=Arrays.asList(PLATFORMS).contains(saved)?saved:PLATFORMS[0];
        }

        void choose(String id) {
            if (!Arrays.asList(PLATFORMS).contains(id) || id.equals(system)) return;
            system=id;
            section="";
            selected="";
            shelfOffset=0;
        }

        void detachViews() {
            rememberGrid();
            if (section.isEmpty() && shelfView != null) shelfOffset = shelfView.getScrollX();
            host = screen = null;
            hero = facts = description = favoriteButton = null;
            immersive = null;
            shelfView = null;
            results = null;
            navigationRows = null;
            ambient = null;
            gameUi = null;
            cards.clear();
            resultEntries = Collections.emptyList();
        }

        void build(LinearLayout body,List<List<View>> rows,AmbientStyle style) {
            rememberGrid();
            ambient=style;
            gameUi=new GameCenterUi(activity);
            navigationRows=rows;
            host=column();
            host.setTag("classic:poster-content");
            body.addView(host,new LinearLayout.LayoutParams(-1,0,1));
            if(section.isEmpty()) browse();
            else collection();
        }

        private LinearLayout column() {
            LinearLayout view=new LinearLayout(activity);
            view.setOrientation(LinearLayout.VERTICAL);
            return view;
        }

        private TextView control(String name,String id,Runnable action) {
            TextView view=ambient.components.text(name,AmbientTokens.LABEL,AmbientTokens.NORMAL_WEIGHT,ambient.palette.textPrimary);
            view.setGravity(Gravity.CENTER);
            int padding=ambient.tokens.px(AmbientTokens.PAD);
            view.setPadding(padding,padding/2,padding,padding/2);
            focusStyle.accept(view,id);
            if (section.isEmpty()) {
                ambient.components.browseButton(view,id.equals("classic:poster:play") || id.equals("classic:poster:favorite"));
                AmbientImmersive.action(ambient,view,id.equals("classic:poster:play"));
            }
            view.setOnClickListener(v->action.run());
            return view;
        }

        private LinearLayout heading(String title) {
            host.removeAllViews();
            while(navigationRows.size()>1)navigationRows.remove(navigationRows.size()-1);
            screen=column();
            host.addView(screen,new LinearLayout.LayoutParams(-1,-1));
            LinearLayout header=new LinearLayout(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=section.isEmpty() ? ambient.components.channelTitle(title)
                    : ambient.components.text(title,AmbientTokens.SECTION,AmbientTokens.TITLE_WEIGHT,ambient.browseInk());
            header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            screen.addView(header,new LinearLayout.LayoutParams(-1,-2));
            return header;
        }

        private void platforms(LinearLayout row,boolean collection) {
            List<View> controls=new ArrayList<>();
            for(String id:PLATFORMS) {
                String tag="classic:poster:platform:"+id;
                TextView tab=control(id,tag,()->{
                    system=id;
                    prefs.edit().putString("deck.system",id).apply();
                    if(collection) {
                        for(View control:controls)control.setSelected(tag.equals(control.getTag()));
                        gridSelection=gridAnchor="";
                        fillResults();
                    } else {
                        shelfOffset=0;
                        browse();
                    }
                    View restored=host.findViewWithTag(tag);
                    if(restored!=null)restored.requestFocusFromTouch();
                });
                tab.setSelected(id.equals(system));
                row.addView(tab);
                controls.add(tab);
            }
            if(!collection) {
                add(row,controls,"搜索","search",this::search);
                add(row,controls,configurationLabel(),"add-configuration",ClassicGamesSection.this::configure);
            }
            navigationRows.add(controls);
        }

        private void add(LinearLayout row,List<View> controls,String name,String id,Runnable action) {
            TextView button=control(name,"classic:poster:"+id,action);
            LinearLayout.LayoutParams placement=new LinearLayout.LayoutParams(-2,-2);
            placement.setMarginEnd(ambient.tokens.px(AmbientTokens.PAD));
            row.addView(button,placement);
            controls.add(button);
        }

        private void browse() {
            results=null;
            shelfView=null;
            LinearLayout header=heading("经典游戏");
            ResponsiveLayout window=ResponsiveLayout.from(activity);
            boolean compact=window.narrow() || window.tiny();
            if (compact) {
                host.removeView(screen);
                ScrollView viewport=new ScrollView(activity);
                viewport.setTag("classic:poster:viewport");
                viewport.setFillViewport(true);
                viewport.setVerticalScrollBarEnabled(false);
                viewport.addView(screen,new ScrollView.LayoutParams(-1,-2));
                host.addView(viewport,-1,-1);
            }
            if (compact && window.narrow() || ambient.tokens.height>ambient.tokens.width) {
                LinearLayout toolbar=new LinearLayout(activity);
                ambient.components.addScrollableRow(screen,toolbar,new LinearLayout.LayoutParams(-1,-2));
                platforms(toolbar,false);
            } else platforms(header,false);
            List<JSONObject> entries=catalog.get(system);
            JSONObject game=entry(entries,selected);
            if(game==null)game=entry(entries,prefs.getString("cover:"+system,""));
            if(game==null && !entries.isEmpty())game=entries.get(0);
            immersive=new AmbientImmersive(activity,ambient,true);
            int heroHeight=compact ? ambient.tokens.px(AmbientTokens.HERO_ART_HEIGHT) : 0;
            screen.addView(immersive,new LinearLayout.LayoutParams(-1,heroHeight,1));
            LinearLayout info=immersive.content;
            facts=ambient.components.text("",AmbientTokens.CAPTION,AmbientTokens.NORMAL_WEIGHT,ambient.galleryMuted());
            hero=ambient.components.text("",AmbientTokens.HERO_TITLE,AmbientTokens.TITLE_WEIGHT,ambient.palette.textPrimary);
            description=ambient.components.text("",AmbientTokens.LABEL,AmbientTokens.NORMAL_WEIGHT,ambient.galleryMuted());
            ambient.components.heroCopy(facts,hero,description);
            info.addView(facts);
            info.addView(hero);
            info.addView(description);
            favoriteButton=null;
            if(game!=null) {
                LinearLayout actions=new LinearLayout(activity);
                ambient.components.addHeroActions(info,actions,compact);
                List<View> primary=new ArrayList<>();
                add(actions,primary,"▶ 开始游戏","play",()->launchSelected("classic:poster:play"));
                add(actions,primary,"收藏","favorite",()->{
                    JSONObject current=entry(entries,selected);
                    if(current!=null){persistFavoriteToggle(current);highlight(current);}
                });
                favoriteButton=(TextView)primary.get(1);
                navigationRows.add(primary);
            }
            cards=new ArrayList<>();
            int start=game==null?0:Math.max(0,ReturnPoint.find(entries,game.optString("image"))-SHELF_LIMIT/2);
            for(JSONObject item:entries.subList(start,Math.min(start+SHELF_LIMIT,entries.size()))) {
                String id=item.optString("image");
                AmbientComponents.Item card=ambient.components.item(AmbientComponents.Kind.CONTENT,"classic:poster:card:"+id,
                        item.optString("title"),new android.graphics.drawable.ColorDrawable(ambient.palette.surface),null,
                        v->{highlight(item);launchSelected(String.valueOf(v.getTag()));});
                card.immersive();
                card.artwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
                card.setOnFocusChangeListener((v,on)->{if(on)highlight(item);});
                card.setOnLongClickListener(v->{persistFavoriteToggle(item);highlight(item);return true;});
                cards.add(card);
            }
            if(!cards.isEmpty()) {
                shelfView=ambient.components.shelf(cards,ambient.components.coverWidth(),false);
                shelfView.setTag("classic:poster:shelf");
                screen.addView(shelfView);
                navigationRows.add(new ArrayList<>(cards));
                bindVisibleCards();
                shelfView.setOnScrollChangeListener((v,x,y,oldX,oldY)->bindVisibleCards());
                HorizontalScrollView currentShelf=shelfView;
                currentShelf.post(()-> {
                    if(currentShelf!=shelfView)return;
                    currentShelf.scrollTo(shelfOffset,0);
                    bindVisibleCards();
                });
            }
            LinearLayout browsing=new LinearLayout(activity);
            browsing.setMinimumHeight(ambient.tokens.px(AmbientTokens.GALLERY_FOOT));
            browsing.setGravity(Gravity.CENTER_VERTICAL);
            List<View> controls=new ArrayList<>();
            add(browsing,controls,"全部游戏 "+entries.size()+" ›","all",()->open("全部游戏"));
            add(browsing,controls,"最近玩过","recent",()->open("最近玩过"));
            add(browsing,controls,"我的收藏","favorites",()->open("我的收藏"));
            if (compact) ambient.components.addScrollableRow(screen,browsing,new LinearLayout.LayoutParams(-1,-2));
            else screen.addView(browsing);
            navigationRows.add(controls);
            if(game!=null)highlight(game);
            else {
                immersive.select(null);
                hero.setText("该平台暂无游戏");
                facts.setText(system);
                description.setVisibility(View.GONE);
            }
        }

        private void bindVisibleCards() {
            if(shelfView==null || shelfView.getWidth()==0)return;
            int left=shelfView.getScrollX(),right=left+shelfView.getWidth();
            for(AmbientComponents.Item card:cards) {
                if(card.getRight()>=left && card.getLeft()<=right) {
                    String tag=String.valueOf(card.getTag());
                    bindArt(card.artwork,tag.substring("classic:poster:card:".length()),true);
                }
            }
        }

        private void highlight(JSONObject game) {
            String next=game.optString("image");
            selected=next;
            if(favoriteButton!=null)favoriteButton.setText(isFavorite(game)?"★ 已收藏":"☆ 收藏");
            if(next.equals(immersive.artwork.getTag()))return;
            hero.setText(game.optString("title"));
            facts.setText(GameCenterUi.facts(game.optString("platform"),tags.get(next)));
            String summary=game.optString("description","").trim();
            if("null".equalsIgnoreCase(summary))summary="";
            description.setText(summary);
            description.setVisibility(summary.isEmpty()?View.INVISIBLE:View.VISIBLE);
            String selectedTag="classic:poster:card:"+next;
            for(AmbientComponents.Item card:cards)card.setSelected(selectedTag.equals(card.getTag()));
            immersive.select(next);
            bindArt(immersive.artwork,next,true);
            ambient.motion.updateHeroText(hero,facts);
        }

        private boolean isFavorite(JSONObject game) { return prefs.getBoolean("fav:"+game.optString("image"),false); }

        private void launchSelected(String sourceTag) {
            JSONObject game=entry(catalog.get(system),selected);
            if(game==null)return;
            if (shelfView != null) shelfOffset = shelfView.getScrollX();
            platform=system;
            returnFocus = launchGame(game, Area.BANNER) ? sourceTag : "";
        }

        private void open(String name) {
            View focused=activity.getCurrentFocus();
            opener=focused==null?"":String.valueOf(focused.getTag());
            shelfOffset=shelfView==null?0:shelfView.getScrollX();
            gridSelection=gridAnchor="";
            section=name;
            collection();
            View target=results;
            if(!target.requestFocusFromTouch()) host.findViewWithTag("classic:poster:back").requestFocusFromTouch();
            ambient.motion.shift(screen,false,ambient.tokens.px(AmbientTokens.PAGE_SHIFT),0,AmbientTokens.Motion.PAGE.ms,null);
        }

        private void collection() {
            LinearLayout header=heading(section);
            List<View> tools=new ArrayList<>();
            add(header,tools,"返回","back",this::back);
            navigationRows.add(tools);
            if("我的收藏".equals(section)) {
                LinearLayout filters=new LinearLayout(activity);
                platforms(filters,true);
                screen.addView(filters);
            }
            results=new GridView(activity);
            results.setTag("classic:poster:results");
            gameUi.styleGrid(results);
            results.setOnItemClickListener((parent,tile,index,id)->{
                JSONObject game=(JSONObject)parent.getItemAtPosition(index);
                String newSystem=game.optString("platform");
                rememberGrid();
                platform=newSystem;
                if (launchGame(game, Area.GRID)) {
                    returnFocus = "classic:poster:results";
                    returningGridGame = game.optString("image");
                }
            });
            results.setOnItemLongClickListener((parent,tile,index,id)->{
                rememberGrid();
                persistFavoriteToggle((JSONObject)parent.getItemAtPosition(index));
                fillResults();
                return true;
            });
            screen.addView(results,new LinearLayout.LayoutParams(-1,0,1));
            navigationRows.add(Collections.singletonList(results));
            fillResults();
        }

        private void fillResults() {
            if(results==null)return;
            List<JSONObject> list=new ArrayList<>();
            for(String id:PLATFORMS) {
                if (!id.equals(system)) continue;
                for(JSONObject game:catalog.get(id)) {
                    String key=game.optString("image");
                    if("我的收藏".equals(section) && !isFavorite(game))continue;
                    if("最近玩过".equals(section) && !prefs.contains("played:"+key)
                            && (key.startsWith("local:") || !key.equals(prefs.getString("cover:"+id,""))))continue;
                    list.add(game);
                }
            }
            if("最近玩过".equals(section))list.sort((a,b)->Long.compare(
                    prefs.getLong("played:"+b.optString("image"),0),prefs.getLong("played:"+a.optString("image"),0)));
            View empty=screen.findViewWithTag("classic:poster:empty");
            if(empty!=null)screen.removeView(empty);
            if(list.isEmpty()) {
                String message="我的收藏".equals(section)?"还没有收藏游戏":"最近玩过".equals(section)?"还没有游玩记录":"还没有游戏";
                TextView status=gameUi.empty(message);
                status.setTag("classic:poster:empty");
                screen.addView(status,screen.indexOfChild(results));
            }
            results.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
            resultEntries=list;
            results.setAdapter(new Cards(list));
            int index=ReturnPoint.find(list,gridAnchor);
            if(index>=0 && results.isInTouchMode())results.setSelectionFromTop(index,gridOffset);
            int selectedIndex=ReturnPoint.find(list,gridSelection);
            if(!list.isEmpty() && !results.isInTouchMode())results.setSelection(
                    selectedIndex>=0?selectedIndex:Math.max(0,index));
        }

        private GameCenterUi.Entry card(JSONObject game, Runnable open, Runnable favorite) {
            String key = game.optString("image");
            return new GameCenterUi.Entry(game.optString("title"),
                    GameCenterUi.facts(game.optString("platform"), isFavorite(game) ? "已收藏" : tags.get(key)),
                    key.startsWith("local:") ? null : target -> bindArt(target, key, true), open, favorite);
        }

        private void search() {
            GameCenterUi ui = gameUi;
            ui.new Search(searchSession.query, "游戏名称或首字母", query -> searchSession.query = query, term -> {
                List<GameCenterUi.Entry> found = new ArrayList<>();
                for (String id : PLATFORMS) {
                    for (JSONObject game : catalog.get(id)) {
                        if (ClassicSearch.matches(activity, searchSession, game))
                            found.add(card(game, () -> selectSearchResult(game), () -> persistFavoriteToggle(game)));
                    }
                }
                return found;
            }).open();
        }

        private void selectSearchResult(JSONObject game) {
            system=game.optString("platform");
            prefs.edit().putString("deck.system",system).apply();
            selected=game.optString("image");
            shelfOffset=0;
            closeToShelf();
        }

        private void rememberGrid() {
            if(results==null || resultEntries.isEmpty())return;
            Object item=results.getSelectedItem();
            gridSelection=item instanceof JSONObject?((JSONObject)item).optString("image"):"";
            int first=results.getFirstVisiblePosition();
            View child=results.getChildAt(0);
            if(child!=null && first>=0 && first<resultEntries.size()){
                gridAnchor=resultEntries.get(first).optString("image");
                gridOffset=child.getTop();
            }
        }

        private void closeToShelf() {
            section="";
            browse();
            View card=host.findViewWithTag("classic:poster:card:"+selected);
            if (card != null) {
                card.requestFocusFromTouch();
                card.post(() -> {
                    if (shelfView != null && card.isAttachedToWindow()) {
                        shelfView.smoothScrollTo(card.getLeft() - shelfView.getPaddingLeft(), 0);
                    }
                });
            }
        }

        boolean back() {
            if(host==null || section.isEmpty())return false;
            String tag=opener;
            section="";
            browse();
            View target=host.findViewWithTag(tag);
            if(target!=null)target.requestFocusFromTouch();
            return true;
        }

        boolean restore() {
            if(host==null || returnFocus.isEmpty())return false;
            View view=host.findViewWithTag(returnFocus);
            returnFocus="";
            int gridIndex = ReturnPoint.find(resultEntries, returningGridGame);
            returningGridGame = "";
            if (view == null || !view.requestFocusFromTouch()) return false;
            if (view == results && gridIndex >= 0) results.setSelection(gridIndex);
            return true;
        }

        private JSONObject entry(List<JSONObject> entries,String id) {
            int index=ReturnPoint.find(entries,id);
            return index<0?null:entries.get(index);
        }
    }

    private final class Cards extends BaseAdapter {
        final List<JSONObject> entries;
        Cards(){this(games);}
        Cards(List<JSONObject> entries){this.entries=entries;}
        public int getCount(){return entries.size();}
        public JSONObject getItem(int i){return entries.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View recycled,ViewGroup parent){
            if (poster != null && parent == poster.results)
                return poster.gameUi.card(poster.card(getItem(i), null, null), recycled);
            LinearLayout tile=(LinearLayout)recycled;
            if(tile==null){
                tile=new LinearLayout(activity);tile.setOrientation(1);tile.setPadding(dp(3),dp(3),dp(3),dp(3));
                ImageView cover=new ImageView(activity);prepareCover(cover);

                tile.addView(cover,-1,dp(69));
                TextView name=new TextView(activity);name.setTextColor(poster==null?-1:poster.ambient.palette.textPrimary);name.setTextSize(14);name.setMaxLines(2);if(picks!=null){name.setGravity(Gravity.CENTER);name.setSingleLine();name.setTypeface(Typeface.DEFAULT_BOLD);name.setTextSize(parent==picks?15:12);cover.setClipToOutline(true);}
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);tile.addView(name,-1,dp(picks==null?38:20));
                TextView detail=new TextView(activity);detail.setTextColor(0xffb6c7cd);detail.setTextSize(11);tile.addView(detail,-1,dp(20));
            }
            if (picks != null && parent instanceof GridView) {
                GridView list = (GridView) parent;
                int available = list.getHeight() - list.getPaddingTop() - list.getPaddingBottom();
                int visibleRows = allGamesPage() ? 3 : 2;
                int rowHeight = (available - (visibleRows-1)*list.getVerticalSpacing()) / visibleRows;
                int labelHeight = tile.getChildAt(1).getLayoutParams().height;
                // Taller HDMI windows can fit more rows without stretching the landscape art.
                if (MonitorLayout.enabled(activity) && list.getColumnWidth() > 0) {
                    int coverWidth = list.getColumnWidth() - tile.getPaddingLeft() - tile.getPaddingRight();
                    int preferredHeight = Math.round(coverWidth * 9f / 16f) + labelHeight
                            + tile.getPaddingTop() + tile.getPaddingBottom();
                    rowHeight = Math.min(rowHeight, preferredHeight);
                }
                tile.getChildAt(0).getLayoutParams().height = Math.max(1,
                        rowHeight - tile.getPaddingTop() - tile.getPaddingBottom() - labelHeight);
            }
            JSONObject game=getItem(i);String key=game.optString("image");bindArt((ImageView)tile.getChildAt(0),key);
            ((TextView)tile.getChildAt(1)).setText(game.optString("title"));
            TextView detail=(TextView)tile.getChildAt(2);detail.setVisibility(picks==null && FEATURED.equals(platform)?View.VISIBLE:View.GONE);
            if(FEATURED.equals(platform))detail.setText(GameCenterUi.facts(game.optString("platform"),tags.get(key)));
            GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(6));bg.setColor(0xff192239);
            boolean last=key.equals(prefs.getString("cover:"+platform,""));
            if(poster!=null){tile.getChildAt(0).getLayoutParams().height=poster.ambient.tokens.px(116);}
            if(picks!=null){tile.animate().cancel();tile.setScaleX(1);tile.setScaleY(1);tile.setTranslationZ(0);bg.setCornerRadius(dp(9));}
            tile.setActivated(last);tile.setContentDescription(game.optString("title")+(last?"，上次游玩":""));tile.setBackground(poster==null?bg:poster.ambient.surface(poster.ambient.palette.surface,0));
            return tile;
        }
    }
}
