package local.yueban.independent;

import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import static local.yueban.independent.AmbientTokens.*;

/** One bounded page, using the same anchors, file associations and launch path as the list. */
final class PosterGameGrid extends LinearLayout {
    private final HomeActivity host;
    private final GameSection owner;
    private final AmbientStyle style;
    private final AmbientTokens t;
    private final PosterGameCatalog catalog;
    private final BiConsumer<View,String> decorate;
    private final List<PosterGameCatalog.Row> games;
    private final List<View> tiles=new ArrayList<>();
    private final TextView position;
    private final LinearLayout page;
    private final TextView footer;
    private final int columns,rowCount,capacity;
    // A short final row can clamp several columns to its last tile.
    // Remember the starting column only until another tile is selected.
    private int returnColumn=-1;
    private int start;
    private PosterGameList.Line active;
    private float origin;
    private boolean dragging;

    PosterGameGrid(HomeActivity host,GameSection owner,AmbientStyle style,PosterGameCatalog catalog,
                   BiConsumer<View,String> decorate,TextView position){
        super(host);this.host=host;this.owner=owner;this.style=style;this.catalog=catalog;
        this.t=style.tokens.gamePanel();this.decorate=decorate;this.position=position;
        columns=(t.stackedGame()?GAME_STACK_COLUMNS:GAME_COLUMNS)-(ResponsiveLayout.from(host).fontScale>1.25f?1:0);
        rowCount=t.stackedGame()?GAME_STACK_ROWS:GAME_ROWS;
        capacity=columns*rowCount;
        games=catalog.ordered(owner.library);
        setTag("game:shelf");setOrientation(VERTICAL);setFocusable(false);
        page=new LinearLayout(host);page.setOrientation(VERTICAL);
        addView(page,new LayoutParams(-1,0,1));
        footer=text("",LIST_NOTE,NORMAL_WEIGHT);
        PosterGameList.fitFooter(footer,t);
        footer.setTextColor(style.footerInk());addView(footer,-1,t.px(t.stackedGame()?LIST_FOOT:GALLERY_TOOL));
    }
    // The grid replaces the list's AmbientImmersive, including for an empty filter.
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(host.immersiveBackdrop()!=null)style.showGallery(true);
    }
    @Override protected void onDetachedFromWindow(){
        style.showGallery(false);
        super.onDetachedFromWindow();
    }
    private TextView text(String label,int size,int weight){
        TextView v=style.components.text(label,size,weight,style.palette.textPrimary);
        if(t!=style.tokens)v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,t.font(size));
        v.setGravity(Gravity.CENTER);v.setMaxLines(1);v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
    private static String key(PosterGameCatalog.Row row){
        return row.file==null?PosterGameCatalog.tag(row.app):"game:card:"+row.file.id;
    }
    void bind(List<List<View>> rows,GameLibrary.Game initial){
        if(games.isEmpty()){
            position.setText("0 / 0");
            page.addView(text(catalog.empty(),LIST_LABEL,TITLE_WEIGHT),-1,-1);
            footer.setText(catalog.control!=0?catalog.controlHint():"favorites".equals(catalog.filter)?"长按确定可将游戏加入收藏":"");
            return;
        }
        String anchor=catalog.state.anchors.get(catalog.filter);
        if(anchor==null && catalog.control==0 && !"recent".equals(catalog.filter) && initial!=null)anchor="game:card:"+initial.id;
        int n=0;
        for(int i=0;i<games.size();i++)if(key(games.get(i)).equals(anchor)){n=i;break;}
        rows.add(tiles);
        show(n,false);
    }
    private void show(int n,boolean focus){
        if(n<0||n>=games.size())return;
        if(tiles.isEmpty()||n<start||n>=start+tiles.size()){
            start=n/capacity*capacity;
            owner.cancelGridImages();
            active=null;owner.clearPosterCards();tiles.clear();page.removeAllViews();
            int gap=t.px(GAME_BAR_GAP);
            for(int r=0;r<rowCount;r++){
                LinearLayout line=new LinearLayout(host);
                page.addView(line,new LayoutParams(-1,0,1));
                for(int c=0;c<columns;c++){
                    int index=start+r*columns+c;
                    LayoutParams box=new LayoutParams(0,-1,1);
                    box.setMargins(gap,gap,gap,gap);
                    line.addView(index<games.size()?tile(index):new Space(host),box);
                }
            }
        }
        PosterGameList.Line card=(PosterGameList.Line)tiles.get(n-start);
        select(card);
        if(focus)card.requestFocusFromTouch();
    }
    private void select(PosterGameList.Line card){
        if(active==card)return;
        returnColumn=-1;
        if(active!=null)active.setSelected(false);
        active=card;card.setSelected(true);
        catalog.remember((String)card.getTag());
        owner.posterApp=card.file==null;
        if(card.file!=null)owner.consoleSelect(card.file);
        position.setText((card.index+1)+" / "+games.size());
        footer.setText("第 "+(start/capacity+1)+" / "+((games.size()+capacity-1)/capacity)
                +" 页      方向键  选择      确定  打开      长按确定  "+(catalog.control==0?"选项":"标记操作方式")+"      返回  栏目"+card.exitHint());
    }
    private View tile(int index){
        PosterGameCatalog.Row row=games.get(index);
        boolean file=row.file!=null;
        String name=file?row.file.title:row.app.title;
        String platform=file?row.file.platform:SectionApps.isEmulator(PosterGameCatalog.pkg(row.app))?"模拟器":"本机游戏";
        boolean star=file?owner.library.favorite(row.file):catalog.favorite(row.app);
        TextView source=text((star?"♥  ":"")+(catalog.control==0?platform:catalog.status(row.file,row.app)),CAPTION,NORMAL_WEIGHT);
        source.setTextColor(style.palette.textSecondary);
        PosterGameList.Line card=new PosterGameList.Line(host,index,row.file,row.app,source);
        decorate.accept(card,key(row));
        card.setContentDescription(name+"，"+platform+(catalog.control==0?"":"，"+catalog.status(row.file,row.app))+(star?"，已收藏":""));
        card.setBackground(style.states(style.palette.isClassicGame()?style.palette.surface:translucent(style.palette.surface,GALLERY_IDLE)));
        int gap=t.px(GAME_INSET);
        card.setPadding(gap,gap,gap,gap);
        LinearLayout stack=new LinearLayout(host);stack.setOrientation(VERTICAL);stack.setGravity(Gravity.CENTER);
        card.addView(stack,-1,-1);
        TextView label=text(name,LIST_LABEL,TITLE_WEIGHT);
        label.setMaxLines(2);
        ImageView art=new ImageView(host){
            @Override public void setImageDrawable(Drawable drawable){
                super.setImageDrawable(drawable);
                setVisibility(drawable==null?GONE:VISIBLE);
                label.setMaxLines(drawable==null?2:1);
                source.setVisibility(drawable==null || catalog.control!=0?VISIBLE:GONE);
                label.setText((catalog.control==0&&drawable!=null&&star?"♥  ":"")+name);
            }
        };
        art.setVisibility(GONE);art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        stack.addView(art,new LayoutParams(-1,0,1));
        stack.addView(label,-1,-2);stack.addView(source,-1,-2);
        if(file)owner.gridCover(art,row.file);
        else if(row.app.icon!=null){
            Drawable.ConstantState state=row.app.icon.getConstantState();
            art.setImageDrawable(state==null?row.app.icon:state.newDrawable(getResources()));
        }
        OnFocusChangeListener base=card.getOnFocusChangeListener();
        card.setOnFocusChangeListener((v,on)->{if(base!=null)base.onFocusChange(v,on);if(on)select(card);});
        card.setOnClickListener(v->{select(card);if(file)owner.posterLaunch(card,row.file);else host.openPosterGame(row.app);});
        card.setOnLongClickListener(v->{
            select(card);
            if(file)owner.gameActions(row.file);else owner.appActions(catalog,row.app);
            return true;
        });
        tiles.add(card);owner.registerCard(card);
        return card;
    }
    boolean navigate(View current,int key){
        if(!(current instanceof PosterGameList.Line)){
            if(key==KeyEvent.KEYCODE_DPAD_DOWN && current.getParent()==getRootView().findViewWithTag("game:toolbar")){
                if(active!=null)active.requestFocus();
                return true;
            }
            return false;
        }
        int n=((PosterGameList.Line)current).index;
        switch(key){
            case KeyEvent.KEYCODE_DPAD_UP:
                if(n<columns){
                    View tab=getRootView().findViewWithTag("game:category:"+catalog.filter);
                    if(tab!=null)tab.requestFocus();
                }else show((n/columns-1)*columns+(returnColumn>=0?returnColumn:n%columns),true);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if((n/columns+1)*columns<games.size()){
                    int next=n+columns;
                    show(Math.min(next,games.size()-1),true);
                    if(next>=games.size())returnColumn=n%columns;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:show(n-1,true);break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:show(n+1,true);break;
            default:return false;
        }
        return true;
    }
    private void flip(boolean next){
        if(next && start+capacity<games.size())show(start+capacity,true);
        if(!next && start>0)show(start-capacity,true);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){origin=event.getY();dragging=false;}
        if(event.getActionMasked()==MotionEvent.ACTION_MOVE &&
           Math.abs(event.getY()-origin)>ViewConfiguration.get(host).getScaledTouchSlop())dragging=true;
        return dragging;
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_UP && dragging && Math.abs(event.getY()-origin)>t.px(GAME_TOP))
            flip(event.getY()<origin);
        return true;
    }
    @Override public boolean onGenericMotionEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_SCROLL && event.getAxisValue(MotionEvent.AXIS_VSCROLL)!=0){
            flip(event.getAxisValue(MotionEvent.AXIS_VSCROLL)<0);return true;
        }
        return super.onGenericMotionEvent(event);
    }
}
