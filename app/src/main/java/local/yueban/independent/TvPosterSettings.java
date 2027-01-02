package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/** Shared settings routes, independent theme and navigation state. Item IDs, rather than row positions, survive conditional visibility. */
final class TvPosterSettings extends DesktopSettings {
    static final String[] GROUPS={"首页与应用","壁纸与外观","手机与遥控","桌面与启动","网络与声音","画面与显示","系统与关于"};
    private static final int[] IDS={0,1,4,8,3,2,6};
    private static int categoryId(int index){return IDS[index];}
    // Reset only on a new visit. Rendering after Back restores the saved row and scroll offset.
    static void beginFromHome(Bundle state){
        int first=categoryId(0);
        state.putInt("hub.group",first);
        state.putBoolean("hub.content",false);
        state.remove("hub.wizard");
        // An old item ID can otherwise override the category during template migration.
        state.remove("hub.item."+first);
        state.remove("hub.item."+first+".offset");
    }
    private static final String[][] source=PosterSettingsHub.ROWS;
    private static final String[][] ROWS={
        {source[0][0],source[0][3],"dock~图标与位置~设置数量、形状与位置锁定","visibility~应用显隐~选择桌面中显示的应用",
         source[0][1],"overview-info~时钟与总览信息~设置时间、天气、设备信息和实时网速","controls~编辑快捷控制~选择快捷面板上的功能"},
        {source[1][2],source[1][3],"poster-palette~主题配色~选择桌面和菜单的配色","effects~磨砂与动效~调整背景清晰度和切换动画","pet-enable~桌面宠物~显示与互动设置"},
        {source[4][0],source[4][3],source[4][4],"remote-permission~遥控权限~管理手机遥控的辅助功能权限",source[4][2]},
        {source[0][4],source[2][2],source[2][3],source[2][4],
         "display-connection~显示与连接~查看外接屏，手动在电视上打开独立悦伴桌面"},
        {"wifi~Wi-Fi 网络~连接无线网络",source[3][4],source[3][0],source[3][1],source[3][2]},
        {source[2][0],source[2][1],source[2][5],source[2][6]},
        {source[6][3],source[6][0],"system~Android 系统设置~打开手机的系统设置",source[6][2],source[7][0],PosterSettingsHub.SYSTEM_CHECK}
    };
    private final String[][] rows;
    private String rowValue(String id){
        return value.apply(id);
    }
    final int PAPER, RAIL, ACTIVE, SELECTED, INK, MUTED, VALUE, LIGHT, CARD, FOCUS_TEXT;

    private static int blend(int background,int foreground,float amount){
        return android.graphics.Color.rgb(
            Math.round(AmbientMotion.mix(android.graphics.Color.red(background),android.graphics.Color.red(foreground),amount)),
            Math.round(AmbientMotion.mix(android.graphics.Color.green(background),android.graphics.Color.green(foreground),amount)),
            Math.round(AmbientMotion.mix(android.graphics.Color.blue(background),android.graphics.Color.blue(foreground),amount)));
    }
    final Activity host;
    final Bundle state;
    final Consumer<String> open;
    final Function<String,String> value;
    final boolean wide;
    final float unit;
    final ArrayList<View> tabs=new ArrayList<>(), items=new ArrayList<>();
    LinearLayout left,right,list;
    TextView title, displayInfo;
    private TextView wizardAction;
    private final java.util.Map<String,TextView> badges=new java.util.HashMap<>();
    private int sectionGeneration;

