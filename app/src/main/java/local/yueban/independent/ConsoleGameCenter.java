package local.yueban.independent;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Landscape game page. Focusable controls participate in the host's remote navigation rows. */
final class ConsoleGameCenter {
    private static final int ICE=0xffa8ddff, WHITE=0xfff3f8ff, MUTED=0xffbacbe1,
            CARD=0xf7101b30, CONTROL=0xda1b304d, LINE=0x344f719b;
    private static final int GAP=6, RADIUS=13, FOCUS_MS=160;
    static android.graphics.drawable.Drawable sceneShade(){
        GradientDrawable left=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xfa041024,0xf308152a,0xd009172f,0x420b1830,0x04091224,0x00091224});
        GradientDrawable floor=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x12061124,0x00061124,0x00061124,0x00061124,0x00061124,0x18061124,0x98061124,0xfd061023,0xff061023});
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{left,floor});
    }
    private final GameSection owner;
    private final Activity activity;
    private final GameLibrary library;
    private final List<List<View>> rows;
    private final BiConsumer<View,String> style;
    private final Map<String,View> tiles=new HashMap<>();
    private View activeTile;
    private android.animation.ObjectAnimator scrollMotion;
    private final List<View> covers=new ArrayList<>(), bottom=new ArrayList<>();
    private final Map<ImageView,GameLibrary.Game> pending=new LinkedHashMap<>();
    private final List<GameLibrary.Game> favorites=new ArrayList<>();
    private LinearLayout favoritePanel;
    private ImageView scene;
    private HorizontalScrollView strip;
    private TextView title,tags,description,play,star;
    private GameLibrary.Game selected;
    private LinearLayout shelfLine;
    private int size,mini;
    ConsoleGameCenter(GameSection owner,Activity activity,List<List<View>> rows,BiConsumer<View,String> style){
        this.owner=owner;this.activity=activity;this.rows=rows;this.style=style;library=owner.library;
    }
    static boolean landscape(Activity activity){
        ResponsiveLayout layout=ResponsiveLayout.from(activity);
        return layout.width>layout.height && layout.mode!=ResponsiveLayout.Mode.COMPACT;
    }
    private int dp(int value){return owner.dp(value);}
    private GradientDrawable panel(int color,int radius,int stroke){
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));bg.setStroke(dp(1),stroke);return bg;
    }
    private TextView label(String value,int sp,int lines){
        TextView text=owner.text(value,sp);text.setMaxLines(lines);text.setEllipsize(TextUtils.TruncateAt.END);return text;
    }
    void render(LinearLayout body,List<GameLibrary.Game> games,GameLibrary.Game initial,ImageView wallpaper){
        scene=wallpaper;
        ResponsiveLayout window=ResponsiveLayout.from(activity);
        boolean libraryEmpty=library.all().isEmpty();
        boolean hasContent=!games.isEmpty();
        int height=window.height;
        size=Math.max(44,Math.min(104,height/7));mini=Math.max(30,Math.min(66,height/11));
        strip=new HorizontalScrollView(activity){
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect){return 0;}
            @Override protected void onDetachedFromWindow(){
                if(scrollMotion!=null)scrollMotion.cancel();
                super.onDetachedFromWindow();
            }
        };strip.setTag("game:shelf");strip.setHorizontalScrollBarEnabled(false);strip.setFocusable(false);
        shelfLine=new LinearLayout(activity);shelfLine.setGravity(Gravity.CENTER_VERTICAL);shelfLine.setClipChildren(false);
        shelfLine.setPadding(dp(GAP),0,dp(GAP),0);strip.addView(shelfLine);body.addView(strip,-1,dp(size+24));
        for(GameLibrary.Game game:games){
            FrameLayout tile=art(game,size,true);
            style.accept(tile,"game:card:"+game.id);
            tile.setBackground(panel(CONTROL,RADIUS,0));
            tile.setClipToOutline(true);
            if(android.os.Build.VERSION.SDK_INT>=28)tile.setOutlineSpotShadowColor(ICE);
            View.OnFocusChangeListener base=tile.getOnFocusChangeListener();
            tile.setOnFocusChangeListener((v,on)->{
                if(base!=null)base.onFocusChange(v,on);
                v.animate().scaleX(on?1.06f:1).scaleY(on?1.06f:1).setDuration(160).start();
                if(on && title!=null)select(game);
                else coverState(tile);
            });
            tile.setOnClickListener(v->owner.launchFrom(v, game));
            FrameLayout slot=new FrameLayout(activity);slot.setClipChildren(false);
            slot.addView(tile,new FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER));
            View mark=new View(activity);mark.setBackground(panel(ICE,3,0));mark.setVisibility(View.INVISIBLE);
            slot.addView(mark,new FrameLayout.LayoutParams(dp(19),dp(3),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));
            shelfLine.addView(slot,new LinearLayout.LayoutParams(dp(size+2*GAP),dp(size+22)));
            covers.add(tile);tiles.put(game.id,tile);tile.setAlpha(.88f);owner.registerCard(tile);
        }
        strip.setOnScrollChangeListener((v,x,y,oldX,oldY)->loadVisible());
        strip.post(this::loadVisible);
        if(!covers.isEmpty())rows.add(covers);
        LinearLayout info=new LinearLayout(activity);
        info.setTag("game:hero");info.setGravity(Gravity.CENTER_VERTICAL);info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout actions = new LinearLayout(activity);
        body.addView(info,new LinearLayout.LayoutParams(dp(Math.round(ResponsiveLayout.from(activity).width*.40f)),0,1));
        title=label("",height<400?22:34,2);GameCenterUi.fitTitle(title,false);title.setTypeface(Typeface.DEFAULT_BOLD);
        tags=label("",14,1);
        tags.setTextColor(MUTED);tags.setSingleLine(true);tags.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);
        info.addView(tags);
        description=label("",15,height<430?1:2);
        description.setMaxLines(height<430?1:2);description.setPadding(0,dp(GAP),0,0);description.setLineSpacing(dp(1),1f);
        info.addView(description,-1,-2);
        body.addView(actions);
        play=owner.button("▶ 开始游戏","game:play",()->owner.launchFrom(play,selected));
        android.graphics.drawable.StateListDrawable primary=new android.graphics.drawable.StateListDrawable();
        primary.addState(new int[]{android.R.attr.state_focused},panel(0xffe8f8ff,22,0xffffffff));
        primary.addState(new int[]{},panel(0xffa7d9ff,22,0xffd2efff));
        play.setBackground(primary);play.setTextColor(0xff0b2241);play.setTypeface(Typeface.DEFAULT_BOLD);
        star=owner.button("♡ 收藏","game:favorite",()->{
            library.toggle(selected);
            updateStar();
            if(favoritePanel!=null)refreshFavorites();
        });
        star.setBackground(controlSurface());
        List<TextView> gameActions = new ArrayList<>(Arrays.asList(play,star));
        TextView more = games.isEmpty()
                ? owner.button(owner.configurationLabel(), "game:options", owner::addConfiguration)
                : owner.button("•••", "game:options", owner::showConsoleOptions);
        more.setContentDescription(games.isEmpty() ? owner.configurationLabel() : "更多游戏选项");
        more.setBackground(controlSurface());
        if (!games.isEmpty()) {
            TextView configuration = owner.button(owner.configurationLabel(), "game:configuration", owner::addConfiguration);
            configuration.setBackground(controlSurface());
            gameActions.add(configuration);
        }
        gameActions.add(more);
        for(TextView button:gameActions){
            int padding="game:options".equals(button.getTag()) ? 14 : 20;
            button.setSingleLine();button.setPadding(dp(padding),0,dp(padding),0);
            actions.addView(button,gap(-2,height<400?36:44));
        }
        actions.setPadding(0,0,0,dp(height<400?2:12));
        if (!hasContent) {
            scene.setImageDrawable(GameImageLoader.backdrop());
            play.setVisibility(View.GONE);
            star.setVisibility(View.GONE);
            rows.add(Collections.singletonList(gameActions.get(2)));
            title.setText("暂无游戏");
        } else {
            rows.add(new ArrayList<>(gameActions));
            select(initial);
        }
        if (libraryEmpty) return;
        LinearLayout foot=new LinearLayout(activity);
        body.addView(foot,-1,-2);
        LinearLayout recent=section(foot,"最近游玩");favoritePanel=section(foot,"我的收藏");
        GameLibrary.Game last=null;long latest=0;
        for(GameLibrary.Game game:games){
            long time=library.played(game);if(time>latest){last=game;latest=time;}
        }
        if(last==null)recent.addView(label("暂无游玩记录",12,1));
        else{
            final GameLibrary.Game game=last;
            LinearLayout row=new LinearLayout(activity);style.accept(row,"game:recent");row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(art(game,mini,false),dp(mini),dp(mini));
            java.util.Date date=new Date(latest);
            String stamp=android.text.format.DateFormat.getDateFormat(activity).format(date)+" "+
                    android.text.format.DateFormat.getTimeFormat(activity).format(date);
            TextView caption=label("  ▶ "+game.title+"\n  "+stamp,12,2);
            row.setBackground(controlSurface());
            row.addView(caption);
            row.setOnClickListener(v->owner.launchFrom(v, game));recent.addView(row);bottom.add(row);
        }
        if(!NavigationPreferences.CLASSIC_GAMES_ENABLED){
            refreshFavorites();
            rows.add(bottom);
            return;
        }
        LinearLayout platforms=section(foot,"游戏合集");
        ClassicGamesSection catalog=new ClassicGamesSection(activity);
        LinearLayout links=new LinearLayout(activity);platforms.addView(links);
        String[] ids={"FC","SFC","MD"},names={"红白","超任","世嘉"};
        List<TextView> platformLinks=new ArrayList<>();
        for(int i=0;i<names.length;i++){
            String caption=ids[i]+" "+names[i];
            TextView link=label(caption+"\n…",12,3);
            link.setGravity(Gravity.CENTER);link.setTextColor(0xff91a0b6);link.setEnabled(false);link.setPadding(dp(2),dp(3),dp(2),dp(3));
            link.setBackground(panel(0xff152032,RADIUS,0x244f719b));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(mini),1);
            lp.setMarginEnd(dp(2));links.addView(link,lp);platformLinks.add(link);
        }
        TextView arcade=label("街机\n经典游戏",12,3);
        arcade.setGravity(Gravity.CENTER);
        style.accept(arcade,"game:platform:classic");
        arcade.setBackground(controlSurface());
        arcade.setOnClickListener(v->((HomeActivity)activity).openClassicGames());
        links.addView(arcade,new LinearLayout.LayoutParams(0,dp(mini),1));
        bottom.add(arcade);
        refreshFavorites();rows.add(bottom);
        owner.readCatalog(()->{
            int[] counts=new int[ids.length];
            try{for(int i=0;i<ids.length;i++)counts[i]=catalog.count(ids[i]);}
            catch(Exception unavailable){Arrays.fill(counts,-1);}
            foot.post(()->{
                if(!foot.isAttachedToWindow())return;
                for(int i=0;i<ids.length;i++){
                    TextView link=platformLinks.get(i);String id=ids[i];
                    link.setText(id+" "+names[i]+"\n"+(counts[i]<0?"未接入":counts[i]+" 款"));
                    if(counts[i]<=0)continue;
                    link.setEnabled(true);link.setTextColor(WHITE);style.accept(link,"game:platform:"+id);link.setBackground(controlSurface());
                    link.setOnClickListener(v->((HomeActivity)activity).browseGamePlatform(catalog,id));
                    bottom.add(bottom.indexOf(arcade),link);
                }
            });
        });
    }
    private LinearLayout.LayoutParams gap(int w,int h){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));lp.setMargins(dp(4),dp(4),dp(4),dp(4));return lp;
    }
    private LinearLayout section(LinearLayout foot,String name){
        LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(GAP*2),dp(GAP+2),dp(GAP*2),dp(GAP+2));
        box.setBackground(panel(CARD,RADIUS,LINE));
        LinearLayout.LayoutParams lp=foot.getOrientation()==LinearLayout.VERTICAL ?
                new LinearLayout.LayoutParams(-1,-2) : new LinearLayout.LayoutParams(0,-1,1);
        lp.setMargins(dp(3),dp(3),dp(3),0);foot.addView(box,lp);
        TextView heading=label(name,16,1);
        heading.setPadding(0,0,0,dp(GAP));
        heading.setTypeface(Typeface.DEFAULT_BOLD);box.addView(heading);return box;
    }
    private FrameLayout art(GameLibrary.Game game,int width,boolean lazy){
        FrameLayout face=new FrameLayout(activity);face.setBackground(panel(0xFF233958,10,0x665C85AC));face.setClipToOutline(true);face.setContentDescription(game.title);
        TextView name=label(game.title,12,1);GameCenterUi.fitTitle(name,true);name.setGravity(Gravity.CENTER);face.addView(name);
        if(game.art){ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.CENTER_CROP);face.addView(image,-1,-1);
            if(lazy)pending.put(image,game);else owner.image(image,game.artKey+"-cover",256);}
        return face;
    }
    private void loadVisible(){
        int start=strip.getScrollX()-dp(size),end=start+strip.getWidth()+dp(size*2);
        Iterator<Map.Entry<ImageView,GameLibrary.Game>> iterator=pending.entrySet().iterator();
        while(iterator.hasNext()){
            Map.Entry<ImageView,GameLibrary.Game> entry=iterator.next();
            View tile=entry.getKey();
            while(tile.getParent() instanceof View && tile.getParent()!=shelfLine)tile=(View)tile.getParent();
            if(tile.getRight()<start||tile.getLeft()>end)continue;
            owner.image(entry.getKey(),entry.getValue().artKey+"-cover",256);iterator.remove();
        }
    }
    private void select(GameLibrary.Game game){
        selected=game;owner.consoleSelect(game);title.setText(game.title);tags.setText(GameCenterUi.facts(game.platform,game.genre));
        String about=excerpt(library.overview(game),game.title,game.english);description.setText(about);description.setVisibility(about.isEmpty()?View.GONE:View.VISIBLE);
        play.setText(library.uri(game).isEmpty()?"＋ 关联游戏文件":"▶ 开始游戏");updateStar();
        View next=tiles.get(game.id);
        if(activeTile!=next){
            if(activeTile!=null){activeTile.setSelected(false);coverState(activeTile);}
            activeTile=next;
            if(next!=null){next.setSelected(true);coverState(next);}
            owner.hero(scene,game);
        }else if(next!=null)coverState(next);
        if(next!=null) next.post(()->center(next));
    }
    private void center(View tile){
        if(tile!=activeTile || !strip.isAttachedToWindow())return;
        View slot=(View)tile.getParent();
        int target=Math.max(0,Math.min(shelfLine.getWidth()-strip.getWidth(),
                slot.getLeft()+(slot.getWidth()-strip.getWidth())/2));
        if(scrollMotion!=null)scrollMotion.cancel();
        if(target==strip.getScrollX())return;
        scrollMotion=android.animation.ObjectAnimator.ofInt(strip,"scrollX",target);
        scrollMotion.setDuration(FOCUS_MS);scrollMotion.start();
    }
    private void coverState(View tile){
        boolean active=tile.isSelected(),focused=tile.hasFocus();
        GradientDrawable ring=panel(0,RADIUS,active?ICE:0);
        ring.setStroke(dp(focused?3:1),focused?WHITE:ICE);
        tile.setForeground(active?ring:null);
        tile.setElevation(focused?dp(5):0);
        tile.setAlpha(active?1:.88f);
        if(tile.getParent() instanceof FrameLayout){
            FrameLayout slot=(FrameLayout)tile.getParent();
            slot.getChildAt(1).setVisibility(active?View.VISIBLE:View.INVISIBLE);
        }
    }
    private android.graphics.drawable.StateListDrawable controlSurface(){
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},panel(0xff365676,RADIUS,ICE));
        states.addState(new int[]{},panel(CONTROL,RADIUS,LINE));return states;
    }
    static String excerpt(String raw,String title,String english){
        String fallback="";
        StringBuilder paragraph=new StringBuilder();
        boolean contents=false;
        for(String line:(raw+"\n\n").split("\\R",-1)){
            String value=line.replaceAll("[\\p{Cf}&&[^\u200c\u200d]]","").replaceAll("[\\p{Z}\\p{Cc}]+"," ").trim();
            if(value.matches(".*[【\\[].*(商品|套装|套裝|捆绑|捆綁|Bundle).*[】\\]].*")){contents=true;continue;}
            if(value.isEmpty()){
                contents=false;
                if(paragraph.length()==0)continue;
                String candidate=paragraph.toString();
                paragraph.setLength(0);
                java.text.BreakIterator sentences=java.text.BreakIterator.getSentenceInstance(Locale.getDefault());
                sentences.setText(candidate);int end=sentences.next();
                if(end>=6)candidate=candidate.substring(0,end).trim();
                if(fallback.isEmpty())fallback=candidate;
                if(candidate.length()>=30)return candidate;
                continue;
            }
            if(contents||value.matches("(?i).*(artbook|soundtrack|遊戲本體|游戏本体|数位特典|數位特典).*"))continue;
            value=value.replaceFirst("^[■◆●▪•※\\s]+","").trim();
            if(value.isEmpty()||value.equalsIgnoreCase(title)||value.equalsIgnoreCase(english))continue;
            if(value.matches("(?i)^(游戏介绍|遊戲介紹|游戏简介|遊戲簡介|about this game|description|概要)[:：]?$"))continue;
            if(!value.matches(".*[\\p{L}\\p{N}].*"))continue;
            if(paragraph.length()>0){
                int last=paragraph.codePointBefore(paragraph.length()),first=value.codePointAt(0);
                if(!(Character.isIdeographic(last)&&Character.isIdeographic(first)))paragraph.append(' ');
            }
            paragraph.append(value);
        }
        return fallback;
    }
    private List<String> nonEmpty(String... fields){List<String> result=new ArrayList<>();for(String field:fields)if(!field.isEmpty())result.add(field);return result;}
    private void updateStar(){star.setText(library.favorite(selected)?"♥ 已收藏":"♡ 收藏");}
    private void refreshFavorites(){
        bottom.removeIf(v->String.valueOf(v.getTag()).startsWith("game:fav:"));
        favorites.clear();for(GameLibrary.Game g:library.visible())if(library.favorite(g))favorites.add(g);
        if(favoritePanel.getChildCount()>1)favoritePanel.removeViewAt(1);
        ((TextView)favoritePanel.getChildAt(0)).setText("我的收藏  ("+favorites.size()+")");
        if(favorites.isEmpty()){TextView empty=label("☆   暂无收藏的游戏",14,1);empty.setTextColor(MUTED);favoritePanel.addView(empty,-1,dp(mini));return;}
        LinearLayout line=new LinearLayout(activity);favoritePanel.addView(line);
        int at=bottom.isEmpty()||!"game:recent".equals(bottom.get(0).getTag())?0:1;
        int slots=Math.min(3,Math.max(1,(ResponsiveLayout.from(activity).width/3-75)/mini));
        for(GameLibrary.Game g:favorites.subList(0,Math.min(slots,favorites.size()))){
            FrameLayout cover=art(g,mini,false);style.accept(cover,"game:fav:"+g.id);cover.setOnClickListener(v->owner.launchFrom(v, g));
            line.addView(cover,dp(mini),dp(mini));
            bottom.add(at++,cover);
        }
        TextView all=owner.button("全部","game:fav:all",()->owner.favoritesDialog(favorites));all.setPadding(dp(4),0,dp(4),0);
        line.addView(all,-2,dp(mini));bottom.add(at,all);
    }
}
