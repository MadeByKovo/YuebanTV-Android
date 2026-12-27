package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.util.Base64;
import java.util.*;
import org.json.JSONArray;

/** Local TV presentation only. Never edit the launcher package, source artwork or pin history. */
final class TvDesktop {
    static final String[] SHAPES = {"横向卡片", "圆角方形", "圆形"};
    enum Action {
        WIFI("网络"), BT("蓝牙"), SOUND("声音输出"), WALL("壁纸"), PAIR("手机扫码遥控"),
        HOME("默认桌面"), SETTINGS("悦伴设置"), SYSTEM("系统设置"),
        ORGANIZE("整理应用"), CONNECTIONS("设备连接"),
        APPEARANCE("首页外观"), DIRECTION("悦伴界面方向"), MIRROR("镜像画面"), VOLUME("媒体音量"),
        STORAGE("存储设置"), SUPPORT("支持悦伴"), ABOUT("关于悦伴");
        final String label;
        Action(String label) { this.label=label; }
        boolean required() { return this==SETTINGS || this==HOME; }
    }
    private final SharedPreferences prefs;
    TvDesktop(Context c) { prefs=c.getSharedPreferences("poster_tv_desktop",0); }
    int count(){ return Math.max(4,Math.min(8,prefs.getInt("count",6))); }
    void count(int n){
        synchronized(HomeStore.PIN_LOCK){
            if(n>=4 && n<=8 && !locked())prefs.edit().putInt("count",n).apply();
        }
    }
    int shape(){ return Math.max(0,Math.min(2,prefs.getInt("shape",0))); }
    void shape(int n){
        synchronized(HomeStore.PIN_LOCK){
            if(n>=0 && n<SHAPES.length)prefs.edit().putInt("shape",n).apply();
        }
    }
    boolean locked(){return prefs.contains("slots");}
    void unlock(){
        synchronized(HomeStore.PIN_LOCK){
            prefs.edit().remove("slots").apply();
        }
    }
    void lock(List<String> ids){
        synchronized(HomeStore.PIN_LOCK){
            if(!ids.isEmpty() && !locked())prefs.edit().putString("slots",new JSONArray(ids.subList(0,Math.min(count(),ids.size()))).toString()).apply();
        }
    }
    void reorder(List<String> slots){
        synchronized(HomeStore.PIN_LOCK){
            List<String> current=slots();
            if(current.size()==slots.size() && !current.isEmpty() && slots.containsAll(current))
                prefs.edit().putString("slots",new JSONArray(slots).toString()).apply();
        }
    }
    private List<String> readList(String key){
        List<String> ids=new ArrayList<>();
        try{
            JSONArray data=new JSONArray(prefs.getString(key,"[]"));
            for(int i=0;i<data.length();i++){
                String id=data.optString(i,"");
                if(!id.isEmpty() && !ids.contains(id))ids.add(id);
            }
        }catch(org.json.JSONException ignored){}
        return ids;
    }
    List<String> slots(){ return readList("slots"); }
    Set<String> hidden(){return new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));}
    boolean hidden(String id){return prefs.getStringSet("hidden",Collections.emptySet()).contains(id);}
    void hidden(Set<String> ids){
        synchronized(HomeStore.PIN_LOCK){
            prefs.edit().putStringSet("hidden",new HashSet<>(ids)).apply();
        }
    }
    void hide(String id,boolean hide){
        synchronized(HomeStore.PIN_LOCK){
            Set<String> ids=hidden();
            if(hide)ids.add(id);else ids.remove(id);
            prefs.edit().putStringSet("hidden",ids).apply();
        }
    }
    List<Action> controls(){
        List<Action> result=new ArrayList<>();
        for(String key:readList("quick")){
            try {result.add(Action.valueOf(key));}catch(IllegalArgumentException ignored){}
        }
        // The editor's list of available actions is independent of their default order.
        if(result.isEmpty())Collections.addAll(result,
                Action.WIFI, Action.BT, Action.SOUND, Action.WALL, Action.MIRROR,
                Action.PAIR, Action.HOME, Action.SETTINGS, Action.SYSTEM,
                Action.ABOUT);
        for(Action item:Action.values())if(item.required() && !result.contains(item))result.add(item);
        return result;
    }
    void controls(List<Action> actions) {
        JSONArray keys=new JSONArray();
        for(Action item:new LinkedHashSet<>(actions))keys.put(item.name());
        prefs.edit().putString("quick",keys.toString()).apply();
    }
    void resetControls(){prefs.edit().remove("quick").apply();}
    String alias(String id){return prefs.getString("name:"+id,"");}
    String encodedIcon(String id){return prefs.getString("art:"+id,null);}
    boolean customIcon(String id){return prefs.contains("art:"+id);}
    void rename(String id,String name){
        synchronized(HomeStore.PIN_LOCK){
            String label=DesktopLayoutFile.localLabel(name);
            prefs.edit().putString("name:"+id,label.isEmpty()?null:label).apply();
        }
    }
    void reset(String id){
        synchronized(HomeStore.PIN_LOCK){
            prefs.edit().remove("name:"+id).remove("art:"+id).apply();
        }
    }

    // Paired phones downsample before transfer. Validate bounds before allocating pixels.
    static Bitmap decode(String encoded){
        if(encoded==null || encoded.isEmpty() || encoded.length()>40000)return null;
        try {
            byte[] data=Base64.decode(encoded,Base64.NO_WRAP);
            BitmapFactory.Options opt=new BitmapFactory.Options();
            opt.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(data,0,data.length,opt);
            if(opt.outWidth<1 || opt.outHeight<1 || opt.outWidth>256 || opt.outHeight>256
                    || !("image/png".equals(opt.outMimeType)||"image/jpeg".equals(opt.outMimeType)))return null;
            return BitmapFactory.decodeByteArray(data,0,data.length);
        }catch(IllegalArgumentException invalid){return null;}
    }
    void saveStyle(String id,String name,String encoded) throws PhoneSetupConfig.InputError {
        synchronized(HomeStore.PIN_LOCK){
            if(name.length()>24 || DesktopLayoutFile.hasControl(name))throw new PhoneSetupConfig.InputError("名称请使用 24 字以内的单行文字");
            SharedPreferences.Editor editor=prefs.edit();
            if(encoded!=null){
                if(!encoded.isEmpty()){
                    Bitmap checked=decode(encoded);
                    if(checked==null)throw new PhoneSetupConfig.InputError("图标无效，请重新选择图片");
                    checked.recycle();
                    if(!customIcon(id)){
                        int count=0;
                        for(String key:prefs.getAll().keySet())if(key.startsWith("art:"))count++;
                        if(count>=24)throw new PhoneSetupConfig.InputError("最多保存 24 个自选图标，请先恢复一个原图标");
                    }
                }
                editor.putString("art:"+id,encoded.isEmpty()?null:encoded);
            }
            if(!editor.putString("name:"+id,name.trim().isEmpty()?null:name.trim()).commit())
                throw new PhoneSetupConfig.InputError("保存失败，请检查运行悦伴的手机存储空间");
        }
    }

    // Reuse the pixels, not a Drawable whose bounds and callbacks belong to a view.
    private static final class Artwork {
        final String data;
        final Bitmap bitmap;
        Artwork(String data) {
            this.data=data;
            bitmap=decode(data);
        }
    }
    private List<AppCatalog.Entry> source,styled;
    private Map<String,?> previous;
    private final Map<String,Artwork> artwork=new HashMap<>();

    List<AppCatalog.Entry> decorate(Context context,List<AppCatalog.Entry> apps){
        Map<String,?> current=prefs.getAll();
        if(apps==source && current.equals(previous))return styled;
        List<AppCatalog.Entry> result=new ArrayList<>(apps.size());
        Set<String> keep=new HashSet<>();
        for(AppCatalog.Entry app:apps){
            String id=app.id();
            String name=(String)current.get("name:"+id);
            String data=(String)current.get("art:"+id);
            if(name==null && data==null){result.add(app);continue;}
            BitmapDrawable icon=null;
            if(data!=null){
                keep.add(id);
                Artwork art=artwork.get(id);
                if(art==null || !art.data.equals(data)){
                    art=new Artwork(data);
                    artwork.put(id,art);
                }
                if(art.bitmap!=null)icon=new BitmapDrawable(context.getResources(),art.bitmap);
            }
            result.add(new AppCatalog.Entry(app.component,name==null||name.isEmpty()?app.title:name,
                    icon==null?app.icon:icon,icon==null?app.banner:null,icon==null?app.cardIcon:icon,app.category));
        }
        // Detached views may still draw during a transition. Release references without recycling.
        artwork.keySet().retainAll(keep);
        source=apps;previous=current;styled=result;
        return styled;
    }
}
