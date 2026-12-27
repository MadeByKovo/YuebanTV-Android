package local.yueban.independent;

import android.app.*;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;

/** Folder selection is committed only when the user saves it. */
final class DrawerTools {
    private final Activity host;
    private final AmbientStyle style;
    private final DrawerFolders folders;
    private final Supplier<List<String>> visible;
    private final Function<String,AppCatalog.Entry> lookup;
    private final Consumer<String> launch,edit,refresh;

    DrawerTools(Activity host,AmbientStyle style,DrawerFolders folders,Supplier<List<String>> visible,
                Function<String,AppCatalog.Entry> lookup,Consumer<String> launch,Consumer<String> edit,Consumer<String> refresh){
        this.host=host;this.style=style;this.folders=folders;this.visible=visible;
        this.lookup=lookup;this.launch=launch;this.edit=edit;this.refresh=refresh;
    }
    private AlertDialog.Builder dialog(String title){
        return SettingsUi.posterDialog(host,true,style).setTitle(title).setNegativeButton("取消",null);
    }
    private void message(String value){Toast.makeText(host,value,Toast.LENGTH_SHORT).show();}
    private List<String> apps(){
        List<String> ids=visible.get();
        ids.removeIf(id->lookup.apply(id)==null);
        return ids;
    }
    private boolean current(List<String> ids){
        if(!folders.enabled() || !apps().containsAll(ids)){
            message("应用列表已变化，请重新打开");return false;
        }
        return true;
    }
    void group(String id){
        List<String> names=new ArrayList<>();
        for(String name:folders.names())
            if(!name.equals(folders.group(id)))names.add(name);
        if(names.isEmpty()){nameFolder("",id);return;}
        List<String> items=new ArrayList<>(names);
        items.add("新建文件夹");
        dialog("加入文件夹").setItems(items.toArray(new String[0]),(d,i)->{
            if(i==names.size())nameFolder("",id);
            else if(current(Collections.singletonList(id))){
                folders.assign(names.get(i),Collections.singletonList(id),new boolean[]{true});
                refresh.accept(id);
            }
        }).show();
    }
    private void nameFolder(String old,String anchor){
        EditText field=new EditText(host);
        field.setSingleLine(true);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        int n=1;
        Set<String> used=folders.names();
        while(used.contains("文件夹 "+n))n++;
        field.setText(old.isEmpty()?"文件夹 "+n:old);
        field.setSelectAllOnFocus(true);
        AlertDialog window=dialog(old.isEmpty()?"新建文件夹":"修改文件夹名称").setView(field)
                .setPositiveButton(old.isEmpty()?"选择应用":"保存",null).show();
        window.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String name=field.getText().toString().trim();
            if(name.isEmpty() || name.matches("(?s).*\\p{Cntrl}.*")){field.setError("请输入文件夹名称");return;}
            if(name.equals(old)){window.dismiss();return;}
            if(folders.names().contains(name)){field.setError("已有同名文件夹");return;}
            window.dismiss();
            if(old.isEmpty())choose(name,anchor);
            else{folders.rename(old,name);refresh.accept(anchor);}
        });
    }
    void open(String name){
        List<String> ids=folders.members(name,apps());
        if(ids.isEmpty()){refresh.accept("");return;}
        String[] labels=new String[ids.size()];
        for(int i=0;i<labels.length;i++)labels[i]=lookup.apply(ids.get(i)).title;
        AlertDialog window=dialog(name).setNegativeButton("返回",null)
                .setNeutralButton("整理文件夹",(d,i)->manage(name))
                .setItems(labels,(d,i)->{
                    String id=ids.get(i);
                    if(current(Collections.singletonList(id)))launch.accept(id);
                }).create();
        decorate(window,ids);
        window.getListView().setOnItemLongClickListener((list,row,i,key)->{
            String id=ids.get(i);
            window.dismiss();
            if(current(Collections.singletonList(id)))edit.accept(id);
            return true;
        });
        window.show();
    }
    void manage(String name){
        List<String> members=folders.members(name,apps());
        if(members.isEmpty())return;
        String anchor=members.get(0);
        dialog(name).setItems(new String[]{"添加或移出应用","修改文件夹名称","解散文件夹"},(d,i)->{
            if(i==0)choose(name,anchor);
            else if(i==1)nameFolder(name,anchor);
            else dialog("解散「"+name+"」？").setMessage("应用将回到列表，不会卸载。")
                    .setPositiveButton("解散",(a,b)->{folders.rename(name,"");refresh.accept(anchor);}).show();
        }).show();
    }
    private void choose(String name,String anchor){
        List<String> ids=apps();
        if(ids.isEmpty()){message("暂无可整理的应用");return;}
        if(ids.remove(anchor))ids.add(0,anchor);
        String[] labels=new String[ids.size()];
        boolean[] selected=new boolean[ids.size()];
        boolean creating=!folders.names().contains(name);
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i),group=folders.group(id);
            labels[i]=lookup.apply(id).title;
            if(!group.isEmpty() && !group.equals(name))labels[i]+=" · 从「"+group+"」移入";
            selected[i]=group.equals(name) || (creating && id.equals(anchor));
        }
        AlertDialog window=dialog("选择应用 · "+name)
                .setMultiChoiceItems(labels,selected,(d,i,on)->selected[i]=on)
                .setPositiveButton("保存",null).create();
        decorate(window,ids);
        window.show();
        window.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!current(ids)){window.dismiss();return;}
            boolean any=false;
            for(boolean on:selected)any|=on;
            if(!any){message("请至少选择一个应用，或返回后解散文件夹");return;}
            if(creating && folders.names().contains(name)){message("已有同名文件夹，请重新打开");return;}
            folders.assign(name,ids,selected);
            window.dismiss();refresh.accept(anchor);
        });
    }
    private void decorate(AlertDialog window,List<String> ids){
        ListView list=window.getListView();
        ListAdapter original=list.getAdapter();
        boolean[] checks=new boolean[ids.size()];
        for(int i=0;i<ids.size();i++)checks[i]=list.isItemChecked(i);
        // Keep the existing popup's focus/checked state styling and recycle visible rows.
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return original.getCount();}
            public Object getItem(int i){return original.getItem(i);}
            public long getItemId(int i){return original.getItemId(i);}
            public View getView(int i,View recycled,ViewGroup parent){
                TextView row=(TextView)original.getView(i,recycled,parent);
                AppCatalog.Entry app=lookup.apply(ids.get(i));
                if(app==null){row.setCompoundDrawables(null,null,null,null);return row;}
                android.graphics.drawable.Drawable art=PosterTvIcon.banner(app.banner!=null?app.banner:app.cardIcon);
                int h=Math.max(1,Math.round(row.getTextSize()*2));
                art.setBounds(0,0,h*AmbientTokens.WIDTH/AmbientTokens.HEIGHT,h);
                row.setCompoundDrawablePadding(Math.round(row.getTextSize()));
                row.setCompoundDrawables(art,null,null,null);
                return row;
            }
        });
        for(int i=0;i<checks.length;i++)if(checks[i])list.setItemChecked(i,true);
    }
}
