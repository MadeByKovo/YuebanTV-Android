package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;

/** This profile never edits the regular desktop's navigation, pins, recents or screen scale. */
final class FamilyMode {
    // Keep the saved profile intact while the feature is withdrawn from all TV surfaces.
    static boolean visible(){return false;}

    private final SharedPreferences prefs;
    private final TvDesktop desktop;
    private final String ownPackage;

    FamilyMode(Context context) {
        prefs=context.getSharedPreferences("tv_family_mode",Context.MODE_PRIVATE);
        desktop=new TvDesktop(context);
        ownPackage=context.getPackageName();
    }

    boolean enabled(){return Boolean.TRUE.equals(prefs.getAll().get("enabled"));}
    boolean larger(){return Boolean.TRUE.equals(prefs.getAll().get("larger"));}

    private Set<String> ids(){
        Set<String> result=new LinkedHashSet<>();
        Object data=prefs.getAll().get("apps");
        if(data instanceof String)try{
            JSONArray array=new JSONArray((String)data);
            for(int i=0;i<array.length();i++){
                Object id=array.opt(i);
                if(id instanceof String)result.add((String)id);
            }
        }catch(JSONException ignored){}
        return result;
    }

    Map<String,AppCatalog.Entry> available(List<AppCatalog.Entry> catalog){
        Set<String> hidden=desktop.hidden();
        Map<String,AppCatalog.Entry> result=new LinkedHashMap<>();
        for(AppCatalog.Entry app:catalog){
            String pkg=app.component.getPackageName();
            if(!hidden.contains(app.id()) && !ownPackage.equals(pkg) && !AppCatalog.protectedBaseline(pkg))
                result.putIfAbsent(app.id(),app);
        }
        return result;
    }

    List<AppCatalog.Entry> selected(List<AppCatalog.Entry> catalog){
        Map<String,AppCatalog.Entry> current=available(catalog);
        List<AppCatalog.Entry> result=new ArrayList<>();
        for(String id:ids()){
            AppCatalog.Entry app=current.get(id);
            if(app!=null)result.add(app);
        }
        return result;
    }

    // Keep the order chosen by the user. Recheck the catalog and hidden apps at save time.
    boolean activate(List<AppCatalog.Entry> catalog,Set<String> selection,boolean larger){
        Set<String> valid=new LinkedHashSet<>(selection);
        valid.retainAll(available(catalog).keySet());
        if(valid.isEmpty())return false;
        prefs.edit().putString("apps",new JSONArray(valid).toString())
                .putBoolean("larger",larger).putBoolean("enabled",true).apply();
        return true;
    }

    void exit(){prefs.edit().putBoolean("enabled",false).apply();}
}
