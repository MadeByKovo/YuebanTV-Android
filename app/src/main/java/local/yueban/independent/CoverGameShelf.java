package local.yueban.independent;

import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.*;
import java.util.*;
import static android.widget.LinearLayout.LayoutParams;

/** A touch library on the folded local panel. No TV hero or permanently visible key legend. */
final class CoverGameShelf {
    private static final int PAGE=24;
    private final HomeActivity host;
    private final MaterialHome home;
    private final GameSection games;
    private final MaterialStyle style;
    private final LinearLayout content;
    private final ScrollView scroll;
    private final List<List<View>> rows=new ArrayList<>();
    private final TextView mode;
    final TextView category;
    private PosterGameCatalog catalog;
    private List<PosterGameCatalog.Row> items;
    private int start;
    private boolean list;
    private static final String LIST_PREF="cover_games_list";

    CoverGameShelf(HomeActivity host,MaterialHome home,LinearLayout body,GameSection games){
        this.host=host;this.home=home;this.games=games;
        style=home.style;
        list=home.position.offsets.getOrDefault(LIST_PREF,0)!=0;
        LinearLayout tools=new GameTools();
        tools.setTag("game:toolbar");
        body.addView(tools,new LayoutParams(-1,-2));
        rows.add(new ArrayList<>());
        category=action(tools,"","game:category:all",this::chooseFilter,1);
        category.setSingleLine(false);
        category.setMaxLines(2);
        action(tools,"搜索","game:search",()->games.posterSearch(host.posterGames(games.library,new PosterGameCatalog.State()),true),1);
        action(tools,"管理","game:configuration",games::posterManagement,1);
        mode=action(tools,"","game:view",()->{
            list=!list;
            home.position.offsets.put(LIST_PREF,list?1:0);
            display(anchor(),false);
        },1);
        scroll=new ScrollView(host);
        scroll.setTag("game:shelf");scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(false);
        content=home.column();
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        body.addView(scroll,new LayoutParams(-1,0,1));
        refresh();
    }
    private int px(int value){return home.cover.px(value);}
    // Size from the actual game pane, after the window insets and the rail.
    // Keep the same buttons (and their focus) when the pane changes width.
    private final class GameTools extends LinearLayout {
        private int columns,gap;
        GameTools(){super(host);}
        @Override protected void onMeasure(int ws,int hs){
            int width=MeasureSpec.getSize(ws);
            int min=px(100);
            int label=(int)Math.ceil(mode.getPaint().measureText("列表"))+px(8);
            int slot=Math.max(min,label);
            int first=Math.max(min,(int)Math.ceil(category.getPaint().measureText(category.getText().toString()))+px(6));
            gap=Math.min(px(12),Math.max(px(3),(width-first-3*slot)/3));
            columns=width>=first+3*slot+3*gap?4:2;
            if(columns==2)gap=px(10);
            int usable=width-gap*(columns-1);
            int regular=columns==2?usable/2:Math.min((usable-first)/3,Math.max(slot,Math.round(usable/4.65f)));
            int height=px(104);
            for(int i=0;i<getChildCount();i++){
                View button=getChildAt(i);
                int size=i%columns==0?usable-(columns-1)*regular:regular;
                button.measure(MeasureSpec.makeMeasureSpec(Math.max(0,size),MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                height=Math.max(height,button.getMeasuredHeight());
            }
            for(int i=0;i<getChildCount();i++){
                View button=getChildAt(i);
                if(button.getMeasuredHeight()!=height)
                    button.measure(MeasureSpec.makeMeasureSpec(button.getMeasuredWidth(),MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width,columns==2?height*2+gap:height);
        }
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
            int x=0;
            for(int i=0;i<getChildCount();i++){
                View button=getChildAt(i);
                if(i%columns==0)x=0;
                int y=i/columns*(button.getMeasuredHeight()+gap);
                button.layout(x,y,x+button.getMeasuredWidth(),y+button.getMeasuredHeight());
                x+=button.getMeasuredWidth()+gap;
            }
        }
    }
    private TextView text(String name,int size){
        TextView label=new TextView(host);
        label.setGravity(Gravity.CENTER);label.setText(name);
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size)*Math.max(1f,host.getResources().getConfiguration().fontScale));
        label.setTextColor(style.text);label.setSingleLine();label.setEllipsize(TextUtils.TruncateAt.END);
        label.setIncludeFontPadding(false);
        return label;
    }
    private LinearLayout row(LinearLayout parent,String tag,int top){
        LinearLayout line=new LinearLayout(host);
        line.setGravity(Gravity.CENTER_VERTICAL);
        if(tag!=null)line.setTag(tag);
        LayoutParams params=new LayoutParams(-1,-2);params.topMargin=px(top);
        parent.addView(line,params);rows.add(new ArrayList<>());
        return line;
    }
    private void add(LinearLayout line,View item,String tag,float weight){
        item.setTag(tag);item.setDefaultFocusHighlightEnabled(false);
        item.setFocusable(true);item.setFocusableInTouchMode(false);
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},home.cover.surface(style.focus,true));
        bg.addState(new int[]{android.R.attr.state_focused},home.cover.surface(style.focus,true));
        bg.addState(new int[]{},home.cover.surface(style.card,false));
        item.setBackground(bg);
        LayoutParams cell=new LayoutParams(0,-2,weight);
        if(line.getChildCount()>0)cell.leftMargin=px(12);
        line.addView(item,cell);rows.get(rows.size()-1).add(item);
    }
    private TextView action(LinearLayout line,String name,String tag,Runnable run,float weight){
        TextView button=text(name,29);
        button.setMinHeight(px(104));
        button.setOnClickListener(v->run.run());
        add(line,button,tag,weight);
        return button;
    }
    private void chooseFilter(){
        List<String> keys=new ArrayList<>(Arrays.asList(PosterGameCatalog.TV_KEYS));
        List<String> names=new ArrayList<>(Arrays.asList(PosterGameCatalog.TV_NAMES));
        if(RetroGames.player(host)!=null){
            Collections.addAll(keys,"FC","SFC","MD");
            Collections.addAll(names,"FC · 红白机","SFC · 超任","MD · 世嘉");
        }
        Map<String,Integer> counts=catalog.controlCounts(games.controls());
        GameCenterUi ui=new GameCenterUi(host);
        GameCenterUi.Panel dialog=ui.new Panel("游戏分类",false);
        LinearLayout options=dialog.scrollBody();
        View active=null;
        for(int i=0;i<keys.size();i++){
            String id=keys.get(i);
            boolean current=id.equals(catalog.filter);
            String count=counts.containsKey(id)?"  "+counts.get(id):"";
            TextView entry=ui.action(names.get(i)+count+(current?"   ✓":""),()->{
                dialog.dismiss();
                if(!id.equals(catalog.filter)){
                    games.posterState.filter=id;
                    games.posterState.card=null;
                    refresh();
                }
                category.requestFocusFromTouch();
            });
            entry.setMinHeight(px(104));
            entry.setTag("game:category:"+id);
            ui.addRow(options,entry);
            if(current)active=entry;
        }
        dialog.open(active);
    }
    private void refresh(){
        catalog=host.posterGames(games.library,games.posterState);
        items=catalog.ordered(games.library);
        category.setText(catalog.name()+" ▾");
        category.setContentDescription("游戏分类，当前"+catalog.name());
        display(anchor(),false);
    }
    private static String tag(PosterGameCatalog.Row item){
        return item.file==null?PosterGameCatalog.tag(item.app):"game:card:"+item.file.id;
    }
    private int anchor(){
        String key=catalog.state.anchors.get(catalog.filter);
        if(key==null && catalog.initial!=null && catalog.control==0 && !"recent".equals(catalog.filter))
            key="game:card:"+catalog.initial.id;
        for(int i=0;i<items.size();i++)if(tag(items.get(i)).equals(key))return i;
        return 0;
    }
    private void display(int index,boolean focus){
        mode.setText(list?"网格":"列表");
        games.clearPosterCards();games.cancelGridImages();
        content.removeAllViews();rows.subList(1,rows.size()).clear();
        scroll.scrollTo(0,0);
        if(items.isEmpty()){
            TextView empty=text(catalog.empty(),30);
            empty.setSingleLine(false);empty.setGravity(Gravity.CENTER);
            empty.setMinHeight(px(180));
            content.addView(empty,-1,-2);
            return;
        }
        int cols=list || items.size()==1?1:2;
        start=index/PAGE*PAGE;
        int end=Math.min(start+PAGE,items.size());
        LinearLayout line=null;
        for(int i=start;i<end;i++){
            if(i%cols==0)line=row(content,null,14);
            tile(line,i);
        }
        if((end-start)%cols!=0){
            LayoutParams half=new LayoutParams(0,1,1);half.leftMargin=px(12);
            line.addView(new Space(host),half);
        }
        if(items.size()>PAGE){
            LinearLayout pages=row(content,null,14);
            if(start>0)action(pages,"上一页","game:previous",()->display(start-PAGE,true),1);
            if(end<items.size())action(pages,"下一页","game:next",()->display(end,true),1);
        }
        View selected=content.findViewWithTag(tag(items.get(index)));
        if(focus)selected.requestFocusFromTouch();
        else if(index!=start)scroll.post(()->{
            if(selected.isAttachedToWindow() && scroll.getHeight()>0 && !scroll.hasFocus())
                scroll.scrollTo(0,((View)selected.getParent()).getTop());
        });
    }
    private void select(PosterGameList.Line card){
        String key=(String)card.getTag();
        catalog.remember(key);games.posterApp=card.file==null;
        if(card.file!=null)games.consoleSelect(card.file);
        home.position.tag=key;home.position.last.put("games",key);
    }
    private void tile(LinearLayout row,int index){
        boolean single=items.size()==1 && !list;
        boolean horizontal=list || single;
        PosterGameCatalog.Row entry=items.get(index);
        boolean file=entry.file!=null;
        String name=file?entry.file.title:entry.app.title;
        String kind=file?entry.file.platform:SectionApps.isEmulator(PosterGameCatalog.pkg(entry.app))?"模拟器":"本机游戏";
        boolean favorite=file?games.library.favorite(entry.file):catalog.favorite(entry.app);
        String detail=catalog.control==0?kind:catalog.status(entry.file,entry.app);
        TextView platform=text((favorite?"♥  ":"")+detail,single?29:26);
        platform.setSingleLine(false);platform.setMaxLines(2);
        platform.setTextColor(style.secondary);
        PosterGameList.Line card=new PosterGameList.Line(host,index,entry.file,entry.app,platform);
        add(row,card,tag(entry),1);
        card.getLayoutParams().height=LayoutParams.MATCH_PARENT;
        games.registerCard(card);
        card.setContentDescription(name+"，"+detail+(favorite?"，已收藏":"")+"，长按查看选项");
        LinearLayout stack=home.toolbar();
        stack.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        stack.setGravity(Gravity.CENTER);
        int inset=px(single?20:12),vertical=px(single?22:14);
        stack.setPadding(inset,vertical,inset,vertical);
        card.addView(stack,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
        ImageView image=new ImageView(host);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setImageDrawable(new MaterialSymbol("games",style.icon,style.card,style.card,false));
        int size=px(single?120:list?86:96);
        stack.addView(image,new LayoutParams(size,size));
        if(file)games.gridCover(image,entry.file);
        else if(entry.app.icon!=null){
            Drawable.ConstantState icon=entry.app.icon.getConstantState();
            image.setImageDrawable(icon==null?entry.app.icon:icon.newDrawable(host.getResources()));
        }
        LinearLayout labels=home.column();
        LayoutParams lp=horizontal?new LayoutParams(0,-2,1):new LayoutParams(-1,-2);
        if(horizontal)lp.leftMargin=px(20);else lp.topMargin=px(6);
        stack.addView(labels,lp);
        TextView title=text(name,single?35:30);
        title.setSingleLine(false);title.setMaxLines(2);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTag("game:name");
        if(horizontal){title.setGravity(Gravity.START);platform.setGravity(Gravity.START);}
        labels.addView(title,-1,-2);labels.addView(platform,-1,-2);
        card.setOnFocusChangeListener((v,on)->{if(on)select(card);});
        card.setOnClickListener(v->{select(card);if(file)games.posterLaunch(card,entry.file);else host.openPosterGame(entry.app);});
        card.setOnLongClickListener(v->{
            select(card);
            if(file)games.gameActions(entry.file);else games.appActions(catalog,entry.app);
            return true;
        });
    }
    boolean move(View from,int key){
        int vertical=key==KeyEvent.KEYCODE_DPAD_DOWN?1:key==KeyEvent.KEYCODE_DPAD_UP?-1:0;
        List<List<View>> lines=rows;
        if(mode.getTop()!=category.getTop()){
            lines=new ArrayList<>(rows);
            lines.set(0,rows.get(0).subList(0,2));
            lines.add(1,rows.get(0).subList(2,4));
        }
        for(int i=0;i<lines.size();i++){
            List<View> line=lines.get(i);
            int col=line.indexOf(from);
            if(col<0)continue;
            if(vertical==0){
                col+=key==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1;
                if(col<0)return home.findViewWithTag("material:nav-games").requestFocusFromTouch();
                if(col>=line.size())return true;
            }else{
                int next=i+vertical;
                if(next<0)return home.findViewWithTag("material:quick").requestFocusFromTouch();
                if(next>=lines.size())return true;
                line=lines.get(next);col=Math.min(col,line.size()-1);
            }
            return line.get(col).requestFocusFromTouch();
        }
        return false;
    }
}
