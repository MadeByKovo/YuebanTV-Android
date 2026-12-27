package local.yueban.independent;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.BiConsumer;
import static local.yueban.independent.AmbientTokens.*;

/** Wide poster catalog. Stable game and app tags remain the host's restoration keys. */
final class PosterGameList {
    private final HomeActivity host;
    private final GameSection owner;
    private final AmbientStyle style;
    private final AmbientTokens t;
    private final PosterGameCatalog catalog;
    private final BiConsumer<View,String> decorate;
    private final List<List<View>> rows;
    private final List<View> cards=new ArrayList<>();
    private AmbientImmersive hero;
    private TextView title, type, extra, play, favorite, count, hint;
    private ImageView appIcon;
    private Line active;
    private final Port port;
    private final boolean eden;
    private final LinearLayout list;
    private static final String PLAY="game:play", STAR="game:favorite";

    PosterGameList(HomeActivity host,GameSection owner,AmbientStyle style,PosterGameCatalog catalog,
                   BiConsumer<View,String> decorate,List<List<View>> rows){
        this.host=host;this.owner=owner;this.style=style;this.t=style.tokens.gamePanel();
        this.catalog=catalog;this.decorate=decorate;this.rows=rows;
        eden=GameSection.edenInstalled(host);
        port=new Port(host,t);list=shelf();list.setOrientation(LinearLayout.VERTICAL);
        if(style.palette.isClassicGame()){opacity=255;return;}
        int value=(style.sampledChannel()?AUTO_ROW_REST:style.palette.dark?GAME_GLASS_DARK:GAME_GLASS)
                +(AmbientControlGlass.strength(host)-AmbientControlGlass.DEFAULT_STRENGTH)/3;
        opacity=Math.max(GAME_MIN_GLASS,Math.min(GAME_MAX_GLASS,value));
    }

