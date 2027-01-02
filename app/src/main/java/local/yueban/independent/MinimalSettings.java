package local.yueban.independent;

import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import static android.widget.LinearLayout.LayoutParams;
import static local.yueban.independent.MinimalPanels.*;

/** One list at a time. Keep cover navigation separate from the TV rail. */
final class MinimalSettings extends DesktopSettings {
    static final String GROUP="minimal.group";
    private static final String[] TITLES={"首页与应用","壁纸与外观","手机与遥控","桌面与启动","网络与声音",
            "画面与显示","系统与关于","图标与位置","时钟与总览信息","磨砂与动效"};
    private static final int[] COLORS={0xff307ff7,0xff10a678,0xff7764d5,0xff30949a,0xffd94b71,0xff258aac,0xff697e9c};
    private static final String[] ICONS={"home","wallpaper","remote","system","audio","display","settings"};
    private static final String[][] ROWS={
        {"interface-style~界面风格","apps~常用应用","dock~图标与位置","visibility~应用显隐","navigation~首页栏目","overview-info~时钟与总览信息","controls~编辑快捷控制","family~长辈模式"},
        {"wallpaper~壁纸","screensaver~系统屏保","poster-palette~主题配色","effects~磨砂与动效","pet-enable~桌面宠物"},
        {"phone-remote~手机扫码遥控","physical-remote~实体遥控器","remote-test~遥控按键检查","remote-permission~遥控权限","wireless-pairing~无线调试配对"},
        {"launcher~默认桌面","direction~悦伴界面方向","mirror~外接屏幕","system-bars~"+SystemBarsSettings.BARS},
        {"wifi~Wi-Fi 网络","bluetooth~蓝牙","volume~媒体音量","audio-output~声音输出","mute~静音","mirror-picture~镜像画面"},
        {"scale~界面大小","margin~画面安全边距","calibration~画面校准","reset-screen~恢复大小与边距"},
        {"feature-management~功能管理","storage~手机存储","system~Android 系统设置","check-update~版本与更新","support~支持悦伴","about~关于悦伴","system-check~系统检测与故障排查"},
        {"count~图标数量","labels~显示名称","large_labels~放大应用名","shape~图标样式","lock~锁定首页位置","folders~应用文件夹","transfer~桌面迁移"},
        {"info:lunar~农历","info:weather~天气","city~天气城市","info:time~时间","info:date~日期和星期","info:greeting~分时问候","info:memory~剩余运存","info:storage~剩余存储","info:"+TrafficIndicator.KEY+"~顶部实时网速"},
        {"frost-strength~磨砂强度","glass~玻璃设置","motion~减少动态效果"}
    };
    private final MinimalPanels ui;
    private final Bundle state;
    private final Function<String,String> read;
    private final Consumer<String> open;
    private final Map<String,TextView> values=new LinkedHashMap<>();
    private LinearLayout content;
    private ScrollView scroll;
    private int group;
    private String memory(){return "minimal.pos."+group;}
    MinimalSettings(MinimalPanels ui,Bundle state,Function<String,String> read,Consumer<String> open){
        this.ui=ui;this.state=state;this.read=read;this.open=open;
        group=state.getInt(GROUP,-1);
        if(group<0||group>=TITLES.length)group=-1;
    }
    static void start(Bundle state){state.putInt(GROUP,-1);}
    @Override void build(LinearLayout parent){
        content=parent;content.removeAllViews();values.clear();
        ui.detailHeader(parent,group==-1?"设置":TITLES[group],ui.host::onBackPressed,
                group==-1?()->open.accept("setup-wizard"):null);
        LinearLayout stack=ui.column();
        scroll=ui.scroller(stack);scroll.setTag("minimal:settings-scroll");
        content.addView(scroll,new LayoutParams(-1,0,1));
        LinearLayout groupBox=block(stack);
        if(group<0){
            for(int i=0;i<COLORS.length;i++){
                if(i==5)groupBox=block(stack);
                int index=i;
                row(groupBox,"group"+i,TITLES[i],"",i,()->navigate(index));
            }
        }else for(String spec:ROWS[group]){
            String[] pair=spec.split("~",2);String id=pair[0],value=read.apply(id);
            if(value==null){values.put(id,null);continue;}
            TextView badge=row(groupBox,id,pair[1],value,-1,()->{
                if(id.equals("dock"))navigate(7);
                else if(id.equals("overview-info"))navigate(8);
                else if(id.equals("effects"))navigate(9);
                else open.accept(id);
            });
            values.put(id,badge);
        }
    }
    private LinearLayout block(LinearLayout parent){
        LinearLayout group=ui.column();group.setBackground(ui.round(0x18cdddf0,13));group.setClipToOutline(true);
        LayoutParams lp=new LayoutParams(-1,-2);lp.topMargin=ui.px(parent.getChildCount()==0?2:11);
        parent.addView(group,lp);return group;
    }
    private TextView row(LinearLayout parent,String id,String title,String value,int icon,Runnable run){
        if(parent.getChildCount()>0){
            View separator=new View(ui.host);separator.setBackgroundColor(0x22ffffff);
            LayoutParams lp=new LayoutParams(-1,ui.px(.55f));lp.leftMargin=ui.px(icon<0?12:48);
            parent.addView(separator,lp);
        }
        LinearLayout row=new LinearLayout(ui.host);
        row.setTag("setting:"+id);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(ui.px(46));
        row.setPadding(ui.px(12),ui.px(6),ui.px(12),ui.px(6));
        row.setFocusable(true);row.setDefaultFocusHighlightEnabled(false);row.setBackground(ui.states(Color.TRANSPARENT,10));
        row.setOnFocusChangeListener((v,on)->{if(on)state.putString(memory()+".focus",id);});
        row.setOnClickListener(v->{state.putString(memory()+".focus",id);run.run();});
        if(icon>=0){
            ImageView symbol=new ImageView(ui.host);
            symbol.setImageDrawable(TvSettingsScene.glyph(ICONS[icon],WHITE));
            symbol.setBackground(ui.round(COLORS[icon],7));
            int p=ui.px(3);symbol.setPadding(p,p,p,p);
            LayoutParams lp=new LayoutParams(ui.px(25),ui.px(25));lp.rightMargin=ui.px(11);
            row.addView(symbol,lp);
        }
        row.addView(ui.label(title,15,WHITE),new LayoutParams(0,-2,1));
        TextView badge=ui.label(value,13,MUTED);badge.setSingleLine();badge.setMaxWidth(ui.px(136));
        badge.setEllipsize(TextUtils.TruncateAt.END);badge.setPadding(ui.px(5),0,0,0);
        if(toggle(id)){
            FrameLayout track=new FrameLayout(ui.host);
            track.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            row.addView(track,ui.px(44),ui.px(27));
            badge.setTextColor(Color.TRANSPARENT);badge.setBackground(ui.round(Color.WHITE,20));
            FrameLayout.LayoutParams knob=new FrameLayout.LayoutParams(ui.px(21),ui.px(21),Gravity.LEFT|Gravity.CENTER_VERTICAL);
            knob.leftMargin=ui.px(3);track.addView(badge,knob);
            row.setContentDescription(title);
            row.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(host,info);
                    info.setClassName(Switch.class.getName());info.setCheckable(true);
                    info.setChecked("开启".contentEquals(badge.getText()));
                }
            });
            paint(badge,value);
        }else{
            row.addView(badge,-2,-2);
            TextView arrow=ui.label("›",21,MUTED);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            arrow.setPadding(ui.px(8),0,0,0);row.addView(arrow,-2,-2);
        }
        parent.addView(row,-1,-2);return badge;
    }
    private boolean toggle(String id){return id.startsWith("info:")||id.equals("labels")||id.equals("large_labels")
            ||id.equals("lock")||id.equals("folders")||id.equals("motion")||id.equals("mute");}
    private void paint(TextView badge,String value){
        View track=(View)badge.getParent();
        ((View)track.getParent()).setStateDescription(value);
        boolean on="开启".equals(value);
        track.setBackground(ui.round(on?0xff31bf72:0x708296aa,20));
        float x=on?ui.px(17):0;
        badge.animate().cancel();
        if(ui.motion&&badge.isLaidOut())badge.animate().translationX(x).setDuration(155).start();
        else badge.setTranslationX(x);
    }
    private void navigate(int next){
        saveOffset();int old=group;group=next;state.putInt(GROUP,next);
        build(content);restore();
        if(ui.motion){
            scroll.setTranslationX(ui.px(20)*(next>old?1:-1));scroll.setAlpha(.58f);
            scroll.animate().translationX(0).alpha(1).setDuration(168).start();
        }
    }
    @Override boolean refreshValues(){
        for(Map.Entry<String,TextView> entry:values.entrySet()){
            String id=entry.getKey(),value=read.apply(id);TextView label=entry.getValue();
            if((value==null)!=(label==null))return false;
            if(label!=null&&!TextUtils.equals(value,label.getText())){
                label.setText(value);if(toggle(id))paint(label,value);
            }
        }
        return true;
    }
    @Override void saveOffset(){if(scroll!=null&&scroll.isLaidOut())state.putInt(memory(),scroll.getScrollY());}
    @Override void restore(){
        ScrollView current=scroll;
        int y=state.getInt(memory(),0);
        String id=state.getString(memory()+".focus","");
        current.post(()->{
            if(current!=scroll||!current.isAttachedToWindow())return;
            current.scrollTo(0,y);
            if(!current.isInTouchMode()){
                View target=current.findViewWithTag("setting:"+id);
                if(target==null){
                    java.util.List<View> choices=current.getFocusables(View.FOCUS_FORWARD);
                    if(!choices.isEmpty())target=choices.get(0);
                }
                if(target!=null)target.requestFocus();
            }
        });
    }
    @Override boolean key(int key){return false;}
    @Override boolean back(){
        if(group<0)return false;
        navigate(group==9?1:group>=7?0:-1);return true;
    }
}
