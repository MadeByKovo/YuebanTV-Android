package local.yueban.independent;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/** Shared settings routes, independent theme and navigation state. Item IDs, rather than row positions, survive conditional visibility. */
final class PosterSettingsHub extends DesktopSettings {
    static final String[] GROUPS = {"桌面与导航","外观与壁纸","画面与显示","声音与连接","遥控与配对","桌面宠物","系统与维护","关于悦伴"};
    static final String[][] ROWS = {
        {"interface-style~界面风格~选择卡片桌面或极简桌面","navigation~首页栏目~调整栏目顺序、名称和启动页","overview-info~总览信息~设置时间、天气和设备信息","apps~常用应用~添加、替换或重新排列应用","launcher~默认桌面~选择按主页键时打开的桌面"},
        {"poster-palette~海报配色~选择桌面和菜单的配色","frost-strength~磨砂强度~调整背景纹理的清晰程度","wallpaper~首页壁纸~选择图片、视频或扫码上传","screensaver~系统屏保~打开 Android 屏保设置","motion~减少动态效果~减少切换和焦点动画"},
        {"scale~界面大小~调整文字和按钮的大小","margin~画面安全边距~画面边缘被裁切时增加留白","direction~悦伴界面方向~设置悦伴应用的显示方向","mirror~外接屏幕~调整镜像分辨率和外接屏方向","system-bars~"+SystemBarsSettings.BARS+"~适用于所有应用，断开外接屏后仍生效","calibration~画面校准~检查画面边缘和显示比例","reset-screen~恢复大小与边距~界面大小恢复至 100%，边距恢复至 3%"},
        {"audio-output~声音输出~切换手机、电视或蓝牙设备","volume~媒体音量~调整播放音量或暂停播放","mute~静音~暂时关闭媒体声音","wifi~Wi-Fi网络~连接无线网络","bluetooth~蓝牙设备~连接手柄、遥控器或音箱"},
        {"phone-remote~手机遥控~扫码连接、暂停遥控或解除配对","remote-permission~控制其他应用~管理手机遥控的辅助功能权限","wireless-pairing~无线调试配对~为主机和外接显示功能配对","physical-remote~实体遥控器~检测按键，按需自定义","remote-test~遥控按键检查~查看主机收到的按键信号"},
        {"pet-enable~显示桌面宠物~在首页显示法斗","pet-interact~与宠物互动~回到首页抚摸、投喂或玩耍","pet-frequency~活动频率~调整宠物在桌面上的活动频率","pet-position~宠物位置~设置宠物偏好的停留区域","pet-sound~互动音效~互动时播放提示音"},
        {"storage~手机存储~查看设备的存储空间","system~Android系统设置~打开手机的系统设置","check-update~版本与更新~检查新版本，管理自动检查","feature-management~功能管理~管理按需运行、后台遥控与图片缓存"},
        {"support~支持悦伴~项目主页、分享软件、反馈建议与赞赏"}
    };
    static final String WIZARD_HINT="设置手机遥控、默认桌面和外接显示";
    static final String SYSTEM_CHECK="system-check~系统检测与故障排查~查看本机状态，直接处理异常项";
    // The minimal desktop has its own header shortcut. Other layouts keep both
    // actions together, after the existing System rows shared by all templates.
    private static String[][] withSetupActions(){
        String[][] result=ROWS.clone();
        int count=ROWS[6].length;
        result[6]=java.util.Arrays.copyOf(ROWS[6],count+2);
        result[6][count]="setup-wizard~设置向导~"+WIZARD_HINT;
        result[6][count+1]=SYSTEM_CHECK;
        return result;
    }
    private final MaterialStyle material;
    private final String[][] rows;
    static String[][] materialRows(){
        String[][] result=withSetupActions();
        ArrayList<String> desktop=new ArrayList<>(java.util.Arrays.asList(ROWS[0]));
        desktop.add(2,"material-rail_mode~侧栏显示~进入内容时收起侧栏，或始终显示完整侧栏");
        desktop.add(3,"material-nav_preview~栏目导航~选择确认切栏或焦点预览");
        result[0]=desktop.toArray(new String[0]);
        result[1]=new String[]{
            "material-theme~桌面主题~切换桌面、设置及快捷控制的配色",
            "material-tv_size~桌面布局密度~调整文字、图标和应用列数",
            "background-mode~背景显示模式~纯色、壁纸或按壁纸取色",
            ROWS[1][2], ROWS[1][3],
            "material-tv_effect~动效等级~调整焦点和切栏动效，减少动态效果优先",
            ROWS[1][4]};
        ArrayList<String> remote=new ArrayList<>(java.util.Arrays.asList(ROWS[4]));
        remote.add(0,"welcome-guide~首次使用指南~手机扫码、跨应用遥控与无线调试");
        result[4]=remote.toArray(new String[0]);
        return result;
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
    private final boolean cover;
    final float unit;
    final ArrayList<View> tabs=new ArrayList<>(), items=new ArrayList<>();
    LinearLayout left,right,list;
    TextView title, displayInfo;
    private final java.util.Map<String,TextView> badges=new java.util.HashMap<>();
    private int sectionGeneration;

    // Keep the current View and scroll position for status-only updates.
    boolean refreshValues(){
        if (displayInfo!=null) setValue(displayInfo,value.apply("display-info"));
        for(String spec:rows[group]){
            String id=spec.substring(0,spec.indexOf('~'));
            String next=value.apply(id);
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
    PosterSettingsHub(Activity a,Bundle b,Function<String,String> read,Consumer<String> action){
        this(a,b,read,action,null);
    }
    PosterSettingsHub(Activity a,Bundle b,Function<String,String> read,Consumer<String> action,MaterialStyle palette){
        material=palette;
        rows=palette==null?withSetupActions():materialRows();
        host=a; state=b; value=read; open=action;
        AmbientStyle style=AmbientStyle.from(a);
        if(material!=null){
            PAPER=material.page; RAIL=material.nav; CARD=material.card;
            ACTIVE=material.focus; SELECTED=material.card; INK=material.text;
            MUTED=material.secondary; VALUE=material.stroke; LIGHT=FOCUS_TEXT=material.text;
        }else if(style!=null && style.customized){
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
        cover=material!=null && a instanceof HomeActivity && Flip5Cards.active((HomeActivity)a);
        // Both cover sizes use one scrollable pane, even when the OS reports TV density.
        wide=!cover && w.twoPane();
        unit=cover ? Flip5Cards.screenPx((HomeActivity)a,1000)/1000f : material!=null ? (wide ? Math.min(w.availableWidthPx/2250f,w.availableHeightPx/1360f)
                                      : Math.min(w.availableWidthPx/880f,w.availableHeightPx/1380f)) : wide?Math.min(w.availableWidthPx/1920f,w.availableHeightPx/1080f):Math.min(w.availableWidthPx/900f,w.availableHeightPx/1220f);
        group=Math.max(0,Math.min(7,b.getInt("hub.group",0)));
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
        if(cover){
            int n=size>=60?34:size>=40?30:26;
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    px(n)*Math.max(1f,host.getResources().getConfiguration().fontScale));
        }else if(material!=null){
            float scale=MaterialTv.read(host).dim(100,114)/100f;
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size)*scale*host.getResources().getConfiguration().fontScale);
        }
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    LinearLayout column(LinearLayout root,boolean rail){
        LinearLayout col=box(true);col.setGravity(Gravity.TOP);
        col.setBackgroundColor(wide&&rail?RAIL:PAPER);
        root.addView(col,wide&&rail?new LinearLayout.LayoutParams(px(556),-1):new LinearLayout.LayoutParams(0,-1,1));
        if(material!=null){
            int pad=cover?0:px(16);
            col.setPadding(pad,pad,pad,pad);
            return col;
        }
        int edge=px(wide?(rail?66:82):40);
        col.setPadding(edge,px(wide?(rail?58:88):64),edge,px(40));
        return col;
    }
    // Fit complete rows without reducing text size. Leave wrapped descriptions their natural height.
    private final class MaterialSettingsScroll extends ScrollView {
        MaterialSettingsScroll(){super(host);}
        @Override protected void onMeasure(int width,int height){
            super.onMeasure(width,height);
            if(getChildCount()==0 || MeasureSpec.getMode(height)==MeasureSpec.UNSPECIFIED)return;
            LinearLayout rows=(LinearLayout)getChildAt(0);
            int count=rows.getChildCount(),available=getMeasuredHeight();
            if(count<2 || available<=0)return;
            int used=0,visible=0,minimumGap=px(9);
            for(int i=0;i<count;i++){
                View row=rows.getChildAt(i);
                if(!row.isFocusable())return;
                int next=used+row.getMeasuredHeight();
                if(next+i*minimumGap>available)break;
                used=next;visible++;
            }
            if(visible<2)return;
            int gaps=visible-1;
            int space=available-used;
            if(visible==count)space=Math.min(space,px(16)*gaps);
            boolean changed=false;
            for(int i=0;i<count;i++){
                LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)rows.getChildAt(i).getLayoutParams();
                int index=i%gaps;
                int gap=i==count-1?0:space*(index+1)/gaps-space*index/gaps;
                if(lp.bottomMargin!=gap){lp.bottomMargin=gap;changed=true;}
            }
            if(changed){rows.forceLayout();super.onMeasure(width,height);}
        }
    }
    // The screen ends immediately above the camera strip. Measure at the actual
    // viewport width before fitting whole rows, including wrapped large text.
    private final class CoverSettingsScroll extends ScrollView {
        CoverSettingsScroll(){super(host);}
        @Override protected void onMeasure(int width,int height){
            if(getChildCount()==0 || MeasureSpec.getMode(height)==MeasureSpec.UNSPECIFIED){
                super.onMeasure(width,height);
                return;
            }
            LinearLayout rows=(LinearLayout)getChildAt(0);
            int count=rows.getChildCount();
            // A previous height fit must not become the minimum on the next pass.
            boolean reset=false;
            for(int i=0;i<count;i++){
                LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)rows.getChildAt(i).getLayoutParams();
                if(lp.height!=LinearLayout.LayoutParams.WRAP_CONTENT){
                    lp.height=LinearLayout.LayoutParams.WRAP_CONTENT;
                    reset=true;
                }
            }
            if(reset)rows.forceLayout();
            super.onMeasure(width,height);
            int available=getMeasuredHeight()-getPaddingTop()-getPaddingBottom();
            int used=0,visible=0;
            for(int i=0;i<count;i++){
                View row=rows.getChildAt(i);
                if(!row.isFocusable())return;
                int next=used+row.getMeasuredHeight();
                if(next+i*px(5)>available)break;
                visible++;
                used=next;
            }
            if(visible<1 || visible==count)return;
            int gap=visible==1?px(10):Math.min(px(10),(available-used)/(visible-1));
            int extra=available-used-(visible-1)*gap;
            for(int i=0;i<count;i++){
                View row=rows.getChildAt(i);
                LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)row.getLayoutParams();
                int n=i%visible;
                lp.height=row.getMeasuredHeight()+extra*(n+1)/visible-extra*n/visible;
                lp.bottomMargin=i==count-1?0:gap;
            }
            rows.forceLayout();
            super.onMeasure(width,height);
        }
    }
    LinearLayout scrolling(LinearLayout col){
        ScrollView sc=cover?new CoverSettingsScroll():
                material!=null && wide && col==right?new MaterialSettingsScroll():new ScrollView(host);
        sc.setFocusable(false);
        col.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout rows=box(true);rows.setGravity(Gravity.TOP);sc.addView(rows);
        return rows;
    }
    void style(View v,boolean focus,boolean selected,boolean rail){
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(px(cover?22:wide?24:32));
        bg.setColor(focus?ACTIVE:selected?SELECTED:rail&&!cover?0:CARD);
        if(material!=null && focus)bg.setStroke(px(4),material.stroke);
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
        row.setMinimumHeight(px(cover?100:height));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=px(cover?10:gap);rows.addView(row,lp);
    }
    void build(LinearLayout root){
        root.setOrientation(LinearLayout.HORIZONTAL);root.setPadding(0,0,0,0);root.setBackgroundColor(PAPER);
        left=column(root,true);right=column(root,false);
        if(material==null){
        TextView brand=text("悦伴",32,VALUE);brand.setPadding(px(24),0,0,px(20));left.addView(brand);
        TextView heading=text("设置",wide?56:64,INK);heading.setPadding(px(24),0,0,px(46));left.addView(heading);
        }
        LinearLayout rail=scrolling(left);
        if(!wide && !cover){
            TextView up=text("‹  悦伴设置",34,VALUE);up.setPadding(px(16),0,0,px(34));up.setOnClickListener(v->back());up.setFocusable(false);right.addView(up);
        }
        LinearLayout head=box(false);head.setPadding(px(8),0,0,px(50));right.addView(head);
        if(cover){
            // One full-width back target instead of a small separate back label.
            head.setPadding(px(14),0,px(14),0);
            head.setMinimumHeight(px(100));
            head.setTag("settings:back");
            head.setOnClickListener(v->back());
            head.setFocusable(false);
            TextView arrow=text("‹",40,VALUE);
            arrow.setContentDescription("返回悦伴设置");
            head.addView(arrow,new LinearLayout.LayoutParams(px(40),-2));
        }
        title=text("",wide?54:64,INK);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(wide && material==null){displayInfo=text(value.apply("display-info"),26,MUTED);head.addView(displayInfo);}
        list=scrolling(right);
        if(wide && material==null)right.addView(text("方向键选择      确定打开      返回上一级",25,MUTED));
        if(material!=null && !cover){
            head.setPadding(px(18),0,0,px(18));
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(42));
        }
        for(int i=0;i<GROUPS.length;i++){
            int index=i;LinearLayout row=box(false);row.setPadding(px(30),px(10),px(30),px(10));
            if(material==null)row.addView(text("0"+(i+1),wide?24:32,MUTED),new LinearLayout.LayoutParams(px(wide?64:82),-2));
            TextView name=text(GROUPS[i],wide?34:46,INK);
            if(material!=null){
                String[] icons={"home","appearance","display","audio","remote","pet","system","info"};
                MaterialSymbol icon=new MaterialSymbol(icons[i],material.icon,material.nav,material.page,false);
                icon.setBounds(0,0,px(42),px(42));name.setCompoundDrawables(icon,null,null,null);
                name.setCompoundDrawablePadding(px(18));
            }
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            row.addView(text("›",40,MUTED));row.setTag("settings:category:"+i);
            row.setOnClickListener(v->{select(index);enter(false);});
            row.setOnFocusChangeListener((v,on)->{
                if(on&&ready){state.putBoolean("hub.content",false);select(index);}
                style(v,on,wide&&index==group,true);
            });
            tabs.add(row);add(rail,row,wide?(material==null?80:102):128,wide?12:20);
        }
        fill();paintRail();visible(state.getBoolean("hub.content",false));ready=true;
    }
    void paintRail(){
        for(int i=0;i<tabs.size();i++){
            View tab=tabs.get(i);
            tab.setSelected(i==group);
            style(tab,tab.hasFocus(),wide&&i==group,true);
        }
    }
    void visible(boolean child){left.setVisibility(wide||!child?0:8);right.setVisibility(wide||child?0:8);}
    void select(int index){
        if(index!=group){group=index;state.putInt("hub.group",group);fill();}
        paintRail();
    }
    String memory(){return "hub.item."+group;}
    void fill(){
        sectionGeneration++;badges.clear();title.setText(GROUPS[group]);list.removeAllViews();items.clear();
        ((ScrollView)list.getParent()).scrollTo(0,0);
        if(group==7||group==5&&value.apply("pet-enable")==null){
            TextView info=text(group==7?value.apply("about-info"):"宠物暂不可用",32,MUTED);
            info.setPadding(px(12),0,0,px(36));list.addView(info);
        }
        for(String spec:rows[group]){
            String[] fields=spec.split("~");String id=fields[0],status=value.apply(id);
            if(status==null)continue;
            LinearLayout row=box(cover);row.setTag("setting:"+id);
            // Give the explanation the full card width below name and status.
            // Leave height unconstrained so wrapped large text stays touchable.
            LinearLayout line=cover?box(false):row;
            if(cover){
                row.setPadding(px(20),px(14),px(20),px(14));
                row.addView(line,new LinearLayout.LayoutParams(-1,-2));
            }else{
                int inset=px(material!=null && wide?9:12);
                row.setPadding(px(36),inset,px(32),inset);
            }
            LinearLayout labels=box(true);
            labels.addView(text(fields[1],wide?34:43,INK));
            TextView detail=text(fields[2],wide?25:32,MUTED);
            detail.setPadding(0,px(7),0,0);
            if(cover)row.addView(detail,new LinearLayout.LayoutParams(-1,-2));
            else labels.addView(detail);
            line.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            TextView badge=text(status,wide?28:33,VALUE);badges.put(id,badge);
            badge.setMaxWidth(px(cover?230:wide?420:320));
            badge.setPadding(px(8),0,px(cover?15:28),0);
            line.addView(badge);
            line.addView(text("›",40,MUTED));style(row,false,false,false);
            row.setOnFocusChangeListener((v,on)->{style(v,on,false,false);if(on&&ready)remember(id);});
            row.setOnClickListener(v->{
                if((material!=null || id.equals("setup-wizard") || id.equals("system-check")) && !v.isFocused())
                    v.requestFocusFromTouch();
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
        if(target==null&&id.equals("mirror")){id="direction";target=list.findViewWithTag("setting:direction");}
        ready=false;
        visible(true);
        ready=true;
        if(target==null)target=items.get(0);
        remember(String.valueOf(target.getTag()).substring("setting:".length()));
        // A recreated window can still be in touch mode after a confirmation dialog.
        if (!target.requestFocus() && returning) {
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
            viewport.post(()->{
                if(ticket!=sectionGeneration || !row.hasFocus() || row.getParent()!=list)return;
                int height=viewport.getHeight();
                if(height<=0)return;
                int low=Math.max(0,row.getBottom()-height);
                viewport.scrollTo(0,Math.max(low,Math.min(row.getTop(),saved)));
            });
        }
    }
    void openGroup(int index){
        state.putBoolean("hub.content",false);
        visible(false);
        select(index);
        tabs.get(group).requestFocusFromTouch();
    }
    void restore(){if(state.getBoolean("hub.content",false))enter(true);else if(!tabs.get(group).requestFocus() && material!=null)tabs.get(group).requestFocusFromTouch();}
    boolean back(){
        if(!state.getBoolean("hub.content",false))return false;
        sectionGeneration++;
        ready=false;
        state.putBoolean("hub.content",false);
        visible(false);
        tabs.get(group).requestFocus();
        ready=true;
        return true;
    }
    boolean key(int key){
        boolean child=state.getBoolean("hub.content",false);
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
