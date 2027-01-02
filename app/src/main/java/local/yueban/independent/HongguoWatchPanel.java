package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import local.yueban.independent.HongguoWatchStore.Entry;

import android.widget.ImageView;
import android.content.Context;
import android.graphics.Typeface;
final class HongguoWatchPanel {
    private final Activity activity;
    private final MaterialHome home;
    private final LinearLayout row;
    private final int height;
    static boolean available(Context context){
        return HongguoWatch.version(context)>=0 || !HongguoWatchStore.read(context).isEmpty();
    }
    static void attach(MaterialHome home,LinearLayout panel,int height){
        new HongguoWatchPanel(home,panel,height);
    }
    private HongguoWatchPanel(MaterialHome home,LinearLayout panel,int height){
        this.home=home;
        this.height=height;
        activity=(Activity)home.getContext();
        row=new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        panel.addView(row,new LinearLayout.LayoutParams(-1,-2));
        row.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(android.view.View v){
                HongguoWatchStore.prefs(activity).registerOnSharedPreferenceChangeListener(changed);
                updateProgress();
            }
            @Override public void onViewDetachedFromWindow(android.view.View v){
                HongguoWatchStore.prefs(activity).unregisterOnSharedPreferenceChangeListener(changed);
            }
        });
        refresh();
    }
    private Entry shown;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if("entries".equals(key))updateProgress();
    };
    private void updateProgress(){
        if(!HongguoWatchStore.enabled(activity))return;
        List<Entry> entries=HongguoWatchStore.read(activity);
        Entry current=entries.isEmpty()?null:entries.get(0);
        if(current==null?shown!=null:!current.same(shown))refresh();
    }
    private void refresh(){
        boolean restore=row.hasFocus();
        boolean first=restore && row.getChildAt(0).hasFocus();
        row.removeAllViews();
        boolean enabled=HongguoWatchStore.enabled(activity);
        List<Entry> entries=HongguoWatchStore.read(activity);
        Entry e=enabled && !entries.isEmpty()?entries.get(0):null;
        shown=e;
        String detail=e!=null?"第 "+e.episode+" 集":enabled?"暂无观看记录":entries.isEmpty()?"开启记录后可续看":"自动记录已暂停";
        if(home.cover!=null){
            ImageView artwork=artwork();
            home.cover.continueWatching(row,artwork,e==null?"红果短剧":e.title,detail,e!=null,
                    e!=null?()->launch(e):this::show,this::show,()->remove(e));
            if(e!=null && HongguoWatchStore.covers(activity))HongguoCovers.load((HomeActivity)activity,e.title,artwork);
            if(restore)row.getChildAt(first?0:1).requestFocusFromTouch();
            return;
        }
        LinearLayout preview=new LinearLayout(activity);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(home.px(10),home.px(7),home.px(14),home.px(7));
        row.addView(preview,home.cell(-1,height,0));
        android.widget.FrameLayout frame=new android.widget.FrameLayout(activity);
        int h=height-home.px(14);
        preview.addView(frame,new LinearLayout.LayoutParams(h*5/7,h));
        ImageView art=artwork();
        frame.addView(art);
        LinearLayout copy=new LinearLayout(activity);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setGravity(Gravity.CENTER_VERTICAL);
        copy.setPadding(home.px(16),0,0,0);
        preview.addView(copy,new LinearLayout.LayoutParams(0,-1,1));
        TextView name=home.label(e==null?"红果短剧":e.title,home.tv.dim(20,23),home.style.text);
        name.setSingleLine(false);name.setMaxLines(activity.getResources().getConfiguration().fontScale>1.12f?1:2);name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(name,new LinearLayout.LayoutParams(-1,0,1));
        TextView progress=home.label(detail,home.tv.dim(MaterialStyle.BODY,20),home.style.secondary);
        progress.setPadding(0,0,0,home.px(5));
        copy.addView(progress);
        if(e!=null){
            preview.setContentDescription(e.label());
            home.bind(preview,"hongguo-resume",()->launch(e),home.style.nav);
            preview.setOnLongClickListener(v->{remove(e);return true;});
            if(HongguoWatchStore.covers(activity))HongguoCovers.load((HomeActivity)activity,e.title,art);
        }else{
            home.bind(preview,"hongguo-empty",this::show,home.style.nav);
        }
        home.button(row,"hongguo-history","红果观看记录",this::show);
        if(restore)row.getChildAt(first?0:1).requestFocusFromTouch();
    }
    private ImageView artwork(){
        ImageView art=new ImageView(activity);
        art.setBackground(home.surface(home.style.card,false));
        art.setClipToOutline(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        home.pad(art,10);
        try{art.setImageDrawable(activity.getPackageManager().getApplicationIcon(HongguoWatch.PKG));}
        catch(Exception unavailable){/* The app may have been uninstalled. */}
        if(art.getDrawable()==null){
            art.setImageResource(android.R.drawable.ic_media_play);
            art.setColorFilter(home.style.secondary);
        }
        return art;
    }
    private AlertDialog.Builder dialog(){return SettingsUi.dialog(activity,true);}
    private void tip(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    private String state(){
        if(!HongguoWatchStore.enabled(activity))return "自动记录已暂停";
        if(!HongguoWatch.supported(activity))return "需要红果 7.4.3.64";
        if(PhoneRemoteAccessibility.connected==null)return "遥控辅助服务未连接";
        return "自动记录已开启";
    }
    private void show(){
        boolean enabled=HongguoWatchStore.enabled(activity);
        List<Entry> entries=HongguoWatchStore.read(activity);
        if(!enabled && entries.isEmpty()){consent();return;}
        String heading="红果观看记录";
        if(!enabled || PhoneRemoteAccessibility.connected==null || !HongguoWatch.supported(activity))heading+=" · "+state();
        AlertDialog.Builder builder=dialog().setTitle(heading)
            .setNeutralButton("记录管理",(d,i)->manage())
            .setNegativeButton("返回",null);
        if(enabled)builder.setPositiveButton("红果历史",(d,i)->launch(HongguoWatch.Resume.LIST_ONLY));
        if(entries.isEmpty()){
            builder.setMessage("暂无记录。进入短剧播放页停留 10 秒后收录。").show();
            return;
        }
        String[] labels=new String[entries.size()];
        for(int n=0;n<entries.size();n++)labels[n]=entries.get(n).label();
        AlertDialog list=builder.setItems(labels,(d,i)->{
            if(HongguoWatchStore.enabled(activity))launch(entries.get(i));else consent();
        }).create();
        android.widget.ListView items=list.getListView();
        items.setOnItemLongClickListener((parent,v,i,id)->{
            if(i<0 || i>=entries.size())return false;
            list.dismiss();remove(entries.get(i));return true;
        });
        items.setOnKeyListener((v,key,event)->{
            if(key!=android.view.KeyEvent.KEYCODE_DPAD_RIGHT)return false;
            if(event.getAction()==android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)
                list.getButton(AlertDialog.BUTTON_NEUTRAL).requestFocus();
            return true;
        });
        list.show();
    }
    private void manage(){
        boolean enabled=HongguoWatchStore.enabled(activity);
        List<Entry> entries=HongguoWatchStore.read(activity);
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        labels.add("打开红果短剧");actions.add(()->launch(null));
        labels.add(enabled?"暂停自动记录":"开启自动记录");actions.add(()->{
            if(!enabled){consent();return;}
            HongguoWatchStore.enable(activity,false);
            if(PhoneRemoteAccessibility.connected!=null)PhoneRemoteAccessibility.connected.watch.stop();
            refresh();tip("已暂停，已有记录仍保留在本机");
        });
        if(enabled){
            labels.add("打开红果「我的 → 历史」");actions.add(()->launch(HongguoWatch.Resume.LIST_ONLY));
        }
        if(HongguoWatchStore.covers(activity) || enabled && android.os.Build.VERSION.SDK_INT>=34){
            labels.add(HongguoWatchStore.covers(activity)?"关闭并清除剧集封面":"开启剧集封面");
            actions.add(this::coverSettings);
        }
        if(enabled){
            labels.add("同步红果最新一条");actions.add(this::sync);
            if(PhoneRemoteAccessibility.connected==null){
                labels.add("连接遥控辅助服务");actions.add(this::permission);
            }
        }
        if(!entries.isEmpty()){
            labels.add("删除单条记录");actions.add(()->{
                String[] names=new String[entries.size()];
                for(int k=0;k<entries.size();k++)names[k]=entries.get(k).label();
                dialog().setTitle("选择要删除的记录").setItems(names,(w,k)->remove(entries.get(k)))
                    .setNegativeButton("取消",null).show();
            });
            labels.add("清空观看记录");actions.add(()->remove(null));
        }
        dialog().setTitle("记录管理 · "+state()).setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run())
            .setNegativeButton("返回记录",(d,i)->show()).setOnCancelListener(d->show()).show();
    }
    private void sync(){
        dialog().setTitle("同步红果最新一条？")
            .setMessage("将打开红果「我的 → 历史」，读取列表顶部第一部剧的剧名和集数，更新悦伴本机记录。不会自动播放、截图或批量导入。")
            .setNegativeButton("取消",null)
            .setPositiveButton("同步",(d,i)->launch(HongguoWatch.Resume.SYNC)).show();
    }
    private void remove(Entry e){
        dialog().setTitle(e==null?"清空全部红果记录？":"删除这条记录？")
            .setMessage(e==null?"只清空悦伴本机记录，红果内的观看历史不受影响。":e.label())
            .setPositiveButton(e==null?"清空":"删除",(d,i)->{
                HongguoWatchStore.remove(activity,e==null?null:e.title);
                refresh();
            }).setNegativeButton("取消",null).show();
    }
    private void coverSettings(){
        if(HongguoWatchStore.covers(activity)){
            HongguoWatchStore.covers(activity,false);
            if(PhoneRemoteAccessibility.connected!=null)PhoneRemoteAccessibility.connected.watch.stop();
            refresh();tip("封面已关闭并清除");return;
        }
        if(!HongguoWatch.supported(activity)){tip("当前仅适配红果 7.4.3.64");return;}
        dialog().setTitle("开启剧集封面？")
            .setMessage("从悦伴打开红果历史或续看时，悦伴遥控辅助服务会截取红果历史窗口，在内存中裁剪已记录剧集的封面。仅在本机缓存封面，不保存整张截图，不上传。可随时关闭并清除。")
            .setNegativeButton("暂不开启",null)
            .setPositiveButton("开启并打开历史",(d,i)->{
                HongguoWatchStore.covers(activity,true);
                launch(HongguoWatch.Resume.LIST_ONLY);
            }).show();
    }
    private void consent(){
        if(!HongguoWatch.supported(activity)){tip("当前仅适配红果 7.4.3.64");return;}
        dialog().setTitle("开启红果观看记录？")
            .setMessage("使用悦伴遥控辅助服务识别红果播放页。停留 10 秒后，剧名、集数和时间仅保存在本机，最多 100 部。选择续看时从红果「我的 → 历史」打开对应短剧，按红果的进度播放。可随时暂停或清空。")
            .setNegativeButton("暂不开启",null)
            .setPositiveButton("开启记录",(d,i)->{
                HongguoWatchStore.enable(activity,true);
                refresh();
                if(PhoneRemoteAccessibility.connected==null)permission();
                else show();
            }).show();
    }
    private void permission(){
        dialog().setTitle("请连接悦伴遥控辅助服务")
            .setMessage("在系统无障碍设置中开启悦伴遥控，返回后再打开红果。")
            .setPositiveButton("去设置",(d,i)->{
                try{activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                catch(RuntimeException unavailable){tip("请从系统设置进入无障碍服务");}
            }).setNegativeButton("取消",null).show();
    }
    private void launch(Entry entry){
        Intent start=activity.getPackageManager().getLaunchIntentForPackage(HongguoWatch.PKG);
        if(start==null || start.getComponent()==null){tip("请先安装红果短剧");return;}
        if(!HongguoWatch.supported(activity)){tip("当前仅适配红果 7.4.3.64，已有记录已保留");return;}
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(HongguoWatchStore.enabled(activity) && service==null){permission();return;}
        int display=ScreenRoute.target(activity);
        UnifiedAppLaunch.open(activity,start.getComponent(),ok->{
            if(!ok){tip("无法打开红果，请稍后重试");return;}
            if(entry!=null && service!=null && service==PhoneRemoteAccessibility.connected)
                service.watch.begin(entry,display);
        });
    }
}
