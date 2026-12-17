package local.yueban.independent;

import android.app.*;
import android.content.Context;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** One user-initiated session, with no effect on the ordinary update offer. */
final class InstallCodeDialog {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Activity owner;
    private final View entry;
    private final AlertDialog sheet;
    private final TextView display,status;
    private final LinearLayout pad;
    private final Button[] digits=new Button[10];
    private final Button primary,erase,reset;
    private final StringBuilder code=new StringBuilder();
    private InstallCode offer;
    private Future<?> job;
    private boolean closed;

    private final boolean onlyCover;
    InstallCodeDialog(Activity activity,View entry){this(activity,entry,false);}
    InstallCodeDialog(Activity activity,View entry,boolean onlyCover){
        this.onlyCover=onlyCover;
        this.owner=activity;this.entry=entry;
        ScrollView viewport=new ScrollView(owner);
        LinearLayout body=column();
        viewport.addView(body);
        SettingsUi.padDialogBody(body);
        display=message(body,23);display.setTag("code:value");display.setGravity(Gravity.CENTER);
        display.setLetterSpacing(.12f);
        status=message(body,15);status.setTag("code:status");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pad=column();SettingsUi.addDialogRow(body,pad);
        for(int row=0;row<2;row++){
            LinearLayout line=new LinearLayout(owner);
            SettingsUi.addDialogRow(pad,line);
            for(int col=0;col<5;col++){
                int n=(row*5+col+1)%10;
                digits[n]=key(line,""+n,""+n,1,()->digit(n));
            }
        }
        LinearLayout controls=new LinearLayout(owner);
        SettingsUi.addDialogRow(body,controls);
        erase=key(controls,"删除","erase",1,this::remove);
        reset=key(controls,"清空","reset",1,()->{code.setLength(0);edit();});
        primary=key(controls,"查询","confirm",2,this::confirm);
        sheet=SettingsUi.dialog(owner,true).setTitle(onlyCover?"更新副屏扩展":"输入安装码").setView(viewport)
                .setNegativeButton("关闭",null).create();
        sheet.setOnKeyListener((d,k,e)->{
            int n=k>=KeyEvent.KEYCODE_0 && k<=KeyEvent.KEYCODE_9?k-KeyEvent.KEYCODE_0:
                k>=KeyEvent.KEYCODE_NUMPAD_0 && k<=KeyEvent.KEYCODE_NUMPAD_9?k-KeyEvent.KEYCODE_NUMPAD_0:-1;
            if(n<0 && k!=KeyEvent.KEYCODE_DEL)return false;
            if(e.getAction()==KeyEvent.ACTION_DOWN && e.getRepeatCount()==0 && job==null && offer==null){
                if(n<0)remove();else digit(n);
            }
            return true;
        });
        sheet.setOnDismissListener(d->{
            closed=true;
            if(job!=null)job.cancel(true);
            main.removeCallbacksAndMessages(null);
            if(entry.isShown() && entry.isAttachedToWindow())entry.requestFocusFromTouch();
        });
        sheet.setOnShowListener(d->digits[1].requestFocusFromTouch());
        if(onlyCover){
            String saved=CoverExtension.prefs(owner).getString("code","");
            if(saved.matches("[0-9]{6}"))code.append(saved);
        }
        edit();
    }
    void show(){sheet.show();if(code.length()==6)confirm();}
    private LinearLayout column(){
        LinearLayout box=new LinearLayout(owner);box.setOrientation(LinearLayout.VERTICAL);return box;
    }
    private TextView message(LinearLayout parent,int size){
        TextView v=new TextView(owner);v.setTextColor(SettingsUi.ink(owner));v.setTextSize(size);
        SettingsUi.addDialogRow(parent,v);return v;
    }
    private Button key(LinearLayout parent,String label,String tag,int weight,Runnable click){
        Button b=new Button(owner);SettingsUi.button(b);
        b.setTag("code:"+tag);b.setText(label);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(0,0,0,0);b.setGravity(Gravity.CENTER);
        b.setMinHeight(SettingsUi.dp(owner,44));b.setSingleLine(true);
        b.setAutoSizeTextTypeUniformWithConfiguration(10,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,SettingsUi.dp(owner,46),weight);
        if(parent.getChildCount()>0)lp.setMarginStart(SettingsUi.dialogRowGap(owner));
        parent.addView(b,lp);
        b.setOnClickListener(v->{if(job==null)click.run();});return b;
    }
    private void edit(){
        offer=null;
        display.setText(code.toString()+"––––––".substring(code.length()));
        status.setText("请输入收到的六位数字码");
        primary.setText("查询");reset.setText("清空");
        pad.setVisibility(View.VISIBLE);erase.setVisibility(View.VISIBLE);
        if(sheet.isShowing())fit();
    }
    private void digit(int n){
        if(code.length()==6)return;
        code.append(n);edit();
        if(code.length()==6)primary.requestFocusFromTouch();
    }
    private void remove(){
        if(code.length()>0)code.setLength(code.length()-1);
        edit();
    }
    private void fit(){GlassMenu.refitDialogHeight(owner,sheet.getWindow());}
    private boolean active(){
        return !closed && sheet.isShowing() && !owner.isFinishing() && !owner.isDestroyed();
    }
    private void busy(boolean value){
        for(Button b:digits)b.setEnabled(!value);
        primary.setEnabled(!value);erase.setEnabled(!value);reset.setEnabled(!value);
        if(!value){job=null;primary.requestFocusFromTouch();}
        fit();
    }
    private void confirm(){
        if(code.length()!=6){status.setText("安装码需要六位数字，请补全后查询");return;}
        if(offer!=null&&CoverExtension.legacy(offer.pkg)){
            status.setText("此码属于旧版应用，请使用悦伴副屏扩展安装码");fit();return;
        }
        if(offer!=null && !AdvancedComponentInstaller.canRequestInstall(owner)){
            status.setText("请允许悦伴安装应用，返回后再次选择下载安装");
            try{owner.startActivity(AdvancedComponentInstaller.installationPermissionIntent(owner));}
            catch(Exception e){status.setText("无法打开安装权限，请在系统设置中允许悦伴安装应用");}
            fit();return;
        }
        final String entered=code.toString();
        final InstallCode approved=offer;
        final Context app=owner.getApplicationContext();
        status.setText(approved==null?"正在查询…":"正在核对安装码…");
        busy(true);
        job=IO.submit(()->{
            try{
                InstallCode found=InstallCode.lookup(entered);
                CoverExtension.offer(found,onlyCover);
                found.checkInstalled(app);
                if(approved==null || !approved.hash.equals(found.hash) ||
                        !approved.details().equals(found.details())){
                    main.post(()->{
                        if(!active())return;
                        offer=found;
                        pad.setVisibility(View.GONE);erase.setVisibility(View.GONE);
                        reset.setText("重输");primary.setText("下载安装");
                        status.setText((approved==null?"":"安装内容已变更，请重新确认\n")+found.details());
                        busy(false);
                    });
                    return;
                }
                int[] last={-1};
                found.prepare(app,bytes->{
                    if(Thread.currentThread().isInterrupted())throw new CancellationException();
                    int percent=(int)(100L*bytes/found.size);
                    if(percent==last[0])return;
                    last[0]=percent;
                    main.post(()->{if(active())status.setText(percent==100?"正在校验安装包…":"正在下载 "+found.title+"  "+percent+"%");});
                });
                main.post(()->{
                    if(!active())return;
                    try{
                        owner.startActivity(found.installer(owner));
                        CoverExtension.remember(app,found);
                        job=null;sheet.dismiss();
                    }catch(Exception e){status.setText("无法启动系统安装器，请核对安装权限");busy(false);}
                });
            }catch(Exception failure){
                main.post(()->{
                    if(!active())return;
                    if(failure instanceof InstallCode.AlreadyInstalled){
                        if(onlyCover)CoverExtension.prefs(app).edit().putString("code",entered).apply();
                        status.setText("已安装相同或更高版本");
                    }
                    else if(failure instanceof FileNotFoundException)status.setText("安装码或文件不可用，请核对后重试");
                    else if(failure instanceof java.security.GeneralSecurityException || failure instanceof SecurityException ||
                            failure instanceof org.json.JSONException)status.setText("安装信息或签名校验失败，已停止安装");
                    else status.setText("无法获取安装内容，请检查网络或安装码后重试");
                    busy(false);
                });
            }
        });
    }
}
