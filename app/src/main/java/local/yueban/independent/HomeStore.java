package local.yueban.independent;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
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
    void changed(){context.getContentResolver().notifyChange(HomeProvider.ROOT,null);}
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
    private static final String GAME_HISTORY="recent_games_v1";
    private static final int GAME_LIMIT=12;
    private static final Object HISTORY_LOCK=new Object();

    // Use the same package identity as the game cards. Missing legacy dates stay unknown.
    private Map<String,Long> legacyGames(Set<String> eligible){
        Map<String,Long> result=new LinkedHashMap<>();
        Map<String,Long> times=recentTimes();
        for(String id:recent()){
            ComponentName component=ComponentName.unflattenFromString(id);
            if(component!=null && eligible.contains(component.getPackageName()))
                result.putIfAbsent(component.getPackageName(),times.getOrDefault(id,0L));
        }
        return result;
    }
    private Map<String,Long> storedGames(){
        if(!prefs.contains(GAME_HISTORY))return null;
        try{
            JSONArray rows=new JSONArray(prefs.getString(GAME_HISTORY,"[]"));
            Map<String,Long> result=new LinkedHashMap<>();
            for(int i=0;i<rows.length() && result.size()<GAME_LIMIT;i++){
                JSONArray row=rows.optJSONArray(i);
                if(row==null || !(row.opt(0) instanceof String))continue;
                String pkg=row.optString(0);
                if(!pkg.isEmpty())result.putIfAbsent(pkg,Math.max(0L,row.optLong(1,0L)));
            }
            return result;
        }catch(org.json.JSONException | ClassCastException malformed){return null;}
    }
    Map<String,Long> recentGames(Set<String> eligible){
        synchronized(HISTORY_LOCK){
            // Preserve launches made just before an app was manually added to the library.
            Map<String,Long> result=legacyGames(eligible);
            Map<String,Long> saved=storedGames();
            if(saved!=null)for(Map.Entry<String,Long> row:saved.entrySet()){
                if(result.size()>=GAME_LIMIT)break;
                if(eligible.contains(row.getKey()))result.putIfAbsent(row.getKey(),row.getValue());
            }
            return result;
        }
    }
    // The home list is newest first. Keep the launch position and original time
    // when an existing entry is classified as a game, even if dates are unknown.
    private Map<String,Long> withManualGames(Map<String,Long> saved,List<String> manual){
        Set<String> eligible=new HashSet<>(saved.keySet());
        for(String id:manual){
            ComponentName c=ComponentName.unflattenFromString(id);
            if(c!=null && !NavigationPreferences.hiddenCompanion(c.getPackageName()))eligible.add(c.getPackageName());
        }
        Map<String,Long> merged=legacyGames(eligible);
        for(Map.Entry<String,Long> entry:saved.entrySet())merged.putIfAbsent(entry.getKey(),entry.getValue());
        return merged;
    }
    private static String gameRows(Map<String,Long> saved,String newest,long now){
        JSONArray rows=new JSONArray();
        if(newest!=null)rows.put(new JSONArray().put(newest).put(now));
        for(Map.Entry<String,Long> row:saved.entrySet()){
            if(rows.length()>=GAME_LIMIT)break;
            if(!row.getKey().equals(newest))rows.put(new JSONArray().put(row.getKey()).put(row.getValue()));
        }
        return rows.toString();
    }
    void recordLaunch(String id){recordLaunch(id,null,Collections.emptyList());}
    void recordLaunch(AppCatalog.Entry app,Iterable<AppCatalog.Entry> catalog){
        recordLaunch(app.id(),app,catalog);
    }
    private void recordLaunch(String id,AppCatalog.Entry app,Iterable<AppCatalog.Entry> catalog){
        synchronized(HISTORY_LOCK){
            long now=System.currentTimeMillis();
            List<String> manual=games();
            boolean game=app!=null && MaterialGames.visibleShortcut(app)
                    && (SectionApps.matchesGame(app) || manual.contains(id));
            SharedPreferences.Editor edit=prefs.edit();
            List<String> items=recent();
            // A pre-264 manual entry can still be present only in the home list.
            boolean evictManual=items.size()>=12 && !items.contains(id) && manual.contains(items.get(items.size()-1));
            if(game || evictManual || !prefs.contains(GAME_HISTORY)){
                Map<String,Long> saved=storedGames();
                if(saved==null){
                    // Seed before the first ordinary launch can evict the oldest game.
                    Set<String> eligible=new HashSet<>();
                    for(AppCatalog.Entry item:catalog)
                        if(MaterialGames.visibleShortcut(item)
                                && (SectionApps.matchesGame(item) || manual.contains(item.id())))
                            eligible.add(item.component.getPackageName());
                    saved=legacyGames(eligible);
                }else if(evictManual)saved=withManualGames(saved,manual);
                edit.putString(GAME_HISTORY,gameRows(saved,game?app.component.getPackageName():null,now));
            }
            Map<String,Long> times=recentTimes();
            items.remove(id);items.add(0,id);
            while(items.size()>12)items.remove(items.size()-1);
            times.put(id,now);
            times.keySet().retainAll(items);
            edit.putString("recent",new JSONArray(items).toString())
                    .putString("recent_times_v1",new org.json.JSONObject(times).toString()).apply();
        }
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
    void game(String id) {
        synchronized(HISTORY_LOCK){
            List<String> items=games();
            SharedPreferences.Editor edit=prefs.edit();
            if(!items.remove(id)){
                items.add(id);
                if(recent().contains(id)){
                    Map<String,Long> saved=storedGames();
                    // With no independent history yet, the next launch seeds it
                    // from the full catalog, including other pre-upgrade games.
                    if(saved!=null)edit.putString(GAME_HISTORY,gameRows(withManualGames(saved,items),null,0L));
                }
            }
            edit.putString("games",new JSONArray(items).toString()).commit();
        }
        changed();
    }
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
    static final Object PIN_LOCK = new Object();

    boolean writePinsLocked(List<String> value) {
        return prefs.edit().putString("pins",storedPins(value).toString()).commit();
    }

    void pins(List<String> value) {
        synchronized (PIN_LOCK) {
            writePinsLocked(value);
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

    boolean movePinIfUnchanged(List<String> expected,String id,int delta) {
        return editPins(true,items -> {
            int index=items.indexOf(id), target=index+delta;
            if(!items.equals(expected)||index<0||target<0||target>=items.size()||target==index)return false;
            items.add(target,items.remove(index));
            return true;
        });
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
