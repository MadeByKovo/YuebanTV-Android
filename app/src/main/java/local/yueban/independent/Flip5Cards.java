package local.yueban.independent;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.BatteryManager;
import android.os.Build;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.LinkedHashMap;
import java.util.List;
import static android.widget.LinearLayout.LayoutParams;

/** The local card layout never authorizes an external window or a hardware operation. */
final class Flip5Cards {
    // Existing camera layout preset only. Never used for routing or input.
    static boolean large(String m){
        return m!=null && (m.startsWith("SM-F766") || m.startsWith("SM-F776"));
    }
    static boolean active(HomeActivity a) {
        return a.getClass()==HomeActivity.class && a.projected==null && localCards(a);
    }
    static boolean localCards(android.app.Activity a){
        if (Build.VERSION.SDK_INT<30 || a.isInMultiWindowMode() || !AppleTvStyle.classic(a) || CoverExtension.locked(a)
                || CoverSession.mirroring() || CoverExtension.wired(a)) return false;
        return CoverExtension.localPanel(a)!=null;
    }

    // The effective density on this display can be the TV override. Size from the
    // actual cover canvas instead, respecting Android's consumed window insets.
    static final int RAIL=120, EDGE=12, GAP=10, RADIUS=24, TOUCH=100;
    final boolean wide;
    private final int fullHeight;
    private final Rect hard=new Rect();
    private int bottomGesture;
    private boolean hasCamera;
    private final java.util.List<LinearLayout> tileRows=new java.util.ArrayList<>();
    private LinearLayout strip;
    private TextView wordmark,frequentTitle;
    private LinearLayout pageBody;
    private boolean hasGames,hasWatch;
    // Physical size depends on the current display mode. A shorter app window
    // must not shrink tap targets, text or icons along just one axis.
    private static float scale(android.app.Activity activity){
        float unit=large(Build.MODEL)?342f/306f:1f;
        Display panel=ScreenRoute.display(activity);
        if(panel!=null){
            Point pixels=new Point();
            panel.getRealSize(pixels);
            Display.Mode mode=panel.getMode();
            if(mode!=null){
                int nativeEdge=Math.max(mode.getPhysicalHeight(),mode.getPhysicalWidth());
                int currentEdge=Math.max(pixels.x,pixels.y);
                if(nativeEdge>0 && currentEdge>0)unit*=currentEdge/(float)nativeEdge;
            }
        }
        return unit;
    }
    // Retain the original desktop entry point for 290 callers.
    static int screenPx(HomeActivity a,int n){return screenPx((android.app.Activity)a,n);}
    static int screenPx(android.app.Activity a,int n){return Math.round(n*scale(a));}
    void updateInsets(WindowInsets insets){
        // The left/right back-swipe zones accept taps. Keep the image and buttons
        // there, respecting genuine hardware occlusions and non-dismissible bars.
        Insets occupied=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()
                |WindowInsets.Type.mandatorySystemGestures());
        Insets camera=insets.getInsets(WindowInsets.Type.displayCutout());
        boolean reported=(camera.left|camera.top|camera.right|camera.bottom)!=0;
        int gesture=insets.getInsets(WindowInsets.Type.systemGestures()).bottom;
        if(hard.left==occupied.left && hard.right==occupied.right && hard.top==occupied.top
                && hard.bottom==occupied.bottom && hasCamera==reported && bottomGesture==gesture)return;
        hard.set(occupied.left,occupied.top,occupied.right,occupied.bottom);
        hasCamera=reported;
        bottomGesture=gesture;
        home.requestLayout();
    }
    int bottomReserve(int h){
        // If the device has not exposed its cutout, scale the conservative
        // camera allowance from the window, accounting for already trimmed decor.
        int fallback=0;
        if(!hasCamera){
            int full=Math.max(h,fullHeight);
            fallback=cameraReserve(wide,width,h,full);
        }
        return Math.max(hard.bottom,Math.max(bottomGesture,fallback));
    }
    static int cameraReserve(boolean wide,int width,int h,int full){
        float fraction=wide?0.7194f:(width>=full?654f/720f:654f/748f);
        return Math.max(0,h-Math.round(full*fraction));
    }
    private void dirty(View child){
        while(child!=home && child!=null){
            child.forceLayout();
            child=child.getParent() instanceof View?(View)child.getParent():null;
        }
    }
    void fit(int w,int h){
        int reserve=bottomReserve(h);
        if(home.getPaddingBottom()!=reserve || home.getPaddingTop()!=hard.top
                || home.getPaddingLeft()!=hard.left || home.getPaddingRight()!=hard.right)
            home.setPadding(hard.left,hard.top,hard.right,reserve);
        int available=Math.max(1,h-hard.top-reserve);
        // Spend horizontal whitespace first when a camera notch narrows the pane.
        int bodyWidth=w-hard.left-hard.right-px(RAIL);
        int spare=bodyWidth-4*px(TOUCH);
        int edge=Math.min(px(EDGE),Math.max(0,(spare-3*px(8))/2));
        if(pageBody.getPaddingLeft()!=edge){
            pageBody.setPadding(edge,px(4),edge,0);
            dirty(pageBody);
        }
        int destinations=strip.getChildCount()-1;
        int free=available-strip.getPaddingTop()-strip.getPaddingBottom()-destinations*px(TOUCH);
        int gap=Math.max(0,Math.min(px(14),(free-px(58))/Math.max(1,destinations)));
        int brand=Math.max(0,Math.min(px(96),free-gap*destinations));
        if(brand<px(35))brand=0;
        if(wordmark.getLayoutParams().height!=brand){
            wordmark.getLayoutParams().height=brand;dirty(wordmark);
        }
        for(int i=1;i<strip.getChildCount();i++){
            View item=strip.getChildAt(i);
            LayoutParams lp=(LayoutParams)item.getLayoutParams();
            if(lp.topMargin!=gap){lp.topMargin=gap;dirty(item);}
        }
        if(tileRows.isEmpty() || !"home".equals(home.position.section))return;
        // Keep square glyphs. Allocate free *height* between rows independently
        // of width; at large text sizes allow the existing viewport to scroll.
        int groupTitle=Math.max(px(42),textSize(40));
        int fixed=px(4)+px(TOUCH)+groupTitle+px(GAP)+2*px(4)
                +(hasGames?px(TOUCH):groupTitle)+px(8);
        if(hasWatch)fixed+=px(GAP)+2*px(4)+px(TOUCH);
        int minimum=Math.max(px(TOUCH),px(60)+captionHeight());
        // Suppress just the redundant group label on low-height viewports;
        // every shortcut remains available with the same tap area.
        boolean compact=available<fixed+2*minimum;
        if(compact)fixed-=groupTitle;
        int visibility=compact?View.GONE:View.VISIBLE;
        if(frequentTitle.getVisibility()!=visibility){
            frequentTitle.setVisibility(visibility);dirty(frequentTitle);
        }
        int budget=Math.max(0,available-fixed);
        int offset=Math.min(px(6),Math.max(0,budget/2-minimum));
        int inner=Math.min(px(8),Math.max(0,(spare-2*edge-px(GAP))/4));
        int cellWidth=Math.max(px(TOUCH),(bodyWidth-2*edge-px(GAP)-4*inner)/4);
        for(int j=0;j<tileRows.size();j++){
            LinearLayout row=tileRows.get(j);
            if(j>0){
                LinearLayout card=(LinearLayout)row.getParent();
                if(card.getPaddingLeft()!=inner){
                    card.setPadding(inner,px(4),inner,px(4));dirty(card);
                }
            }
            int height=Math.max(minimum,Math.min(px(214),budget/2+(j==0?offset:-offset)));
            int side=Math.max(px(56),Math.min(Math.min(px(j==0?112:104),cellWidth-px(14)),height-captionHeight()-px(5)));
            if(row.getLayoutParams().height!=height){row.getLayoutParams().height=height;dirty(row);}
            for(int k=0;k<row.getChildCount();k++){
                View cell=row.getChildAt(k);
                if(!(cell instanceof LinearLayout))continue;
                View icon=((LinearLayout)cell).getChildAt(0);
                if(icon!=null && icon.getLayoutParams().width!=side){
                    icon.getLayoutParams().height=icon.getLayoutParams().width=side;dirty(icon);
                }
            }
        }
    }
    int captionHeight(){return Math.max(px(42),textSize(39)+px(4));}
    private final MaterialHome home;
    private final HomeActivity owner;
    private final MaterialStyle style;
    private final float unit;
    private final int width;
    private final float font;
    private final ImageView wifi;
    private final Battery battery;
    Flip5Cards(MaterialHome home, HomeActivity owner) {
        this.home=home;
        this.owner=owner;
        this.style=home.style;
        width=windowWidth(owner);
        wide=large(Build.MODEL);
        fullHeight=owner.getWindowManager().getCurrentWindowMetrics().getBounds().height();
        unit=scale(owner);
        font=Math.max(1f,owner.getResources().getConfiguration().fontScale);
        wifi=new ImageView(owner);
        wifi.setImageDrawable(new MaterialSymbol("network",style.icon,0,0,false));
        wifi.setContentDescription("Wi-Fi");
        battery=new Battery(owner);
    }
    private static int windowWidth(HomeActivity a) {
        int w=a.getWindowManager().getCurrentWindowMetrics().getBounds().width();
        return w>0?w:a.getResources().getDisplayMetrics().widthPixels;
    }
    boolean resized(HomeActivity a){
        return width!=windowWidth(a) || fullHeight!=a.getWindowManager().getCurrentWindowMetrics().getBounds().height();
    }
    int px(int n){return Math.round(n*unit);}
    private int textSize(int n){return Math.round(n*unit*font);}
    private void size(TextView v,int n){
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,textSize(n));
        v.setIncludeFontPadding(false);
    }
    private TextView text(String s,int n,boolean bold) {
        TextView v=home.label(s,n,style.text);
        size(v,n);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    GradientDrawable surface(int color,boolean focus) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(RADIUS));
        if(focus)bg.setStroke(px(4),style.stroke);
        return bg;
    }
    void rail(FrameLayout nav, LinearLayout rail, TextView brand, LinearLayout content) {
        nav.getLayoutParams().width=px(RAIL);
        rail.setPadding(px(10),px(4),px(10),px(4));
        nav.removeView(rail);
        ScrollView scroller=new ScrollView(owner);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setFocusable(false);
        scroller.addView(rail,new FrameLayout.LayoutParams(-1,-2));
        nav.addView(scroller,new FrameLayout.LayoutParams(-1,-1));
        brand.setPadding(0,0,0,0);
        brand.setGravity(Gravity.CENTER);
        brand.setHorizontallyScrolling(false);
        size(brand,30);
        brand.setAutoSizeTextTypeUniformWithConfiguration(px(19),Math.max(px(20),textSize(30)),1,TypedValue.COMPLEX_UNIT_PX);
        strip=rail;wordmark=brand;pageBody=content;
        content.setPadding(px(EDGE),px(4),px(EDGE),0);
    }
    void addDestination(LinearLayout rail,String id,String name,Runnable action) {
        ImageView item=new ImageView(owner);
        item.setContentDescription(name);
        item.setTooltipText(name);
        item.setImageDrawable(new MaterialSymbol(id,style.icon,style.nav,style.nav,false));
        int pad=px(24);
        item.setPadding(pad,pad,pad,pad);
        LayoutParams params=new LayoutParams(-1,px(TOUCH));
        params.topMargin=px(9);
        rail.addView(item,params);
        home.bind(item,"nav-"+id,action,Color.TRANSPARENT);
    }
    void header(LinearLayout header,TextView title,TextClock clock,ImageView quick) {
        size(title,34);
        title.setHorizontallyScrolling(false);
        title.setAutoSizeTextTypeUniformWithConfiguration(px(29),textSize(34),1,TypedValue.COMPLEX_UNIT_PX);
        title.getLayoutParams().height=px(86);
        title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        size(clock,29);
        clock.setPadding(0,0,px(14),0);
        header.setMinimumHeight(px(TOUCH));
        int i=header.indexOfChild(quick);
        header.addView(wifi,i,new LayoutParams(px(40),px(36)));
        LayoutParams cell=new LayoutParams(px(39),px(24));
        cell.setMargins(px(8),0,px(13),0);
        header.addView(battery,i+1,cell);
        quick.setLayoutParams(new LayoutParams(px(TOUCH),px(TOUCH)));
        int pad=px(26);
        quick.setPadding(pad,pad,pad,pad);
    }
    void status(String network) {
        wifi.setVisibility(network.contains("正在使用 Wi-Fi")?View.VISIBLE:View.GONE);
        battery.update();
    }
    private final class Battery extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int level=-1;
        Battery(Context c){super(c);paint.setColor(style.icon);}
        void update(){
            BatteryManager manager=owner.getSystemService(BatteryManager.class);
            int next=manager==null?-1:manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            setVisibility(next>=0 && next<=100?VISIBLE:GONE);
            if(next==level)return;
            level=next;
            setContentDescription("电量 "+level+"%");
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            c.save();c.scale(getWidth()/39f,getHeight()/24f);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.5f);
            c.drawRoundRect(2,2,34,22,4,4,paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(36,8,39,16,1,1,paint);
            c.drawRoundRect(5,5,5+26*level/100f,19,1,1,paint);
            c.restore();
        }
    }

    private LinearLayout card(){
        LinearLayout v=home.column();
        int color=style.card;
        if(MaterialWallpaper.mode(owner)==MaterialWallpaper.WALLPAPER)color=(color&0xffffff)|0xc4000000;
        v.setBackground(surface(color,false));
        v.setPadding(px(8),px(4),px(8),px(4));
        return v;
    }
    private TextView title(String label) {
        TextView title=text(label,27,true);
        title.setPadding(px(9),0,px(9),0);
        title.setMinHeight(px(42));
        return title;
    }
    private TextView hint(String label) {
        TextView hint=text(label,26,false);
        hint.setGravity(Gravity.CENTER);
        hint.setTextColor(style.secondary);
        return hint;
    }
    private TextView arrow(){
        TextView arrow=text("›",41,false);
        arrow.setGravity(Gravity.CENTER);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return arrow;
    }
    LinearLayout appTile(AppCatalog.Entry app,String prefix,int iconSide){
        LinearLayout tile=home.column();
        tile.setGravity(Gravity.CENTER);
        ImageView icon=home.appIcon(app.icon);
        icon.setPadding(0,0,0,0);
        icon.setClipToOutline(true);
        icon.setBackground(surface(Color.TRANSPARENT,false));
        tile.addView(icon,new LayoutParams(px(iconSide),px(iconSide)));
        String label=app.title;
        if(HongguoWatch.PKG.equals(app.component.getPackageName()) && "红果免费短剧".equals(label))label="红果短剧";
        TextView caption=text(label,27,false);
        caption.setGravity(Gravity.CENTER);
        caption.setHorizontallyScrolling(false);
        caption.setPadding(0,px(4),0,0);
        caption.setAutoSizeTextTypeUniformWithConfiguration(px(24),textSize(27),1,TypedValue.COMPLEX_UNIT_PX);
        tile.addView(caption,new LayoutParams(-1,captionHeight()));
        tile.setContentDescription(app.title);
        tile.setTooltipText(app.title);
        home.bind(tile,prefix+app.id(),()->home.launch.accept(app.id()),Color.TRANSPARENT);
        tile.setOnLongClickListener(v->{home.open.accept("edit:"+app.id());return true;});
        home.bindEnhancedIcon(tile,icon,caption,Color.TRANSPARENT);
        return tile;
    }
    private boolean managing;
    boolean exitManagement(){
        boolean wasManaging=managing;
        managing=false;
        return wasManaging;
    }
    void libraryTools(LinearLayout tools, Runnable refresh) {
        tools.removeAllViews();
        String[] names=managing ? new String[]{"整理常用","添加常用","显示管理","完成"} :
                new String[]{"全部","常用","最近","管理"};
        String[] ids=managing ? new String[]{"manage","choose","customize","done"} :
                new String[]{"filter-0","filter-1","filter-2","manage-menu"};
        String[] commands={"manage","choose:add","customize"};
        for(int i=0;i<4;i++){
            final int index=i;
            boolean selected=!managing && i==home.position.filter;
            TextView v=text(names[i],27,selected);
            v.setGravity(Gravity.CENTER);
            v.setHorizontallyScrolling(false);
            v.setAutoSizeTextTypeUniformWithConfiguration(px(24),textSize(27),1,TypedValue.COMPLEX_UNIT_PX);
            LayoutParams lp=new LayoutParams(0,px(TOUCH),1);
            if(i>0)lp.leftMargin=px(8);
            tools.addView(v,lp);
            home.bind(v,ids[i],()->{
                if(index==3){
                    boolean keys=!v.isInTouchMode();
                    managing=!managing;
                    libraryTools(tools,refresh);
                    if(keys)tools.getChildAt(3).requestFocus();
                }else if(managing)home.open.accept(commands[index]);
                else if(home.position.filter!=index){
                    home.position.filter=index;
                    home.position.offsets.put("library",0);
                    refresh.run();
                    tools.getChildAt(index).requestFocus();
                }
            },selected?style.focus:i==3?style.nav:style.card);
            v.setSelected(selected);
        }
    }
    private void tiles(LinearLayout parent,Iterable<AppCatalog.Entry> apps,String prefix,int count,boolean games) {
        boolean pinned=prefix.equals("pin-");
        LinearLayout row=home.toolbar();
        tileRows.add(row);
        int height=px(pinned?136:124);
        parent.addView(row,new LayoutParams(-1,height));
        java.util.Set<String> seen=new java.util.HashSet<>();
        for(AppCatalog.Entry app:apps){
            if(!(games?MaterialGames.visibleGame(app):MaterialGames.visibleShortcut(app)) || !seen.add(app.id()))continue;
            LinearLayout tile=appTile(app,prefix,pinned?86:78);
            row.addView(tile,new LayoutParams(0,-1,1));
            if(row.getChildCount()==count)break;
        }
        if(row.getChildCount()==0){
            row.addView(hint(games?"暂无游戏":pinned?"暂无常用应用":"暂无使用记录"),new LayoutParams(-1,-1));
        }else while(row.getChildCount()<count)row.addView(new Space(owner),new LayoutParams(0,-1,1));
    }
    void overview(LinearLayout panel,boolean gamesVisible,Runnable showGames) {
        tileRows.clear();
        hasGames=gamesVisible;hasWatch=HongguoWatchPanel.available(owner);
        panel.setPadding(0,0,0,0);
        frequentTitle=title("常用应用");
        panel.addView(frequentTitle);
        LinkedHashMap<String,AppCatalog.Entry> shortcuts=new LinkedHashMap<>();
        for(List<AppCatalog.Entry> source:java.util.Arrays.asList(home.pins,home.recent,home.apps)){
            for(AppCatalog.Entry app:source){
                if(shortcuts.size()==4)break;
                if(MaterialGames.visibleShortcut(app))shortcuts.putIfAbsent(app.id(),app);
            }
        }
        tiles(panel,shortcuts.values(),"pin-",4,false);
        LinearLayout middle=home.toolbar();
        LayoutParams middleSize=new LayoutParams(-1,-2);
        middleSize.topMargin=px(GAP);
        panel.addView(middle,middleSize);
        LinearLayout recent=card();
        TextView recentTitle=title("最近使用");
        if(gamesVisible)recentTitle.setMinHeight(px(TOUCH));
        recent.addView(recentTitle);
        tiles(recent,home.recent,"recent-",gamesVisible?2:4,false);
        middle.addView(recent,new LayoutParams(0,-2,1));
        if(gamesVisible){
            LinearLayout games=card();
            LinearLayout head=home.toolbar();
            head.addView(title("我的游戏"),new LayoutParams(0,-2,1));
            head.addView(arrow(),new LayoutParams(px(54),px(TOUCH)));
            home.bind(head,"games",showGames,Color.TRANSPARENT);
            head.setContentDescription("浏览我的游戏");
            games.addView(head);
            tiles(games,home.apps,"game-",2,true);
            LayoutParams right=new LayoutParams(0,-2,1);
            right.leftMargin=px(GAP);
            middle.addView(games,right);
        }
        if(hasWatch){
            LinearLayout watch=card();
            LayoutParams bottom=new LayoutParams(-1,-2);
            bottom.topMargin=px(GAP);
            panel.addView(watch,bottom);
            HongguoWatchPanel.attach(home,watch,px(TOUCH));
        }
    }
    void continueWatching(LinearLayout row,ImageView artwork,String name,String detail,
            boolean available,Runnable resume,Runnable history,Runnable remove) {
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout entry=home.toolbar();
        entry.setPadding(px(10),0,0,0);
        for(AppCatalog.Entry app:home.apps){
            if(HongguoWatch.PKG.equals(app.component.getPackageName()) && app.icon!=null){
                artwork.clearColorFilter();
                artwork.setImageDrawable(app.icon.getConstantState()==null?app.icon:app.icon.getConstantState().newDrawable());
                break;
            }
        }
        artwork.setPadding(0,0,0,0);
        entry.addView(artwork,new LayoutParams(px(66),px(66)));
        LinearLayout labels=home.column();
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPadding(px(15),0,0,0);
        labels.addView(text(name,29,true));
        TextView sub=text(available?"继续观看 · "+detail:detail,25,false);
        sub.setTextColor(style.secondary);
        labels.addView(sub);
        entry.addView(labels,new LayoutParams(0,-2,1));
        entry.setMinimumHeight(px(TOUCH));
        home.bind(entry,available?"hongguo-resume":"hongguo-empty",resume,Color.TRANSPARENT);
        if(available)entry.setOnLongClickListener(v->{remove.run();return true;});
        entry.setContentDescription(name+" "+detail);
        row.addView(entry,new LayoutParams(0,-2,1));
        TextView more=arrow();
        more.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        more.setContentDescription("红果观看记录");
        home.bind(more,"hongguo-history",history,Color.TRANSPARENT);
        row.addView(more,new LayoutParams(px(TOUCH),px(TOUCH)));
    }
}
