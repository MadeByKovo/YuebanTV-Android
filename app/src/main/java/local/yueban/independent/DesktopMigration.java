package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;

/** Only desktop settings participate. Keep the last pre-import snapshot privately for recovery. */
final class DesktopMigration {
    private final Context context;
    private final NavigationPreferences navigation;
    private final SharedPreferences desktop, recovery;
    private static final String PREVIOUS="previous";

    DesktopMigration(Context context,NavigationPreferences navigation){
        this.context=context;
        this.navigation=navigation;
        desktop=context.getSharedPreferences("poster_tv_desktop",0);
        recovery=context.getSharedPreferences("desktop_transfer",0);
    }
    String previous(){return recovery.getString(PREVIOUS,null);}
    String snapshot() throws JSONException {
        synchronized(HomeStore.PIN_LOCK){synchronized(NavigationPreferences.LOCK){
            DesktopLayoutFile file=new DesktopLayoutFile();
            file.pages.addAll(navigation.pages());
            file.start=navigation.startup();
            for(String page:navigation.options()){
                String name=DesktopLayoutFile.localLabel(navigation.displayName(page));
                if(!name.isEmpty() && !name.equals(NavigationPreferences.label(page)))file.names.put(page,name);
            }
            TvDesktop tv=new TvDesktop(context);
            file.count=tv.count();
            file.slots.addAll(tv.slots());
            for(Map.Entry<String,?> item:desktop.getAll().entrySet()){
                String key=item.getKey();
                if(key.startsWith("name:")){
                    // Old copied labels may carry direction marks. Export and backup
                    // only visible text without writing preferences during preview.
                    String alias=DesktopLayoutFile.localLabel((String)item.getValue());
                    if(!alias.isEmpty())file.aliases.put(key.substring(5),alias);
                }
                if(key.startsWith("art:"))file.icons.put(key.substring(4),(String)item.getValue());
            }
            return file.encode();
        }}
    }
    static final class Plan {
        final String before;
        final DesktopLayoutFile original, target;
        final boolean undo;
        Plan(String before,DesktopLayoutFile original,DesktopLayoutFile target,boolean undo){
            this.before=before;this.original=original;this.target=target;this.undo=undo;
        }
    }
    Plan prepare(DesktopLayoutFile target,boolean undo) throws Exception {
        String before=snapshot();
        DesktopLayoutFile original=DesktopLayoutFile.parse(before,navigation.options());
        // An unlocked source has no fixed positions. Leave this device's icon count alone.
        if(!undo && target.slots.isEmpty())target.count=original.count;
        return new Plan(before,original,target,undo);
    }

    String apply(Plan plan)throws Exception {
        synchronized(HomeStore.PIN_LOCK){synchronized(NavigationPreferences.LOCK){
            if(!plan.before.equals(snapshot()) || (plan.undo && !plan.target.encode().equals(previous())))
                return "桌面已变化，请重新预览";
            if(plan.before.equals(plan.target.encode()))return "桌面设置相同，无需更改";
            if(!plan.undo && !recovery.edit().putString(PREVIOUS,plan.before).commit())
                return "无法保存原桌面，未导入。请检查存储空间";
            try{
                write(plan.target);
            }catch(Exception failure){
                try{write(plan.original);}
                catch(Exception rollback){return "保存中断，请检查存储空间，再从桌面迁移恢复";}
                return "未能保存，已恢复原桌面。请检查存储空间";
            }
            if(plan.undo)recovery.edit().remove(PREVIOUS).apply();
            return plan.undo?"已恢复导入前的桌面":"桌面已导入，可在桌面迁移中恢复";
        }}
    }

    private void write(DesktopLayoutFile file)throws IOException {
        SharedPreferences.Editor columns=navigation.editedPages(file.pages,file.start);
        for(String page:navigation.options())columns.putString("name."+page,file.names.get(page));
        SharedPreferences.Editor apps=desktop.edit().putInt("count",file.count)
                .putString("slots",file.slots.isEmpty()?null:new JSONArray(file.slots).toString());
        for(String key:desktop.getAll().keySet())
            if(key.startsWith("name:") || key.startsWith("art:"))apps.remove(key);
        for(Map.Entry<String,String> item:file.aliases.entrySet())apps.putString("name:"+item.getKey(),item.getValue());
        for(Map.Entry<String,String> item:file.icons.entrySet())apps.putString("art:"+item.getKey(),item.getValue());
        if(!apps.commit() || !columns.commit())throw new IOException();
    }
}
