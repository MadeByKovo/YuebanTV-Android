package local.yueban.independent;

import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.BiConsumer;

/** The local minimal desktop uses the same catalog, launch and management paths as HDMI. */
final class MinimalGames extends LinearLayout {
    private static final int PAGE=24;
    private final HomeActivity host;
    private final GameSection games;
    private final PosterGameCatalog catalog;
    private final GameLibrary library;
    private final AmbientStyle style;
    private final BiConsumer<View,String> focus;
    private final List<List<View>> rows;
    private final List<PosterGameCatalog.Row> items;
    private final List<View> tabs=new ArrayList<>();
    private final int unit,gap,firstRow;
    private final boolean preview,grid;
    private final ScrollView viewport;
    private final LinearLayout list;
    private LinearLayout info,art;
    private TextView name,kind,play,heart;
    private PosterGameList.Line current;

    // Physical pixels: the panel can retain a TV density override.
    static int target(HomeActivity a){
        Point size=new Point();
        ScreenRoute.display(a).getRealSize(size);
        return Math.round(Math.max(88f,Math.min(124f,Math.min(size.x,size.y)*.127f)));
    }

    static View preview(HomeActivity a){
        // HomeActivity.posterGames also schedules directory refreshes and title lookups.
        // A partially revealed neighbour must only read the saved catalog.
        GameLibrary library=new GameLibrary(a);
        PosterGameCatalog catalog=new PosterGameCatalog(library,new PosterGameCatalog.State(),
                a.minimalGameApps(),new HomeStore(a),a.getSharedPreferences("material_game_favorites",0));
        return new MinimalGames(a,null,catalog,(v,tag)->{},new ArrayList<>());
    }

    MinimalGames(HomeActivity a,GameSection games,PosterGameCatalog catalog,
                 BiConsumer<View,String> focus,List<List<View>> rows){
        super(a);
        this.host=a;this.games=games;this.catalog=catalog;this.focus=focus;this.rows=rows;
        preview=games==null;
        library=preview?new GameLibrary(a):games.library;
        style=a.posterStyle();
        unit=target(a);gap=unit/10;
        items=catalog.ordered(library);
        grid=!preview && games.gridMode;
        if(preview){
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }else setTag("game:shelf");
        setOrientation(VERTICAL);
        toolbar();
        LinearLayout content=new LinearLayout(a);
        LayoutParams body=new LayoutParams(-1,0,1);
        body.topMargin=gap;
        addView(content,body);
        if(!grid && !items.isEmpty())detail(content);
        viewport=new ScrollView(host){
            @Override protected void onMeasure(int w,int h){
                // Fit a whole number of touch targets in the exposed list.
                int available=MeasureSpec.getSize(h);
                int min=grid?unit*2:unit;
                int count=Math.max(1,(available+gap)/(min+gap));
                int cell=Math.max(min,Math.min(min*5/4,(available+gap)/count-gap));
                if(!items.isEmpty())for(int i=0;i<list.getChildCount();i++){
                    LinearLayout line=(LinearLayout)list.getChildAt(i);
                    if(!(line.getChildAt(0) instanceof PosterGameList.Line))continue;
                    if(line.getChildAt(0).getLayoutParams().height==cell)continue;
                    for(int j=0;j<line.getChildCount();j++)line.getChildAt(j).getLayoutParams().height=cell;
                    line.forceLayout();list.forceLayout();
                }
                super.onMeasure(w,h);
            }
        };
        viewport.setFocusable(false);
        if(!preview)viewport.setTag("game:viewport");
        viewport.setVerticalScrollBarEnabled(false);
        viewport.setFillViewport(true);
        viewport.setSmoothScrollingEnabled(false);
        content.addView(viewport,new LayoutParams(0,-1,56));
        list=new LinearLayout(a);list.setOrientation(VERTICAL);
        viewport.addView(list,new ScrollView.LayoutParams(-1,-2));
        firstRow=rows.size();
        if(items.isEmpty()){
            list.setGravity(Gravity.CENTER);
            TextView empty=label(catalog.empty(),.32f);
            empty.setGravity(Gravity.CENTER);
            list.addView(empty,-1,-2);
            boolean all="all".equals(catalog.filter);
            TextView reset=button(all?"添加与管理游戏":"查看全部游戏","game:reset",
                    ()->{if(all)games.posterManagement();else games.posterFilter("all");});
            LayoutParams lp=new LayoutParams(-2,-2);lp.topMargin=gap;
            list.addView(reset,lp);
            rows.add(Collections.singletonList(reset));
            return;
        }
        String anchor=catalog.state.anchors.get(catalog.filter);
        if(anchor==null && catalog.initial!=null && catalog.control==0 && !"recent".equals(catalog.filter))
            anchor="game:card:"+catalog.initial.id;
        int index=0;
        for(int i=0;i<items.size();i++)if(tag(items.get(i)).equals(anchor)){index=i;break;}
        page(index,false);
    }