    static final class Port extends ScrollView {
        private final int rowSize;
        View search;
        private boolean fromCard;
        void bindSearch(View button){
            search=button;
            View.OnFocusChangeListener prior=button.getOnFocusChangeListener();
            button.setOnFocusChangeListener((v,focused)->{
                if(!focused)fromCard=false;
                if(prior!=null)prior.onFocusChange(v,focused);
            });
        }
        java.util.function.IntPredicate shift;
        private Line initial;
        private void prepareViewport(int y) {
            if (getChildCount()==0) return;
            LinearLayout lines=(LinearLayout)getChildAt(0);
            if (lines.getChildCount()==0) return;
            int h=lines.getChildAt(0).getHeight();
            if (h<=0) return;
            int first=Math.max(0,y/h-2), end=Math.min(lines.getChildCount(),(y+getHeight()+h-1)/h+2);
            for(int i=first;i<end;i++) ((Line)lines.getChildAt(i)).prepare();
        }
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
            super.onLayout(changed,left,top,right,bottom);
            if(initial!=null && initial.getHeight()>0 && getHeight()>0){
                Line target=initial;
                initial=null;
                scrollTo(0,target.getTop()-(getHeight()-target.getHeight())/2);
            }
            prepareViewport(getScrollY());
        }
        @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){
            super.onScrollChanged(x,y,oldX,oldY);
            if(y!=oldY) prepareViewport(y);
        }
        Port(Context c,AmbientTokens tokens){
            super(c);
            rowSize=Math.max(1,Math.round(tokens.font(LIST_LINE)));
            setTag("game:shelf");setFocusable(false);setVerticalScrollBarEnabled(false);setScrollBarStyle(SCROLLBARS_INSIDE_INSET);
            setSmoothScrollingEnabled(false);
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int height=MeasureSpec.getSize(heightSpec);
            // Retain the row rhythm with one to six results, without moving the toolbar.
            if(getChildCount()>0 && ((LinearLayout)getChildAt(0)).getChildCount()<LIST_ROWS){
                height=Math.min(height,rowSize*((LinearLayout)getChildAt(0)).getChildCount());
                heightSpec=MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY);
            }
            if(height>0 && getChildCount()>0){
                LinearLayout lines=(LinearLayout)getChildAt(0);
                int visible=Math.min(LIST_ROWS,Math.max(1,Math.round(height/(float)rowSize)));
                int line=height/visible;
                for(int i=0;i<lines.getChildCount();i++){
                    View row=lines.getChildAt(i);
                    if(row.getLayoutParams().height!=line){
                        row.getLayoutParams().height=line;
                        row.forceLayout();
                        lines.forceLayout();
                    }
                }
            }
            super.onMeasure(widthSpec,heightSpec);
        }
        @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect){return 0;}
        @Override public boolean requestChildRectangleOnScreen(View child,Rect rect,boolean immediate){return false;}
        boolean navigate(View current,int key,GameSection owner,List<View> cards){
            String tag=String.valueOf(current.getTag());
            boolean up=key==KeyEvent.KEYCODE_DPAD_UP,down=key==KeyEvent.KEYCODE_DPAD_DOWN;
            boolean left=key==KeyEvent.KEYCODE_DPAD_LEFT,right=key==KeyEvent.KEYCODE_DPAD_RIGHT;
            if(!up&&!down&&!left&&!right)return false;
            View root=current.getRootView();
            View tab=root.findViewWithTag("game:category:"+(owner.posterState.filter==null
                    ?owner.library.filter():owner.posterState.filter));
            if(tab==null)tab=root.findViewWithTag("game:category:all");
            if(current instanceof Line){
                int n=((Line)current).index;
                if(left)return root.findViewWithTag(PLAY).requestFocus();
                if(right&&search!=null){
                    fromCard=search.requestFocus();
                    return fromCard;
                }
                if((up||down) && shift!=null && shift.test(n+(up?-1:1)))return true;
                if(up && n==0)return tab!=null && tab.requestFocus();
                int next=n+(up?-1:down?1:0);
                if(next>=0 && next<cards.size() && n!=next)cards.get(next).requestFocus();
                return true;
            }
            if(left && current==search && fromCard && owner.focusSelectedCard())return true;
            if(tag.equals(PLAY)||tag.equals(STAR)){
                if(up)return tab!=null && tab.requestFocus();
                if(down || right && tag.equals(STAR))return owner.focusSelectedCard();
            }
            if(down && (current==search||tag.startsWith("game:category:")||tag.equals("game:configuration")||tag.equals("game:view")||tag.equals("game:options")))
                return owner.focusSelectedCard();
            return false;
        }
    }
    static final class Line extends FrameLayout {
        final int index;
        final GameLibrary.Game file;
        final AppCatalog.Entry app;
        TextView heart;
        private Runnable bind;
        String exitHint(){
            // Only games launched through GameSection.openRetro use RetroSession.
            return file!=null && RetroGames.owned(file.id)?"      游戏中连按两次返回键退出":"";
        }
        // Offscreen rows keep their stable tags and focus targets. Create their child
        // views only when the viewport or a direct remote focus request needs them.
        private void prepare(){
            if(bind==null)return;
            Runnable task=bind;
            bind=null;
            task.run();
            // A fling can skip the overscan rows. Lay out a newly visible row now.
            if(getWidth()>0 && getHeight()>0){
                measure(MeasureSpec.makeMeasureSpec(getWidth(),MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(getHeight(),MeasureSpec.EXACTLY));
                layout(getLeft(),getTop(),getRight(),getBottom());
            }
        }
        @Override protected void onFocusChanged(boolean gain,int direction,Rect previous){
            if(gain)prepare();
            super.onFocusChanged(gain,direction,previous);
        }
        Line(Context c,int index,GameLibrary.Game file,AppCatalog.Entry app,TextView heart){
            super(c);this.index=index;this.file=file;this.app=app;this.heart=heart;
        }
    }
    private LinearLayout column(){
        LinearLayout col=new LinearLayout(host);col.setOrientation(LinearLayout.VERTICAL);return col;
    }
    private TextView label(String s,int size,int weight){
        TextView text=style.components.text(s,size,weight,style.palette.textPrimary);
        if(t!=style.tokens)text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,t.font(size));
        text.setMaxLines(1);text.setEllipsize(TextUtils.TruncateAt.END);return text;
    }
    // Only the focused row has a cast shadow. Draw it behind the rows so the list
    // bounds stay fixed while the selection moves between the first and last items.
    private final android.graphics.Paint cast=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private LinearLayout shelf(){
        return new LinearLayout(host){
            @Override protected void dispatchDraw(android.graphics.Canvas canvas){
                if(active!=null && active.isFocused()){
                    int inset=t.px(GAME_RAISED), gap=inset;
                    cast.setColor(style.sampledChannel() ? translucent(style.palette.surface,GAME_IDLE)
                            : style.palette.dark ? style.palette.surfaceRaised : style.palette.canvas);
                    cast.setShadowLayer(t.px(SHADOW),0,t.px(LIFT),translucent(style.palette.shade,GAME_CAST));
                    canvas.drawRoundRect(inset,active.getTop()+gap,getWidth()-inset,active.getBottom()-gap,
                            t.px(GAME_ROW_RADIUS),t.px(GAME_ROW_RADIUS),cast);
                }
                super.dispatchDraw(canvas);
            }
        };
    }
    private final int opacity;
    private Drawable rowSurface(int color,int side,int gap){
        return new InsetDrawable(plate(color,0,GAME_ROW_RADIUS),t.px(side),t.px(gap),t.px(side),t.px(gap));
    }
    private GradientDrawable plate(int fill,int edge,int radius){
        GradientDrawable bg=style.surface(fill,0);
        bg.setCornerRadius(t.px(radius));
        if(edge!=0)bg.setStroke(t.px(EDGE),edge);
        return bg;
    }
    private static final int COMMON=3;
    private void tintButton(TextView button,boolean tool){
        Palette p=style.palette;
        int[] pressed={android.R.attr.state_pressed},focus={android.R.attr.state_focused},idle={};
        StateListDrawable bg=new StateListDrawable();
        bg.addState(pressed,style.surface(p.selectedIndicator,0));
        bg.addState(focus,style.surface(p.focusRing,0));
        bg.addState(new int[]{android.R.attr.state_selected},style.surface(translucent(p.surfaceRaised,GAME_TAB_FILL),0));
        bg.addState(idle,style.surface(tool?translucent(p.surface,GAME_GLASS):0,0));
        button.setBackground(bg);
        button.setTextColor(new ColorStateList(new int[][]{pressed,focus,idle},
                new int[]{p.focusEdge,p.focusEdge,p.textPrimary}));
    }

    private TextView addTool(LinearLayout bar,List<View> tabs,String title,String id,
                             int width,boolean tool,boolean selected,Runnable action){
        TextView button=label(title,tool?GAME_TOOL_LABEL:LIST_TABS,selected?TITLE_WEIGHT:NORMAL_WEIGHT);
        decorate.accept(button,id);
        button.setGravity(Gravity.CENTER);
        button.setSelected(selected);
        button.setOnClickListener(v->action.run());
        tintButton(button,tool);
        // A larger font or a narrower HDMI viewport must not push management off screen.
        int px=android.util.TypedValue.COMPLEX_UNIT_PX;
        int max=Math.max(2,Math.round(t.font(tool?GAME_TOOL_LABEL:LIST_TABS)));
        button.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,max/3),max,1,px);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,t.px(tool?GAME_TOOL_HEIGHT:GALLERY_ACTION),width);
        if(!tabs.isEmpty())lp.setMarginStart(t.px(GAME_BAR_GAP));
        bar.addView(button,lp);tabs.add(button);
        return button;
    }

    private void toolbar(LinearLayout right){
        LinearLayout bar=new LinearLayout(host);
        if(owner.gridMode)bar.setBackground(style.surface(translucent(style.palette.surface,GALLERY_IDLE),0));
        bar.setTag("game:toolbar");bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(t.px(GAME_BAR_PAD),0,t.px(GAME_BAR_PAD),0);
        right.addView(bar,-1,t.px(LIST_HEAD));
        List<View> tabs=new ArrayList<>();
        String[] keys=PosterGameCatalog.TV_KEYS,names=PosterGameCatalog.TV_NAMES;
        int active=Arrays.asList(keys).indexOf(catalog.filter);
        for(int i=0;i<COMMON;i++){
            String key=keys[i];
            addTool(bar,tabs,names[i],"game:category:"+key,GAME_TAB,false,i==active,()->{
                if(!key.equals(catalog.filter))owner.posterFilter(key);
            });
        }
        boolean bySource=active<0 || active>=COMMON;
        String name=bySource?catalog.name():"来源";
        String id="game:category:"+(bySource?catalog.filter:"source");
        TextView source=addTool(bar,tabs,name+"  ▾",id,GAME_SOURCE,false,bySource,
                ()->sourceMenu(bar.findViewWithTag(id)));
        source.setContentDescription(bySource?"切换来源，当前"+name:"选择游戏来源");
        count=label("",GAME_PLATFORM,NORMAL_WEIGHT);
        count.setTag("game:position");count.setGravity(Gravity.CENTER);
        int max=Math.max(2,Math.round(t.font(GAME_PLATFORM)));
        count.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,max/3),max,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        bar.addView(count,new LinearLayout.LayoutParams(0,-1,LIST_TYPE));
        boolean files=!catalog.available.isEmpty() || !owner.library.all().isEmpty();
        if(files || !catalog.allApps.isEmpty())
            port.bindSearch(addTool(bar,tabs,"搜索",files?"game:options":"game:search",GAME_TAB,true,false,
                    ()->owner.posterSearch(host.posterGames(owner.library,new PosterGameCatalog.State()))));
        addTool(bar,tabs,files?"管理":owner.configurationLabel(),files?"game:configuration":"game:options",
                files?GAME_TAB:GAME_SOURCE,true,false,owner::posterManagement);
        addTool(bar,tabs,owner.gridMode?"列表":"网格","game:view",GAME_TAB,true,false,owner::toggleGrid);
        rows.add(tabs);
    }

    private void sourceMenu(TextView anchor){
        if(anchor==null || !anchor.isAttachedToWindow() || host.isFinishing())return;
        android.app.Dialog dialog=new android.app.Dialog(host);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.view.Window window=dialog.getWindow();
        RemoteInput.install(window);
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        LinearLayout menu=column();
        int pad=t.px(GAME_MENU_PAD);
        menu.setPadding(pad,pad,pad,pad);
        menu.setBackground(style.surface(translucent(style.palette.surface,GAME_MENU_FILL),0));
        String[] keys=PosterGameCatalog.TV_KEYS,names=PosterGameCatalog.TV_NAMES;
        if(RetroGames.player(host)!=null){
            keys=Arrays.copyOf(keys,keys.length+3);
            names=Arrays.copyOf(names,names.length+3);
            String[] extraKeys={"FC","SFC","MD"},extraNames={"FC · 红白机","SFC · 超任","MD · 世嘉"};
            for(int i=0;i<3;i++){
                keys[keys.length-3+i]=extraKeys[i];
                names[names.length-3+i]=extraNames[i];
            }
        }
        java.util.Map<String,Integer> counts=catalog.controlCounts(owner.controls());
        TextView first=null;
        for(int i=COMMON;i<keys.length;i++){
            String key=keys[i];
            boolean chosen=key.equals(catalog.filter);
            Integer total=counts.get(key);
            String caption=names[i]+(total==null?"":"  "+total)+(chosen?"   ✓":"");
            TextView option=label(caption,LIST_TABS,chosen?TITLE_WEIGHT:NORMAL_WEIGHT);
            if(total!=null){
                int max=Math.max(2,Math.round(t.font(LIST_TABS)));
                option.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1,max/2),max,1,android.util.TypedValue.COMPLEX_UNIT_PX);
            }
            option.setTag("game:source:"+key);option.setFocusable(true);option.setSelected(chosen);
            option.setGravity(Gravity.CENTER_VERTICAL);option.setPadding(t.px(PAD),0,t.px(PAD),0);
            option.setDefaultFocusHighlightEnabled(false);
            tintButton(option,false);
            option.setOnClickListener(v->{
                dialog.dismiss();
                if(!chosen)owner.posterFilter(key);
            });
            menu.addView(option,-1,t.px(GAME_MENU_LINE));
            if(chosen||first==null)first=option;
        }
        int[] xy=new int[2];anchor.getLocationInWindow(xy);
        int top=xy[1]+anchor.getHeight()+t.px(GAME_BAR_GAP);
        int room=anchor.getRootView().getHeight()-top;
        boolean overflow=room>0 && room<menu.getChildCount()*t.px(GAME_MENU_LINE)+2*pad;
        if(t!=style.tokens || overflow){
            ScrollView options=new ScrollView(host);
            options.addView(menu,-1,-2);
            dialog.setContentView(options);
        }else dialog.setContentView(menu);
        dialog.setCanceledOnTouchOutside(true);
        int width=t.px(GAME_MENU*Math.max(1f,t.fontScale));
        android.view.WindowManager.LayoutParams params=window.getAttributes();
        params.gravity=Gravity.TOP|Gravity.LEFT;
        params.x=Math.max(0,xy[0]+(anchor.getWidth()-width)/2);
        params.y=top;
        params.width=width;params.height=overflow?room:android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        window.setAttributes(params);
        View.OnAttachStateChangeListener cleanup=new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){}
            public void onViewDetachedFromWindow(View v){dialog.dismiss();}
        };
        anchor.addOnAttachStateChangeListener(cleanup);
        dialog.setOnDismissListener(d->{
            anchor.removeOnAttachStateChangeListener(cleanup);
            if(anchor.isAttachedToWindow())anchor.requestFocusFromTouch();
        });
        final View start=first;
        dialog.setOnShowListener(d->start.requestFocusFromTouch());
        dialog.setOnKeyListener((d,key,event)->{
            if(key!=KeyEvent.KEYCODE_DPAD_UP && key!=KeyEvent.KEYCODE_DPAD_DOWN)return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                int current=menu.indexOfChild(dialog.getCurrentFocus());
                int next=current+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1);
                if(current<0)start.requestFocusFromTouch();
                else if(next>=0 && next<menu.getChildCount())menu.getChildAt(next).requestFocusFromTouch();
            }
            return true;
        });
        dialog.show();
    }
    private void showPlatform(boolean file){
        if(file){
            Drawable symbol=new MaterialSymbol("games",style.palette.textPrimary,0,0,false);
            symbol.setBounds(0,0,t.px(GAME_SYMBOL),t.px(GAME_SYMBOL));
            type.setCompoundDrawables(symbol,null,null,null);
        }else type.setCompoundDrawables(null,null,null,null);
    }
    private void actionStyle(TextView action, boolean main){
        Palette p=style.palette;
        style.components.browseButton(action,true);
        action.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,t.font(GAME_ACTION));
        if(t!=style.tokens){
            action.setMinHeight(t.px(LIST_LINE));
            action.setPadding(t.px(PAD),0,t.px(PAD),0);
            action.setAutoSizeTextTypeUniformWithConfiguration(t.px(CAPTION),t.px(GAME_ACTION*t.fontScale),1,
                    android.util.TypedValue.COMPLEX_UNIT_PX);
        }
        int[] pressed={android.R.attr.state_pressed},focused={android.R.attr.state_focused},idle={};
        StateListDrawable states=new StateListDrawable();
        states.addState(pressed,style.surface(p.textPrimary,p.focusEdge));
        states.addState(focused,style.surface(p.focusRing,p.focusEdge));
        states.addState(idle,plate(translucent(main?p.surfaceRaised:p.surface,main?GAME_BUTTON_FILL:GAME_IDLE),
                translucent(p.focusEdge,GAME_EDGE),CARD_RADIUS));
        action.setBackground(states);
        action.setTextColor(new ColorStateList(new int[][]{pressed,focused,idle},
                new int[]{p.surfaceRaised,p.focusEdge,p.textPrimary}));
    }
    private boolean marked(Line row){return row.file==null?catalog.favorite(row.app):owner.library.favorite(row.file);}
    private void mark(Line row){
        boolean on=marked(row);row.heart.setText(on?"♥":"");favorite.setText(on?"♥ 已收藏":"♡ 收藏");
    }
    private void select(Line row){
        row.prepare();
        if(row!=active){
            owner.bindLaunchButton(null);
            if(active!=null)active.setSelected(false);
            active=row;row.setSelected(true);
            catalog.remember((String)row.getTag());
            count.setText((start+row.index+1)+" / "+ordered.size());
            mark(row);
            boolean file=row.file!=null;
            owner.posterApp=!file;
            showPlatform(file);
            owner.clearPosterHero(hero.artwork);
            android.graphics.drawable.Drawable icon=file?null:row.app.icon;
            if(icon!=null && icon.getConstantState()!=null)icon=icon.getConstantState().newDrawable(host.getResources());
            appIcon.setImageDrawable(icon);
            appIcon.setVisibility(icon==null?View.GONE:View.VISIBLE);
            if(file){
                GameLibrary.Game game=row.file;
                owner.consoleSelect(game);
                title.setText(game.title);
                type.setText("Switch".equals(game.platform) && eden ? "Switch · Eden" : GameCenterUi.facts(game.platform,game.genre));
                play.setText(owner.library.uri(game).isEmpty()?"＋ 关联游戏文件":"▶ 开始游戏");
                long last=owner.library.played(game);
                String summary=ConsoleGameCenter.excerpt(owner.library.overview(game),game.title,game.english);
                extra.setText(last>0?"上次游玩   "+new java.text.SimpleDateFormat("yyyy年M月d日  HH:mm",Locale.CHINA).format(new Date(last)):summary);
                hero.select(game.id);owner.hero(hero.artwork,game);
            }else{
                boolean emulator=SectionApps.isEmulator(PosterGameCatalog.pkg(row.app));
                title.setText(row.app.title);type.setText(emulator?"模拟器":"本机游戏");
                play.setText(emulator?"打开模拟器":"▶ 开始游戏");hero.select(null);
                long last=catalog.appTime(row.app);
                extra.setText(last>0?"上次打开   "+new java.text.SimpleDateFormat("yyyy年M月d日  HH:mm",Locale.CHINA).format(new Date(last))
                        :emulator?"进入 "+row.app.title+" 后选择游戏":"");
            }
            extra.setVisibility(extra.length()==0?View.GONE:View.VISIBLE);
            hint.setText("↑ ↓  选择      ←  操作      →  搜索      确认  打开"
                    +(catalog.control==0?"      长按确认  选项":"      长按确认  标记操作方式")+row.exitHint());
            if(file)owner.bindLaunchButton(new GameLaunchButton(row.file.id,play,hint,style));
            if(port.initial==null)style.motion.updateHeroText(title,type,extra);
        }
        if(port.initial!=null)port.initial=row;
        else {port.removeCallbacks(reveal);port.post(reveal);}
    }
    private final Runnable reveal=this::reveal;
    private void reveal(){
        if(active==null || !port.isAttachedToWindow() || port.getHeight()==0)return;
        int y=active.getTop()-(port.getHeight()-active.getHeight())/2;
        style.motion.scroll(port,false,y);
    }
    private void launch(Line row){
        if(row.file!=null)owner.posterLaunch(row,row.file);else host.openPosterGame(row.app);
    }
    private void add(GameLibrary.Game game, AppCatalog.Entry app){
        int n=cards.size();
        boolean file=game!=null;
        String tag=file?"game:card:"+game.id:PosterGameCatalog.tag(app);
        String name=file?game.title:app.title;
        String source=file?game.platform+(game.editions.isEmpty()?"":" · "+game.editions.size()+" 版"):SectionApps.isEmulator(PosterGameCatalog.pkg(app))?"模拟器":"本机游戏";
        Line row=new Line(host,n,game,app,null);
        row.setTag(tag);
        row.setFocusable(true);
        row.setDefaultFocusHighlightEnabled(false);
        row.setContentDescription(name+"，"+source+(catalog.control==0?"":"，"+catalog.status(game,app)));
        row.setOnClickListener(v->{select(row);launch(row);});
        row.setOnLongClickListener(v->{
            select(row);
            if(file)owner.gameActions(game);else owner.appActions(catalog,app);
            return true;
        });
        row.bind=()->bindLine(row,tag,name,source);
        list.addView(row,-1,t.px(LIST_LINE));cards.add(row);owner.registerCard(row);
    }
    private void bindLine(Line row,String tag,String name,String source){
        TextView heart=label("",LABEL,NORMAL_WEIGHT);heart.setGravity(Gravity.CENTER);
        row.heart=heart;
        decorate.accept(row,tag);
        Palette p=style.palette;
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},rowSurface(p.canvas,GAME_ROW_INSET,GAME_ROW_GAP));
        int edge=style.sampledChannel()||p.isClassicGame()?p.focusRing:p.dark?translucent(p.focusRing,GAME_FOCUS_DARK):0;
        // Keep the focused title readable even over a white video frame.
        boolean sampledDark=style.sampledChannel() && p.dark;
        int focusColor=sampledDark ? p.surface : p.surfaceRaised;
        int focusFill=style.sampledChannel() && !p.dark ? AUTO_ROW_FOCUS : GAME_FOCUS;
        int raised=t.px(GAME_RAISED);
        states.addState(new int[]{android.R.attr.state_focused},new InsetDrawable(
                plate(translucent(focusColor,focusFill),edge,GAME_ROW_RADIUS),raised));
        states.addState(new int[]{android.R.attr.state_selected},
                rowSurface(translucent(p.surfaceRaised,Math.max(GAME_BUTTON_FILL,opacity)),GAME_ROW_INSET,GAME_ROW_GAP));
        states.addState(new int[0],rowSurface(translucent(p.surface,opacity),GAME_ROW_INSET,GAME_ROW_GAP));
        row.setBackground(states);
        row.setPadding(0,0,0,0);
        LinearLayout content=new LinearLayout(host);content.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption=label(name,LIST_LABEL,NORMAL_WEIGHT);
        caption.setTag("game:name");
        content.addView(caption,new LinearLayout.LayoutParams(0,-1,1));
        if(catalog.control!=0||"all".equals(catalog.filter)||"recent".equals(catalog.filter)||"favorites".equals(catalog.filter)){
            TextView platform=label(catalog.control==0?source:catalog.status(row.file,row.app),CAPTION,NORMAL_WEIGHT);platform.setGravity(Gravity.CENTER);
            platform.setTextColor(style.sampledChannel()?style.galleryMuted():p.textPrimary);
            content.addView(platform,t.px(LIST_TYPE),-1);
        }
        heart.setTextColor(p.textPrimary);
        heart.setText(marked(row)?"♥":"");content.addView(heart,t.px(LIST_HEART),-1);
        content.setPadding(t.px(GAME_GUTTER),0,t.px(LIST_LEAD),0);row.addView(content,-1,-1);
        // Only the actual focus gets a play mark. The selection remains visible on the left.
        TextView pointer=label("▶",GAME_CURSOR,NORMAL_WEIGHT);
        pointer.setTag("game:cursor");
        pointer.setGravity(Gravity.CENTER);
        pointer.setTextColor(p.focusRing);
        FrameLayout.LayoutParams cursor=new FrameLayout.LayoutParams(t.px(GAME_SYMBOL),t.px(GAME_SYMBOL),Gravity.END|Gravity.CENTER_VERTICAL);
        cursor.rightMargin=t.px(GAME_GUTTER);row.addView(pointer,cursor);pointer.setVisibility(View.INVISIBLE);
        View.OnFocusChangeListener base=row.getOnFocusChangeListener();
        row.setOnFocusChangeListener((v,on)->{
            if(base!=null)base.onFocusChange(v,on);
            pointer.setVisibility(on?View.VISIBLE:View.INVISIBLE);
            caption.setTypeface(null,on?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL);
            float from=content.getScaleX(),to=on&&!style.motion.instant()?GAME_ZOOM:1f;
            style.motion.run(content,(on?Motion.FOCUS_IN:Motion.FOCUS_OUT).ms,f->{
                float size=AmbientMotion.mix(from,to,f);
                content.setScaleX(size);content.setScaleY(size);
            },null);
            if(on)select(row);
            list.invalidate();
        });

    }
    // Limit native views for large ROM collections. Keep global tags and position across windows.
    private List<PosterGameCatalog.Row> ordered;
    private int start;
    private static final int WINDOW=72;
    private void populate(int index){
        start=Math.max(0,Math.min(index-WINDOW/2,ordered.size()-WINDOW));
        active=null;
        list.removeAllViews();
        cards.clear();
        owner.clearPosterCards();
        for(int i=start;i<Math.min(ordered.size(),start+WINDOW);i++){
            PosterGameCatalog.Row row=ordered.get(i);
            add(row.file,row.app);
        }
        int center=index-start;
        int first=Math.max(0,Math.min(center-LIST_ROWS,cards.size()-2*LIST_ROWS));
        for(int i=first;i<Math.min(cards.size(),first+2*LIST_ROWS);i++)((Line)cards.get(i)).prepare();
    }
    private boolean shift(int next){
        int index=start+next;
        if(index<0 || index>=ordered.size())return false;
        if((next>=LIST_ROWS || start==0) && (next<cards.size()-LIST_ROWS || start+cards.size()==ordered.size()))return false;
        style.motion.cancel(port);
        port.removeCallbacks(reveal);
        populate(index);
        Line line=(Line)cards.get(index-start);
        select(line);
        line.requestFocus();
        return true;
    }
    static void fitFooter(TextView view,AmbientTokens tokens){
        if(tokens.stackedGame()){
            view.setSingleLine(false);
            view.setMaxLines(2);
            view.setAutoSizeTextTypeUniformWithConfiguration(tokens.px(GAME_BAR_PAD),tokens.px(LIST_NOTE),1,
                    android.util.TypedValue.COMPLEX_UNIT_PX);
        }
    }
    void render(LinearLayout body, AmbientImmersive stage,GameLibrary.Game initial){
        hero=stage;hero.listMode();
        LinearLayout split=new LinearLayout(host);split.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams content=new LinearLayout.LayoutParams(-1,0,1);
        content.topMargin=t.px(GALLERY_TOOL);
        boolean stacked=t.stackedGame();
        if(stacked)split.setOrientation(LinearLayout.VERTICAL);
        body.addView(split,content);
        if(owner.gridMode){
            LinearLayout full=column();
            int pad=t.px(GAME_INSET);
            full.setPadding(pad,pad,pad,pad);
            split.addView(full,-1,-1);
            toolbar(full);
            PosterGameGrid grid=new PosterGameGrid(host,owner,style,catalog,decorate,count);
            full.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
            grid.bind(rows,initial);
            return;
        }
        if(stacked)hero.artwork.getLayoutParams().height=t.px(LIST_PREVIEW/Math.max(1f,t.fontScale));
        split.addView(hero,stacked?new LinearLayout.LayoutParams(-1,t.px(GAME_STACK_HERO))
                :new LinearLayout.LayoutParams(0,-1,LIST_LEFT));
        LinearLayout info=hero.content;info.setTag("game:hero");
        info.setPadding(t.px(GAME_HERO_PAD),0,t.px(GAME_HERO_PAD),stacked?t.px(PAD):t.px(GALLERY_TOOL));
        appIcon=new ImageView(host);appIcon.setTag("game:app-icon");
        appIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);appIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams iconBox=new LinearLayout.LayoutParams(t.px(GAME_APP_ICON),t.px(GAME_APP_ICON));
        iconBox.bottomMargin=t.px(PAD);info.addView(appIcon,iconBox);
        type=label("",GAME_PLATFORM,TITLE_WEIGHT);type.setTag("game:platform-label");
        type.setCompoundDrawablePadding(t.px(GAME_INSET));info.addView(type);
        title=label("",LIST_TITLE,TITLE_WEIGHT);GameCenterUi.fitTitle(title,t!=style.tokens);
        if(t!=style.tokens)title.setAutoSizeTextTypeUniformWithConfiguration(t.px(LIST_LABEL),t.px(LIST_TITLE),1,
                android.util.TypedValue.COMPLEX_UNIT_PX);
        title.setPadding(0,t.px(PAD),0,t.px(PAD));info.addView(title);
        extra=label("",LIST_NOTE,NORMAL_WEIGHT);extra.setTag("game:detail");
        if(style.sampledChannel())extra.setTextColor(style.galleryMuted());
        extra.setMaxLines(2);extra.setPadding(0,0,0,t.px(PAD));info.addView(extra);
        LinearLayout actions=new LinearLayout(host);
        style.components.addHeroActions(info,actions,false);
        play=owner.button("▶ 开始游戏",PLAY,()->{if(active.file!=null)owner.posterLaunch(play,active.file);else host.openPosterGame(active.app);});
        favorite=owner.button("♡ 收藏",STAR,()->{
            if(active.file==null)catalog.toggle(active.app);else owner.library.toggle(active.file);
            if("favorites".equals(catalog.filter))owner.reloadPoster();else mark(active);
        });
        actionStyle(play,true);actionStyle(favorite,false);
        if(t==style.tokens)actions.addView(play);
        else actions.addView(play,new LinearLayout.LayoutParams(0,t.px(LIST_LINE),GAME_SOURCE));
        LinearLayout.LayoutParams secondary=new LinearLayout.LayoutParams(-2,-2);
        if(t!=style.tokens)secondary=new LinearLayout.LayoutParams(0,t.px(LIST_LINE),LIST_TYPE);
        secondary.setMarginStart(t.px(GAME_BUTTON_GAP));
        actions.addView(favorite,secondary);
        // The controls stay anchored to the same column even for a short or empty collection.
        LinearLayout right=column();
        right.setTag("game:glass");
        int inset=t.px(GAME_INSET);
        right.setPadding(inset,inset,inset,inset);
        LinearLayout.LayoutParams box=stacked?new LinearLayout.LayoutParams(-1,0,1)
                :new LinearLayout.LayoutParams(0,-1,LIST_RIGHT);
        box.topMargin=t.px(GAME_BAR_TOP);box.bottomMargin=t.px(GAME_BAR_GAP);box.rightMargin=t.px(PAD);
        if(stacked)box.leftMargin=box.rightMargin;
        split.addView(right,box);
        toolbar(right);
        if(catalog.files.isEmpty() && catalog.apps.isEmpty()){
            title.setText(catalog.empty());type.setVisibility(View.GONE);actions.setVisibility(View.GONE);
            play.setVisibility(View.GONE);favorite.setVisibility(View.GONE);
            switch(catalog.filter){
                case GameControls.PAD:case GameControls.REMOTE:case GameControls.UNKNOWN:
                    count.setText("0 / 0");extra.setText(catalog.controlHint());break;
                case "favorites":extra.setText("在游戏列表按左键，再选择「收藏」。");break;
                case "recent":extra.setText("从悦伴打开游戏或模拟器后，就会显示在这里。");break;
                case "local":extra.setText("安装在本机的游戏应用会显示在这里。");break;
                case "emulator":extra.setText("安装并显示模拟器应用后，即可从这里打开。");break;
                default:extra.setText("通过「"+(!catalog.available.isEmpty() || !owner.library.all().isEmpty()?"管理":owner.configurationLabel())+"」添加或重新扫描游戏目录。");
            }
            return;
        }
        hint=label("",LIST_NOTE,NORMAL_WEIGHT);hint.setTextColor(style.footerInk());
        fitFooter(hint,t);
        hint.setPadding(t.px(GAME_HERO_PAD),0,0,0);body.addView(hint,-1,t.px(LIST_FOOT));
        port.addView(list,-1,-2);
        ordered=catalog.ordered(owner.library);
        String anchor=catalog.state.anchors.get(catalog.filter);
        if(anchor==null && catalog.control==0 && !"recent".equals(catalog.filter) && initial!=null)anchor="game:card:"+initial.id;
        int selected=0;
        for(int i=0;i<ordered.size();i++){
            PosterGameCatalog.Row row=ordered.get(i);
            if((row.file==null?PosterGameCatalog.tag(row.app):"game:card:"+row.file.id).equals(anchor)){selected=i;break;}
        }
        populate(selected);
        port.initial=(Line)cards.get(selected-start);
        if(ordered.size()>WINDOW)port.shift=this::shift;
        right.addView(port,new LinearLayout.LayoutParams(-1,0,1));
        port.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,or,ob)->{
            int height=b-top;
            if(height<=0 || ob==ot || height==ob-ot)return;
            port.removeCallbacks(reveal);port.post(reveal);
        });
        rows.add(Arrays.asList(play,favorite));rows.add(cards);
        select((Line)cards.get(selected-start));
    }
}