    // Keep the current View and scroll position for status-only updates.
    boolean refreshValues(){
        if (displayInfo!=null) setValue(displayInfo,value.apply("display-info"));
        for(String spec:rows[group]){
            String id=spec.substring(0,spec.indexOf('~'));
            String next=rowValue(id);
            TextView badge=badges.get(id);
            if ((badge==null)!=(next==null)) return false;
            if (badge!=null) setValue(badge,next);
        }
        return true;
    }
    private void setValue(TextView view,String next){
        if(!android.text.TextUtils.equals(view.getText(),next))view.setText(next);
    }
    void saveOffset(){
        if(state.getBoolean("hub.content",false) && list!=null && list.isLaidOut())
            state.putInt(memory()+".offset",((ScrollView)list.getParent()).getScrollY());
    }
    int group;
    boolean ready;
    TvPosterSettings(Activity a,Bundle b,Function<String,String> read,Consumer<String> action){
        if(FamilyMode.visible()){
            rows=ROWS.clone();
            int count=ROWS[0].length;
            rows[0]=java.util.Arrays.copyOf(ROWS[0],count+1);
            rows[0][count]="family~长辈模式~单独选择应用和字号，保留原桌面布局";
        }else rows=ROWS;
        host=a; state=b; value=read; open=action;
        AmbientStyle style=AmbientStyle.from(a);
        if(style!=null && style.customized){
            AmbientTokens.Palette p=style.palette;
            PAPER=p.canvas;
            RAIL=blend(p.canvas,p.accent,.18f);
            CARD=p.surfaceRaised;
            ACTIVE=p.focusRing;
            SELECTED=blend(p.canvas,p.accent,.55f);
            INK=p.textPrimary;
            MUTED=p.textSecondary;
            VALUE=p.selectedIndicator;
            FOCUS_TEXT=p.focusEdge;
            LIGHT=FOCUS_TEXT;
        }else{
            AmbientControlGlass.Adaptive colors=AmbientControlGlass.Adaptive.forWallpaper(
                    a instanceof HomeActivity ? ((HomeActivity)a).controlWallpaper() : null);
            PAPER=colors.canvas; RAIL=colors.rail; CARD=colors.card;
            ACTIVE=colors.active; SELECTED=colors.selected;
            INK=colors.ink; MUTED=colors.muted; VALUE=colors.value;
            LIGHT=FOCUS_TEXT=colors.onActive;
        }
        ResponsiveLayout w=ResponsiveLayout.from(a);
        wide=w.twoPane();
        unit=wide?Math.min(w.availableWidthPx/1920f,w.availableHeightPx/1080f):Math.min(w.availableWidthPx/900f,w.availableHeightPx/1220f);
        int saved=b.getInt("hub.group",0);
        String item=b.getString("hub.item."+saved,"");
        if(item.equals("mobile-layout") || item.equals("welcome-guide"))item="phone-remote";
        if(item.startsWith("pet-"))item="pet-enable";
        
        if(item.equals("motion") || item.equals("frost-strength") || item.equals("material-tv_effect") || item.equals("background-mode"))item="effects";
        if(item.equals("material-theme"))item="poster-palette";
        else if(item.startsWith("material-") || item.equals("classic-layout"))item="navigation";
        for(int i=0;i<IDS.length;i++)if(IDS[i]==saved)group=i;
        if(saved==5)group=1;
        if(saved==7)group=6;
        for(int i=0;i<rows.length;i++)for(String spec:rows[i])if(spec.startsWith(item+"~"))group=i;
        if(saved!=categoryId(group) || !item.equals(b.getString(memory(),""))){
            b.putInt("hub.group",categoryId(group));
            b.putString(memory(),item);
            b.remove(memory()+".offset");
            if(saved!=categoryId(group))b.remove("hub.item."+saved);
        }
    }
    int px(int n){return Math.max(1,Math.round(n*unit));}
    LinearLayout box(boolean vertical){
        LinearLayout v=new LinearLayout(host);
        v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    TextView text(String s,int size,int color){
        TextView t=new TextView(host); t.setText(s);t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.max(px(size),host.getResources().getDisplayMetrics().scaledDensity*(size>=34?15:12)));
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    LinearLayout column(LinearLayout root,boolean rail){
        LinearLayout col=box(true);col.setGravity(Gravity.TOP);
        col.setBackgroundColor(wide&&rail?RAIL:PAPER);
        root.addView(col,wide&&rail?new LinearLayout.LayoutParams(px(556),-1):new LinearLayout.LayoutParams(0,-1,1));
        int edge=px(wide?(rail?66:82):40);
        col.setPadding(edge,px(wide?(rail?58:88):64),edge,px(40));
        return col;
    }
    LinearLayout scrolling(LinearLayout col){
        ScrollView sc=new ScrollView(host);
        sc.setFocusable(false);
        col.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout rows=box(true);rows.setGravity(Gravity.TOP);sc.addView(rows);
        return rows;
    }
    void style(View v,boolean focus,boolean selected,boolean rail){
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(px(wide?24:32));
        bg.setColor(focus?ACTIVE:selected?SELECTED:rail?0:CARD);
        v.setBackground(bg);
        recolor(v,focus,selected);
    }
    void recolor(View v,boolean on,boolean selected){
        if(v instanceof TextView){
            TextView t=(TextView)v;
            if(t.getTag()==null)t.setTag(t.getCurrentTextColor());
            int normal=(Integer)t.getTag();t.setTextColor(on?(normal==INK?FOCUS_TEXT:LIGHT):selected?INK:normal);
        }else if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)recolor(g.getChildAt(i),on,selected);
        }
    }
    void add(LinearLayout rows,View row,int height,int gap){
        row.setFocusable(true);row.setDefaultFocusHighlightEnabled(false);
        row.setMinimumHeight(px(height));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=px(gap);rows.addView(row,lp);
    }
    private TvSettingsScene scene;
    private LinearLayout categories;
    boolean refreshSceneWallpaper(View parent){
        if(scene==null)return false;
        scene.updateWallpaper(parent);return true;
    }
    private void previewGroup(){
        StringBuilder text=new StringBuilder();
        for(int i=0;i<Math.min(3,rows[group].length);i++){
            if(i>0)text.append("、");
            text.append(rows[group][i].split("~")[1]);
        }
        scene.show(group,"",GROUPS[group],text.toString());
    }
    // R48 keeps the seven category rows in place. Up from the first category
    // reaches the header action and Down returns to that category.
    private void addWizardAction(LinearLayout rail,TextView heading){
        LinearLayout header=box(false);
        header.setPadding(0,0,wide?px(26):px(16),px(wide?36:46));
        rail.addView(header,-1,wide?px(136):-2);
        heading.setPadding(px(wide?40:24),0,0,0);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        wizardAction=wide?scene.label("设置向导",32,false):text("设置向导",36,INK);
        wizardAction.setTag("setting:setup-wizard");
        wizardAction.setGravity(Gravity.CENTER);
        wizardAction.setPadding(px(35),px(16),px(35),px(16));
        if(!wide)wizardAction.setMinimumHeight(Math.round(48*host.getResources().getDisplayMetrics().density));
        wizardAction.setFocusable(true);
        wizardAction.setDefaultFocusHighlightEnabled(false);
        header.addView(wizardAction);
        paintWizard(false);
        wizardAction.setOnFocusChangeListener((v,on)->{
            paintWizard(on);
            if(on && scene!=null)scene.show(3,"setup-wizard","设置向导",PosterSettingsHub.WIZARD_HINT);
        });
        wizardAction.setOnClickListener(v->{
            if(!v.hasFocus())v.requestFocusFromTouch();
            state.putBoolean("hub.wizard",true);
            open.accept("setup-wizard");
        });
    }
    private void paintWizard(boolean focused){
        int fill=wide?(focused?TvSettingsScene.WHITE:0x1fffffff):(focused?ACTIVE:CARD);
        int ink=wide?(focused?TvSettingsScene.DARK:TvSettingsScene.WHITE):(focused?FOCUS_TEXT:INK);
        wizardAction.setBackground(TvSettingsScene.round(fill,px(25)));
        wizardAction.setTextColor(ink);
    }
    private void buildScene(LinearLayout root){
        scene=new TvSettingsScene(host,root,"",()->{if(!back())host.onBackPressed();});
        title=scene.label("设置",54,true);title.setTag("tv:heading");
        addWizardAction(scene.menu,title);
        // Keep both viewports measured. A category change must never collapse
        // the menu or give Android a frame in which to focus a different row.
        FrameLayout pages=new FrameLayout(host);
        scene.menu.addView(pages,new LinearLayout.LayoutParams(-1,0,1));
        categories=scene.scroll(pages);left=categories;
        list=scene.scroll(pages);right=list;
        for(int i=0;i<GROUPS.length;i++){
            int index=i;
            LinearLayout row=scene.row(GROUPS[i],"",i,true);
            row.setTag("settings:category:"+categoryId(i));
            row.setOnClickListener(v->{select(index);enter(false);});
            row.setOnFocusChangeListener((v,on)->{
                if(on&&ready){state.putBoolean("hub.content",false);select(index);previewGroup();}
                scene.paint(v,on);
            });
            scene.append(categories,row,false);tabs.add(row);
        }
        scene.finish(categories);
        fill();visible(state.getBoolean("hub.content",false));ready=true;
    }
    private void sceneRows(){
        for(String spec:rows[group]){
            String[] f=spec.split("~");String id=f[0],value=rowValue(id);
            if(value==null)continue;
            LinearLayout row=scene.row(f[1],value,-1,!id.equals("mute")&&!id.equals("senior"));
            row.setTag("setting:"+id);
            badges.put(id,(TextView)row.getChildAt(1));
            row.setOnFocusChangeListener((v,on)->{
                scene.paint(v,on);
                if(on){
                    if(ready)remember(id);
                    scene.show(group,id,f[1],f[2]);
                }
            });
            row.setOnClickListener(v->{
                // A finger tap does not automatically move D-pad focus.
                if(!v.hasFocus())v.requestFocusFromTouch();
                remember(id);
                state.putInt(memory()+".offset",((ScrollView)list.getParent()).getScrollY());
                open.accept(id);
            });
            scene.append(list,row,scene.breakBefore(id)&&!items.isEmpty());items.add(row);
        }
        scene.finish(list);
    }
    void build(LinearLayout root){
        if(wide){buildScene(root);return;}
        root.setOrientation(LinearLayout.HORIZONTAL);root.setPadding(0,0,0,0);root.setBackgroundColor(PAPER);
        left=column(root,true);right=column(root,false);
        TextView brand=text("悦伴",32,VALUE);brand.setPadding(px(24),0,0,px(20));left.addView(brand);
        addWizardAction(left,text("设置",64,INK));
        LinearLayout rail=scrolling(left);
        if(!wide){
            TextView up=text("‹  悦伴设置",34,VALUE);up.setPadding(px(16),0,0,px(34));up.setOnClickListener(v->back());up.setFocusable(false);right.addView(up);
        }
        LinearLayout head=box(false);head.setPadding(px(8),0,0,px(50));right.addView(head);
        title=text("",wide?54:64,INK);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        list=scrolling(right);
        for(int i=0;i<GROUPS.length;i++){
            int index=i;LinearLayout row=box(false);row.setPadding(px(30),px(10),px(30),px(10));
            row.addView(text("0"+(i+1),wide?24:32,MUTED),new LinearLayout.LayoutParams(px(wide?64:82),-2));
            TextView name=text(GROUPS[i],wide?34:46,INK);
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            row.addView(text("›",40,MUTED));row.setTag("settings:category:"+categoryId(i));
            row.setOnClickListener(v->{select(index);enter(false);});
            row.setOnFocusChangeListener((v,on)->{
                if(on&&ready){state.putBoolean("hub.content",false);select(index);}
                style(v,on,wide&&index==group,true);
            });
            tabs.add(row);add(rail,row,128,wide?12:20);
        }
        fill();paintRail();visible(state.getBoolean("hub.content",false));ready=true;
    }
    void paintRail(){
        if(scene!=null){scene.finish(categories);return;}
        for(int i=0;i<tabs.size();i++){
            View tab=tabs.get(i);
            tab.setSelected(i==group);
            style(tab,tab.hasFocus(),wide&&i==group,true);
        }
    }
    void visible(boolean child){
        wizardAction.setVisibility(child?View.GONE:View.VISIBLE);
        if(scene!=null){
            View source=(View)(child?categories:list).getParent();
            View target=(View)(child?list:categories).getParent();
            target.setVisibility(View.VISIBLE);
            source.setVisibility(View.INVISIBLE);
            title.setText(child?GROUPS[group]:"设置");
            scene.breadcrumb(child?"设置":"");
            if(!child)previewGroup();
            return;
        }
        left.setVisibility(wide||!child?0:8);right.setVisibility(wide||child?0:8);}
    void select(int index){
        state.remove("hub.wizard");
        if(index!=group){group=index;state.putInt("hub.group",categoryId(group));fill();}
        paintRail();
    }
    String memory(){return "hub.item."+categoryId(group);}
    void fill(){
        sectionGeneration++;badges.clear();if(scene==null||state.getBoolean("hub.content",false))title.setText(GROUPS[group]);list.removeAllViews();items.clear();
        ((ScrollView)list.getParent()).scrollTo(0,0);
        if(scene!=null){sceneRows();return;}
        for(String spec:rows[group]){
            String[] fields=spec.split("~");String id=fields[0],status=rowValue(id);
            if(status==null)continue;
            LinearLayout row=box(false),labels=box(true);row.setTag("setting:"+id);
            int inset=px(12);
            row.setPadding(px(36),inset,px(32),inset);
            labels.addView(text(fields[1],wide?34:43,INK));
            TextView detail=text(fields[2],wide?25:32,MUTED);detail.setPadding(0,px(7),0,0);labels.addView(detail);
            row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            TextView badge=text(status,wide?28:33,VALUE);badges.put(id,badge);badge.setMaxWidth(px(wide?420:320));badge.setPadding(px(8),0,px(28),0);row.addView(badge);
            if(!id.equals("senior")&&!id.equals("mute")){
                boolean external=id.equals("system")||id.equals("wifi")||id.equals("bluetooth")||id.equals("storage");
                row.addView(text(external?"↗":"›",40,MUTED));
            }
            style(row,false,false,false);
            row.setOnFocusChangeListener((v,on)->{style(v,on,false,false);if(on&&ready)remember(id);});
            row.setOnClickListener(v->{
                if(id.equals("system-check") && !v.hasFocus())v.requestFocusFromTouch();
                remember(id);
                state.putInt(memory()+".offset",((ScrollView)list.getParent()).getScrollY());
                open.accept(id);
            });
            items.add(row);add(list,row,wide?110:178,wide?16:20);
        }
    }
    void remember(String id){if(!id.equals(state.getString(memory())))state.remove(memory()+".offset");state.putString(memory(),id);state.putBoolean("hub.content",true);}
    void enter(boolean returning){
        if(items.isEmpty()){if(!wide){visible(true);state.putBoolean("hub.content",true);}return;}
        ScrollView viewport=(ScrollView)list.getParent();
        if(!returning)viewport.scrollTo(0,0);
        String id=returning?state.getString(memory(),""):"";
        View target=list.findViewWithTag("setting:"+id);
        if(target==null){
            if(id.startsWith("pet-"))target=list.findViewWithTag("setting:pet-enable");
            else if("welcome-guide".equals(id))target=list.findViewWithTag("setting:phone-remote");
            else if("screensaver".equals(id))target=list.findViewWithTag("setting:wallpaper");
            else if("mirror".equals(id)||"direction".equals(id)||"system-bars".equals(id))
                target=list.findViewWithTag("setting:margin");
        }
        ready=false;
        visible(true);
        ready=true;
        if(target==null)target=items.get(0);
        remember(String.valueOf(target.getTag()).substring("setting:".length()));
        // A recreated window can still be in touch mode after a confirmation dialog.
        if (!target.requestFocus() && (returning || scene!=null)) {
            ready=false;
            try { target.requestFocusFromTouch(); } finally { ready=true; }
        }
        int ticket=++sectionGeneration;
        if(!returning){
            state.remove(memory()+".offset");
            viewport.scrollTo(0,0);
        }else if(state.containsKey(memory()+".offset")){
            int saved=state.getInt(memory()+".offset");
            View row=target;
            Runnable restoreOffset=()->{
                if(ticket!=sectionGeneration || !row.hasFocus() || row.getParent()!=list)return;
                int height=viewport.getHeight();
                if(height<=0)return;
                int low=Math.max(0,row.getBottom()-height);
                viewport.scrollTo(0,Math.max(low,Math.min(row.getTop(),saved)));
            };
            if(scene==null)viewport.post(restoreOffset);
            else if(viewport.isLaidOut() && !viewport.isLayoutRequested())restoreOffset.run();
            else viewport.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
                @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
                    v.removeOnLayoutChangeListener(this);
                    restoreOffset.run();
                }
            });
        }
    }
    void openGroup(int index){
        state.putBoolean("hub.content",false);
        visible(false);
        select(index);
        tabs.get(group).requestFocusFromTouch();
    }
    boolean restoringHiddenFamily(){
        return !FamilyMode.visible() && state.getBoolean("hub.content",false)
                && "family".equals(state.getString(memory()));
    }
    void restore(){
        if(state.getBoolean("hub.content",false)){
            enter(true);
            // The first request can precede attachment or be cleared as the
            // recreated window enters touch mode. Never override a newer key.
            if(wide){
                int ticket=sectionGeneration;
                list.post(()->{
                    if(ticket==sectionGeneration && state.getBoolean("hub.content",false)
                            && list.isAttachedToWindow() && list.isShown()
                            && !host.isFinishing() && !host.isDestroyed() && host.getCurrentFocus()==null)
                        enter(true);
                });
            }
            return;
        }
        View target=state.getBoolean("hub.wizard",false)?wizardAction:tabs.get(group);
        if(!target.requestFocus() && (scene!=null || target==wizardAction))target.requestFocusFromTouch();
    }
    boolean back(){
        if(!state.getBoolean("hub.content",false))return false;
        sectionGeneration++;
        ready=false;
        state.putBoolean("hub.content",false);
        visible(false);
        if(!tabs.get(group).requestFocus() && scene!=null)tabs.get(group).requestFocusFromTouch();
        ready=true;
        return true;
    }
    boolean key(int key){
        boolean child=state.getBoolean("hub.content",false);
        if(!child && wizardAction.hasFocus()){
            if(key==KeyEvent.KEYCODE_DPAD_DOWN)tabs.get(0).requestFocus();
            return key==KeyEvent.KEYCODE_DPAD_UP || key==KeyEvent.KEYCODE_DPAD_DOWN
                    || key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT;
        }
        if(!child && key==KeyEvent.KEYCODE_DPAD_UP && tabs.get(0).hasFocus()){
            wizardAction.requestFocus();
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_LEFT){if(child)back();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(!child)enter(false);return true;}
        if(key!=KeyEvent.KEYCODE_DPAD_DOWN&&key!=KeyEvent.KEYCODE_DPAD_UP)return false;
        ArrayList<View> pool=child?items:tabs;if(pool.isEmpty())return true;
        sectionGeneration++;
        int index=pool.indexOf(host.getCurrentFocus());
        pool.get(Math.max(0,Math.min(pool.size()-1,index+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)))).requestFocus();
        return true;
    }
}
