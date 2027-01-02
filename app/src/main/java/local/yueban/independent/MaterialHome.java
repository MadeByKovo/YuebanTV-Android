package local.yueban.independent;

import android.graphics.Color;
import android.graphics.Point;
import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.function.Consumer;

final class MaterialHome extends LinearLayout {
    static final int HEADER_HEIGHT=66, COMPACT_NAV=52;
    static final class Position {
        final PosterGameCatalog.State gameState=new PosterGameCatalog.State();
        int filter;
        String classicPlatform="FC";
        String section="home", tag="material:nav-home";
        final java.util.Map<String,String> last=new java.util.HashMap<>();
        final java.util.Map<String,Integer> offsets=new java.util.HashMap<>();
        android.os.Bundle save(){
            android.os.Bundle state=new android.os.Bundle();
            state.putString("section",section);
            state.putString("tag",tag);
            state.putInt("filter",filter);
            state.putString("gameCategory",gameState.filter);
            state.putBoolean("gameGrid",gameState.grid);
            for(String key:gameState.anchors.keySet())state.putString("gameAnchor:"+key,gameState.anchors.get(key));
            state.putString("classicPlatform",classicPlatform);
            for(String key:last.keySet())state.putString("last:"+key,last.get(key));
            for(String key:offsets.keySet())state.putInt("offset:"+key,offsets.get(key));
            return state;
        }
        void restore(android.os.Bundle state){
            if(state==null)return;
            section=state.getString("section",section);
            tag=state.getString("tag",tag);
            filter=state.getInt("filter");
            gameState.filter=state.getString("gameCategory","all");
            gameState.grid=state.getBoolean("gameGrid");
            for(String key:state.keySet())if(key.startsWith("gameAnchor:"))
                gameState.anchors.put(key.substring("gameAnchor:".length()),state.getString(key));
            classicPlatform=state.getString("classicPlatform","FC");
            for(String key:state.keySet()){
                if(key.startsWith("last:"))last.put(key.substring(5),state.getString(key));
                if(key.startsWith("offset:"))offsets.put(key.substring(7),state.getInt(key));
            }
        }
    }
    private final boolean previewEnabled, dynamicRail, phonePortrait;
    final Flip5Cards cover;
    // When returning from a portrait app the resource configuration and the
    // actual window may rotate in separate frames. Use one size for both axes and scale.
    private static Point windowSize(HomeActivity a){
        if(a.projected!=null || a.isInMultiWindowMode() || ScreenRoute.cover(a)
                || a.getWindowManager().getDefaultDisplay().getDisplayId()!=Display.DEFAULT_DISPLAY)return null;
        View decor=a.getWindow().getDecorView();
        if(decor.getWidth()>0 && decor.getHeight()>0)return new Point(decor.getWidth(),decor.getHeight());
        if(android.os.Build.VERSION.SDK_INT>=30){
            android.graphics.Rect bounds=a.getWindowManager().getCurrentWindowMetrics().getBounds();
            if(!bounds.isEmpty())return new Point(bounds.width(),bounds.height());
        }
        return null;
    }
    private static float scaleFor(boolean portrait,int width,int height,float density){
        return portrait?Math.min(density,width/400f):Math.min(width/1280f,height/720f);
    }
    boolean needsWindowUpdate(HomeActivity a){
        if((cover!=null)!=Flip5Cards.active(a))return true;
        if(cover!=null)return cover.resized(a);
        Point size=windowSize(a);
        if(size==null)return false;
        return (size.x!=size.y && phonePortrait!=(size.y>size.x))
                || unit!=scaleFor(phonePortrait,size.x,size.y,getResources().getDisplayMetrics().density);
    }
    private android.widget.HorizontalScrollView horizontalStrip(LinearLayout children){
        android.widget.HorizontalScrollView strip=new android.widget.HorizontalScrollView(getContext());
        strip.setHorizontalScrollBarEnabled(false);
        strip.setFocusable(false);
        strip.addView(children);
        return strip;
    }
    private final FrameLayout nav;
    private final android.graphics.Rect railClip = new android.graphics.Rect();
    private android.animation.ValueAnimator railAnimator;
    private boolean collapsed;
    private float collapseProgress;
    private LinearLayout compactRail;


    private void renderRail(float progress) {
        collapseProgress = progress;
        int delta = Math.round((nav.getWidth() - px(COMPACT_NAV)) * progress);
        railClip.set(0, 0, nav.getWidth() - delta, nav.getHeight());
        nav.setClipBounds(progress == 0 ? null : railClip);
        content.setTranslationX(-delta);
        if (content.getWidth() > 0) {
            content.setPivotX(0);
            content.setScaleX((getWidth() - nav.getWidth() + delta) / (float) content.getWidth());
        }
        float wideAlpha = Math.max(0f, 1f - progress * 4);
        rail.setAlpha(wideAlpha);
        if (compactRail != null) compactRail.setAlpha(Math.min(1f, progress * 2));

    }

    @Override protected void onDraw(android.graphics.Canvas canvas){
        super.onDraw(canvas);
        if(cover!=null){
            // Carry the rail colour under the camera / gesture mask without
            // extending its hit targets or moving the scrollable viewport.
            int state=canvas.save();
            canvas.clipRect(0,0,nav.getRight(),getHeight());
            canvas.drawColor(style.nav);
            canvas.restoreToCount(state);
        }
    }
    @Override protected void onMeasure(int width,int height){
        if(cover!=null && MeasureSpec.getMode(height)==MeasureSpec.EXACTLY){
            cover.fit(MeasureSpec.getSize(width),MeasureSpec.getSize(height));
        }
        super.onMeasure(width,height);
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if(dynamicRail && content!=null && content.getWidth()>0){
            renderRail(collapseProgress);
            if(collapsed!=content.hasFocus())post(()->{if(isAttachedToWindow())setRailCollapsed(content.hasFocus());});
        }
    }

    private void resizeContent(boolean wide) {
        LayoutParams lp = (LayoutParams) content.getLayoutParams();
        int margin = wide ? px(COMPACT_NAV) - nav.getWidth() : 0;
        if (lp.rightMargin != margin) {
            lp.rightMargin = margin;
            content.setLayoutParams(lp);
        }
    }

