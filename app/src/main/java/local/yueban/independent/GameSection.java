package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Native game shelf, sharing HomeActivity's remote navigation and display router. */
final class GameSection {
    static final String EDEN="dev.eden.eden_emulator";
    static boolean edenInstalled(android.content.Context context) {
        try {
            context.getPackageManager().getPackageInfo(EDEN, 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            return false;
        }
    }
    static final int PICK_FILE=7311, PICK_DIRECTORY=7312, PICK_RULES=7314, PICK_ARTWORK=7315;
    private RetroArtwork retroArt;
    private final Activity a;
    final GameLibrary library;
    private final List<List<View>> rows;
    private final BiConsumer<View,String> style;
    private final Runnable redraw;
    private final Runnable applications;
    private final ExecutorService scanWorker=Executors.newSingleThreadExecutor();
    private final ExecutorService catalogWorker=Executors.newSingleThreadExecutor();
    private final GameImageLoader imageLoader;
    private ImageView background;
    private TextView title,english,meta,play;
    private GameLibrary.Game selected;
    private final PosterGameCatalog.State posterPage=new PosterGameCatalog.State();
    PosterGameCatalog.State posterState=posterPage;
    private AmbientStyle embedded;
    private Runnable configureClassic;
    private AmbientStyle gameStyle(){return embedded!=null?embedded:AmbientStyle.from(a);}
    void renderClassic(LinearLayout body,AmbientStyle theme,PosterGameCatalog.State state,Runnable configure){
        beginClassic(theme,state,configure);
        render(body,null);
    }
    void beginClassic(AmbientStyle theme,PosterGameCatalog.State state,Runnable configure){
        embedded=theme;
        configureClassic=configure;
        posterState=state;
        if(state.filter==null)state.filter="all";
        gridMode=state.grid;
    }
    private String posterTab;
    GameControls controls(){return new GameControls(a);}
    boolean gridMode;
    void toggleGrid(){
        gridMode=!gridMode;
        posterState.grid=gridMode;
        posterTab="game:view";
        redraw.run();
    }
    void posterFilter(String filter){
        posterState.filter=filter;
        posterState.card=null;
        posterTab="game:category:"+filter;
        redraw.run();
    }
    View posterAnchor(View root){
        if(posterState.card!=null){
            View card=root.findViewWithTag(posterState.card);
            if(card!=null)return card;
        }
        return root.findViewWithTag("game:category:"+(posterState.filter==null?library.filter():posterState.filter));
    }
    boolean posterMove(View current,int key){
        if(current==null)return false;
        String tag=String.valueOf(current.getTag());
        View shelf=current.getRootView().findViewWithTag("game:shelf");
        if(shelf instanceof MinimalGames)return ((MinimalGames)shelf).navigate(current,key);
        if(shelf instanceof PosterGameGrid)
            return ((PosterGameGrid)shelf).navigate(current,key);
        if(shelf instanceof PosterGameList.Port){
            return ((PosterGameList.Port)shelf).navigate(current,key,this,cards);
        }
        if(key==android.view.KeyEvent.KEYCODE_DPAD_DOWN && (tag.equals("game:play")||tag.equals("game:favorite")))
            return focusSelectedCard();
        if(key==android.view.KeyEvent.KEYCODE_DPAD_UP && tag.startsWith("game:card:")){
            View play=current.getRootView().findViewWithTag("game:play");
            if(play!=null)return play.requestFocus();
        }
        return false;
    }
    boolean posterApp;
    void clearPosterHero(ImageView view){imageLoader.clearHero(view);}
    void reloadPoster(){posterTab="game:category:favorites";redraw.run();}
    private volatile boolean closed;
    private boolean scanning;
    private HorizontalScrollView shelf;
    private String shelfFilter;
    private boolean restoringShelf;
    private PendingLaunch pending;
    private GameLaunchButton launchButton;
    private boolean checkingExit;
    void bindLaunchButton(GameLaunchButton next){
        if(launchButton!=null)launchButton.reset();
        launchButton=next;
    }
    private GameLaunchButton buttonFor(GameLibrary.Game game){
        return launchButton!=null && launchButton.id.equals(game.id)?launchButton:null;
    }
    private int launchGeneration;
    private long captureStarted;
    private static final long SWITCH_CHECK_MS=3000, QUICK_RETURN_MS=6000;

    private static String gameName(GameLibrary.Game game){
        String name=game.title.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();
        if(name.isEmpty())name=game.platform+" 游戏";
        if(name.codePointCount(0,name.length())>26)name=name.substring(0,name.offsetByCodePoints(0,26))+"…";
        return "《"+name+"》";
    }

    private static final class PendingLaunch {
        final String id,title,platform,emulator;
        final boolean retro,libraryOnly;
        final long started=android.os.SystemClock.elapsedRealtime();
        PendingLaunch(GameLibrary.Game game,String emulator,boolean libraryOnly){
            id=game.id;title=gameName(game);platform=game.platform;this.emulator=emulator;
            retro=RetroGames.owned(id);this.libraryOnly=libraryOnly;
        }
        String waiting(){
            return libraryOnly?"正在打开 "+emulator+" 游戏库，请在库中选择"+title:"正在打开"+title+" · "+emulator;
        }
        String returned(){
            if(libraryOnly)return emulator+" 仅打开了游戏库，请在库中选择"+title;
            String hint=retro?"请检查 "+RetroGames.core(platform)+" 核心和文件权限，或切换版本重试"
                    :"请在 "+emulator+" 中单独打开游戏，检查文件和配置后重试";
            return title+"已快速返回悦伴。若未进入游戏，"+hint;
        }
    }

    // Streams may have a zero stat size even when the document length is unknown.
    private boolean confirmedEmpty(Uri file){
        try(Cursor c=a.getContentResolver().query(file,new String[]{OpenableColumns.SIZE},null,null,null)){
            return c!=null && c.moveToFirst() && c.getType(0)==Cursor.FIELD_TYPE_INTEGER && c.getLong(0)==0;
        }catch(RuntimeException unknown){return false;}
    }
    private final Runnable checkLaunch=this::checkPendingLaunch;
    private void submitted(GameLibrary.Game game,String emulator,boolean libraryOnly){
        pending=new PendingLaunch(game,emulator,libraryOnly);
        if(!libraryOnly && (pending.retro || "Eden".equals(emulator)))
            GameCoverCapture.begin(game,new DisplayRouter(a).current(),library.uri(game),captureStarted);
        if(pending.retro){
            RetroSession.begin(pending.started,new DisplayRouter(a).current());
            if(PhoneRemoteAccessibility.connected==null)
                Toast.makeText(a,"按主页键退出游戏。双按返回需开启“悦伴手机遥控”辅助服务",Toast.LENGTH_LONG).show();
        }
        toast(pending.waiting());
        a.getWindow().getDecorView().postDelayed(checkLaunch,SWITCH_CHECK_MS);
    }
    private void checkPendingLaunch(){
        if(pending==null || closed || !a.hasWindowFocus())return;
        PendingLaunch stalled=pending;
        forgetLaunch();
        toast(stalled.title+"未切换到 "+stalled.emulator+"，请重试或单独打开模拟器检查");
    }
    void cancelLaunchCheck(){
        checkingExit=false;
        if(launchButton!=null)launchButton.reset();
        a.getWindow().getDecorView().removeCallbacks(checkLaunch);
    }
    private void forgetLaunch(){
        cancelLaunchCheck();
        GameCoverCapture.stop();
        if(pending.retro)RetroSession.finish();
        pending=null;
        launchReturnFocus="";
        library.consumeReturn(System.currentTimeMillis());
    }
    // Only suppress a duplicate of the request that is still switching away.
    private boolean beginLaunch(GameLibrary.Game game){
        if(pending!=null){
            if(pending.id.equals(game.id) && android.os.SystemClock.elapsedRealtime()-pending.started<SWITCH_CHECK_MS){
                toast(pending.waiting()+"，请稍候");
                return false;
            }
            forgetLaunch();
        }
        GameCoverCapture.stop();
        captureStarted=android.os.SystemClock.uptimeMillis();
        launchGeneration++;
        return true;
    }
    boolean returnedFromGame(boolean showNotice,boolean home){
        if(pending==null)return false;
        GameCoverCapture.stop();
        PendingLaunch finished=pending;
        pending=null;
        cancelLaunchCheck();
        boolean quick=android.os.SystemClock.elapsedRealtime()-finished.started<QUICK_RETURN_MS
                && !(finished.retro && (home || RetroSession.exitRequested()));
        if(finished.retro)RetroSession.finish();
        if(quick && showNotice){
            int generation=launchGeneration;
            a.getWindow().getDecorView().post(()->{
                if(!closed && generation==launchGeneration && pending==null)toast(finished.returned());
            });
        }
        return true;
    }
    private final List<View> cards=new ArrayList<>();
    GameSection(Activity a,List<List<View>> rows,BiConsumer<View,String> style,Runnable redraw,Runnable applications){this.a=a;imageLoader=new GameImageLoader(a);this.rows=rows;this.style=style;this.redraw=redraw;this.applications=applications;library=new GameLibrary(a);selected=library.selected();}
    int dp(float v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
    TextView text(String s,int size){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);AmbientStyle ambient=gameStyle();v.setTextColor(ambient==null?0xFFF3F7FB:ambient.palette.textPrimary);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    TextView button(String s,String tag,Runnable run){TextView v=text(s,14);v.setGravity(Gravity.CENTER);v.setPadding(dp(14),dp(8),dp(14),dp(8));style.accept(v,tag);v.setOnClickListener(w->run.run());return v;}
    void image(ImageView target,String key,int max){imageLoader.load(target,key,max);}
    void render(LinearLayout body,ImageView wallpaper){background=wallpaper;cards.clear();
        AmbientStyle ambient=gameStyle();
        posterApp=false;
        if(ambient!=null && a instanceof HomeActivity){
            shelf=null;
            HomeActivity home=(HomeActivity)a;
            PosterGameCatalog catalog=home.posterGames(library,posterState);
            posterState.card=null;
            if(catalog.initial!=null)selected=catalog.initial;
            if(home.localMinimalShown()){
                body.addView(new MinimalGames(home,this,catalog,style,rows),new LinearLayout.LayoutParams(-1,0,1));
                return;
            }
            TextView caption=ambient.components.channelTitle("游戏");
            caption.setVisibility(View.GONE);
            body.addView(caption);
            new PosterGameList(home,this,ambient,catalog,style,rows)
                    .render(body,new AmbientImmersive(a,ambient,false),selected);
            return;
        }
        List<GameLibrary.Game> visible=library.visible();selected=library.selected();if(!visible.isEmpty()&&!visible.stream().anyMatch(g->g.id.equals(selected.id)))selected=visible.get(0);
        if(ConsoleGameCenter.landscape(a)){
            shelf=null;
            new ConsoleGameCenter(this,a,rows,style).render(body,visible,selected,wallpaper);
            return;
        }
        if(library.all().isEmpty()){
            body.addView(text("暂无游戏", 21));
            TextView add = button(configurationLabel(), "game:options", this::addConfiguration);
            body.addView(add, new LinearLayout.LayoutParams(-2, -2));
            rows.add(Collections.singletonList(add));
            return;
        }
        if(AppleTvStyle.enabled(a)){consoleHome(body,visible);return;}
        if(ScreenRoute.cover(a)){renderCover(body,visible);return;}
        LinearLayout content=new LinearLayout(a);content.setTag("game:fixed-content");content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(8),0,dp(8),0);ScrollView adaptiveScroll=new ScrollView(a);adaptiveScroll.setTag("game:viewport");adaptiveScroll.setFillViewport(true);adaptiveScroll.setVerticalScrollBarEnabled(false);adaptiveScroll.setClipToPadding(false);adaptiveScroll.addView(content,new ScrollView.LayoutParams(-1,-2));body.addView(adaptiveScroll,new LinearLayout.LayoutParams(-1,0,1));
        ResponsiveLayout geometry=ResponsiveLayout.from(a);boolean compact=geometry.compact();boolean tiny=geometry.tiny();boolean narrow=geometry.narrow();
        LinearLayout hero=new LinearLayout(a);hero.setOrientation(LinearLayout.VERTICAL);hero.setGravity(Gravity.CENTER_VERTICAL);if(AppleTvStyle.enabled(a))hero.setBackground(AppleTvStyle.glass(a));hero.setPadding(dp(14),dp(4),dp(14),dp(4));hero.setTag("game:hero");if(AppleTvStyle.enabled(a)) background=TopShelf.mount(content,hero,compact?190:310,true); else content.addView(hero,new LinearLayout.LayoutParams(-1,dp(tiny?88:compact?124:230)));
        TextView eyebrow=text(AppleTvStyle.enabled(a)?"游戏":"FLIPBOX / PLAY COLLECTION",AppleTvStyle.enabled(a)?18:11);eyebrow.setTextColor(0xFFB8F9DC);eyebrow.setLetterSpacing(.15f);hero.addView(eyebrow);if(tiny)eyebrow.setVisibility(View.GONE);
        title=text("",compact?30:narrow?34:46);title.setTypeface(Typeface.DEFAULT_BOLD);title.setMaxLines(2);title.setAutoSizeTextTypeUniformWithConfiguration(18,compact?30:narrow?34:46,1,android.util.TypedValue.COMPLEX_UNIT_SP);title.setEllipsize(android.text.TextUtils.TruncateAt.END);hero.addView(title,new LinearLayout.LayoutParams(-1,dp(tiny?40:compact?34:88)));
        english=text("",11);english.setLetterSpacing(.16f);english.setSingleLine(true);english.setEllipsize(android.text.TextUtils.TruncateAt.END);hero.addView(english,new LinearLayout.LayoutParams(-1,dp(18)));meta=text("",12);meta.setTextColor(0xFFB7C8DA);meta.setPadding(0,dp(6),0,dp(8));meta.setSingleLine(true);meta.setEllipsize(android.text.TextUtils.TruncateAt.END);hero.addView(meta,new LinearLayout.LayoutParams(-1,dp(30)));if(compact)english.setVisibility(View.GONE);if(tiny)meta.setVisibility(View.GONE);
        LinearLayout actions=new LinearLayout(a);hero.addView(actions);play=button("", "game:play",()->launchSelectedFrom(play));TextView file=button(configurationLabel(),"game:file",this::addConfiguration);for(TextView b:Arrays.asList(play,file)){b.setSingleLine(true);b.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(compact?36:44),1);lp.rightMargin=dp(6);actions.addView(b,lp);}if(!visible.isEmpty())rows.add(Arrays.asList(play,file));
        HorizontalScrollView tabs=new HorizontalScrollView(a);tabs.setHorizontalScrollBarEnabled(false);LinearLayout bar=new LinearLayout(a);bar.setPadding(dp(6),dp(4),dp(6),dp(4));List<View> filters=new ArrayList<>();String[] ids={"all","Switch","PSP","PS1"},labels={"所有游戏","Nintendo Switch","PSP","PS1"};for(int j=0;j<ids.length;j++){final String id=ids[j];TextView tab=button(labels[j],"game:filter:"+id,()->{library.filter(id);redraw.run();});tab.setSelected(id.equals(library.filter()));if(tab.isSelected())tab.setTextColor(0xFFB8F9DC);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(compact?34:42));lp.rightMargin=dp(10);bar.addView(tab,lp);filters.add(tab);}tabs.addView(bar);content.addView(tabs);rows.add(filters);
        LinearLayout collection=new LinearLayout(a);collection.setTag("game:collection");collection.setOrientation(LinearLayout.VERTICAL);collection.setPadding(dp(8),dp(8),dp(8),dp(6));
        GradientDrawable collectionBackground=new GradientDrawable();collectionBackground.setColor(0x99080E18);collectionBackground.setCornerRadius(dp(18));collectionBackground.setStroke(dp(1),0x224D6479);collection.setBackground(AppleTvStyle.enabled(a)?null:collectionBackground);
        LinearLayout.LayoutParams collectionLp=new LinearLayout.LayoutParams(-1,-2);collectionLp.topMargin=dp(8);content.addView(collection,collectionLp);
        TextView count=text("游戏库  /  "+visible.size()+" 款",13);count.setPadding(dp(8),dp(3),0,dp(3));collection.addView(count);
        if(visible.isEmpty()){TextView empty=text("这个分类还没有游戏",15);empty.setPadding(dp(12),0,dp(12),0);collection.addView(empty,new LinearLayout.LayoutParams(-1,dp(32)));play.setEnabled(false);rows.add(Arrays.asList(file));}
        int cardWidth=geometry.posterWidth();
        shelfFilter=library.filter();final String renderedFilter=shelfFilter;restoringShelf=true;
        shelf=new HorizontalScrollView(a);final HorizontalScrollView renderedShelf=shelf;shelf.setTag("game:shelf");shelf.setHorizontalScrollBarEnabled(false);shelf.setClipToPadding(true);shelf.setPadding(dp(4),dp(8),dp(4),dp(8));
        LinearLayout line=new LinearLayout(a);line.setClipChildren(false);line.setGravity(Gravity.TOP);shelf.addView(line,new android.widget.FrameLayout.LayoutParams(-2,-1));collection.addView(shelf,new LinearLayout.LayoutParams(-1,dp(geometry.shelfHeight(false))));List<View> row=new ArrayList<>();
        for(int idx=0;idx<visible.size();idx++){GameLibrary.Game g=visible.get(idx);LinearLayout tile=new LinearLayout(a);tile.setOrientation(LinearLayout.VERTICAL);tile.setPadding(dp(5),dp(5),dp(5),dp(6));style.accept(tile,"game:card:"+g.id);View.OnFocusChangeListener previous=tile.getOnFocusChangeListener();tile.setOnFocusChangeListener((v,has)->{if(previous!=null)previous.onFocusChange(v,has);if(has)select(g);});tile.setOnClickListener(v->{select(g);launchFrom(v,g);});tile.setOnLongClickListener(v->{select(g);openMetadata(g);return true;});
            FrameLayout art=new FrameLayout(a);if(AppleTvStyle.enabled(a)){art.setBackground(AppleTvStyle.glass(a));art.setClipToOutline(true);}if(g.art){ImageView cover=new ImageView(a);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);art.addView(cover,new FrameLayout.LayoutParams(-1,-1));image(cover,g.artKey+"-cover",400);}else{TextView fallback=text(g.title,22);fallback.setGravity(Gravity.CENTER);fallback.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,g.id.equals("2048")?new int[]{0xFF9A704C,0xFF353448}:new int[]{0xFF447760,0xFF153643}));art.addView(fallback,new FrameLayout.LayoutParams(-1,-1));}String coverLabel=g.title.replace("：","\n");if(g.id.equals("odyssey"))coverLabel="超级马力欧\n奥德赛";if(g.id.equals("guns-gore"))coverLabel="枪、血与\n意大利黑手党";TextView coverTitle=text(coverLabel,g.id.equals("guns-gore")?12:14);coverTitle.setTypeface(Typeface.DEFAULT_BOLD);coverTitle.setMaxLines(3);coverTitle.setAutoSizeTextTypeUniformWithConfiguration(9,g.id.equals("guns-gore")?12:14,1,android.util.TypedValue.COMPLEX_UNIT_SP);coverTitle.setGravity(Gravity.BOTTOM);coverTitle.setPadding(dp(8),dp(18),dp(8),dp(9));coverTitle.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00081018,0xEE081018}));art.addView(coverTitle,new FrameLayout.LayoutParams(-1,dp(78),Gravity.BOTTOM));TextView badge=text(g.platform+(library.favorite(g)?"  ★":""),9);badge.setPadding(dp(6),dp(3),dp(6),dp(3));badge.setBackgroundColor(0xCC0B1522);FrameLayout.LayoutParams badgeLp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);badgeLp.setMargins(dp(6),dp(6),0,0);art.addView(badge,badgeLp);tile.addView(art,new LinearLayout.LayoutParams(-1,0,1));TextView name=text(g.title,12);name.setMinLines(2);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setPadding(dp(3),dp(6),0,0);tile.addView(name);TextView sub=text(library.uri(g).isEmpty()?"待关联游戏文件":g.platform,10);sub.setTextColor(0xFFA6B6C9);sub.setPadding(dp(3),0,0,0);tile.addView(sub);if(compact){name.setVisibility(View.GONE);sub.setVisibility(View.GONE);}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(cardWidth),-1);lp.setMargins(dp(6),dp(6),dp(6),dp(8));line.addView(tile,lp);row.add(tile);cards.add(tile);}if(!row.isEmpty())rows.add(row);
        shelf.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            // Keep a 2:3 cover plus a fixed caption area; never vertically center a small card in a large half-screen.
            int caption=dp(compact?11:65),available=Math.max(dp(40),b-t-dp(30));
            int tileWidth=Math.max(dp(40),Math.min(dp(cardWidth),(int)((available-caption)/1.5f)+dp(10)));
            int height=Math.min(available,Math.round((tileWidth-dp(10))*1.5f)+caption);
            for(View card:row){LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)card.getLayoutParams();if(lp.height!=height||lp.width!=tileWidth){lp.height=height;lp.width=tileWidth;card.setLayoutParams(lp);}}
        });
        shelf.setOnScrollChangeListener((v,x,y,oldX,oldY)->{if(!restoringShelf&&shelf==renderedShelf)library.scroll(renderedFilter,x);});
        final int savedScroll=library.scroll(renderedFilter);shelf.post(()->{if(shelf!=renderedShelf)return;renderedShelf.scrollTo(savedScroll,0);restoringShelf=false;});
        TextView hint=text("方向键选择 · 确认打开 · 游戏目录可重新扫描",11);hint.setTextColor(0xFF91A5BA);hint.setPadding(dp(8),dp(4),0,dp(4));hint.setSingleLine(true);hint.setEllipsize(android.text.TextUtils.TruncateAt.END);collection.addView(hint);TextView details=button("查看简介 / 修改封面与资料","game:details",()->openMetadata(selected));collection.addView(details,new LinearLayout.LayoutParams(-1,dp(44)));rows.add(Arrays.asList(details));select(selected);
    }
    private void consoleHome(LinearLayout body,List<GameLibrary.Game> games){
        shelf=null;
        HorizontalScrollView strip=new HorizontalScrollView(a);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout line=new LinearLayout(a);
        line.setGravity(Gravity.CENTER_VERTICAL);
        strip.addView(line);
        int widthDp = ResponsiveLayout.from(a).width;
        int size = AppleTvStyle.portrait(a) ? Math.min(80, Math.max(52, widthDp/5-10)) : Math.min(82,Math.max(48,widthDp/10));
        body.addView(strip,new LinearLayout.LayoutParams(-1,dp(size+22)));
        for(GameLibrary.Game game:games){
            FrameLayout tile=new FrameLayout(a);
            style.accept(tile,"game:card:"+game.id);
            tile.setClipToOutline(true);
            tile.setContentDescription(game.title);
            TextView fallback=text(game.title,11);
            fallback.setGravity(Gravity.CENTER);
            tile.addView(fallback);
            if(game.art){
                ImageView cover=new ImageView(a);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                tile.addView(cover,new FrameLayout.LayoutParams(-1,-1));
                image(cover,game.artKey+"-cover",256);
            }
            View.OnFocusChangeListener base=tile.getOnFocusChangeListener();
            tile.setOnFocusChangeListener((v,on)->{
                if(base!=null)base.onFocusChange(v,on);
                if(on)select(game);
                GradientDrawable ring=new GradientDrawable();
                ring.setColor(0);ring.setCornerRadius(dp(10));ring.setStroke(dp(2),0xFFFFFFFF);
                v.setForeground(on?ring:null);
                v.setScaleX(on?1.1f:1);v.setScaleY(on?1.1f:1);
            });
            tile.setOnClickListener(v->{select(game);launchFrom(v,game);});
            tile.setOnLongClickListener(v->{openMetadata(game);return true;});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(size),dp(size));
            lp.setMargins(dp(5),dp(7),dp(5),dp(7));line.addView(tile,lp);cards.add(tile);
        }
        if(!cards.isEmpty())rows.add(new ArrayList<>(cards));
        body.addView(new View(a),new LinearLayout.LayoutParams(-1,0,1));
        title=text("",ResponsiveLayout.from(a).width<500?30:42);
        title.setTypeface(Typeface.DEFAULT_BOLD);title.setMaxLines(2);body.addView(title);
        english=text("",15);english.setSingleLine(true);body.addView(english);
        meta=text("",14);body.addView(meta);
        LinearLayout actions=new LinearLayout(a);body.addView(actions);

        play=button("开始游戏","game:play",()->launchSelectedFrom(play));
        TextView more=button(games.isEmpty()?"添加配置":"•••","game:options",games.isEmpty()?this::addConfiguration:this::consoleOptions);
        more.setContentDescription("更多游戏选项");
        actions.addView(play);actions.addView(more);
        if(games.isEmpty()){
            title.setText("这个分类暂无游戏");play.setEnabled(false);
            rows.add(Arrays.asList(more));
        } else {rows.add(Arrays.asList(play,more));select(selected);}
    }

    void readCatalog(Runnable task){catalogWorker.execute(task);}
    void cancelGridImages(){imageLoader.detachViews();}
    void gridCover(ImageView view,GameLibrary.Game game){
        if(game.art){
            imageLoader.load(view,game.artKey+"-cover",320);
        }else if(RetroGames.owned(game.id)){
            if(retroArt==null){
                Uri folder=RetroArtwork.stored(a);
                if(folder!=null)retroArt=new RetroArtwork(a,folder);
            }
            RetroArtwork art=retroArt;
            if(art!=null){
                Uri file=Uri.parse(library.uri(game));
                GameImageLoader.RetroRequest request=imageLoader.retroRequest();
                imageLoader.grid(view,()->art.thumbnail(game.platform,file,game.title,request));
            }
        }
    }
    void hero(ImageView view,GameLibrary.Game game){
        AmbientStyle ambient=gameStyle();
        if(!game.art && RetroGames.owned(game.id)){
            if(retroArt==null){
                Uri folder=RetroArtwork.stored(a);
                if(folder!=null)retroArt=new RetroArtwork(a,folder);
            }
            if(retroArt!=null){
                RetroArtwork current=retroArt;
                Uri file=Uri.parse(library.uri(game));
                GameImageLoader.RetroRequest request=imageLoader.retroRequest();
                imageLoader.retroHero(view,game,()->current.preview(game.platform,file,game.title,request));
                return;
            }
        }
        if(ambient==null)imageLoader.hero(view,game);
        else imageLoader.hero(view, game, 0,
                new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
    }
    void consoleSelect(GameLibrary.Game game){posterApp=false;selected=game;library.select(game);}
    void showConsoleOptions(){consoleOptions();}
    void favoritesDialog(List<GameLibrary.Game> games) {
        collection("我的收藏", games, "还没有收藏游戏", a.getWindow().getDecorView().findViewWithTag("game:fav:all"));
    }

    void registerCard(View card){cards.add(card);}
    void clearPosterCards(){cards.clear();}

    private void consoleOptions() {
        GameCenterUi ui = new GameCenterUi(a);
        View source = a.getWindow().getDecorView().findViewWithTag("game:options");
        GameCenterUi.Panel panel = ui.new Panel("游戏选项", false);
        LinearLayout list = panel.scrollBody();
        list.addView(ui.heading("浏览游戏", 14));
        View first = option(ui, panel, list, "全部游戏",
                () -> {
                    if (posterState.filter!=null || !"all".equals(library.filter())) { posterState.filter=null;library.filter("all"); redraw.run(); }
                    collection("全部游戏", library.all(), "还没有游戏", source);
                });
        option(ui, panel, list, "平台分类", () -> platforms(source));
        option(ui, panel, list, "搜索游戏", () -> search(source));
        option(ui, panel, list, "最近玩过", () -> {
            List<GameLibrary.Game> played = new ArrayList<>(library.all());
            played.removeIf(game -> library.played(game) == 0);
            played.sort(Comparator.comparingLong(library::played).reversed());
            collection("最近玩过", played, "还没有游玩记录", source);
        });
        option(ui, panel, list, "我的收藏", () -> collection("我的收藏",
                library.all().stream().filter(library::favorite).collect(java.util.stream.Collectors.toList()),
                "还没有收藏游戏", source));
        if (!posterApp && library.lookup(selected.id) != null) {
            ui.addRow(list, ui.heading("当前游戏操作", 14));
            option(ui, panel, list, "编辑游戏名称、封面及简介", () -> openMetadata(selected));
            option(ui, panel, list, "更换当前游戏文件", this::pick);
        }
        panel.open(first);
    }

    private View option(GameCenterUi ui, GameCenterUi.Panel panel, LinearLayout list, String label, Runnable run) {
        View row = ui.action(label, () -> {
            panel.dismiss();
            run.run();
        });
        ui.addRow(list, row);
        return row;
    }

    private void platforms(View source){platforms(source,false);}
    private void platforms(View source,boolean tv) {
        Map<String, List<GameLibrary.Game>> groups = new TreeMap<>();
        for (GameLibrary.Game game : tv?posterFiles():library.all())
            groups.computeIfAbsent(game.platform, name -> new ArrayList<>()).add(game);
        String[] titles = groups.keySet().toArray(new String[0]);
        locationDialog("平台分类", titles, (dialog, which) -> {
            if(!tv){
                posterState.filter=null;
                library.filter(titles[which]);
                redraw.run();
            }
            collection(titles[which], groups.get(titles[which]), "此平台暂无游戏", source,tv);
        });
    }

    private GameCenterUi.Entry item(GameLibrary.Game game, View source) {
        return new GameCenterUi.Entry(game.title, GameCenterUi.facts(game.platform,
                library.favorite(game) ? "已收藏" : ""), game.art ? target -> image(target, game.artKey + "-cover", 400) : null,
                () -> launchFrom(source, game), () -> {
                    library.toggle(game);
                    redraw.run();
                });
    }

    private void collection(String title, List<GameLibrary.Game> games, String empty, View source) {
        collection(title,games,empty,source,false);
    }

    private void collection(String title, List<GameLibrary.Game> games, String empty, View source,boolean tv) {
        GameCenterUi ui = new GameCenterUi(a);
        GameCenterUi.Collection collection = ui.new Collection(title);
        if(tv)collection.textResults();
        Runnable bind = () -> collection.display(games.stream()
                .filter(game -> !"我的收藏".equals(title) || library.favorite(game))
                .map(game -> item(game, source)).collect(java.util.stream.Collectors.toList()), empty);
        collection.favoriteChanged = bind;
        bind.run();
        collection.panel.open(collection.shown.isEmpty() ? collection.panel.back : collection.grid);
    }

    private void search(View source) {
        List<GameLibrary.Game> games = library.all();
        GameCenterUi ui = new GameCenterUi(a);
        ui.new Search("", "游戏名称", term -> {}, term -> games.stream()
                .filter(game -> GameCenterUi.matches(term, game.title, game.english))
                .map(game -> item(game, source)).collect(java.util.stream.Collectors.toList())).open();
    }

    /** A small-screen shelf: artwork remains visible and each grid row is a remote focus row. */
    void renderCover(LinearLayout body,List<GameLibrary.Game> visible){
        shelf=null;english=null;play=null;
        LinearLayout header=new LinearLayout(a);header.setOrientation(LinearLayout.VERTICAL);header.setPadding(dp(6),0,dp(6),dp(4));
        title=text(visible.isEmpty()?"我的游戏":selected.title,21);title.setTag("game:cover-title");title.setTypeface(Typeface.DEFAULT_BOLD);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(title,new LinearLayout.LayoutParams(-1,dp(28)));
        meta=text(visible.size()+" 款游戏 · 点按开始，长按查看资料",11);meta.setTextColor(0xFFB8C9DB);meta.setSingleLine(true);header.addView(meta,new LinearLayout.LayoutParams(-1,dp(20)));body.addView(header);
        LinearLayout actions=new LinearLayout(a);actions.setPadding(dp(2),0,dp(2),dp(4));
        TextView files=button(configurationLabel(),"game:file",this::addConfiguration);
        TextView details=button("游戏资料","game:details",()->openMetadata(selected));details.setEnabled(!visible.isEmpty());
        TextView apps=button("模拟器","game:apps",applications);
        for(TextView action:visible.isEmpty()?Collections.singletonList(files):Arrays.asList(files,details,apps)){action.setTextSize(12);action.setPadding(dp(4),dp(4),dp(4),dp(4));action.setSingleLine(true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(34),1);lp.setMargins(dp(3),0,dp(3),0);actions.addView(action,lp);}
        body.addView(actions);rows.add(visible.isEmpty()?Collections.singletonList(files):Arrays.asList(files,details,apps));
        ScrollView scroll=new ScrollView(a);scroll.setTag("game:cover-grid");scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout grid=new LinearLayout(a);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(dp(2),dp(4),dp(2),dp(12));scroll.addView(grid,new ScrollView.LayoutParams(-1,-2));body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(visible.isEmpty()){TextView empty=text("这个分类还没有游戏\n可在游戏目录中添加或重新扫描",15);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(12),dp(24),dp(12),dp(24));grid.addView(empty,new LinearLayout.LayoutParams(-1,-2));return;}
        for(int start=0;start<visible.size();start+=2){LinearLayout line=new LinearLayout(a);line.setClipChildren(false);List<View> row=new ArrayList<>();
            for(int col=0;col<2;col++){int index=start+col;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(184),1);lp.setMargins(dp(4),dp(4),dp(4),dp(6));
                if(index>=visible.size()){line.addView(new View(a),lp);continue;}
                GameLibrary.Game g=visible.get(index);FrameLayout tile=new FrameLayout(a);tile.setPadding(dp(3),dp(3),dp(3),dp(3));style.accept(tile,"game:card:"+g.id);tile.setContentDescription(g.title+"，点按开始游戏，长按查看资料");
                FrameLayout face=new FrameLayout(a);GradientDrawable base=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xFF375D6B,0xFF121E30});base.setCornerRadius(dp(12));face.setBackground(base);face.setClipToOutline(true);tile.addView(face,new FrameLayout.LayoutParams(-1,-1));
                if(g.art){ImageView art=new ImageView(a);art.setScaleType(ImageView.ScaleType.CENTER_CROP);face.addView(art,new FrameLayout.LayoutParams(-1,-1));image(art,g.artKey+"-cover",400);}
                else{TextView placeholder=text(g.platform,22);placeholder.setGravity(Gravity.CENTER);placeholder.setTextColor(0x66FFFFFF);face.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));}
                TextView caption=text(g.title,14);caption.setTypeface(Typeface.DEFAULT_BOLD);caption.setMaxLines(2);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.setGravity(Gravity.BOTTOM);caption.setPadding(dp(9),dp(18),dp(9),dp(10));caption.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00080E18,0xF2080E18}));face.addView(caption,new FrameLayout.LayoutParams(-1,dp(70),Gravity.BOTTOM));
                TextView badge=text(g.platform,10);badge.setPadding(dp(6),dp(3),dp(6),dp(3));GradientDrawable badgeBg=new GradientDrawable();badgeBg.setColor(0xC008101B);badgeBg.setCornerRadius(dp(6));badge.setBackground(badgeBg);FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);bp.setMargins(dp(7),dp(7),0,0);face.addView(badge,bp);
                View.OnFocusChangeListener previous=tile.getOnFocusChangeListener();tile.setOnFocusChangeListener((v,has)->{if(previous!=null)previous.onFocusChange(v,has);if(has)select(g);});
                tile.setOnClickListener(v->{select(g);launchFrom(v,g);});tile.setOnLongClickListener(v->{select(g);openMetadata(g);return true;});line.addView(tile,lp);row.add(tile);cards.add(tile);
            }grid.addView(line);rows.add(row);
        }
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int height=Math.max(dp(110),Math.min(dp(184),b-t-dp(22)));
            for(int i=0;i<grid.getChildCount();i++){LinearLayout line=(LinearLayout)grid.getChildAt(i);for(int j=0;j<line.getChildCount();j++){View card=line.getChildAt(j);LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)card.getLayoutParams();if(lp.height!=height){lp.height=height;card.setLayoutParams(lp);}}}
        });
        select(selected);
    }
    boolean moveCoverFocus(View current,int key){
        boolean vertical=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN;
        if(!vertical)return FocusNavigation.move(rows,current,key);
        for(int r=0;r<rows.size();r++){int col=rows.get(r).indexOf(current);if(col<0)continue;
            int step=key==KeyEvent.KEYCODE_DPAD_UP?-1:1;
            for(int next=r+step;next>=0&&next<rows.size();next+=step){List<View> candidates=rows.get(next);if(candidates.isEmpty())continue;int target=Math.min(col,candidates.size()-1);
                for(int delta=0;delta<candidates.size();delta++){View v=candidates.get((target+delta)%candidates.size());if(v.isShown()&&v.isEnabled()&&v.isFocusable()){v.requestFocus();v.requestRectangleOnScreen(new Rect(0,0,v.getWidth(),v.getHeight()),true);return true;}}
            }return true;
        }return false;
    }
    boolean focusSelectedCard(){
        if(gameStyle()!=null && posterState.card!=null)
            for(View card:cards)if(posterState.card.equals(card.getTag()))return card.requestFocus();
        String tag = "game:card:" + library.selected().id;
        for(View card:cards)if(tag.equals(card.getTag()))return card.requestFocus();
        return false;
    }
    void savePosition(){if(shelf!=null&&!restoringShelf)library.scroll(shelfFilter,shelf.getScrollX());}
    void select(GameLibrary.Game g){selected=g;library.select(g);title.setText(g.title);if(english!=null)english.setText(g.english);if(play!=null){meta.setText(GameCenterUi.facts(g.platform, g.genre));play.setText(library.uri(g).isEmpty()?"＋ 扫描游戏目录":"▶ 开始游戏");}for(View v:cards)v.setSelected(("game:card:"+g.id).equals(v.getTag()));if(g.art)image(background,g.artKey+"-hero",1600);else{background.setTag("");background.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{g.id.equals("2048")?0xFF805C40:0xFF365F50,0xFF080E18}));}}
    String configurationLabel() {
        return !library.all().isEmpty() || !GameLocations.all(a, library).isEmpty()
                || (NavigationPreferences.CLASSIC_GAMES_ENABLED && ClassicGamesSection.hasLegacyCatalog(a))
                ? "配置管理" : "添加配置";
    }

    void posterLaunch(View source,GameLibrary.Game game){
        if(!RetroGames.owned(game.id)&&library.uri(game).isEmpty()){consoleSelect(game);pick();return;}
        launchFrom(source,game);
    }

    void posterSearch(PosterGameCatalog catalog) { posterSearch(catalog,false); }
    void posterSearch(PosterGameCatalog catalog,boolean touchKeyboard) {
        GameCenterUi ui=new GameCenterUi(a);
        View root=a.getWindow().getDecorView();
        View searchButton=root.findViewWithTag("game:search");
        final View returnTo=searchButton!=null?searchButton:root.findViewWithTag("game:options");
        PosterSearchKeys.Names names=new PosterSearchKeys.Names(a);
        GameCenterUi.Search search=ui.new Search("", "游戏或模拟器名称", term->{}, term->{
            String normalized=GameMetadata.normalize(term);
            if(normalized.isEmpty())return new ArrayList<GameCenterUi.Entry>();
            List<GameCenterUi.Entry> matches=new ArrayList<>();
            for(GameLibrary.Game game:catalog.available){
                if(Thread.currentThread().isInterrupted())return List.of();
                if(!names.matches(normalized,game.title,game.english,game.platform))continue;
                matches.add(new GameCenterUi.Entry(game.title,GameCenterUi.facts(game.platform,
                        library.favorite(game)?"已收藏":""),null,()->posterLaunch(returnTo,game),
                        ()->{library.toggle(game);redraw.run();}));
            }
            for(AppCatalog.Entry app:catalog.allApps.values()){
                if(Thread.currentThread().isInterrupted())return List.of();
                String kind=SectionApps.isEmulator(PosterGameCatalog.pkg(app))?"模拟器":"本机游戏";
                if(!names.matches(normalized,app.title,kind))continue;
                matches.add(new GameCenterUi.Entry(app.title,GameCenterUi.facts(kind,
                        catalog.favorite(app)?"已收藏":""),null,()->((HomeActivity)a).openPosterGame(app),
                        ()->{catalog.toggle(app);redraw.run();}));
            }
            return matches;
        });
        search.textResults();
        AmbientStyle style=gameStyle();
        if(style!=null){
            if(!touchKeyboard)search.panel.keyboard=new PosterSearchKeys(ui,search,style);
            search.smooth(catalogWorker);
        }
        search.open();
    }

    void gameActions(GameLibrary.Game file){
        consoleSelect(file);
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel(file.title,false);
        LinearLayout content=panel.scrollBody();
        View first=null;
        Map<Uri,String> choices=switchChoices(file);
        if(choices.size()>1)
            first=option(ui,panel,content,"切换版本 · "+choices.size()+" 个文件",()->switchEditions(file,choices));
        if(!file.editions.isEmpty())
            first=option(ui,panel,content,"切换版本 · "+file.editions.size()+" 个文件",()->editions(file));
        View edit=option(ui,panel,content,"编辑游戏名称、封面及简介",()->openMetadata(file));
        if(first==null)first=edit;
        if(!RetroGames.owned(file.id))option(ui,panel,content,"更换当前游戏文件",()->{consoleSelect(file);pick();});
        option(ui,panel,content,library.favorite(file)?"取消收藏":"加入收藏",()->{
            library.toggle(file);
            redraw.run();
        });
        controlOption(ui,panel,content,GameControls.key(file,null));
        panel.open(first);
    }

    private void controlOption(GameCenterUi ui,GameCenterUi.Panel panel,LinearLayout list,String key){
        GameControls controls=controls();
        int current=GameControls.value(controls.snapshot(),key);
        option(ui,panel,list,"操作方式 · "+GameControls.LABELS[current],()->{
            GameCenterUi.Panel choices=ui.new Panel("标记已试过的操作方式",false);
            LinearLayout body=choices.scrollBody();
            View selected=null;
            for(int i=0;i<GameControls.LABELS.length;i++){
                int choice=i;
                View row=option(ui,choices,body,GameControls.LABELS[i]+(i==current?"   ✓":""),()->{
                    if(choice==current)return;
                    controls.mark(key,choice);
                    int mode=GameControls.mode(posterState.filter);
                    if(mode!=0 && !GameControls.matches(mode,choice))
                        posterTab="game:category:"+posterState.filter;
                    redraw.run();
                });
                if(i==current)selected=row;
            }
            choices.open(selected);
        });
    }

    void appActions(PosterGameCatalog catalog,AppCatalog.Entry app){
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel(app.title,false);
        LinearLayout content=panel.scrollBody();
        View item=option(ui,panel,content,catalog.favorite(app)?"取消收藏":"加入收藏",()->{
            catalog.toggle(app);
            redraw.run();
        });
        controlOption(ui,panel,content,GameControls.key(null,app));
        panel.open(item);
    }

    private static final String ADD_GAMES="添加游戏目录 · 自动识别平台";
    private static final String RESCAN_GAMES="选择目录重新扫描";

    void posterManagement(){addConfiguration(true);}
    void addConfiguration(){addConfiguration(false);}
    private void addConfiguration(boolean tv) {
        GameCenterUi ui = new GameCenterUi(a);
        GameCenterUi.Panel panel = ui.new Panel(tv?"游戏管理":NavigationPreferences.CLASSIC_GAMES_ENABLED?"游戏与经典游戏配置":"游戏配置", false);
        LinearLayout content = panel.scrollBody();
        View first=null;
        if(!tv)content.addView(ui.heading("游戏管理", 14));
        View add=option(ui, panel, content, ADD_GAMES, () -> openDirectoryPicker(null));
        if(first==null)first=add;
        if(tv && !posterFiles().isEmpty())
            option(ui,panel,content,"按平台浏览游戏文件",()->platforms(a.getWindow().getDecorView().findViewWithTag("game:configuration"),true));
        option(ui, panel, content, "管理已保存目录", this::manageDirectories);
        option(ui, panel, content, RESCAN_GAMES, this::chooseLocation);
        option(ui, panel, content, "已识别模拟器", applications);
        if(tv && configureClassic!=null)
            option(ui,panel,content,"在模拟器内配置",configureClassic);
        if(tv){
            option(ui,panel,content,"管理 Eden · Switch",this::edenManagement);
            option(ui,panel,content,"管理 RetroArch · FC / SFC / MD",this::retroManagement);
        }
        if(NavigationPreferences.CLASSIC_GAMES_ENABLED) option(ui,panel,content,"经典游戏伴侣",()->{
            Intent launch=a.getPackageManager().getLaunchIntentForPackage(ClassicGamesSection.PLAYER);
            if(launch!=null){try{a.startActivity(launch);return;}catch(RuntimeException ignored){}}
            toast("未检测到经典游戏伴侣");
        });
        option(ui,panel,content,"统一手柄 · Eden / RetroArch",()->openGameActivity(new Intent(a,UnifiedPadActivity.class)));
        option(ui, panel, content, "查看已保存游戏", () -> openRecords(false));
        option(ui, panel, content, "高级配置", this::advanced);

        if(tv){
            // The dialog may attach in touch mode even after a remote key.
            // Give the first action initial focus, then restore ordinary tap handling.
            add.setFocusedByDefault(true);
            add.setFocusableInTouchMode(true);
            panel.setOnShowListener(dialog->{
                if(!panel.isShowing())return;
                View target=panel.getCurrentFocus();
                if(target==null || target==add || !(target instanceof TextView))
                    add.requestFocusFromTouch();
                add.setFocusableInTouchMode(false);
            });
        }
        panel.open(first);
    }

    private final Map<Uri,PosterLibrary.SwitchFiles> switchFiles=new LinkedHashMap<>();
    private boolean checkedSwitch;
    private Set<Uri> switchTrees(){
        Set<Uri> locations=new LinkedHashSet<>(GameLocations.all(a,library));
        Set<Uri> allowed=new HashSet<>();
        for(UriPermission permission:a.getContentResolver().getPersistedUriPermissions())
            if(permission.isReadPermission())allowed.add(permission.getUri());
        locations.retainAll(allowed);
        return locations;
    }
    private Map<Uri,String> switchChoices(GameLibrary.Game game){
        Map<Uri,String> names=new LinkedHashMap<>();
        if(!"Switch".equals(game.platform))return names;
        return switchChoices(game,switchTrees());
    }
    private Map<Uri,String> switchChoices(GameLibrary.Game game,Set<Uri> trees){
        Map<Uri,String> names=new LinkedHashMap<>();
        Set<String> seen=new HashSet<>();
        for(Uri tree:trees){
            PosterLibrary.SwitchFiles files=switchFiles.get(tree);
            if(files==null)continue;
            Map<Uri,String> group=files.games.get(game.id);
            if(group==null)continue;
            for(Map.Entry<Uri,String> file:group.entrySet()){
                Uri uri=file.getKey();
                String key=uri.getAuthority()+"\n"+android.provider.DocumentsContract.getDocumentId(uri);
                if(seen.add(key))names.put(uri,file.getValue());
            }
        }
        return names;
    }
    private void switchEditions(GameLibrary.Game game,Map<Uri,String> choices){
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel("切换版本 · "+game.title,false);
        LinearLayout content=panel.scrollBody();
        View first=null;
        for(Uri uri:PosterLibrary.SwitchFiles.ordered(choices)){
            boolean current=uri.toString().equals(library.uri(game));
            String name=choices.get(uri);
            String type=name.toLowerCase(Locale.ROOT).endsWith(".xci")?"XCI":"NSP";
            View item=option(ui,panel,content,(current?"✓ ":"")+type+" · "+name,()->{
                if(!switchChoices(game).containsKey(uri)){toast("目录授权已失效，请重新选择");return;}
                try(android.os.ParcelFileDescriptor fd=a.getContentResolver().openFileDescriptor(uri,"r")){
                    if(fd==null)throw new FileNotFoundException();
                }catch(IOException|RuntimeException error){toast("文件无法读取，已保留原关联");return;}
                library.bind(game,uri);
                consoleSelect(game);
                redraw.run();
            });
            if(first==null||current)first=item;
        }
        panel.open(first);
    }

    // Recreate the edition menu for already imported libraries, including upgrades from 135/136.
    private void refreshSwitchFiles(List<GameLibrary.Game> games){
        if(closed||checkedSwitch||scanning)return;
        Map<String,GameLibrary.Game> saved=new LinkedHashMap<>();
        for(GameLibrary.Game game:games)if("Switch".equals(game.platform))saved.put(game.id,game);
        if(saved.isEmpty())return;
        checkedSwitch=true;
        Set<Uri> trees=switchTrees();
        if(trees.isEmpty())return;
        scanWorker.execute(()->{
            GameLibrary.ScanIndex index;
            try{index=library.scanIndex(GameMetadata.get(a));}catch(Exception unavailable){return;}
            Map<Uri,PosterLibrary.SwitchFiles> ready=new LinkedHashMap<>();
            for(Uri tree:trees){
                if(closed)return;
                PosterLibrary.SwitchFiles files=new PosterLibrary.SwitchFiles();
                try{
                    GameScanner.scan(a,tree,entry->{
                        if(entry.size==0||!GameLibrary.baseGame(entry.name))return;
                        Uri uri=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,entry.id);
                        GameLibrary.Game g=index.resolve(entry.name,uri,"Switch");
                        if(g!=null&&saved.containsKey(g.id))files.add(g,uri,entry.name);
                    });
                    ready.put(tree,files);
                }catch(Exception unavailable){ /* An incomplete traversal cannot replace the previous menu. */ }
            }
            a.runOnUiThread(()->{
                if(closed||a.isDestroyed()||a.isFinishing())return;
                Set<Uri> allowed=switchTrees();
                ready.keySet().retainAll(allowed);
                switchFiles.putAll(ready);
                boolean changed=false;
                for(GameLibrary.Game game:saved.values()){
                    if(!library.uri(game).isEmpty())continue;
                    Map<Uri,String> group=switchChoices(game,allowed);
                    if(group.size()<2||library.lookup(game.id)==null)continue;
                    library.bind(game,PosterLibrary.SwitchFiles.ordered(group).get(0));
                    changed=true;
                }
                if(changed&&a.getWindow().getDecorView().findViewWithTag("game:toolbar")!=null)redraw.run();
            });
        });
    }

    private void editions(GameLibrary.Game group){
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel("切换版本 · "+group.title,false);
        LinearLayout content=panel.scrollBody();
        View first=null;
        for(GameLibrary.Game file:group.editions){
            String path=RetroGames.relative(Uri.parse(library.uri(file)));
            if(path==null)continue;
            View item=option(ui,panel,content,(file.id.equals(group.id)?"✓ ":"")+path,()->{
                library.prefer(group,file);
                consoleSelect(file);
                String filter=posterState.filter==null?library.filter():posterState.filter;
                posterState.anchors.put(filter,"game:card:"+file.id);
                redraw.run();
            });
            if(first==null)first=item;
        }
        if(first!=null)panel.open(first);else toast("目录授权已失效，请重新选择");
    }

    private void edenManagement(){
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel("管理 Eden",false);
        LinearLayout content=panel.scrollBody();
        boolean installed=edenInstalled(a);
        content.addView(ui.heading(installed?"已识别 Eden 模拟器":"未检测到 Eden 模拟器",14));
        int count=0;
        for(GameLibrary.Game game:library.visible("all"))if("Switch".equals(game.platform))count++;
        View browse=option(ui,panel,content,"Switch · "+count+" 款",()->posterFilter("Switch"));
        content.addView(ui.heading("游戏目录",14));
        View add=option(ui,panel,content,ADD_GAMES,()->openDirectoryPicker(null));
        option(ui,panel,content,"管理已保存目录",this::manageDirectories);
        option(ui,panel,content,RESCAN_GAMES,this::chooseLocation);
        if(installed)content.addView(ui.heading("模拟器",14));
        if(installed)option(ui,panel,content,"打开 Eden",()->{
            try{
                Intent launch=EmulatorCompatibility.launcher(a.getPackageManager(),EDEN);
                if(launch!=null){
                    DisplayRouter display=new DisplayRouter(a);
                    display.launchPublic(launch,display.current());
                    return;
                }
            }catch(ActivityNotFoundException|SecurityException|IllegalStateException unavailable){
                // Keep the library intact if Eden or the external display was disconnected.
            }
            toast("无法打开 Eden，请检查安装状态和当前显示屏");
        });
        panel.open(count==0?add:browse);
    }

    private void retroManagement(){
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel("管理 RetroArch",false);
        LinearLayout content=panel.scrollBody();
        boolean installed=RetroGames.player(a)!=null;
        content.addView(ui.heading(installed?"已识别 64 位 RetroArch":"未识别 64 位 RetroArch",14));
        List<GameLibrary.Game> files=posterRetro();
        View first=null;
        if(installed)for(String platform:new String[]{"FC","SFC","MD"}){
            int count=0;
            for(GameLibrary.Game game:files)if(platform.equals(game.platform))count++;
            View button=option(ui,panel,content,platform+" · "+count+" 款 · "+RetroGames.core(platform),()->posterFilter(platform));
            if(first==null)first=button;
        }
        content.addView(ui.heading("请授权手机内的游戏目录，并在 RetroArch 中配置对应核心",14));
        ui.addRow(content,ui.label("从悦伴启动后，回桌面、切换应用或来电可能退出游戏，请先存档。",13,true));
        View add=option(ui,panel,content,ADD_GAMES,()->openDirectoryPicker(null));
        option(ui,panel,content,"管理已保存目录",this::manageDirectories);
        option(ui,panel,content,RESCAN_GAMES,this::chooseLocation);
        Uri folder=RetroArtwork.stored(a);
        String suffix=folder==null?"":RetroArtwork.granted(a,folder)?" · 已关联":" · 请重新授权";
        ui.addRow(content,ui.label("悦伴仅读取本机已有封面，不会自动下载。请使用自有或已获授权的图片。",13,true));
        option(ui,panel,content,"关联封面目录"+suffix,this::pickArtwork);
        if(installed)option(ui,panel,content,"打开 RetroArch",()->{
            Intent launch=EmulatorCompatibility.launcher(a.getPackageManager(),RetroGames.PACKAGE);
            if(launch!=null)try{
                DisplayRouter display=new DisplayRouter(a);
                display.launchPublic(launch,display.current());return;
            }catch(RuntimeException ignored){}
            toast("无法打开 RetroArch，请检查安装状态");
        });
        if(folder!=null)option(ui,panel,content,"解除封面关联",()->confirmDetach(folder,true));
        panel.open(first==null?add:first);
    }

    private void advanced() {
        GameCenterUi ui = new GameCenterUi(a);
        GameCenterUi.Panel panel = ui.new Panel("高级配置", false);
        LinearLayout content = panel.scrollBody();
        View first = option(ui, panel, content, "导入本地兼容规则", this::chooseRulesFile);
        option(ui, panel, content, "导入 HTTPS 兼容规则", this::enterRulesAddress);
        option(ui, panel, content, "导出游戏清单", () -> openRecords(true));
        option(ui, panel, content, "查看扫描状态", this::showStatus);
        panel.open(first);
    }

    private void manageDirectories() {
        GameCenterUi ui = new GameCenterUi(a);
        GameCenterUi.Panel panel = ui.new Panel("已保存目录", false);
        LinearLayout content = panel.scrollBody();
        List<Uri> locations = GameLocations.all(a, library);
        View first = null;
        for (Uri location : locations) {
            boolean allowed = a.getContentResolver().getPersistedUriPermissions().stream()
                    .anyMatch(permission -> permission.isReadPermission() && permission.getUri().equals(location));
            LinearLayout row = ui.column();
            row.addView(ui.heading(GameLocations.label(location), 16));
            row.addView(ui.label(allowed ? "读取授权已保存" : "需要重新授权", 13, true));
            ui.addRow(content, row);
            View action = option(ui, panel, content, allowed ? "扫描此目录" : "重新授权此目录",
                    () -> { if (allowed) scanDirectory(location); else openDirectoryPicker(location); });
            option(ui,panel,content,"忘记目录",()->confirmDetach(location,false));
            if (first == null) first = action;
        }
        if (locations.isEmpty()) content.addView(ui.empty("还没有添加游戏目录"));
        panel.open(first == null ? panel.back : first);
    }

    private void confirmDetach(Uri location,boolean artwork){
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel(artwork?"解除封面关联？":"忘记目录？",false);
        LinearLayout body=panel.scrollBody();
        ui.addRow(body,ui.label(GameLocations.label(location),16,false));
        ui.addRow(body,ui.label(artwork?"停止匹配这个目录的封面。保留原图、游戏和存档。":
                "移除此目录的游戏关联，保留原文件、存档和编辑记录。重新添加目录后可恢复匹配。",14,true));
        View cancel=option(ui,panel,body,"取消",()->{});
        option(ui,panel,body,artwork?"确认解除":"确认忘记",()->{
            if(artwork){
                if(!RetroArtwork.unlink(a,location)){toast("封面目录已变化，请重新打开管理");return;}
                retroArt=null;
            }else{
                if(scanning){toast("正在扫描，请在扫描完成后再操作");return;}
                if(!GameLocations.all(a,library).contains(location))return;
                GameLocations.forget(a,library,location);
                switchFiles.remove(location);
                checkedRetro=false;checkedSwitch=false;
            }
            imageLoader.detachViews();
            redraw.run();
            toast(artwork?"已解除封面关联，原图已保留":"已忘记目录，游戏文件和存档已保留");
        });
        cancel.setFocusableInTouchMode(true);
        panel.open(cancel);
        cancel.requestFocus();
        cancel.post(()->{
            if(panel.isShowing() && !(panel.getCurrentFocus() instanceof TextView))cancel.requestFocus();
        });
    }

    private void chooseRulesFile() {
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_RULES);
        } catch (ActivityNotFoundException unavailable) { toast("系统文件选择器不可用"); }
    }

    private void enterRulesAddress() {
        GameCenterUi ui = new GameCenterUi(a);
        GameCenterUi.Panel panel = ui.new Panel("导入 HTTPS 兼容规则", false);
        EditText address = ui.input("HTTPS 地址", false);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout content = panel.scrollBody();
        ui.addRow(content, address);
        option(ui, panel, content, "导入", () -> importRules(null, address.getText().toString().trim()));
        panel.open(address);
    }

    void rulesResult(int result, Intent data) {
        if (result == Activity.RESULT_OK && data != null && data.getData() != null)
            importRules(data.getData(), null);
    }

    void importRules(Uri local, String address) {
        catalogWorker.execute(() -> {
            String result = "兼容规则格式不受支持，或文件无法读取。";
            try {
                EmulatorCompatibility compatibility = new EmulatorCompatibility(a);
                if (local != null) {
                    if (!"content".equals(local.getScheme())) throw new IOException();
                    try (InputStream input = a.getContentResolver().openInputStream(local)) {
                        compatibility.importRules(input);
                    }
                } else {
                    java.net.URI uri = new java.net.URI(address);
                    if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                            || uri.getUserInfo() != null || uri.getFragment() != null) throw new IOException();
                    javax.net.ssl.HttpsURLConnection connection =
                            (javax.net.ssl.HttpsURLConnection) uri.toURL().openConnection();
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(5000);
                    connection.setReadTimeout(5000);
                    try {
                        if (connection.getResponseCode() != 200) throw new IOException();
                        try (InputStream input = connection.getInputStream()) { compatibility.importRules(input); }
                    } finally { connection.disconnect(); }
                }
                result = "兼容规则已导入。新增模拟器可从自己的游戏库打开。";
            } catch (Exception invalid) { }
            String notice = result;
            a.runOnUiThread(() -> { if (!closed && !a.isDestroyed()) toast(notice); });
        });
    }

    private void openRecords(boolean export) {
        openGameActivity(new Intent(a, GameRecordsActivity.class).putExtra("export", export));
    }

    private void openMetadata(GameLibrary.Game game) {
        library.select(game);
        selected = game;
        openGameActivity(new Intent(a, GameMetadataEditorActivity.class).putExtra("id", game.id));
    }

    private void openGameActivity(Intent intent) {
        ActivityOptions options = ActivityOptions.makeBasic();
        if (ScreenRoute.display(a) != null) options.setLaunchDisplayId(ScreenRoute.display(a).getDisplayId());
        a.startActivity(new GameCenterUi(a).child(intent), options.toBundle());
    }

    private void showStatus() {
        String scan = NavigationPreferences.visibleScan(a.getSharedPreferences("auto_library", 0).getString("gameStatus", "尚无扫描记录"));
        new GameCenterUi(a).message("扫描状态", scan);
    }

    private void locationDialog(String title, String[] names, android.content.DialogInterface.OnClickListener click) {
        GameCenterUi ui = new GameCenterUi(a);
        GameCenterUi.Panel panel = ui.new Panel(title, false);
        LinearLayout list = panel.scrollBody();
        View first = null;
        for (int i = 0; i < names.length; i++) {
            int selected = i;
            View row = option(ui, panel, list, names[i], () -> click.onClick(panel, selected));
            if (first == null) first = row;
        }
        if (first == null) list.addView(ui.empty("暂无项目"));
        panel.open(first == null ? panel.back : first);
    }

    void chooseLocation(){
        List<Uri> locations=GameLocations.all(a,library);
        GameCenterUi ui=new GameCenterUi(a);
        GameCenterUi.Panel panel=ui.new Panel(RESCAN_GAMES,false);
        LinearLayout list=panel.scrollBody();
        list.addView(ui.label(locations.isEmpty()?"还没有已保存的游戏目录，请先添加。":
                "按确定只扫描所选目录及其子目录，自动识别游戏平台。",14,true));
        Set<Uri> readable=new HashSet<>();
        for(UriPermission grant:a.getContentResolver().getPersistedUriPermissions())
            if(grant.isReadPermission())readable.add(grant.getUri());
        View first=null;
        for(Uri tree:locations){
            boolean allowed=readable.contains(tree);
            String name=GameLocations.label(tree)+(allowed?"":" · 需重新授权");
            View item=option(ui,panel,list,name,()->{
                if(allowed)scanDirectory(tree);
                else openDirectoryPicker(tree);
            });
            if(first==null)first=item;
        }
        View add=option(ui,panel,list,locations.isEmpty()?ADD_GAMES:"＋ 添加其他目录",this::chooseDirectory);
        panel.open(first==null?add:first);
    }
    void chooseDirectory(){
        List<Uri> roots=new ArrayList<>();List<String> names=new ArrayList<>();
        roots.add(android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:"));names.add("手机存储");
        try{android.os.storage.StorageManager manager=a.getSystemService(android.os.storage.StorageManager.class);
            for(android.os.storage.StorageVolume v:manager.getStorageVolumes())if(v.isRemovable()&&v.getUuid()!=null&&(android.os.Environment.MEDIA_MOUNTED.equals(v.getState())||android.os.Environment.MEDIA_MOUNTED_READ_ONLY.equals(v.getState()))){roots.add(android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents",v.getUuid()+":"));names.add("外接硬盘（"+v.getUuid()+"）");}
        }catch(Exception ignored){}
        names.add("其他位置");locationDialog("选择存储设备",names.toArray(new String[0]),(d,n)->openDirectoryPicker(n<roots.size()?roots.get(n):null));
    }
    private void pickArtwork(){
        try{
            Uri linked=RetroArtwork.stored(a);
            a.startActivityForResult(GameLocations.picker(linked==null?RetroArtwork.initial():linked),PICK_ARTWORK);
        }catch(ActivityNotFoundException|SecurityException unavailable){toast("无法打开系统文件夹选择器");}
    }
    void artworkResult(int result,Intent data){
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        Uri tree=data.getData();
        if(!RetroArtwork.valid(tree)){
            toast("请选择 RetroArch 下的 thumbnails 文件夹");
            return;
        }
        try{RetroArtwork.link(a,tree);}
        catch(RuntimeException denied){toast("未能保存封面目录读取权限，请重新授权");return;}
        retroArt=new RetroArtwork(a,tree);
        if(a.getWindow().getDecorView().findViewWithTag("game:toolbar")!=null)redraw.run();
        toast("已关联封面目录，没有匹配图片的游戏将保留文字");
    }
    private void openDirectoryPicker(Uri initial){
        try{a.startActivityForResult(GameLocations.picker(initial),PICK_DIRECTORY);}catch(ActivityNotFoundException e){toast("没有可用的目录选择器");}
    }
    void directoryResult(int result,Intent data){
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=GameLocations.tree(data.getData().toString());
        if(uri==null)return;
        if(scanning){toast("正在扫描，请稍后再添加目录");return;}
        scanDirectory(uri,true,true);
    }
    private int viewGeneration;
    void detachViews() {
        bindLaunchButton(null);
        viewGeneration++;
        if(embedded!=null){
            embedded.motion.close();
            embedded=null;
            configureClassic=null;
            posterState=posterPage;
            gridMode=posterPage.grid;
        }else if (background == null) return;
        savePosition();
        imageLoader.detachViews();
        // Actual page exit only. Paging in the grid does not shrink the working set.
        GameImageLoader.trimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        background = null;
        title = english = meta = play = null;
        shelf = null;
        restoringShelf = false;
        cards.clear();
    }
    private boolean checkedRetro;
    private Map<String,RetroGames.Item> groupedIndex;
    private Map<String,?> groupedOverrides;
    private Set<Uri> groupedTrees;
    private List<GameLibrary.Game> groupedFiles;
    private final PosterLibrary posterLibrary=new PosterLibrary();
    private final Map<String,String> translated=new HashMap<>();
    private final Set<String> pendingTitles=new HashSet<>();

    void localize(List<GameLibrary.Game> games){
        Map<String,GameLibrary.Game> todo=new LinkedHashMap<>();
        for(int i=0;i<games.size();i++){
            GameLibrary.Game game=games.get(i);
            if(!"Switch".equals(game.platform)||(PosterLibrary.chinese(game.title)&&!game.title.contains("["))||library.manualTitle(game))continue;
            String key=game.id+"\n"+game.title+"\n"+library.uri(game)+"\n"+library.matchedId(game);
            String name=translated.get(key);
            if(name!=null){
                if(!name.equals(game.title))games.set(i,new GameLibrary.Game(game,name,Collections.emptyList()));
            }else if(!closed&&pendingTitles.add(key))todo.put(key,game);
        }
        refreshSwitchFiles(games);
        if(todo.isEmpty())return;
        scanWorker.execute(()->{
            GameMetadata index=null;
            try{index=GameMetadata.get(a);}catch(Exception ignored){ /* Local names still work. */ }
            Map<String,String> ready=new HashMap<>();
            for(Map.Entry<String,GameLibrary.Game> entry:todo.entrySet()){
                if(closed)return;
                GameLibrary.Game game=entry.getValue();
                String id=GameMetadata.titleId(library.matchedId(game));
                if(id.isEmpty())id=GameMetadata.titleId(game.id);
                if(id.isEmpty())id=GameMetadata.titleId(Uri.decode(library.uri(game)));
                ready.put(entry.getKey(),PosterLibrary.translated(index,id,game.title));
            }
            a.runOnUiThread(()->{
                if(closed||a.isDestroyed()||a.isFinishing())return;
                pendingTitles.removeAll(ready.keySet());
                translated.putAll(ready);
                for(String key:ready.keySet())if(!ready.get(key).equals(todo.get(key).title)){
                    if(a.getWindow().getDecorView().findViewWithTag("game:toolbar")!=null)redraw.run();
                    break;
                }
            });
        });
    }

    private List<GameLibrary.Game> posterFiles(){
        List<GameLibrary.Game> files=library.visible("all");
        localize(files);
        files.addAll(posterRetro());
        return files;
    }
    void refreshOnNextVisit(){retroArt=null;checkedRetro=false;checkedSwitch=false;}
    private Set<Uri> retroTrees(){
        Set<Uri> known=new LinkedHashSet<>(GameLocations.all(a,library));
        for(String value:ClassicUserCatalog.trees(a)){
            Uri tree=GameLocations.tree(value);
            if(!GameLocations.ignored(a,tree))known.add(tree);
        }
        Set<Uri> granted=new HashSet<>();
        for(UriPermission grant:a.getContentResolver().getPersistedUriPermissions())
            if(grant.isReadPermission())granted.add(grant.getUri());
        known.retainAll(granted);
        known.removeIf(u->!"com.android.externalstorage.documents".equals(u.getAuthority())
                || !android.provider.DocumentsContract.getTreeDocumentId(u).startsWith("primary:"));
        return known;
    }
    List<GameLibrary.Game> posterRetro(){
        if(RetroGames.player(a)==null){
            checkedRetro=false;
            return Collections.emptyList();
        }
        Set<Uri> trees=retroTrees();
        if(!closed && !checkedRetro && !trees.isEmpty()){
            checkedRetro=true;
            scanWorker.execute(()->{
                EmulatorCompatibility rules=new EmulatorCompatibility(a);
                List<RetroGames.Scan> complete=new ArrayList<>();
                for(Uri tree:trees){
                    if(closed)return;
                    RetroGames.Scan scan=new RetroGames.Scan(tree);
                    try{
                        GameScanner.scan(a,tree,entry->{
                            String platform=rules.platform(entry.name,entry.path);
                            if(EmulatorCompatibility.classic(platform))
                                scan.checked(a,rules,platform,android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,entry.id),entry,posterLibrary);
                        });
                        complete.add(scan);
                    }catch(Exception unavailable){ /* Keep the previous complete snapshot. */ }
                }
                a.runOnUiThread(()->{
                    if(closed||a.isDestroyed()||a.isFinishing())return;
                    boolean changed=false;
                    Set<Uri> current=retroTrees();
                    for(RetroGames.Scan scan:complete)if(current.contains(scan.tree))try{changed|=library.retro.publish(scan);}
                    catch(org.json.JSONException invalid){checkedRetro=false;}
                    if(changed && a.getWindow().getDecorView().findViewWithTag("game:toolbar")!=null)redraw.run();
                });
            });
        }
        if(trees.isEmpty())return Collections.emptyList();
        // Only retain text metadata. Grants and the installed player are checked on every visit.
        library.retro.prefer(trees);
        Map<String,RetroGames.Item> index=library.retro.index();
        Map<String,?> overrides=library.posterOverrides();
        if(groupedIndex!=index || !trees.equals(groupedTrees) || !overrides.equals(groupedOverrides)){
            List<GameLibrary.Game> grouped=posterLibrary.group(library.retroFiles(trees),library);
            groupedFiles=Collections.unmodifiableList(grouped);
            groupedIndex=index;
            groupedTrees=new HashSet<>(trees);
            groupedOverrides=overrides;
        }
        return groupedFiles;
    }

    void scanDirectory(Uri tree){scanDirectory(tree,true);}
    void scanDirectory(Uri tree,boolean notify){scanDirectory(tree,notify,false);}
    private void scanDirectory(Uri tree,boolean notify,boolean picked){
        if(scanning)return;if(library.recordsMalformed()){toast("游戏记录格式异常，已停止扫描以保护原记录；请先查看并导出已保存游戏。");return;}scanning=true;
        retroArt=null;
        if(notify)toast("正在扫描 "+GameLocations.label(tree));
        scanWorker.execute(()->{
            PosterLibrary.SwitchFiles versions=new PosterLibrary.SwitchFiles();
            Map<String,List<Uri>> found=new LinkedHashMap<>();
            Map<String,GameLibrary.Game> games=new LinkedHashMap<>();
            try{
                LibraryBackup.ensure(a);
                // Local identity resolution only. Scanning must not write display metadata.
                GameMetadata index=GameMetadata.get(a);
                RetroGames.Scan retro=new RetroGames.Scan(tree);
                List<org.json.JSONObject> classics = new ArrayList<>();
                EmulatorCompatibility compatibility = new EmulatorCompatibility(a);
                Set<String> observed = new HashSet<>();
                int[] ambiguous = {0};
                GameLibrary.ScanIndex files=library.scanIndex(index);
                GameScanner.scan(a,tree,entry->{
                    Uri uri=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,entry.id);
                    observed.add(uri.toString());
                    String platform = compatibility.platform(entry.name, entry.path);
                    if (EmulatorCompatibility.classic(platform)) {
                        retro.checked(a,compatibility,platform,uri,entry,posterLibrary);
                        if(NavigationPreferences.CLASSIC_GAMES_ENABLED) classics.add(ClassicUserCatalog.entry(platform, entry.name, uri));
                        return;
                    }
                    if (platform.isEmpty()) {
                        if (Arrays.asList("iso","chd","pbp").contains(EmulatorCompatibility.extension(entry.name)))
                            ambiguous[0]++;
                        return;
                    }
                    GameLibrary.Game g=files.resolve(entry.name,uri,platform);if(g==null)return;
                    if("Switch".equals(platform)&&entry.size==0)return;
                    versions.add(g,uri,entry.name);
                    games.put(g.id,g);found.computeIfAbsent(g.id,k->new ArrayList<>()).add(uri);
                });
                a.runOnUiThread(()->{
                    scanning=false;
                    if(closed || a.isDestroyed() || a.isFinishing())return;
                    // Only the picker may create a new persistent grant. A cancelled or failed
                    // traversal must not leave an invisible permission in system storage.
                    if(picked){
                        try{GameLocations.acquire(a,tree);}
                        catch(RuntimeException denied){toast("未能保存目录权限，请重新选择");return;}
                    }
                    List<GameLibrary.Game> before=library.visible();
                    String selectedId=library.selected().id;
                    if(NavigationPreferences.CLASSIC_GAMES_ENABLED) try { ClassicUserCatalog.save(a, tree, classics); }
                    catch (IOException e) { toast("经典游戏目录未能保存，已有资料已保留"); }
                    boolean changed=!library.directory().equals(tree.toString());GameLocations.remember(a,tree);library.directory(tree);int count=0,duplicates=0;
                    try{changed|=library.retro.publish(retro);}
                    catch(org.json.JSONException invalid){toast("未能保存 RetroArch 游戏索引");}
                    changed |= library.rememberAll(games.values());
                    boolean poster=gameStyle()!=null;
                    if(poster)switchFiles.put(tree,versions);
                    for(Map.Entry<String,List<Uri>> entry:found.entrySet()){
                        GameLibrary.Game g=games.get(entry.getKey());
                        List<Uri> candidates=entry.getValue();
                        if(candidates.size()==1){
                            if(library.uri(g).isEmpty()){library.bind(g,candidates.get(0));changed=true;}
                            count++;
                        }else if(poster&&versions.games.containsKey(g.id)){
                            if(library.uri(g).isEmpty()){
                                library.bind(g,PosterLibrary.SwitchFiles.ordered(versions.games.get(g.id)).get(0));
                                changed=true;
                            }
                            count++;
                        }else duplicates++;
                    }
                    library.reconcileScan(tree,observed);
                    List<GameLibrary.Game> after=library.visible();
                    Set<String> available=new HashSet<>();
                    for(GameLibrary.Game game:after)available.add(game.id);
                    if(!available.contains(selectedId)){
                        for(int i=0;i<before.size();i++)if(before.get(i).id.equals(selectedId)){
                            for(int offset=1;offset<before.size();offset++){
                                GameLibrary.Game next=i+offset<before.size()?before.get(i+offset):null;
                                if(next==null||!available.contains(next.id))next=i>=offset?before.get(i-offset):null;
                                if(next!=null&&available.contains(next.id)){library.select(next);break;}
                            }
                            break;
                        }
                    }
                    changed|=before.size()!=after.size();
                    String info=poster && retro.games.length()>0?"，"+retro.games.length()+" 个 RetroArch 文件"
                            +(RetroGames.player(a)==null?"（安装 64 位 RetroArch 后显示）":""):"";
                    if(poster && retro.invalid>0)info+="，已跳过 "+retro.invalid+" 个异常文件";
                    if(poster && retro.unsupported>0)info+="，"+retro.unsupported+" 个文件暂不支持直启，请使用手机内部存储";
                    String status="扫描完成："+count+" 款游戏"+info+(NavigationPreferences.CLASSIC_GAMES_ENABLED?"，"+classics.size()+" 款经典游戏":"")+(ambiguous[0]>0?"；"+ambiguous[0]+" 个文件平台不明确，可放入 PSP 或 PS1 子文件夹后重扫":"")+(duplicates>0?"；"+duplicates+" 款有多个版本，保留原关联，请单独选择":"")+"。已有资料、收藏与记录保留。";
                    a.getSharedPreferences("auto_library",0).edit().putString("gameStatus",status).putLong("gameSuccess",System.currentTimeMillis()).apply();
                    android.util.Log.i("YuebanAutoLibrary","games scanned="+games.size()+" changed="+changed);
                    if(changed||notify)redraw.run();
                    if(notify)new GameCenterUi(a).message("目录扫描结果", GameLocations.label(tree)+"\n"+status);
                });
            }catch(Exception e){android.util.Log.w("YuebanAutoLibrary","Game scan unavailable",e);a.runOnUiThread(()->{scanning=false;a.getSharedPreferences("auto_library",0).edit().putString("gameStatus","扫描暂不可用，已有资料和关联已保留；请检查目录授权。").apply();if(!closed&&notify)new GameCenterUi(a).message("目录扫描结果", "目录无法读取，已有资料已保留，请检查游戏目录。");});}
        });
    }
    void pick() {
        library.pending(selected);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        Uri tree = GameLocations.tree(library.uri(selected));
        if (tree == null) tree = GameLocations.tree(library.directory());
        if (tree != null) intent.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, tree);
        try { a.startActivityForResult(intent, PICK_FILE); }
        catch (ActivityNotFoundException unavailable) {
            library.pending(null);
            toast("没有可用的文件选择器");
        }
    }
    void result(int result,Intent data){GameLibrary.Game g=library.pending();library.pending(null);if(result!=Activity.RESULT_OK||data==null||data.getData()==null||g==null)return;Uri uri=data.getData();try{String name="";try(Cursor c=a.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}if(!new EmulatorCompatibility(a).accepts(g.platform,name)){toast("文件格式不匹配，请选择 "+g.platform+" 游戏文件");return;}a.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);library.bind(g,uri);library.select(g);redraw.run();toast("已关联 "+g.title+"，按开始游戏打开");}catch(Exception e){toast("无法保留文件访问权限，请重新选择本地游戏文件");}}
    private String launchReturnFocus = "";

    void launchFrom(View source, GameLibrary.Game game) {
        selected = game;
        library.select(game);
        launchSelectedFrom(source);
    }

    boolean restoreLaunchFocus(View root) {
        if(posterTab!=null){
            View tab=root.findViewWithTag(posterTab);
            posterTab=null;
            if(tab!=null && tab.requestFocusFromTouch())return true;
        }
        if (launchReturnFocus.isEmpty()) return false;
        View target = root.findViewWithTag(launchReturnFocus);
        launchReturnFocus = "";
        return target != null && target.requestFocusFromTouch();
    }

    void launch(GameLibrary.Game game){selected=game;library.select(game);launch();}
    void launch() { launchSelectedFrom(null); }

    private void launchSelectedFrom(View source) {
        if("Switch".equals(selected.platform)){
            if(checkingExit){
                toast("正在检查上一局，请稍候");
                return;
            }
            GameLibrary.Game requested=selected;
            GameLaunchButton button=buttonFor(requested);
            int generation=launchGeneration, page=viewGeneration;
            if(EdenExit.beforeNext(a,outcome->{
                checkingExit=false;
                if(closed || page!=viewGeneration || generation!=launchGeneration || a.isFinishing() || a.isDestroyed()
                        || !a.hasWindowFocus() || selected==null || !requested.id.equals(selected.id)
                        || (button!=null && button!=launchButton)){
                    if(button!=null && button==launchButton)button.reset();
                    return;
                }
                if(EdenExit.canLaunch(outcome)){
                    if(button!=null)button.reset();
                    launchReady(source);
                    return;
                }
                String reason;
                if("no-normal-exit".equals(outcome))
                    reason="请从最近任务返回 Eden，保存并退出模拟后再启动";
                else if("unavailable".equals(outcome) || outcome.startsWith("no-"))
                    reason="无法检查 Eden，请确认无线调试已开启并配对";
                else reason="尚未确认上一局安全退出，已保留游戏，请稍后重试";
                if(button!=null)button.retry(reason);
                toast(reason);
            })){
                checkingExit=true;
                if(button!=null)button.loading(true);
                else toast("正在检查上一局，确认退出后自动启动");
                return;
            }
        }
        launchReady(source);
    }

    private void launchReady(View source) {
        if(!beginLaunch(selected))return;
        GameLaunchButton button=buttonFor(selected);
        if(button!=null)button.loading(false);
        try{
            openSelected(source);
        }finally{
            // Only submitted launches keep their feedback until pause or the existing stall check.
            if(button!=null && pending==null)button.reset();
        }
    }

    private void openSelected(View source) {
        if(RetroGames.owned(selected.id)){
            openRetro(source,selected);
            return;
        }
        String association = library.uri(selected);
        if (association.isEmpty()) {
            addConfiguration();
            return;
        }
        GameLibrary.Game game = selected;
        Uri file = Uri.parse(association);
        try (android.os.ParcelFileDescriptor fd = a.getContentResolver().openFileDescriptor(file, "r")) {
            if (fd == null) throw new FileNotFoundException();
            if(fd.getStatSize()==0 && confirmedEmpty(file)){
                toast(gameName(game)+"文件为空，请切换版本或重新关联后重试");return;
            }
        } catch (IOException | RuntimeException unavailable) {
            toast(gameName(game)+"文件已移动或权限已失效，请重新关联后重试");
            return;
        }
        EmulatorCompatibility.Result result = new EmulatorCompatibility(a).launch(a, game.platform, file, null,
                () -> {}, () -> library.launched(game, System.currentTimeMillis()),
                (state,detail)->{
                    if(state==EmulatorCompatibility.Result.UNAVAILABLE)toast(gameName(game)+detail);
                    else submitted(game,detail,state==EmulatorCompatibility.Result.LIBRARY);
                });
        if (result != EmulatorCompatibility.Result.UNAVAILABLE) {
            if (source != null && source.getTag() instanceof String) launchReturnFocus = (String) source.getTag();
            if (result == EmulatorCompatibility.Result.LIBRARY) library.markReturn(System.currentTimeMillis());
        }
    }
    void toast(String message){new GameCenterUi(a).notice(message);}
    private void openRetro(View source,GameLibrary.Game group){
        if(RetroGames.player(a)==null){toast(gameName(group)+"未找到可用的 64 位 RetroArch，请检查安装后重试");return;}
        boolean empty=false;
        Set<Uri> trees=retroTrees();
        List<GameLibrary.Game> versions=group.editions.isEmpty()?Collections.singletonList(group):group.editions;
        for(GameLibrary.Game game:versions){
            String uri=library.uri(game);
            if(uri.isEmpty()||!trees.contains(GameLocations.tree(uri)))continue;
            Uri file=Uri.parse(uri);
            Intent target=library.retro.direct(game,file);
            if(target==null)continue;
            try(android.os.ParcelFileDescriptor fd=a.getContentResolver().openFileDescriptor(file,"r")){
                if(fd==null)continue;
                if(fd.getStatSize()==0 && confirmedEmpty(file)){empty=true;continue;}
            }catch(IOException|RuntimeException unavailable){continue;}
            try{
                DisplayRouter display=new DisplayRouter(a);
                display.launchPublic(target,display.current());
            }catch(ActivityNotFoundException unavailable){
                toast(gameName(group)+"找不到 RetroArch 游戏入口，请检查安装后重试");return;
            }catch(SecurityException denied){
                toast(gameName(group)+"启动被系统拒绝，请检查 RetroArch 启动权限后重试");return;
            }catch(IllegalStateException|IllegalArgumentException unavailable){
                toast(gameName(group)+"无法在此屏幕打开，请检查显示连接后重试");return;
            }
            submitted(group,"RetroArch",false);
            library.launched(game,System.currentTimeMillis());
            if(!game.id.equals(group.id))toast(pending.waiting()+"，已切换到可读版本");
            posterState.anchors.put(posterState.filter==null?library.filter():posterState.filter,"game:card:"+group.id);
            if(source!=null && source.getTag() instanceof String)launchReturnFocus=(String)source.getTag();
            return;
        }
        toast(gameName(group)+(empty?"文件为空，请切换版本或重新扫描":"无法读取，请重新授权游戏目录或切换版本后重试"));
    }

    void close(){closed=true;cancelLaunchCheck();if(pending!=null && pending.retro)RetroSession.finish();detachViews();catalogWorker.shutdownNow();scanWorker.shutdownNow();imageLoader.close();}
}
