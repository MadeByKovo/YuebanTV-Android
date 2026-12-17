package local.yueban.independent;

import android.app.Activity;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** A small set of useful actions; the complete settings panel remains available. */
final class SettingsOverview {
    private final Activity activity;
    private final List<List<View>> focusRows;
    private final SettingsPanel.Style style;
    private Consumer<String> action;
    private boolean small;
    private ResponsiveLayout window;
    SettingsOverview(Activity a,List<List<View>> rows,SettingsPanel.Style s){activity=a;focusRows=rows;style=s;}
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size){TextView t=new TextView(activity);t.setText(value);t.setTextSize(size);AmbientStyle style=AmbientStyle.from(activity);t.setTextColor(style==null?SettingsUi.TEXT:style.palette.textPrimary);AmbientControlGlass.bindLabel(activity,t,false);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private TextView tile(String id,String title,String hint){
        String value=title+(hint.isEmpty()?"":"\n"+hint);TextView t=text(value,small?16:19);
        if(!hint.isEmpty()){SpannableString span=new SpannableString(value);span.setSpan(new android.text.style.RelativeSizeSpan((small?12f:14f)/(small?16f:19f)),title.length()+1,value.length(),0);span.setSpan(AmbientStyle.from(activity)==null ? new ForegroundColorSpan(SettingsUi.MUTED)
                : new AmbientControlGlass.Subtitle(SettingsUi.MUTED),title.length()+1,value.length(),0);t.setText(span);}
        t.setPadding(dp(16),dp(13),dp(16),dp(13));t.setMinHeight(dp(hint.isEmpty()?48:small?58:72));t.setLineSpacing(dp(2),1);
        style.apply(t,"settings:quick:"+id);t.setOnClickListener(v->action.accept(id));return t;
    }
    private void heading(LinearLayout parent,String value){TextView t=text(value,small?14:17);AmbientStyle style=AmbientStyle.from(activity);t.setTextColor(style==null?SettingsUi.MUTED:style.palette.textSecondary);AmbientControlGlass.bindLabel(activity,t,true);t.setPadding(dp(4),dp(10),0,dp(8));parent.addView(t);}
    private void pair(LinearLayout parent,String a,String titleA,String hintA,String b,String titleB,String hintB){
        boolean one=window.width<330||window.fontScale>1.25f;
        TextView left=tile(a,titleA,hintA),right=tile(b,titleB,hintB);
        if(one){single(parent,left);single(parent,right);return;}
        LinearLayout line=new LinearLayout(activity);line.setClipChildren(false);line.setClipToPadding(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.rightMargin=dp(8);line.addView(left,lp);line.addView(right,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams row=new LinearLayout.LayoutParams(-1,-2);row.bottomMargin=dp(8);parent.addView(line,row);focusRows.add(Arrays.asList(left,right));
    }
    private void single(LinearLayout parent,View v){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);parent.addView(v,lp);focusRows.add(Collections.singletonList(v));}
    void desktopSettings(LinearLayout parent, Consumer<String> action) {
        this.action = action;
        window = ResponsiveLayout.from(activity);
        small = window.height < 420;
        pair(parent, "interface-style", "界面风格", AppleTvStyle.label(activity),
                "launcher", "默认桌面", "选择系统默认桌面");
    }
    void render(LinearLayout parent,String network,String scale,Consumer<String> action){
        this.action=action;window=ResponsiveLayout.from(activity);small=window.height<420;
        LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);header.setClipChildren(false);
        TextView back=tile("back","‹ 返回","");header.addView(back);
        TextView title=text("设置",small?21:26);title.setPadding(dp(10),0,dp(8),0);header.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        android.content.SharedPreferences tips=activity.getSharedPreferences("settings_tips",Activity.MODE_PRIVATE);
        boolean firstVisit=!tips.getBoolean("opened_all_settings",false);
        TextView all=tile("all","全部功能 ›",firstVisit?"查看完整设置":"");
        all.setOnClickListener(v->{
            if(firstVisit)tips.edit().putBoolean("opened_all_settings",true).apply();
            action.accept("all");
        });
        if(window.width<360 || window.fontScale>1.25f){
            parent.addView(header);
            focusRows.add(Collections.singletonList(back));
            single(parent,all);
        }else{
            header.addView(all);
            parent.addView(header);
            focusRows.add(Arrays.asList(back,all));
        }
        ScrollView scroll=new SettingsPanel.PanelScrollView(activity);scroll.setTag("settings:overview-scroll");scroll.setClipToPadding(false);scroll.setFillViewport(true);
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(4),0,dp(4),dp(12));content.setClipChildren(false);scroll.addView(content);parent.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        heading(content,"常用设置");
        desktopSettings(content, action);
        pair(content,"volume","媒体音量","调节播放音量","audio","声音输出","手机扬声器 · HDMI · 蓝牙");
        pair(content,"wifi","Wi-Fi 网络",network,"bluetooth","手柄 / 音箱","连接蓝牙设备");
        pair(content,"screen","画面大小",scale,"pair","手机扫码遥控","连接手机、管理配对");
        single(content,tile("physical-remote","遥控器按键映射","查看或绑定实体按键"));
        heading(content,"首页与外观");
        pair(content,"navigation","定制首页","添加页面、调整顺序","background","更换背景","选择固定或动态壁纸");
        pair(content,"overview-info","总览信息","选择显示项目与天气城市","pet","桌面宠物","显示与互动设置");
        if (!BuildConfig.COEXIST_TEST) single(content,tile("update","版本与更新","检查新版本，查看更新说明"));
        single(content,tile("support","支持悦伴","项目主页、软件分享、反馈与赞赏"));
    }
}
