package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class HomeStore {
    private final SharedPreferences prefs;
    private final Context context;
    HomeStore(Context context) { this.context=context; prefs = context.getSharedPreferences("home", 0); }
    private List<String> list(String key) {
        List<String> items = new ArrayList<>();
        try { JSONArray json = new JSONArray(prefs.getString(key, "[]"));
            for (int i=0;i<json.length();i++) if (!items.contains(json.getString(i))) items.add(json.getString(i));
        } catch (Exception ignored) { }
        return items;
    }
    private void changed(){context.getContentResolver().notifyChange(HomeProvider.ROOT,null);}
    private void list(String key,List<String> value) { prefs.edit().putString(key,new JSONArray(value).toString()).commit(); changed(); }
    List<String> media(){return list("media");}
    void media(String id){List<String> items=media();if(!items.remove(id))items.add(id);list("media",items);}
    List<String> recent(){return list("recent");}
    // One bounded time map for the same 12 components. Old entries have no invented date.
    Map<String,Long> recentTimes(){
        Map<String,Long> times=new HashMap<>();
        try {
            org.json.JSONObject data=new org.json.JSONObject(prefs.getString("recent_times_v1","{}"));
            for(String id:recent()){
                long time=data.optLong(id,0);
                if(time>0)times.put(id,time);
            }
        } catch(org.json.JSONException | ClassCastException malformed) { /* Keep legacy order. */ }
        return times;
    }
    void recordLaunch(String id){
        Map<String,Long> times=recentTimes();
        List<String> items=recent();items.remove(id);items.add(0,id);
        while(items.size()>12)items.remove(items.size()-1);
        times.put(id,System.currentTimeMillis());
        times.keySet().retainAll(items);
        prefs.edit().putString("recent",new JSONArray(items).toString())
                .putString("recent_times_v1",new org.json.JSONObject(times).toString()).apply();
    }
    int homeOrientation(){return Math.max(0,Math.min(2,prefs.getInt("home_orientation",0)));}
    void homeOrientation(int value){
        SharedPreferences legacy=context.getSharedPreferences("manual_rotation",0);
        if(legacy.getBoolean("enabled",false))legacy.edit().putBoolean("enabled",false).commit();
        prefs.edit().putInt("home_orientation",Math.max(0,Math.min(2,value))).commit();
    }
    int safeArea(){return prefs.getInt("safe_area",5);}
    void safeArea(int value){prefs.edit().putInt("safe_area",value).commit();changed();}
    boolean reduceMotion(){return prefs.getBoolean("reduce_motion",false);}
    void reduceMotion(boolean value){prefs.edit().putBoolean("reduce_motion",value).commit();changed();}
    List<String> games() { return list("games"); }
    void game(String id) { List<String> items=games();if(!items.remove(id))items.add(id);list("games",items); }
    private static boolean hiddenPin(String id){
        android.content.ComponentName c=android.content.ComponentName.unflattenFromString(id);
        return NavigationPreferences.hiddenCompanion(c==null?id:c.getPackageName());
    }
    List<String> pins() {
        List<String> visible=list("pins");
        visible.removeIf(HomeStore::hiddenPin);
        return visible;
    }
    // Keep a previously pinned companion in its saved position across remote saves and TV edits.
    private JSONArray storedPins(List<String> visible){
        if(NavigationPreferences.CLASSIC_GAMES_ENABLED)return new JSONArray(visible);
        List<String> merged=new ArrayList<>(visible);
        merged.removeIf(HomeStore::hiddenPin);
        int index=0;
        for(String old:list("pins")){
            if(hiddenPin(old))merged.add(Math.min(index,merged.size()),old);
            index++;
        }
        return new JSONArray(merged);
    }
    boolean initialized() { return prefs.contains("pins"); }
    // The phone and TV use separate HomeStore instances in the same process.
    // Serialize each read-modify-write with whole-list saves, then notify outside the lock.
    private static final Object PIN_LOCK = new Object();

    void pins(List<String> value) {
        synchronized (PIN_LOCK) {
            prefs.edit().putString("pins",storedPins(value).toString()).commit();
        }
        changed();
    }

    boolean initializePinsIfAbsent(List<String> defaults) {
        if (defaults.isEmpty()) return false;
        return editPins(false, items -> {
            // Check under PIN_LOCK. A paired save, including an explicit clear, wins.
            if (initialized()) return false;
            items.addAll(defaults);
            return true;
        });
    }

    private boolean editPins(boolean orderOnly, java.util.function.Predicate<List<String>> edit) {
        synchronized (PIN_LOCK) {
            List<String> items=pins();
            if (!edit.test(items)) return false;
            SharedPreferences.Editor writer=prefs.edit().putString("pins",storedPins(items).toString());
            // Repeated remote-key moves need immediate visibility, without waiting for disk.
            if (orderOnly) writer.apply();
            else writer.commit();
        }
        changed();
        return true;
    }

    void toggle(String id) {
        editPins(false,items -> {
            if (!items.remove(id)) items.add(id);
            return true;
        });
    }

    boolean move(String id,int delta) {
        return editPins(true,items -> {
            int index=items.indexOf(id), target=index+delta;
            if (index<0 || target<0 || target>=items.size() || target==index) return false;
            Collections.swap(items,index,target);
            return true;
        });
    }

    boolean first(String id) {
        return editPins(true,items -> {
            int index=items.indexOf(id);
            if (index<=0) return false;
            items.add(0,items.remove(index));
            return true;
        });
    }

    void replace(String old,String replacement) {
        editPins(false,items -> {
            int position=items.indexOf(old);
            if (position<0) return false;
            int other=items.indexOf(replacement);
            if (other>=0) Collections.swap(items,position,other);
            else items.set(position,replacement);
            return true;
        });
    }
    List<String> pictures() { return list("pictures"); }
    void pictures(List<String> files) { list("pictures",files); }
    String background() { return prefs.getString("background",""); }
    void background(String path) {
        synchronized(BackgroundLibrary.class) {
            prefs.edit().putString("background",path).commit();
        }
        changed();
    }
    String pictureFit(String path) { return prefs.getString("picture_fit:"+path,"cover"); }
    String pictureName(String path) { return prefs.getString("picture_name:"+path,"图片 · "+new java.io.File(path).getName()); }
    boolean addPicture(List<String> files,String path,String name,String fit) {
        return addPicture(files,path,name,fit,false);
    }
    boolean addPicture(List<String> files,String path,String name,String fit,boolean select) {
        Map<String,String> changes=new HashMap<>();
        changes.put("pictures",new JSONArray(files).toString());
        changes.put("picture_name:"+path,name);
        changes.put("picture_fit:"+path,fit);
        return savePicture(changes,select?path:null);
    }
    // The importer holds the gallery lock. A fallback for video playback
    // is distinct from explicitly selecting a static image.
    boolean addLocalPicture(List<String> files,String path,boolean select) {
        Map<String,String> changes=new HashMap<>();
        changes.put("pictures",new JSONArray(files).toString());
        if(!select && background().isEmpty())changes.put("background",files.get(0));
        return savePicture(changes,select?path:null);
    }
    boolean usePicture(String path,String fit) {
        Map<String,String> changes=new HashMap<>();
        if(fit!=null)changes.put("picture_fit:"+path,fit);
        return savePicture(changes,path);
    }
    // A null selection leaves playback alone. The empty path selects the built-in image.
    private boolean savePicture(Map<String,String> changes,String selection) {
        synchronized(BackgroundLibrary.class) {
            if(selection!=null){
                // A preview can outlive its gallery entry.
                if(!selection.isEmpty() && !changes.containsKey("pictures") && !pictures().contains(selection))return false;
                changes.put("background",selection);
            }
            SharedPreferences.Editor edit=prefs.edit(),undo=prefs.edit();
            for(Map.Entry<String,String> change:changes.entrySet()){
                String key=change.getKey();
                undo.putString(key,prefs.getString(key,null));
                edit.putString(key,change.getValue());
            }
            if(!commitGallery(edit)){
                if(!commitGallery(undo))changed();
                return false;
            }
            if(selection!=null && !selectStillImage(undo))return false;
        }
        changed();
        return true;
    }
    // Gallery data and playback mode live in two legacy preference files.
    // A failed commit can update memory. Revert only the affected keys.
    private boolean selectStillImage(SharedPreferences.Editor undoGallery) {
        SharedPreferences scenes=context.getSharedPreferences("home_scenes",0);
        if(!scenes.getBoolean("aerial",true))return true;
        boolean explicit=scenes.contains("aerial");
        if(commitGallery(scenes.edit().putBoolean("aerial",false)))return true;
        SharedPreferences.Editor undoMode=scenes.edit();
        if(explicit)undoMode.putBoolean("aerial",true);
        else undoMode.remove("aerial");
        boolean galleryRestored=commitGallery(undoGallery);
        boolean modeRestored=commitGallery(undoMode);
        if(!galleryRestored || !modeRestored)changed();
        return false;
    }
    // Called under the gallery lock. A failed commit can still change the in-memory
    // preferences. Restore only this operation's keys, never an entire preference file.
    BackgroundLibrary.Removal removePicture(List<String> files,String path,
            java.util.function.BooleanSupplier cleanup) {
        String name="picture_name:"+path, fit="picture_fit:"+path;
        boolean current=background().equals(path);
        SharedPreferences.Editor undo=prefs.edit().putString("pictures",prefs.getString("pictures",null))
                .putString(name,prefs.getString(name,null)).putString(fit,prefs.getString(fit,null));
        SharedPreferences.Editor edit=prefs.edit().putString("pictures",new JSONArray(files).toString())
                .remove(name).remove(fit);
        if(current){
            undo.putString("background",path);
            edit.putString("background",files.isEmpty()?"":files.get(0));
        }
        boolean saved=commitGallery(edit);
        if(saved && cleanup.getAsBoolean()){
            changed();
            return BackgroundLibrary.Removal.DONE;
        }
        boolean restored=commitGallery(undo);
        if(!restored){
            changed();
            return BackgroundLibrary.Removal.RESTORE_UNCONFIRMED;
        }
        return saved ? BackgroundLibrary.Removal.CLEANUP_FAILED : BackgroundLibrary.Removal.SAVE_FAILED;
    }
    private static boolean commitGallery(SharedPreferences.Editor edit) {
        try { return edit.commit(); }
        catch(RuntimeException failure) { return false; }
    }
    int theme() { return prefs.getInt("theme",0); }
    void migrate() {
        String old=background();
        if(!old.isEmpty() && pictures().isEmpty() && new java.io.File(old).isFile()) {
            List<String> files=new ArrayList<>();files.add(old);pictures(files);
        }
    }
}
