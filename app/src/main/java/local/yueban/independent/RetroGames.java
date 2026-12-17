package local.yueban.independent;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Local, per-tree snapshots. Imported emulator rules never supply paths, cores or components. */
final class RetroGames {
    static final String PACKAGE = "com.retroarch.aarch64";
    static final String ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture";
    private static final String STORAGE = "com.android.externalstorage.documents";
    private final Context context;
    private final SharedPreferences snapshots;
    private Map<String,?> previous;
    private Set<Uri> preferred=Collections.emptySet();

    void prefer(Set<Uri> granted) {
        if(!preferred.equals(granted)){
            preferred=new HashSet<>(granted);
            previous=null;
        }
    }
    private Map<String,Item> items = Collections.emptyMap();

    RetroGames(Context c) {
        context = c.getApplicationContext();
        snapshots = context.getSharedPreferences("poster_retro_v1", 0);
    }

    static boolean owned(String id) { return id != null && id.length()==42 && id.startsWith("retro-"); }

    static String core(String platform) {
        switch (platform) {
            case "FC": return "fceumm";
            case "SFC": return "snes9x";
            case "MD": return "genesis_plus_gx";
            default: return "";
        }
    }

    static ActivityInfo player(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            ActivityInfo info = pm.getActivityInfo(new ComponentName(PACKAGE, ACTIVITY), 0);
            if (!info.exported || !info.enabled || info.applicationInfo == null || !info.applicationInfo.enabled
                    || !PACKAGE.equals(info.packageName) || !ACTIVITY.equals(info.name)
                    || (info.permission != null && !info.permission.isEmpty())) return null;
            return info;
        } catch (PackageManager.NameNotFoundException | SecurityException unavailable) { return null; }
    }

    // The verified RetroArch contract needs a real primary-volume path, not a content URI.
    static String relative(Uri file) {
        if (file == null || !"content".equals(file.getScheme()) || !STORAGE.equals(file.getAuthority())
                || file.getQuery()!=null || file.getFragment()!=null) return null;
        List<String> parts = file.getPathSegments();
        if (parts.size()!=4 || !"tree".equals(parts.get(0)) || !"document".equals(parts.get(2))) return null;
        String tree = parts.get(1), id = parts.get(3);
        if (!tree.startsWith("primary:") || tree.length()<=8 || !id.startsWith(tree+"/")) return null;
        String path = id.substring(8);
        for (String segment : path.split("/", -1))
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)
                    || segment.indexOf('\\')>=0 || segment.indexOf(0)>=0) return null;
        return path;
    }

    static final class Item {
        final GameLibrary.Game game;
        final Uri uri;
        Item(String platform, Uri uri, String path) {
            this.uri = uri;
            String id = "retro-"+UUID.nameUUIDFromBytes((platform+"\n"+path).getBytes(StandardCharsets.UTF_8));
            String title = path.substring(path.lastIndexOf('/')+1, path.lastIndexOf('.'));
            game = new GameLibrary.Game(id,title,"",platform,"RetroArch",false);
        }
    }

    static Item parse(EmulatorCompatibility rules, Uri uri, String platform) {
        String path = relative(uri);
        if (path==null || core(platform).isEmpty()) return null;
        String name = path.substring(path.lastIndexOf('/')+1);
        if (name.startsWith(".") || !platform.equals(rules.platform(name, path.substring(0,path.lastIndexOf('/')))))
            return null;
        return new Item(platform,uri,path);
    }

    static final class Scan {
        final Uri tree;
        final JSONArray games = new JSONArray();
        final Set<String> ids = new HashSet<>();
        int unsupported,invalid;
        void checked(Context context,EmulatorCompatibility rules,String platform,Uri uri,GameScanner.Entry entry,PosterLibrary labels)throws JSONException{
            if(relative(uri)!=null && tree.equals(GameLocations.tree(uri.toString())) && labels.invalid(context,uri,entry)){
                invalid++;return;
            }
            add(rules,platform,uri);
        }
        Scan(Uri tree) { this.tree=tree; }
        void add(EmulatorCompatibility rules, String platform, Uri uri) throws JSONException {
            Item item = parse(rules,uri,platform);
            if (item==null || !tree.equals(GameLocations.tree(uri.toString()))) { unsupported++; return; }
            if (!ids.add(item.game.id)) return;
            games.put(new JSONObject().put("platform",platform).put("uri",uri.toString())
                    .put("id",item.game.id).put("title",item.game.title));
        }
        String json() throws JSONException {
            return new JSONObject().put("schema",1).put("games",games).toString();
        }
    }

    void forget(Uri tree) {
        snapshots.edit().remove(tree.toString()).apply();
    }

    boolean publish(Scan scan) throws JSONException {
        String key=scan.tree.toString(), value=scan.json();
        if (value.equals(snapshots.getString(key,null))) return false;
        snapshots.edit().putString(key,value).apply();
        return true;
    }

    Map<String,Item> index() {
        Map<String,?> raw=snapshots.getAll();
        if (raw.equals(previous)) return items;
        Map<String,Item> next=new LinkedHashMap<>();
        EmulatorCompatibility rules=new EmulatorCompatibility(context);
        // If two grants overlap, an expired child must not mask a still-readable parent.
        List<String> trees=new ArrayList<>(new TreeSet<>(raw.keySet()));
        trees.sort(Comparator.comparing(key->preferred.contains(Uri.parse(key))));
        for (String tree : trees) {
            try {
                JSONObject root=new JSONObject((String)raw.get(tree));
                if (root.getInt("schema")!=1) continue;
                JSONArray records=root.getJSONArray("games");
                Map<String,Item> complete=new LinkedHashMap<>();
                for (int i=0;i<records.length();i++) {
                    JSONObject record=records.getJSONObject(i);
                    Uri file=Uri.parse(record.getString("uri"));
                    Item item=parse(rules,file,record.getString("platform"));
                    if (item==null || !tree.equals(String.valueOf(GameLocations.tree(file.toString())))
                            || !item.game.id.equals(record.getString("id"))) throw new JSONException("Invalid game");
                    complete.put(item.game.id,item);
                }
                next.putAll(complete);
            } catch (JSONException | RuntimeException malformed) { /* Isolate invalid trees. */ }
        }
        previous=raw;
        items=Collections.unmodifiableMap(next);
        return items;
    }

    Intent direct(GameLibrary.Game game, Uri file) {
        ActivityInfo info=player(context);
        if (info==null || info.applicationInfo.dataDir==null) return null;
        Item item=parse(new EmulatorCompatibility(context),file,game.platform);
        if (item==null || !item.game.id.equals(game.id)) return null;
        File storage=Environment.getExternalStorageDirectory();
        return new Intent(Intent.ACTION_MAIN).setClassName(PACKAGE,ACTIVITY)
                .putExtra("QUITFOCUS","true")
                .putExtra("ROM",new File(storage,relative(file)).getPath())
                .putExtra("LIBRETRO",new File(info.applicationInfo.dataDir,"cores/"+core(game.platform)+"_libretro_android.so").getPath())
                .putExtra("CONFIGFILE",new File(storage,"Android/data/"+PACKAGE+"/files/retroarch.cfg").getPath());
    }
}
