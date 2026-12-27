package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

/** A projection of visible apps only. Folder keys never enter the catalog, dock or recents. */
final class DrawerFolders {
    static final String PREFIX="@folder:";
    private static final String MEMBER="member:";
    private final SharedPreferences prefs;

    DrawerFolders(Context context){prefs=context.getSharedPreferences("drawer_groups_v1",0);}
    boolean enabled(){return prefs.getBoolean("enabled",false);}
    void enable(boolean on){prefs.edit().putBoolean("enabled",on).apply();}
    String group(String id){return prefs.getString(MEMBER+id,"");}
    String card(String id){
        String name=enabled()?group(id):"";
        return name.isEmpty()?id:PREFIX+name;
    }
    List<String> cards(List<String> visible){
        if(!enabled())return visible;
        Set<String> order=new LinkedHashSet<>();
        for(String id:visible)order.add(card(id));
        return new ArrayList<>(order);
    }
    List<String> members(String name,List<String> visible){
        List<String> result=new ArrayList<>();
        for(String id:visible)if(name.equals(group(id)))result.add(id);
        return result;
    }
    Set<String> names(){
        Set<String> names=new TreeSet<>();
        for(Map.Entry<String,?> e:prefs.getAll().entrySet())
            if(e.getKey().startsWith(MEMBER))names.add((String)e.getValue());
        return names;
    }
    // Only modify the displayed choices. Hidden and temporarily missing apps keep membership.
    void assign(String name,List<String> ids,boolean[] checked){
        if(!enabled() || name.isEmpty() || ids.size()!=checked.length)return;
        SharedPreferences.Editor edit=prefs.edit();
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i);
            if(checked[i])edit.putString(MEMBER+id,name);
            else if(name.equals(group(id)))edit.remove(MEMBER+id);
        }
        edit.apply();
    }
    void rename(String from,String to){
        if(!enabled() || from.isEmpty() || names().contains(to))return;
        SharedPreferences.Editor edit=prefs.edit();
        for(Map.Entry<String,?> e:prefs.getAll().entrySet()){
            if(e.getKey().startsWith(MEMBER) && from.equals(e.getValue()))
                edit.putString(e.getKey(),to.isEmpty()?null:to);
        }
        edit.apply();
    }
}