    private TextView label(String text,float ratio){
        TextView v=new TextView(host);
        v.setText(text);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);
        v.setTextColor(style.palette.textPrimary);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,unit*ratio*Math.max(1f,getResources().getConfiguration().fontScale));
        return v;
    }

    private TextView button(String text,String tag,Runnable action){
        TextView v=label(text,.29f);
        focus.accept(v,tag);
        v.setMinHeight(unit);v.setGravity(Gravity.CENTER);v.setPadding(gap,0,gap,0);
        v.setBackground(style.states(style.palette.surfaceRaised));
        if(!preview){
            v.setFocusableInTouchMode(false);
            v.setOnClickListener(clicked->action.run());
        }
        return v;
    }

    private void toolbar(){
        LinearLayout bar=new LinearLayout(host);
        if(!preview)bar.setTag("game:toolbar");
        addView(bar,-1,-2);
        rows.add(tabs);
        boolean other=true;
        for(int i=0;i<3;i++){
            String key=PosterGameCatalog.TV_KEYS[i];
            TextView tab=button(PosterGameCatalog.TV_NAMES[i],"game:category:"+key,()->{
                if(!key.equals(catalog.filter))games.posterFilter(key);
            });
            boolean active=key.equals(catalog.filter);
            if(active){other=false;tab.setTypeface(Typeface.DEFAULT_BOLD);}
            tab.setSelected(active);
            tabs.add(tab);
        }
        tabs.add(button("搜索","game:search",()->games.posterSearch(
                host.posterGames(library,new PosterGameCatalog.State()),true)));
        tabs.add(button("管理","game:configuration",()->games.posterManagement()));
        TextView menu=button("⋯",other?"game:category:"+catalog.filter:"game:view",this::options);
        menu.setSelected(other);
        menu.setContentDescription(other?"游戏来源，当前"+catalog.name():"游戏来源与显示方式");
        tabs.add(menu);
        for(View tab:tabs){
            tab.setBackground(style.states(0));
            bar.addView(tab,new LayoutParams(0,-2,1));
        }
    }

    private void detail(LinearLayout parent){
        LinearLayout left=new LinearLayout(host);
        left.setOrientation(VERTICAL);left.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams lp=new LayoutParams(0,-1,44);lp.rightMargin=gap*2;
        parent.addView(left,lp);
        info=new LinearLayout(host);info.setOrientation(VERTICAL);
        if(!preview){
            info.setOnClickListener(v->details());
            info.setOnLongClickListener(v->{more();return true;});
            info.setFocusable(false);
        }
        left.addView(info,-1,-2);
        art=new LinearLayout(host);
        info.addView(art,unit*3/2,unit*3/2);
        kind=label("",.26f);kind.setTextColor(style.palette.textSecondary);
        info.addView(kind,-1,-2);
        name=label("",.4f);name.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(name,-1,-2);
        LinearLayout actions=new LinearLayout(host);
        actions.setBaselineAligned(false);
        LayoutParams row=new LayoutParams(-1,-2);row.topMargin=gap;
        left.addView(actions,row);
        play=button("开始游戏","game:play",this::launch);
        play.setAutoSizeTextTypeUniformWithConfiguration(Math.round(unit*.2f),Math.round(unit*.3f),1,TypedValue.COMPLEX_UNIT_PX);
        heart=button("♡","game:favorite",this::toggle);
        heart.setTextSize(TypedValue.COMPLEX_UNIT_PX,unit*.44f);
        actions.addView(play,new LayoutParams(0,unit,1));
        LayoutParams fav=new LayoutParams(unit,unit);fav.leftMargin=gap;
        actions.addView(heart,fav);
        rows.add(Arrays.asList(play,heart));
    }

    @Override protected void onMeasure(int w,int h){
        if(info!=null){
            int room=MeasureSpec.getSize(h)-2*unit-2*gap;
            int labels=name.getLineHeight()+kind.getLineHeight();
            art.setVisibility(room>=labels+unit*3/2?VISIBLE:GONE);
            kind.setVisibility(room>=labels?VISIBLE:GONE);
        }
        super.onMeasure(w,h);
    }

    private static String tag(PosterGameCatalog.Row row){
        return row.file==null?PosterGameCatalog.tag(row.app):"game:card:"+row.file.id;
    }
    private String title(PosterGameList.Line card){return card.file==null?card.app.title:card.file.title;}
    private String type(PosterGameList.Line card){
        if(catalog.control!=0)return catalog.status(card.file,card.app);
        if(card.file!=null)return GameCenterUi.facts(card.file.platform,card.file.genre);
        return SectionApps.isEmulator(PosterGameCatalog.pkg(card.app))?"模拟器":"本机游戏";
    }
    private boolean favorite(PosterGameList.Line card){
        return card.file==null?catalog.favorite(card.app):library.favorite(card.file);
    }
    private void mark(PosterGameList.Line card){
        boolean on=favorite(card);
        card.heart.setText(on?"♥":"");
        card.setContentDescription(title(card)+"，"+type(card)+(on?"，已收藏":"")+"，长按查看选项");
        if(heart!=null && card==current){
            heart.setText(on?"♥":"♡");
            heart.setTextColor(on?0xffff637d:style.palette.textPrimary);
            heart.setContentDescription(on?"取消收藏":"收藏游戏");
        }
    }
    private void image(LinearLayout parent,PosterGameList.Line card){
        ImageView image=new ImageView(host);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setImageDrawable(new MaterialSymbol("games",style.palette.textPrimary,0,0,false));
        parent.addView(image,-1,-1);
        if(card.file!=null){
            if(!preview)games.gridCover(image,card.file);
        }else if(card.app.icon!=null){
            Drawable.ConstantState icon=card.app.icon.getConstantState();
            if(icon!=null)image.setImageDrawable(icon.newDrawable(getResources()));
        }
    }
    private void select(PosterGameList.Line card,boolean user){
        if(!preview){
            catalog.remember((String)card.getTag());
            games.posterApp=card.file==null;
            if(user && card.file!=null)games.consoleSelect(card.file);
        }
        if(current==card)return;
        if(current!=null)current.setSelected(false);
        current=card;card.setSelected(true);
        mark(card);
        if(grid)return;
        if(!preview)games.bindLaunchButton(null);
        kind.setText(type(card));name.setText(title(card));
        info.setContentDescription("游戏详情，"+title(card)+"，"+type(card));
        art.removeAllViews();image(art,card);
        if(!preview && card.file!=null)
            games.bindLaunchButton(new GameLaunchButton(card.file.id,play,kind,style));
    }

    private void page(int index,boolean focusFirst){
        if(!preview){
            games.clearPosterCards();
            games.cancelGridImages();
        }
        rows.subList(firstRow,rows.size()).clear();
        list.removeAllViews();viewport.scrollTo(0,0);
        int start=index/PAGE*PAGE,end=Math.min(items.size(),start+(preview?8:PAGE));
        int columns=grid?2:1;
        for(int i=start;i<end;i+=columns){
            LinearLayout line=new LinearLayout(host);
            LayoutParams lp=new LayoutParams(-1,-2);lp.topMargin=i==start?0:gap;
            list.addView(line,lp);
            List<View> controls=new ArrayList<>();
            rows.add(controls);
            for(int col=0;col<columns;col++){
                LayoutParams cell=new LayoutParams(0,grid?unit*2:unit,1);
                cell.leftMargin=col==0?0:gap;
                if(i+col>=end){line.addView(new Space(host),cell);continue;}
                PosterGameList.Line card=card(i+col);
                line.addView(card,cell);controls.add(card);
                if(i+col==index)select(card,false);
            }
        }
        if(!preview && items.size()>PAGE){
            LinearLayout pager=new LinearLayout(host);
            LayoutParams lp=new LayoutParams(-1,-2);lp.topMargin=gap;
            list.addView(pager,lp);
            List<View> buttons=new ArrayList<>();rows.add(buttons);
            if(start>0)buttons.add(button("上一页","game:previous",()->page(start-PAGE,true)));
            if(end<items.size())buttons.add(button("下一页","game:next",()->page(end,true)));
            for(View v:buttons)pager.addView(v,new LayoutParams(0,-2,1));
        }
        if(focusFirst)current.requestFocusFromTouch();
        else if(index!=start && !preview)viewport.post(()->{
            if(viewport.isAttachedToWindow() && !viewport.hasFocus())
                viewport.scrollTo(0,((View)current.getParent()).getTop());
        });
    }

    private PosterGameList.Line card(int index){
        PosterGameCatalog.Row item=items.get(index);
        TextView badge=label("",.3f);badge.setTextColor(0xffff637d);
        PosterGameList.Line card=new PosterGameList.Line(host,index,item.file,item.app,badge);
        focus.accept(card,tag(item));
        card.setBackground(style.states(style.palette.surface));
        LinearLayout content=new LinearLayout(host);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(gap*2,0,gap*2,0);
        card.addView(content,-1,-1);
        if(grid){
            LinearLayout box=new LinearLayout(host);
            content.addView(box,unit,unit);
            image(box,card);
        }
        TextView title=label(title(card),.3f);
        title.setPadding(grid?gap:0,0,gap,0);
        if(grid){title.setSingleLine(false);title.setMaxLines(2);}
        content.addView(title,new LayoutParams(0,-2,1));
        content.addView(badge);
        if(!grid)content.addView(label(" ›",.37f));
        mark(card);
        if(!preview){
            games.registerCard(card);
            card.setFocusableInTouchMode(false);
            OnFocusChangeListener prior=card.getOnFocusChangeListener();
            card.setOnFocusChangeListener((v,on)->{
                if(prior!=null)prior.onFocusChange(v,on);
                if(on)select(card,true);
            });
            card.setOnClickListener(v->{select(card,true);details();});
            card.setOnLongClickListener(v->{select(card,true);more();return true;});
        }
        return card;
    }

    private void launch(){
        if(current.file!=null)games.posterLaunch(grid?current:play,current.file);
        else host.openPosterGame(current.app);
    }
    private void toggle(){
        if(current.file!=null)library.toggle(current.file);else catalog.toggle(current.app);
        if("favorites".equals(catalog.filter) && !favorite(current))games.reloadPoster();
        else mark(current);
    }
    private void more(){
        if(current.file!=null)games.gameActions(current.file);else games.appActions(catalog,current.app);
    }
    private TextView option(GameCenterUi ui,GameCenterUi.Panel dialog,LinearLayout body,String text,Runnable action){
        TextView item=ui.action(text,()->{dialog.dismiss();action.run();});
        ui.addRow(body,item);
        return item;
    }
    private void details(){
        GameCenterUi ui=new GameCenterUi(host);
        GameCenterUi.Panel dialog=ui.new Panel(title(current),false);
        LinearLayout body=dialog.scrollBody();
        body.addView(ui.label(type(current)+current.exitHint(),14,true));
        View first=option(ui,dialog,body,"开始游戏",this::launch);
        option(ui,dialog,body,favorite(current)?"取消收藏":"加入收藏",this::toggle);
        option(ui,dialog,body,"更多操作",this::more);
        option(ui,dialog,body,"游戏管理",games::posterManagement);
        dialog.open(first);
    }
    private void options(){
        GameCenterUi ui=new GameCenterUi(host);
        GameCenterUi.Panel dialog=ui.new Panel("游戏选项",false);
        LinearLayout body=dialog.scrollBody();
        View first=option(ui,dialog,body,grid?"切换列表":"切换网格",games::toggleGrid);
        ui.addRow(body,ui.heading("按来源与操作方式筛选",16));
        List<String> keys=new ArrayList<>(Arrays.asList(PosterGameCatalog.TV_KEYS));
        List<String> labels=new ArrayList<>(Arrays.asList(PosterGameCatalog.TV_NAMES));
        if(RetroGames.player(host)!=null){
            Collections.addAll(keys,"FC","SFC","MD");
            Collections.addAll(labels,"FC · 红白机","SFC · 超任","MD · 世嘉");
        }
        Map<String,Integer> counts=catalog.controlCounts(games.controls());
        for(int i=3;i<keys.size();i++){
            String key=keys.get(i);
            boolean active=key.equals(catalog.filter);
            String count=counts.containsKey(key)?"  "+counts.get(key):"";
            TextView tab=option(ui,dialog,body,labels.get(i)+count+(active?"   ✓":""),()->{
                if(!active)games.posterFilter(key);
            });
            tab.setTag("game:category:"+key);
        }
        dialog.open(first);
    }

    boolean navigate(View from,int key){
        boolean down=key==KeyEvent.KEYCODE_DPAD_DOWN,up=key==KeyEvent.KEYCODE_DPAD_UP;
        if(tabs.contains(from)){
            if(down && current!=null)return current.requestFocusFromTouch();
            return false;
        }
        if(current==null)return false;
        if(!grid && (from==play || from==heart)){
            if(up)return tabs.get(0).requestFocusFromTouch();
            if(down || from==heart && key==KeyEvent.KEYCODE_DPAD_RIGHT)return current.requestFocusFromTouch();
            return false;
        }
        if(!grid && from==current && key==KeyEvent.KEYCODE_DPAD_LEFT)return play.requestFocusFromTouch();
        if(!down && !up)return false;
        for(int i=firstRow;i<rows.size();i++){
            int col=rows.get(i).indexOf(from);
            if(col<0)continue;
            if(up && i==firstRow){
                for(View tab:tabs)if(tab.isSelected())return tab.requestFocusFromTouch();
                return tabs.get(0).requestFocusFromTouch();
            }
            int next=i+(down?1:-1);
            if(next>=rows.size())return true;
            List<View> line=rows.get(next);
            return line.get(Math.min(col,line.size()-1)).requestFocusFromTouch();
        }
        return false;
    }
}
