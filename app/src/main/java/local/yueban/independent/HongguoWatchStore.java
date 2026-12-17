package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Per-device, opt-in history. Never store nodes, credentials, search results or video URLs. */
final class HongguoWatchStore {
    private static final String NAME="hongguo_watch";
    private static final int LIMIT=100;
    static final class Entry {
        final String title;
        final int episode;
        final long at;
        Entry(String title,int episode,long at){this.title=title;this.episode=episode;this.at=at;}
        String label(){return title+"　·　第 "+episode+" 集";}
        boolean same(Entry other){return other!=null && title.equals(other.title) && episode==other.episode;}
        boolean valid(){return !title.isEmpty() && title.length()<=200 && episode>0 && episode<=9999;}
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences(NAME,Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static void enable(Context c,boolean enabled){prefs(c).edit().putBoolean("enabled",enabled).apply();}
    static boolean covers(Context c){return prefs(c).getBoolean("covers",false);}
    static void covers(Context c,boolean on){
        prefs(c).edit().putBoolean("covers",on).apply();
        if(!on)HongguoCovers.forget(c,null);
    }
    static List<Entry> read(Context c){
        List<Entry> rows=new ArrayList<>();
        try {
            JSONArray all=new JSONArray(prefs(c).getString("entries","[]"));
            for(int i=0;i<all.length() && rows.size()<LIMIT;i++){
                JSONObject o=all.optJSONObject(i);
                if(o==null)continue;
                Entry e=new Entry(o.optString("title","").trim(),o.optInt("episode"),o.optLong("at"));
                if(e.valid())rows.add(e);
            }
        } catch(JSONException | ClassCastException ignored){}
        return rows;
    }
    static void save(Context c,Entry e){
        if(!enabled(c) || !e.valid())return;
        List<Entry> rows=read(c);
        rows.removeIf(old->old.title.equals(e.title));
        rows.add(0,e);
        if(rows.size()>LIMIT)HongguoCovers.forget(c,rows.remove(LIMIT).title);
        write(c,rows);
    }
    static void remove(Context c,String title){
        List<Entry> rows=read(c);
        rows.removeIf(e->title==null || title.equals(e.title));
        HongguoCovers.forget(c,title);
        write(c,rows);
    }
    private static void write(Context c,List<Entry> rows){
        JSONArray all=new JSONArray();
        try{
            for(Entry e:rows){
                if(all.length()>=LIMIT)break;
                all.put(new JSONObject().put("title",e.title).put("episode",e.episode).put("at",e.at));
            }
            prefs(c).edit().putString("entries",all.toString()).apply();
        }catch(JSONException ignored){}
    }
}