    private void setRailCollapsed(boolean next) {
        if(nav.getWidth()==0){
            post(()->{if(isAttachedToWindow() && nav.getWidth()>0)setRailCollapsed(content.hasFocus());});
            return;
        }
        if(collapsed==next)return;
        collapsed = next;
        if (railAnimator != null) railAnimator.cancel();
        float target = next ? 1f : 0f;
        int duration = transitions.time(240, 260);
        if (duration == 0 || collapseProgress == target) {
            renderRail(target);
            resizeContent(next);
            return;
        }
        railAnimator = android.animation.ValueAnimator.ofFloat(collapseProgress, target);
        railAnimator.setDuration(Math.max(1, Math.round(duration * Math.abs(target - collapseProgress))));
        railAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        railAnimator.addUpdateListener(animation -> {
            float value = (float) animation.getAnimatedValue();
            renderRail(value);
            if (value == target) resizeContent(next);
        });
        railAnimator.start();
    }
    private String pendingSection;
    private boolean previewing;
    private final Runnable preview = () -> {
        String section=pendingSection;
        pendingSection=null;
        View focused=findFocus();
        if(section!=null && hasWindowFocus() && focused!=null &&
                ("material:nav-"+section).equals(focused.getTag())) switchSection(section,true);
    };
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(preview);
        pendingSection=null;
        if (railAnimator != null) railAnimator.cancel();
        super.onDetachedFromWindow();
    }
    private final FrameLayout stage;
    private final LinearLayout footer;
    private MaterialGames gamesPage;
    private final java.util.Map<String,LinearLayout> gameViews=new java.util.HashMap<>();
    private final java.util.Map<String,View> gameFocus=new java.util.HashMap<>();
    final MaterialStyle style;
    final Position position;
    final boolean motion;
    final float unit;
    final MaterialTv tv;
    final MaterialMotion transitions;
    private final LinearLayout rail,content;
    private final TextView heading;
    private ScrollView viewport;
    private final ScrollView homeViewport;
    private LibraryViewport libraryViewport;
    private LinearLayout libraryPane, libraryTools;
    private ViewGroup libraryGrid;
    private int renderedFilter=-1;
    private LinearLayout panel;
    final List<AppCatalog.Entry> pins,recent,apps;
    final Consumer<String> open,launch;
    private String network;
    private final TextView status;
    private final TextClock clock;
    private TextView overviewInfo;
    private MaterialWallpaper backdrop;
    void attachBackdrop(MaterialWallpaper wallpaper){
        backdrop=wallpaper;
        updateBackdrop();
    }
    private void updateBackdrop(){
        boolean visible=backdrop!=null && position.section.equals("home");
        if(backdrop!=null)backdrop.overview(visible);
        setBackgroundColor(visible?style.wallpaperSurface():style.page);
    }
    void refreshOverview(){
        if(!position.section.equals("home") || !(getContext() instanceof HomeActivity))return;
        HomeActivity activity=(HomeActivity)getContext();
        clock.setVisibility(activity.enabledInfo("time")?VISIBLE:GONE);
        if(cover!=null){cover.status(network);return;}
        if(overviewInfo==null)return;
        String summary=activity.materialOverviewSummary();
        overviewInfo.setText(summary);
        overviewInfo.setVisibility(summary.isEmpty()?GONE:VISIBLE);
    }
    void updateStatus(String value){
        if(cover!=null)cover.status(value);
        network=value;status.setText(value+"     ");
        TextView overview=panel.findViewWithTag("material:device-status");
        if(overview!=null)overview.setText(value);
    }
    private final java.util.function.Function<LinearLayout,PosterSettingsHub> settingsFactory;
    private PosterSettingsHub settings;
    int px(float n){return Math.round(n*unit);}
    int ms(int duration){return motion?duration:0;}
    LinearLayout column(){
        LinearLayout box=new LinearLayout(getContext());box.setOrientation(VERTICAL);
        box.setClipChildren(false);box.setClipToPadding(false);return box;
    }
    GradientDrawable surface(int color,boolean selected){
        if(cover!=null)return cover.surface(color,selected);
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(px(MaterialStyle.RADIUS));
        if(selected)d.setStroke(px(MaterialStyle.STROKE),style.stroke);return d;
    }
    TextView label(String value,int size,int color){
        TextView t=new TextView(getContext());t.setText(value);t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size) * getResources().getConfiguration().fontScale);t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    void pad(View v,int n){int s=px(n);v.setPadding(s,s,s,s);}
    LayoutParams cell(int w,int h,float weight){
        LayoutParams lp=new LayoutParams(w,h,weight);int g=px(MaterialStyle.GAP/2f);lp.setMargins(g,g,g,g);return lp;
    }
    MaterialHome(HomeActivity a,MaterialStyle palette,Position saved,boolean animate,String network,
                 List<AppCatalog.Entry> pins,List<AppCatalog.Entry> recent,List<AppCatalog.Entry> apps,
                 Consumer<String> open,Consumer<String> launch,Runnable controls,java.util.function.Function<LinearLayout,PosterSettingsHub> settingsFactory){
        super(a);
        Point size=windowSize(a);
        android.util.DisplayMetrics metrics=a.getResources().getDisplayMetrics();
        int width=size==null?metrics.widthPixels:size.x, height=size==null?metrics.heightPixels:size.y;
        boolean onCover=Flip5Cards.active(a);
        phonePortrait=!onCover && (size!=null && width!=height ? height>width
                : a.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT
                  && !a.isInMultiWindowMode() && !ScreenRoute.cover(a)
                  && a.getWindowManager().getDefaultDisplay().getDisplayId()==Display.DEFAULT_DISPLAY);
        unit=scaleFor(phonePortrait,width,height,metrics.density);
        style=palette;
        cover=onCover?new Flip5Cards(this,a):null;
        dynamicRail=cover==null && !phonePortrait && a.getSharedPreferences("material_home",0).getInt("rail_mode",1)==1;
        previewEnabled=a.getSharedPreferences("material_home",0).getInt("nav_preview",0)==1;
        this.settingsFactory=settingsFactory;position=saved;motion=animate;tv=MaterialTv.read(a);
        transitions=new MaterialMotion(tv.effect,animate);
        this.pins=pins;this.recent=recent;this.apps=apps;this.open=open;this.launch=launch;this.network=network;
        setBackgroundColor(style.page);setClipChildren(false);
        if(phonePortrait)setOrientation(VERTICAL);
        nav=new FrameLayout(a);nav.setTag("material:rail");nav.setBackgroundColor(style.nav);
        addView(nav,phonePortrait?new LayoutParams(-1,px(COMPACT_NAV)):new LayoutParams(px(tv.dim(MaterialStyle.NAV,192)),-1));rail=column();rail.setPadding(px(9),px(20),px(9),0);
        if(phonePortrait){rail.setOrientation(HORIZONTAL);nav.addView(horizontalStrip(rail));}
        else nav.addView(rail);
        TextView brand=label("悦伴",tv.dim(23,29),style.text);brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setPadding(px(12),0,0,0);rail.addView(brand,new LayoutParams(-1,px(75)));
        if(phonePortrait)brand.setVisibility(GONE);
        content=column();content.setTag("material:content");pad(content,MaterialStyle.PAD);addView(content,phonePortrait?new LayoutParams(-1,0,1):new LayoutParams(0,-1,1));
        LinearLayout header=new LinearLayout(a);header.setGravity(Gravity.CENTER_VERTICAL);
        heading=label("总览",tv.dim(MaterialStyle.TITLE,40),style.text);heading.setTypeface(Typeface.DEFAULT_BOLD);header.addView(heading,new LayoutParams(0,-2,1));
        // Large system text can use the top inset before borrowing space from the game controls.
        heading.measure(MeasureSpec.UNSPECIFIED,MeasureSpec.UNSPECIFIED);
        int extra=Math.min(px(MaterialStyle.PAD/2),heading.getMeasuredHeight()-px(HEADER_HEIGHT));
        if(extra>0 && !phonePortrait)content.setPadding(content.getPaddingLeft(),content.getPaddingTop()-extra,
                content.getPaddingRight(),content.getPaddingBottom());
        overviewInfo=label("",MaterialStyle.CAPTION,style.secondary);
        overviewInfo.setTag("material:overview-info");
        overviewInfo.setMaxWidth(px(430));
        overviewInfo.setPadding(0,0,px(MaterialStyle.GAP),0);
        header.addView(overviewInfo);
        status=label(network+"     ",MaterialStyle.BODY,style.secondary);header.addView(status);
        clock=new TextClock(a);clock.setFormat12Hour("HH:mm");clock.setFormat24Hour("HH:mm");
        clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(tv.dim(30,33)));clock.setTextColor(style.text);header.addView(clock);header.setMinimumHeight(px(HEADER_HEIGHT));content.addView(header,new LayoutParams(-1,-2));
        NavigationPreferences navPrefs=NavigationPreferences.material(a);
        java.util.List<String> ids=new java.util.ArrayList<>(navPrefs.pages());
        ids.add("settings");
        if(!ids.contains(position.section)){position.section=navPrefs.startup();position.tag="material:nav-"+position.section;}
        for(String id:ids){
            String name=id.equals("library")?"我的应用":id.equals("games")?"我的游戏":id.equals("pcstream")?"电脑串流":id.equals("settings")?"悦伴设置":navPrefs.displayName(id);
            if(!id.equals("settings") && !navPrefs.displayName(id).equals(NavigationPreferences.label(id)))name=navPrefs.displayName(id);
            if(cover!=null){
                cover.addDestination(rail,id,name,()->enterSection(id));
                continue;
            }
            TextView item=label(name,tv.dim(16,22),style.text);
            MaterialSymbol icon=new MaterialSymbol(id,style.icon,style.nav,style.nav,false);
            icon.setBounds(0,0,px(tv.dim(20,25)),px(tv.dim(20,25)));item.setCompoundDrawables(icon,null,null,null);
            item.setCompoundDrawablePadding(px(6));pad(item,6);
            if(!phonePortrait){
                item.measure(MeasureSpec.UNSPECIFIED,MeasureSpec.UNSPECIFIED);
                int textHeight=item.getMeasuredHeight()-item.getPaddingTop()-item.getPaddingBottom();
                int vertical=Math.max(0,Math.min(px(6),(px(48)-textHeight)/2));
                item.setPadding(px(6),vertical,px(6),vertical);
            }
            rail.addView(item,new LayoutParams(phonePortrait?-2:-1,px(48)));
            bind(item,"nav-"+id,()->enterSection(id),Color.TRANSPARENT);
        }
        ImageView quick = new ImageView(a);
        quick.setImageDrawable(new MaterialSymbol("quick",style.icon,style.nav,style.nav,false));
        quick.setScaleType(ImageView.ScaleType.FIT_CENTER);
        quick.setContentDescription("快捷控制");
        int quickSize = px(MaterialStyle.CONTROL_HEIGHT);
        pad(quick, (MaterialStyle.CONTROL_HEIGHT - MaterialStyle.SYMBOL) / 2);
        header.addView(quick, cell(quickSize, quickSize, 0));
        bind(quick, "quick", controls, style.nav);
        rail.setPadding(px(9),phonePortrait?0:px(20),px(9),phonePortrait?0:px(16));
        if(cover!=null){
            cover.rail(nav,rail,brand,content);
            cover.header(header,heading,clock,quick);
            cover.status(network);
        }
        if(phonePortrait || cover!=null)status.setVisibility(GONE);

        if (dynamicRail) {
            compactRail=column();
            compactRail.setPadding(px(5),px(20),px(5),px(16));
            compactRail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            compactRail.setAlpha(0f);
            nav.addView(compactRail,new FrameLayout.LayoutParams(px(COMPACT_NAV),-1));
            TextView mark=label("悦",tv.dim(22,27),style.text);
            mark.setGravity(Gravity.CENTER);
            compactRail.addView(mark,new LayoutParams(-1,px(75)));
            for(String id:ids)addCompactIcon(id,48);
        }

        stage=new FrameLayout(a);
        stage.setClipChildren(true);stage.setClipToPadding(true);
        content.addView(stage,new LayoutParams(-1,0,1));
        homeViewport=createViewport();homeViewport.setTag("flippet:safe-area");
        viewport=homeViewport;
        panel=(LinearLayout)viewport.getChildAt(0);
        footer=new LinearLayout(a);content.addView(footer);
        TextView hint=label("方向键选择　·　确认打开",MaterialStyle.CAPTION,style.secondary);
        hint.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);footer.addView(hint,new LayoutParams(0,px(46),1));
        if(phonePortrait)footer.setVisibility(GONE);
        showSection();
    }
    private void addCompactIcon(String id,int height){
        ImageView icon=new ImageView(getContext());
        icon.setTag(id);
        icon.setImageDrawable(new MaterialSymbol(id,style.icon,style.nav,style.nav,false));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pad(icon,10);
        LayoutParams size=new LayoutParams(-1,px(height)-px(8));
        size.setMargins(0,px(4),0,px(4));
        compactRail.addView(icon,size);
    }
    private ScrollView createViewport(){
        ScrollView scroll=new ScrollView(getContext());
        scroll.setFocusable(false);
        LinearLayout rows=column();
        rows.setPadding(0,0,0,px(10));
        scroll.addView(rows);
        stage.addView(scroll);
        return scroll;
    }
    // The toolbar stays outside the scrolling rows. This leaves one stable origin
    // for DPAD reveals, touch settling and restored offsets, including the last page.
    private final class LibraryViewport extends ScrollView {
        int pitch, visibleRows, bottomSpace;
        private boolean touching;
        private final Runnable settle=()->{
            int target=aligned(getScrollY());
            if(isShown() && !touching && target!=getScrollY())smoothScrollTo(0,target);
        };
        LibraryViewport(){super(MaterialHome.this.getContext());setFocusable(false);}
        @Override protected void onMeasure(int width,int height){
            int available=Math.max(1,MeasureSpec.getSize(height));
            int desired=cover==null?px(tv.dim(126,160)):Math.max(cover.px(156),cover.captionHeight()+cover.px(104));
            visibleRows=Math.max(1,available/Math.max(1,desired));
            pitch=Math.max(cover==null?1:desired,available/visibleRows);
            bottomSpace=Math.max(0,available-visibleRows*pitch);
            super.onMeasure(width,height);
        }
        int aligned(int y){
            if(pitch<=0 || getChildCount()==0)return y;
            int max=Math.max(0,getChildAt(0).getHeight()-getHeight());
            return Math.min(max,Math.max(0,Math.round(y/(float)pitch)*pitch));
        }
        @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect){
            if(pitch<=0 || rect.height()>pitch)return super.computeScrollDeltaToGetChildRectOnScreen(rect);
            int row=rect.centerY()/pitch;
            int first=aligned(getScrollY())/pitch;
            first=Math.max(row-visibleRows+1,Math.min(first,row));
            return aligned(first*pitch)-getScrollY();
        }
        @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){
            super.onScrollChanged(x,y,oldX,oldY);
            removeCallbacks(settle);
            if(!touching && aligned(y)!=y)postDelayed(settle,120);
        }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){touching=true;removeCallbacks(settle);}
            boolean handled=super.dispatchTouchEvent(event);
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
                touching=false;removeCallbacks(settle);postDelayed(settle,120);
            }
            return handled;
        }
        @Override protected void onDetachedFromWindow(){removeCallbacks(settle);super.onDetachedFromWindow();}
    }
    private void createLibraryPane(){
        libraryPane=column();
        // Rows may animate within the viewport, but must never draw across its toolbar.
        libraryPane.setClipChildren(true);
        libraryTools=toolbar();
        libraryPane.addView(phonePortrait?horizontalStrip(libraryTools):libraryTools,new LayoutParams(-1,-2));
        libraryViewport=new LibraryViewport();
        libraryViewport.addView(column());
        LayoutParams gridArea=new LayoutParams(-1,0,1);
        gridArea.topMargin=cover!=null?cover.px(8):px(8);
        libraryPane.addView(libraryViewport,gridArea);
        stage.addView(libraryPane);
    }
    private String pendingFocus;
    void prepareRestore(String tag){pendingFocus=tag;}
    void restorePresentation(){
        String tag=pendingFocus;
        pendingFocus=null;
        if(tag==null)return;
        if(position.section.equals("settings") && settings!=null && (tag.startsWith("setting:") || tag.startsWith("settings:"))){
            settings.restore();
            return;
        }
        if("games".equals(position.section) && gamesPage!=null && gamesPage.restore())return;
        View target=findViewWithTag(tag);
        if("games".equals(position.section) && tag.startsWith("game:") && !usable(target))
            target=findViewWithTag("game:category:all");
        if(target==null || !target.isShown() || !target.requestFocus())
            findViewWithTag("material:nav-"+position.section).requestFocus();
    }
    void savePresentation(){
        // Android may temporarily focus the first rail item while the catalog is loading.
        if(pendingFocus!=null){position.tag=pendingFocus;return;}
        if(settings!=null && position.section.equals("settings"))settings.saveOffset();
        if(viewport.getVisibility()==VISIBLE)position.offsets.put(position.section,viewport.getScrollY());
        View focused=findFocus();
        if(focused!=null && focused.getTag() instanceof String)position.tag=(String)focused.getTag();
    }
    boolean back(){
        if(cover!=null && "library".equals(position.section) && cover.exitManagement()){
            cover.libraryTools(libraryTools,this::showSection);
            if(!isInTouchMode())libraryTools.getChildAt(3).requestFocus();
            return true;
        }
        if("games".equals(position.section) && gamesPage!=null && gamesPage.backToCategory())return true;
        if(position.section.equals("settings") && settings!=null && settings.back())return true;
        if (dynamicRail && content.hasFocus()) return findViewWithTag("material:nav-"+position.section).requestFocus();
        String start=NavigationPreferences.material(getContext()).startup();
        if(position.section.equals(start))return false;
        switchTo(start);return true;
    }
    void openSettings(int group){
        switchSection("settings",true);
        settings.openGroup(group);
    }
    boolean refreshSettings(){
        return settings==null || !"settings".equals(position.section) || settings.refreshValues();
    }
    // A deliberate entry from navigation starts at the top. Presentation restoration
    // (returning from an app or child window) has a separate, tag-based path.
    private void enterSection(String next){
        removeCallbacks(preview);pendingSection=null;
        pendingFocus=null;
        quickOrigin=null;
        verticalFrom=verticalTo=null;
        switchSection(next,true);
        if(!position.section.equals(next))return;
        if(next.equals("settings")){
            settings.openGroup(0);
            return;
        }
        if("library".equals(next) || "home".equals(next)){
            position.offsets.put(next,0);
            viewport.scrollTo(0,0);
        }
        if(cover!=null && isInTouchMode())return;
        View target="games".equals(next)?stage.findViewWithTag("game:category:all"):firstControl(stage);
        if(target==null || !target.requestFocusFromTouch())
            findViewWithTag("material:quick").requestFocusFromTouch();
    }
    private static View firstControl(View view){
        if(view.getVisibility()!=VISIBLE || !view.isEnabled())return null;
        if(view.isFocusable() && view.getTag() instanceof String &&
                ((String)view.getTag()).startsWith("material:") && view.isClickable())return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View result=firstControl(group.getChildAt(i));
                if(result!=null)return result;
            }
        }
        return null;
    }
    void switchTo(String next){switchSection(next,false);}
    private void switchSection(String next,boolean stayOnRail){
        if(rail.findViewWithTag("material:nav-"+next)==null || position.section.equals(next))return;
        if(settings!=null && position.section.equals("settings"))settings.saveOffset();
        if(viewport.getVisibility()==VISIBLE)position.offsets.put(position.section,viewport.getScrollY());
        if(cover!=null && cover.exitManagement())cover.libraryTools(libraryTools,this::showSection);
        position.section=next;
        if(getContext() instanceof HomeActivity)((HomeActivity)getContext()).onMaterialSection(next);
        position.tag=position.last.getOrDefault(next,"material:nav-"+next);
        previewing=stayOnRail;
        showSection();
        previewing=false;
        transitions.page(stage,px(9));
        if(stayOnRail){position.tag="material:nav-"+next;return;}
        View target=gameFocus.get(next);
        if(target==null || !target.isAttachedToWindow())target=findViewWithTag(position.tag);
        if(target==null)target=findViewWithTag("material:nav-"+next);
        if(target!=null)target.requestFocus();
    }
    private void showSection(){
        if(compactRail!=null)for(int i=0;i<compactRail.getChildCount();i++){
            View icon=compactRail.getChildAt(i);
            icon.setBackground(position.section.equals(icon.getTag())?surface(style.focus,false):null);
        }
        String section=position.section;
        boolean home=section.equals("home");
        footer.setVisibility(cover!=null || phonePortrait || "games".equals(section)?GONE:VISIBLE);
        overviewInfo.setVisibility(GONE);
        updateBackdrop();
        clock.setVisibility(VISIBLE);
        View destination=rail.findViewWithTag("material:nav-"+section);
        heading.setText(cover==null?((TextView)destination).getText():destination.getContentDescription());
        for(int i=1;i<rail.getChildCount();i++){
            View item=rail.getChildAt(i);
            item.setSelected(("material:nav-"+section).equals(item.getTag()));
        }
        viewport.setOnScrollChangeListener(null);
        viewport.setVisibility(GONE);
        if(section.equals("library") && libraryViewport==null)createLibraryPane();
        if(libraryPane!=null)libraryPane.setVisibility(section.equals("library")?VISIBLE:GONE);
        viewport=section.equals("library")?libraryViewport:homeViewport;
        panel=(LinearLayout)viewport.getChildAt(0);
        for(LinearLayout host:gameViews.values())if(host.getVisibility()==VISIBLE)host.setVisibility(GONE);
        boolean game=section.equals("games")||section.equals("classic");
        viewport.setVisibility(game||section.equals("settings")||section.equals("pcstream")?GONE:VISIBLE);
        if(section.equals("pcstream")){
            LinearLayout host=gameViews.get(section);
            if(host==null){
                host=new StreamPane((HomeActivity)getContext(),this,null,position.last.get(section));
                gameViews.put(section,host);stage.addView(host);
            }
            host.setVisibility(VISIBLE);
            return;
        }
        if(section.equals("settings")){
            LinearLayout host=gameViews.get(section);
            if(host==null){
                host=column();gameViews.put(section,host);stage.addView(host);
                settings=settingsFactory.apply(host);
                if(!previewing)settings.restore();
            }
            host.setVisibility(VISIBLE);
            if(!settings.refreshValues())settings.fill();
            return;
        }
        if(game){
            LinearLayout host=gameViews.get(section);
            if(host==null){
                host=column();
                host.setTag("material:page-"+section);
                if(section.equals("classic"))new MaterialClassics(this,host);
                else gamesPage=new MaterialGames(this,host,phonePortrait,nav.getLayoutParams().width);
                gameViews.put(section,host);stage.addView(host);
            }
            host.setVisibility(VISIBLE);return;
        }
        if(home)refreshOverview();
        if(panel.getChildCount()>0 && (home || renderedFilter==position.filter)){
            restoreViewport(section);
            return;
        }
        if(!home)renderedFilter=position.filter;
        panel.removeAllViews();
        if(home && cover!=null){
            cover.overview(panel,rail.findViewWithTag("material:nav-games")!=null,()->enterSection("games"));
        }else if(home){
            LinearLayout top=new LinearLayout(getContext());if(phonePortrait)top.setOrientation(VERTICAL);panel.addView(top);
            LinearLayout pinned=group(top,"常用应用",2,style.page);
            LinearLayout pinRow=new LinearLayout(getContext());pinned.addView(pinRow);
            java.util.LinkedHashMap<String,AppCatalog.Entry> shortcuts=new java.util.LinkedHashMap<>();
            for(List<AppCatalog.Entry> source:java.util.Arrays.asList(pins,recent,apps)){
                for(AppCatalog.Entry app:source){
                    if(shortcuts.size()==4)break;
                    if(!MaterialGames.visibleShortcut(app))continue;
                    shortcuts.putIfAbsent(app.component.flattenToString(),app);
                }
            }
            for(AppCatalog.Entry app:shortcuts.values())
                pinRow.addView(appEntry("pin-",app,false),cell(0,px(138),1));
            LinearLayout history=group(top,"最近使用",1,style.card);
            LinearLayout historyRow=new LinearLayout(getContext());history.addView(historyRow);
            for(AppCatalog.Entry app:recent){
                if(historyRow.getChildCount()==2)break;
                if(MaterialGames.visibleShortcut(app))historyRow.addView(appEntry("recent-",app,false),cell(0,px(138),1));
            }
            if(historyRow.getChildCount()==0)history.addView(label("暂无使用记录",16,style.secondary));
            boolean gamesVisible=rail.findViewWithTag("material:nav-games")!=null;
            boolean classicVisible=rail.findViewWithTag("material:nav-classic")!=null;
            boolean watchVisible=!classicVisible && HongguoWatchPanel.available(getContext());
            if(gamesVisible || classicVisible || watchVisible)title("游戏与娱乐");
            LinearLayout gamesRow=new LinearLayout(getContext());gamesRow.setBaselineAligned(false);
            if(phonePortrait)gamesRow.setOrientation(VERTICAL);panel.addView(gamesRow);
            int tileHeight=overviewArtSize()+overviewCaptionHeight()+px(16)+px(4);
            if(gamesVisible){
            LinearLayout games=group(gamesRow,"我的游戏",1,style.card);
            LinearLayout entries=new LinearLayout(getContext());entries.setBaselineAligned(false);games.addView(entries);
            entries.setMinimumHeight(tileHeight+2*px(MaterialStyle.GAP/2f));
            java.util.LinkedHashSet<AppCatalog.Entry> featured=new java.util.LinkedHashSet<>();
            for(AppCatalog.Entry app:apps)if(MaterialGames.visibleGame(app))featured.add(app);
            int count=0;
            int slots=classicVisible || phonePortrait ? 3 : watchVisible ? 4 : 6;
            for(AppCatalog.Entry app:featured){
                entries.addView(appEntry("game-",app,false),cell(0,tileHeight,1));
                if(++count==slots)break;
            }
            for(int i=count;i<slots;i++)entries.addView(new android.widget.Space(getContext()),cell(0,tileHeight,1));
            button(games,"games","浏览我的游戏",()->enterSection("games"));
            }
            if(classicVisible){
                LinearLayout classic=group(gamesRow,"经典游戏平台",1,style.card);
                LinearLayout systems=new LinearLayout(getContext());systems.setBaselineAligned(false);classic.addView(systems);
                for(int index=0;index<ClassicDeck.SYSTEM.length;index++){
                    LinearLayout platform=column();platform.setGravity(Gravity.CENTER);platform.setPadding(px(2),px(16),px(2),px(4));
                    MaterialHardware art=new MaterialHardware(getContext(),index,style);
                    // Align the visible console shells with the app icons above the captions.
                    int bottomInset=index==1?8:12;
                    art.setTranslationY(overviewArtSize()*bottomInset/96f);
                    platform.addView(art,new LayoutParams(-1,overviewArtSize()));
                    TextView name=label(ClassicDeck.SYSTEM[index],tv.dim(MaterialStyle.BODY,20),style.ink(1));
                    name.setGravity(Gravity.CENTER);platform.addView(name,new LayoutParams(-1,overviewCaptionHeight()));
                    String system=ClassicDeck.SYSTEM[index];
                    bind(platform,"overview-"+system,()->((HomeActivity)getContext()).openMaterialDeck(system,"全部游戏"),Color.TRANSPARENT);
                    systems.addView(platform,cell(0,tileHeight,1));
                }
                button(classic,"classic","浏览卡带台与收藏柜",()->switchTo("classic"));
            }
            if(watchVisible)HongguoWatchPanel.attach(this,group(gamesRow,"继续观看",1,style.card),tileHeight);
        }else{
            LinearLayout tools=libraryTools;tools.removeAllViews();
            if(cover!=null){
                cover.libraryTools(tools,this::showSection);
            }else{
            String[] filters={"全部应用","常用应用","最近使用"};
            for(int i=0;i<filters.length;i++){
                final int index=i;
                button(tools,"filter-"+i,filters[i],()->{
                    if(position.filter==index)return;
                    position.filter=index;position.offsets.put("library",0);showSection();
                    findViewWithTag("material:filter-"+index).requestFocus();
                });
                View chip=tools.getChildAt(i);chip.setSelected(position.filter==i);
                chip.setBackground(surface(chip.isSelected()?style.focus:style.page,false));
            }
            tools.addView(new Space(getContext()),new LayoutParams(0,1,1));
            button(tools,"manage","整理常用",()->open.accept("manage"));
            button(tools,"choose","添加常用",()->open.accept("choose:add"));
            button(tools,"customize","显示管理",()->open.accept("customize"));
            }
            ViewGroup matrix=new ViewGroup(getContext()){
                int columns,step;
                @Override protected void onMeasure(int w,int h){
                    int width=MeasureSpec.getSize(w);
                    columns=cover==null?tv.columns(width,px(MaterialStyle.APP_WIDTH)):
                            Math.max(1,Math.min(4,width/cover.px(getResources().getConfiguration().fontScale>1.15f?172:132)));
                    libraryColumns=columns;
                    step=width/columns;
                    int gap=cover!=null?cover.px(8):px(MaterialStyle.GAP);
                    for(int i=0;i<getChildCount();i++)getChildAt(i).measure(
                            MeasureSpec.makeMeasureSpec(Math.max(1,step-gap),MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(Math.max(1,cover!=null?libraryViewport.pitch-gap:Math.min(px(tv.dim(112,146)),libraryViewport.pitch-gap)),MeasureSpec.EXACTLY));
                    setMeasuredDimension(width,((getChildCount()+columns-1)/columns)*libraryViewport.pitch+libraryViewport.bottomSpace);
                }
                @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
                    for(int i=0;i<getChildCount();i++){
                        View tile=getChildAt(i);
                        int x=(i%columns)*step+(cover==null?px(MaterialStyle.GAP/2):cover.px(4)),y=(i/columns)*libraryViewport.pitch+(libraryViewport.pitch-tile.getMeasuredHeight())/2;
                        tile.layout(x,y,x+tile.getMeasuredWidth(),y+tile.getMeasuredHeight());
                    }
                }
            };
            List<AppCatalog.Entry> visible=position.filter==1?pins:position.filter==2?recent:apps;
            for(AppCatalog.Entry app:visible)matrix.addView(cover==null?appEntry("installed-",app,false):cover.appTile(app,"installed-",92));
            libraryGrid=matrix;
            panel.addView(matrix);
            if(visible.isEmpty()){
                TextView empty=label("暂无可显示的应用",16,style.secondary);
                if(cover!=null){
                    empty.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,cover.px(28));
                    empty.setGravity(Gravity.CENTER);
                    empty.setMinHeight(cover.px(120));
                }
                panel.addView(empty);
            }
        }
        restoreViewport(section);
    }
    private void restoreViewport(String section){
        ScrollView owner=viewport;
        viewport.post(()->{if(!position.section.equals(section) || viewport!=owner)return;
            int y=position.offsets.getOrDefault(section,0);
            viewport.scrollTo(0,viewport==libraryViewport?libraryViewport.aligned(y):y);
            viewport.setOnScrollChangeListener((v,x,top,ox,oy)->position.offsets.put(section,top));
        });
    }
    @Override public void requestChildFocus(View child,View focused){
        super.requestChildFocus(child,focused);
        if(gameViews==null || position==null)return;
        if (stage != null) {
            for (int i=1;i<rail.getChildCount();i++) rail.getChildAt(i).setActivated(child == content);
            if (dynamicRail) setRailCollapsed(child == content);
        }
        LinearLayout game=gameViews.get(position.section);
        if(game!=null && game.findFocus()==focused && focused!=null){
            gameFocus.put(position.section,focused);
            if(focused.getTag() instanceof String){
                position.tag=(String)focused.getTag();position.last.put(position.section,position.tag);
            }
        }
    }
    private boolean isInsideStage(View view) {
        while (view != stage && view.getParent() instanceof View) {
            view = (View)view.getParent();
        }
        return view == stage;
    }
    @Override public View focusSearch(View focused, int direction) {
        View dest = super.focusSearch(focused, direction);
        if (direction == FOCUS_UP && stage.hasFocus() && (dest == null || !isInsideStage(dest))) {
            return findViewWithTag("material:quick");
        }
        if (direction == FOCUS_LEFT && position != null && dynamicRail && content.hasFocus()
                && (dest == null || dest.getParent() == rail)) {
            return findViewWithTag("material:nav-" + position.section);
        }
        return dest;
    }

    private View quickOrigin,verticalFrom,verticalTo;
    private int verticalKey,libraryColumns=1,enterKey;
    private long enterPress=-1;

    private boolean edge(View from,int key,boolean repeated){
        if(repeated)return true;
        if(key==KeyEvent.KEYCODE_DPAD_UP){
            quickOrigin=from;
            removeCallbacks(preview);pendingSection=null;
            findViewWithTag("material:quick").requestFocusFromTouch();
        }else if(key==KeyEvent.KEYCODE_DPAD_LEFT && !phonePortrait){
            findViewWithTag("material:nav-"+position.section).requestFocusFromTouch();
        }
        return true;
    }
    private static int centerX(View view){
        // Use layout coordinates, independent of focus animation scale.
        int x=view.getWidth()/2+view.getLeft();
        while(view.getParent() instanceof View){
            view=(View)view.getParent();
            x+=view.getLeft()-view.getScrollX();
        }
        return x;
    }
    private static boolean usable(View item){
        return item!=null && item.isShown() && item.isEnabled() && item.isFocusable();
    }
    private static View nearest(View from,List<View> row){
        int center=centerX(from),distance=Integer.MAX_VALUE;
        View best=null;
        for(View v:row){
            int gap=Math.abs(centerX(v)-center);
            if(gap<distance){distance=gap;best=v;}
        }
        return best;
    }
    private static java.util.ArrayList<View> controls(ViewGroup parent,int start,int end){
        java.util.ArrayList<View> result=new java.util.ArrayList<>();
        for(int i=start;i<end && i<parent.getChildCount();i++){
            View v=parent.getChildAt(i);
            if(usable(v))result.add(v);
        }
        return result;
    }
    private boolean goTo(View from,View target,int key,boolean repeated){
        if(!usable(target))return edge(from,key,repeated);
        if(key==KeyEvent.KEYCODE_DPAD_UP || key==KeyEvent.KEYCODE_DPAD_DOWN){
            verticalFrom=from;verticalTo=target;verticalKey=key;
        }else verticalFrom=verticalTo=null;
        if(target!=from)target.requestFocusFromTouch();
        return true;
    }
    // Only adjacent visual rows participate. A direct reversal returns to the
    // same item even when a row has fewer cards than its neighbour.
    private boolean rows(View from,int key,boolean repeated,List<List<View>> rows){
        for(int i=0;i<rows.size();i++){
            List<View> row=rows.get(i);
            int column=row.indexOf(from);
            if(column<0)continue;
            if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT){
                int n=column+(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);
                return goTo(from,n>=0 && n<row.size()?row.get(n):null,key,repeated);
            }
            int step=key==KeyEvent.KEYCODE_DPAD_UP?-1:1;
            for(int j=i+step;j>=0 && j<rows.size();j+=step){
                List<View> next=rows.get(j);
                if(!next.isEmpty())return goTo(from,nearest(from,next),key,repeated);
            }
            return edge(from,key,repeated);
        }
        return false;
    }
    private void overviewRows(View view,List<List<View>> rows){
        if(view.getVisibility()!=VISIBLE)return;
        String id=String.valueOf(view.getTag());
        if(usable(view) && id.startsWith("material:")){
            int index=-1;
            if(cover!=null && (id.startsWith("material:recent-") || id.startsWith("material:game-")))index=2;
            else if(cover!=null && id.equals("material:games"))index=1;
            else if(cover!=null && id.startsWith("material:hongguo-"))index=3;
            else if(id.startsWith("material:pin-"))index=0;
            else if(id.startsWith("material:recent-"))index=phonePortrait?1:0;
            else if(id.startsWith("material:game-"))index=2;
            else if(id.equals("material:games"))index=3;
            else if(id.equals("material:hongguo-resume") || id.equals("material:hongguo-empty"))index=phonePortrait?4:2;
            else if(id.equals("material:hongguo-history"))index=phonePortrait?5:3;
            if(index>=0){rows.get(index).add(view);return;}
        }
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)overviewRows(group.getChildAt(i),rows);
        }
    }
    private boolean moveInSection(View from,String tag,int key,boolean repeated){
        boolean up=key==KeyEvent.KEYCODE_DPAD_UP,down=key==KeyEvent.KEYCODE_DPAD_DOWN;
        if((up || down) && from==verticalTo && verticalKey!=key && usable(verticalFrom)
                && isInsideStage(verticalFrom))return goTo(from,verticalFrom,key,repeated);
        if("home".equals(position.section)){
            List<List<View>> bands=new java.util.ArrayList<>();
            for(int i=0;i<6;i++)bands.add(new java.util.ArrayList<>());
            overviewRows(panel,bands);
            // The games heading is above the right column only. Moving through
            // the left column should go directly between pinned and recent apps.
            if(cover!=null && !bands.get(1).isEmpty() &&
                    ((up && tag.startsWith("material:recent-")) ||
                    (down && tag.startsWith("material:pin-") && !bands.get(2).isEmpty()))){
                View heading=bands.get(1).get(0);
                int left=centerX(heading)-heading.getWidth()/2;
                if(centerX(from)<left && centerX(bands.get(2).get(0))<left)bands.get(1).clear();
            }
            if(cover==null && !phonePortrait && bands.get(2).size()==1 && bands.get(2).get(0).getTag().toString().startsWith("material:hongguo-")){
                if(key==KeyEvent.KEYCODE_DPAD_LEFT && bands.get(2).contains(from))
                    return goTo(from,panel.findViewWithTag("material:games"),key,repeated);
                if(up && tag.equals("material:games"))bands.get(2).clear();
            }
            return rows(from,key,repeated,bands);
        }
        if("pcstream".equals(position.section) && gameViews.get("pcstream") instanceof StreamPane)
            return rows(from,key,repeated,((StreamPane)gameViews.get("pcstream")).rows);
        if("library".equals(position.section) && libraryGrid!=null){
            int count=libraryGrid.getChildCount();
            if(from.getParent()==libraryTools){
                if(down){
                    if(count==0)return true;
                    // The three filters align from the left, the three management actions from the right.
                    List<View> buttons=controls(libraryTools,0,libraryTools.getChildCount());
                    int index=buttons.indexOf(from);
                    int column=cover!=null?index:index<3?index:libraryColumns-(buttons.size()-index);
                    int slot=Math.max(0,Math.min(Math.min(libraryColumns,count)-1,column));
                    return goTo(from,libraryGrid.getChildAt(slot),key,repeated);
                }
                return rows(from,key,repeated,java.util.Collections.singletonList(controls(libraryTools,0,libraryTools.getChildCount())));
            }
            if(from.getParent()!=libraryGrid)return false;
            int i=libraryGrid.indexOfChild(from);
            if(up && i<libraryColumns){
                List<View> buttons=controls(libraryTools,0,libraryTools.getChildCount());
                int slot=cover!=null?i:i<3?i:buttons.size()-(libraryColumns-i);
                View target=slot>=0 && slot<buttons.size() && (i<3 || slot>=3)?buttons.get(slot):nearest(from,buttons);
                return goTo(from,target,key,repeated);
            }
            if(down && (i/libraryColumns+1)*libraryColumns>=count)return true;
            if(key==KeyEvent.KEYCODE_DPAD_LEFT && i%libraryColumns==0)return edge(from,key,repeated);
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT && (i%libraryColumns==libraryColumns-1 || i+1==count))return true;
            int next=up?i-libraryColumns:down?Math.min(count-1,i+libraryColumns):i+(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);
            return goTo(from,libraryGrid.getChildAt(next),key,repeated);
        }
        if("games".equals(position.section) && tag.startsWith("game:") && gamesPage!=null){
            if(gamesPage.move(from,key))return true;
            if(up && phonePortrait)return findViewWithTag("material:nav-games").requestFocusFromTouch();
            ViewGroup parent=(ViewGroup)from.getParent();
            return rows(from,key,repeated,java.util.Collections.singletonList(controls(parent,0,parent.getChildCount())));
        }
        return false;
    }


    @Override public boolean dispatchKeyEvent(KeyEvent event){
        View current=findFocus();
        String tag=current==null?"":String.valueOf(current.getTag());
        int directionKey = RemoteKeys.normalize(event.getKeyCode(), false);
        if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()>0
                && event.getDownTime()==enterPress && directionKey==enterKey)return true;
        if(current!=null && current.getParent()==rail && tag.startsWith("material:nav-")){
            int previous=phonePortrait?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_UP;
            int next=phonePortrait?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_DOWN;
            if(directionKey==previous || directionKey==next){
                if(event.getAction()==KeyEvent.ACTION_DOWN){
                    int index=rail.indexOfChild(current)+(directionKey==next?1:-1);
                    if(index>0 && index<rail.getChildCount())rail.getChildAt(index).requestFocus();
                    else if(index==0 && !phonePortrait && event.getRepeatCount()==0){
                        quickOrigin=current;
                        findViewWithTag("material:quick").requestFocus();
                    }
                }
                return true;
            }
        }
        if(tag.startsWith("material:nav-")){
            boolean into=directionKey==(phonePortrait?KeyEvent.KEYCODE_DPAD_DOWN:KeyEvent.KEYCODE_DPAD_RIGHT);
            if(into || directionKey==KeyEvent.KEYCODE_DPAD_CENTER || directionKey==KeyEvent.KEYCODE_ENTER){
                if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0){
                    enterPress=event.getDownTime();enterKey=directionKey;
                    enterSection(tag.substring("material:nav-".length()));
                }
                return true;
            }
            if(directionKey==(phonePortrait?KeyEvent.KEYCODE_DPAD_UP:KeyEvent.KEYCODE_DPAD_LEFT))return true;
            return super.dispatchKeyEvent(event);
        }
        if(current!=null && !(current instanceof EditText) && event.getAction()==KeyEvent.ACTION_DOWN &&
                directionKey>=KeyEvent.KEYCODE_DPAD_UP && directionKey<=KeyEvent.KEYCODE_DPAD_RIGHT){
            if(tag.equals("material:quick")){
                if(directionKey==KeyEvent.KEYCODE_DPAD_DOWN || directionKey==KeyEvent.KEYCODE_DPAD_LEFT){
                    if(quickOrigin==null || !quickOrigin.isShown() || !quickOrigin.isAttachedToWindow() ||
                            !quickOrigin.requestFocusFromTouch())enterSection(position.section);
                }
                return true;
            }
            if(stage.hasFocus() && !"settings".equals(position.section) &&
                    moveInSection(current,tag,directionKey,event.getRepeatCount()>0))return true;
        }
        if(settings!=null && position.section.equals("settings") && stage.hasFocus() && event.getAction()==KeyEvent.ACTION_DOWN){
            int key=RemoteKeys.normalize(event.getKeyCode(),false);
            View focus=findFocus();
            if(key==KeyEvent.KEYCODE_DPAD_LEFT && focus!=null && String.valueOf(focus.getTag()).startsWith("settings:category:"))
                return findViewWithTag("material:nav-settings").requestFocus();
            if(settings.key(key))return true;
        }
        return super.dispatchKeyEvent(event);
    }
    private void title(String text){
        TextView heading=label(text,tv.dim(MaterialStyle.SECTION,25),style.text);
        heading.setMinHeight(px(40));
        panel.addView(heading,new LayoutParams(-1,-2));
    }
    LinearLayout toolbar(){
        LinearLayout bar=new LinearLayout(getContext());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        return bar;
    }
    ImageView appIcon(Drawable icon){
        ImageView image=new ImageView(getContext());
        pad(image,MaterialStyle.ICON_INSET);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImageDrawable(icon);
        return image;
    }
    void button(LinearLayout row,String id,String name,Runnable action){
        TextView item=label(name,tv.dim(MaterialStyle.BODY,20),style.text);
        item.setPadding(px(MaterialStyle.CONTROL_PAD),0,px(MaterialStyle.CONTROL_PAD),0);
        item.setHorizontallyScrolling(false);
        item.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        item.setMinHeight(px(MaterialStyle.CONTROL_HEIGHT));
        item.setGravity(Gravity.CENTER);
        row.addView(item,cell(-2,-2,0));bind(item,id,action,style.nav);
    }
    void bind(View item,String id,Runnable action,int color){
        item.setDefaultFocusHighlightEnabled(false);item.setTag("material:"+id);
        item.setFocusable(true);item.setFocusableInTouchMode(cover==null);item.setOnClickListener(v->action.run());
        boolean navigation=id.startsWith("nav-");
        if(navigation){
            android.graphics.drawable.StateListDrawable background=new android.graphics.drawable.StateListDrawable();
            if(cover!=null){
                background.addState(new int[]{android.R.attr.state_pressed},cover.surface(style.focus,true));
                background.addState(new int[]{android.R.attr.state_selected},cover.surface(style.focus,true));
            }
            background.addState(new int[]{android.R.attr.state_focused},surface(style.focus,true));
            background.addState(new int[]{android.R.attr.state_selected,android.R.attr.state_activated},surface(style.card,false));
            background.addState(new int[]{},surface(color,false));
            item.setBackground(background);
        }else item.setBackground(surface(color,false));
        item.setOnFocusChangeListener((v,on)->{
            boolean entry=v instanceof LinearLayout && ((LinearLayout)v).getChildCount()>0
                    && ((LinearLayout)v).getChildAt(0) instanceof ImageView;
            if(cover==null){
                if(entry)transitions.focus(((LinearLayout)v).getChildAt(0),on,false,true);
                else if(!id.startsWith("hongguo-"))transitions.focus(v,on,id.startsWith("nav-") || id.startsWith("game-app-") || id.startsWith("platform"),false);
            }
            if (!navigation && !id.startsWith("game-app-")) v.setBackground(surface(v.isSelected() || (on && "quick".equals(id))?style.focus:color,on));
            if(previewEnabled && id.startsWith("nav-")){
                removeCallbacks(preview);
                pendingSection=on?id.substring(4):null;
                if(on)postDelayed(preview,125);
            }
            if(on){position.tag=(String)v.getTag();
                if(!id.startsWith("nav-") && !"quick".equals(id))position.last.put(position.section,position.tag);}
        });
    }
    private int overviewArtSize(){return px(tv.dim(64,80))-px(12);}
    private int overviewCaptionHeight(){
        return (int)Math.ceil(px(tv.dim(MaterialStyle.BODY,20))*getResources().getConfiguration().fontScale*1.65);
    }
    private View entry(String id,String name,Drawable icon,boolean record,String description,Runnable action){
        boolean overviewGame=id.startsWith("game-");
        boolean installed=id.startsWith("installed-");
        ImageView art=appIcon(icon);
        TextView title=label(name,tv.dim(MaterialStyle.BODY,20),style.text);
        int size=px(record?46:tv.dim(MaterialStyle.ICON,installed?96:100));
        LinearLayout box;
        if(!record && !overviewGame){
            // Measure actual fallback glyphs before the icon consumes the tile height.
            int limit=installed || tv.size==0 ? size : px(112);
            box=new LinearLayout(getContext()){
                @Override protected void onMeasure(int width,int height){
                    if(MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED){
                        int w=MeasureSpec.getSize(width);
                        title.measure(MeasureSpec.makeMeasureSpec(Math.max(1,w-getPaddingLeft()-getPaddingRight()),MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                        int room=MeasureSpec.getSize(height)-getPaddingTop()-getPaddingBottom()-title.getMeasuredHeight();
                        int side=Math.max(1,Math.min(limit,Math.min(w*3/4,room)));
                        ViewGroup.LayoutParams lp=art.getLayoutParams();
                        lp.width=lp.height=side;
                    }
                    super.onMeasure(width,height);
                }
            };
            box.setOrientation(VERTICAL);box.setClipChildren(false);box.setClipToPadding(false);
        }else box=column();
        box.setGravity(Gravity.CENTER);pad(box,2);
        if(record)box.setOrientation(HORIZONTAL);
        if (!record) box.setPadding(px(2),px(12),px(2),px(4));
        int edgeSize=overviewGame?overviewArtSize():size;
        if(overviewGame)box.setPadding(px(2),px(16),px(2),px(4));
        box.addView(art,new LayoutParams(edgeSize,edgeSize));
        LinearLayout labels=column();labels.setGravity(record?Gravity.LEFT:Gravity.CENTER);
        if(record)labels.setPadding(px(12),0,0,0);
        title.setGravity(record?Gravity.LEFT:Gravity.CENTER);labels.addView(title,new LayoutParams(-1,overviewGame?overviewCaptionHeight():-2));
        if(record)labels.addView(label(description,14,style.secondary));box.addView(labels);
        bind(box,id,action,record?style.nav:Color.TRANSPARENT);
        if (!record) bindEnhancedIcon(box, art, title, Color.TRANSPARENT);
        return box;
    }

    void bindEnhancedIcon(View box, ImageView art, TextView title, int idleColor) {
        if(cover!=null)return; // Keep the icon inside its cell at every focus level.
        boolean game = String.valueOf(box.getTag()).startsWith("material:game-app-");
        boolean enhanced = transitions.level == 2;
        if (!enhanced && !game) return;
        GradientDrawable fill = surface(idleColor, false);
        int ink = style.light ? Color.WHITE : style.page;
        android.animation.ValueAnimator animator = game ? null : android.animation.ValueAnimator.ofFloat(0f, 1f);
        if (animator != null) {
            animator.setDuration(transitions.time(180, 210));
            animator.addUpdateListener(animation -> {
                float progress = (float) animation.getAnimatedValue();
                fill.setColor(MaterialStyle.mix(idleColor, style.stroke, progress));
                title.setTextColor(MaterialStyle.mix(style.secondary, ink, progress));
            });
        }
        box.setBackground(fill);
        View.OnFocusChangeListener base = box.getOnFocusChangeListener();
        if (enhanced) art.setAlpha(.88f);
        title.setTextColor(style.secondary);
        box.setOnFocusChangeListener((v, on) -> {
            base.onFocusChange(v, on);
            if (!game) v.setBackground(fill);
            if (enhanced) art.animate().translationY(on ? -px(4) : 0).alpha(on ? 1f : .88f);
            if (game) {
                fill.setColor(on ? style.stroke : idleColor);
                title.setTextColor(on ? ink : style.secondary);
                return;
            }
            Object current = animator.getAnimatedValue();
            animator.cancel();
            animator.setFloatValues(current == null ? 0f : (float) current, on ? 1f : 0f);
            animator.start();
        });
    }
    private View appEntry(String prefix,AppCatalog.Entry app,boolean record){
        String pkg=app.component.getPackageName();
        String type=app.category==android.content.pm.ApplicationInfo.CATEGORY_GAME?"游戏应用":"应用";
        if(SectionApps.isEmulator(pkg))type="模拟器";
        View item=entry(prefix+app.id(),app.title,app.icon,record,type,()->launch.accept(app.id()));
        item.setOnLongClickListener(v->{open.accept("edit:"+app.id());return true;});
        return item;
    }
    private LinearLayout group(LinearLayout row,String title,int weight,int color){
        if(MaterialWallpaper.mode(getContext())==MaterialWallpaper.WALLPAPER)
            color=(color&0x00ffffff)|0xc4000000;
        LinearLayout group=column();pad(group,14);group.setBackground(surface(color,false));
        row.addView(group,row.getOrientation()==VERTICAL?cell(-1,-2,0):cell(0,-2,weight));
        TextView heading=label(title,tv.dim(MaterialStyle.SECTION,25),style.text);heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setMinHeight(px(40));
        group.addView(heading,new LayoutParams(-1,-2));
        return group;
    }
}
