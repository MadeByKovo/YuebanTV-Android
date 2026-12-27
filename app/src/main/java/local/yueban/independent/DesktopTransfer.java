package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.widget.Toast;
import android.widget.ScrollView;
import android.view.KeyEvent;
import android.view.View;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/** User-initiated document picker. A successful read only opens the confirmation preview. */
final class DesktopTransfer {
    static final int EXPORT=7621,IMPORT=7622;
    private final Activity host;
    private final NavigationPreferences nav;
    private final DesktopMigration store;
    private final Executor worker;
    private final Supplier<AlertDialog.Builder> dialog;
    private final Runnable refresh;

    DesktopTransfer(Activity host,NavigationPreferences nav,Executor worker,
                    Supplier<AlertDialog.Builder> dialog,Runnable refresh){
        this.host=host;this.nav=nav;this.worker=worker;this.dialog=dialog;this.refresh=refresh;
        store=new DesktopMigration(host,nav);
    }

    void open(){
        List<String> items=new ArrayList<>(Arrays.asList("导出桌面","导入桌面"));
        if(store.previous()!=null)items.add("恢复导入前的桌面");
        dialog.get().setTitle("桌面迁移").setItems(items.toArray(new String[0]),(d,i)->{
            if(i==0)dialog.get().setTitle("导出桌面")
                .setMessage("保存栏目、锁定顺序、别名和自选图。文件包含应用信息和图片，请妥善保管。\n\n不包含账号、授权、配对、文件夹或使用记录。")
                .setNegativeButton("取消",null).setPositiveButton("选择保存位置",(a,b)->pick(EXPORT)).show();
            else if(i==1)pick(IMPORT);
            else load(null,true);
        }).setNegativeButton("返回",null).show();
    }

    private void pick(int request){
        Intent picker=new Intent(request==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(request==EXPORT?"application/json":"*/*");
        if(request==EXPORT)picker.putExtra(Intent.EXTRA_TITLE,"悦伴桌面.json");
        try{host.startActivityForResult(picker,request);}
        catch(ActivityNotFoundException|SecurityException error){message("无法打开系统文件选择器，请检查文件管理器");}
    }

    void result(int request,Uri uri){
        if(uri==null || !"content".equals(uri.getScheme())){message("无法访问所选文件");return;}
        if(request==IMPORT){load(uri,false);return;}
        if(request!=EXPORT)return;
        worker.execute(()->{
            try{
                String data=store.snapshot();
                DesktopLayoutFile.parse(data,nav.options());
                try(OutputStream stream=host.getContentResolver().openOutputStream(uri,"wt")){
                    if(stream==null)throw new IOException();
                    stream.write(data.getBytes(StandardCharsets.UTF_8));
                }
                post(()->message("桌面已导出"));
            }catch(Exception e){post(()->message("导出失败，请检查保存位置和存储空间"));}
        });
    }
    private void load(Uri uri,boolean undo){
        worker.execute(()->{
            try{
                DesktopLayoutFile file;
                if(undo)file=DesktopLayoutFile.parse(store.previous(),nav.options());
                else try(InputStream stream=host.getContentResolver().openInputStream(uri)){
                    file=DesktopLayoutFile.read(stream,nav.options());
                }
                DesktopMigration.Plan plan=store.prepare(file,undo);
                Map<String,String> installed=new HashMap<>();
                for(AppCatalog.Entry item:AppCatalog.labels(host))installed.put(item.id(),item.title);
                String detail=describe(plan,installed,new TvDesktop(host).hidden());
                post(()->confirm(plan,detail));
            }catch(Exception e){post(()->message(undo?"无法读取原桌面，未做更改":"无法读取，请选用悦伴导出的完整桌面文件（最多 2 MB）"));}
        });
    }
    static String describe(DesktopMigration.Plan plan,Map<String,String> installed,Set<String> hidden){
        DesktopLayoutFile f=plan.target;
        List<String> columns=new ArrayList<>();
        for(String page:f.pages){
            String label=NavigationPreferences.label(page);
            columns.add((f.names.containsKey(page)?f.names.get(page)+"（"+label+"）":label)+(page.equals(f.start)?" · 启动":""));
        }
        Set<String> ids=new LinkedHashSet<>(f.slots);
        ids.addAll(f.aliases.keySet());ids.addAll(f.icons.keySet());
        Set<String> missing=new LinkedHashSet<>(ids);
        missing.removeAll(installed.keySet());
        StringBuilder text=new StringBuilder("栏目　").append(String.join(" → ",columns))
                .append("\n首页　").append(f.slots.isEmpty()?"未锁定，沿用本机常用顺序":f.count+" 个位置，已锁定")
                .append("\n别名　").append(plan.original.aliases.size()).append(" → ").append(f.aliases.size())
                .append("　　自选图　").append(plan.original.icons.size()).append(" → ").append(f.icons.size())
                .append("\n将替换以上设置，文件夹和应用显隐不变。");
        if(!missing.isEmpty())text.append("\n\n本机缺少 ").append(missing.size()).append(" 个应用，锁定位置将留空。");
        for(String id:ids){
            String label=installed.get(id);
            int index=f.slots.indexOf(id);
            text.append("\n").append(index<0?"·  ":(index+1)+"  ");
            if(label==null)text.append("未安装 · ").append(id.substring(0,id.indexOf('/')));
            else text.append(label).append(hidden.contains(id)?"（本机隐藏）":"");
            if(f.aliases.containsKey(id))text.append(" → ").append(f.aliases.get(id));
            if(f.icons.containsKey(id))text.append(" · 自选图");
        }
        return text.toString();
    }

    private void confirm(DesktopMigration.Plan plan,String detail){
        AlertDialog window=dialog.get().setTitle(plan.undo?"恢复预览":"导入预览").setMessage(detail)
                .setNegativeButton("取消",null)
                .setPositiveButton(plan.undo?"确认恢复":"确认导入",(d,i)->worker.execute(()->{
                    try{
                        String status=store.apply(plan);
                        post(()->{refresh.run();message(status);});
                    }catch(Exception e){post(()->message("无法保存，请检查存储空间"));}
                })).show();
        // The wide settings popup has a non-focusable scroller. Keep the two buttons
        // reachable with left/right while up/down reads the full preview.
        View parent=window.findViewById(android.R.id.message);
        while(parent!=null && !(parent instanceof ScrollView))
            parent=parent.getParent() instanceof View?(View)parent.getParent():null;
        if(parent instanceof ScrollView){
            ScrollView scroll=(ScrollView)parent;
            window.setOnKeyListener((d,key,event)->{
                if(key!=KeyEvent.KEYCODE_DPAD_UP && key!=KeyEvent.KEYCODE_DPAD_DOWN)return false;
                if(!scroll.canScrollVertically(-1) && !scroll.canScrollVertically(1))return false;
                if(event.getAction()==KeyEvent.ACTION_DOWN)
                    scroll.scrollBy(0,(key==KeyEvent.KEYCODE_DPAD_UP?-1:1)*Math.max(1,scroll.getHeight()/2));
                return true;
            });
        }
        window.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocusFromTouch();
    }
    private void post(Runnable task){
        host.runOnUiThread(()->{if(!host.isFinishing()&&!host.isDestroyed())task.run();});
    }
    private void message(String text){Toast.makeText(host,text,Toast.LENGTH_LONG).show();}
}
