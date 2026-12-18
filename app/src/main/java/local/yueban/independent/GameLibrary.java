package local.yueban.independent;

import android.content.*;
import android.net.Uri;
import java.util.*;

/** User-owned file associations. No storage permission or inferred filesystem grants. */
final class GameLibrary {
    static final class Game {
        final String id,title,english,platform,genre,artKey;
        final boolean art,bundledArt;
        final List<Game> editions;
        Game(Game original,String label,List<Game> variants){
            id=original.id;platform=original.platform;genre=original.genre;artKey=original.artKey;
            art=original.art;bundledArt=original.bundledArt;title=label;
            english=original.title.equals(label)?original.english:original.title+" "+original.english;
            editions=variants.size()<2?Collections.emptyList():Collections.unmodifiableList(new ArrayList<>(variants));
        }
        Game(String id,String title,String english,String platform,String genre,boolean art){this(id,title,english,platform,genre,art,id);}
        Game(String id,String title,String english,String platform,String genre,boolean art,String artKey){editions=Collections.emptyList();this.artKey=artKey;this.id=id;this.title=title;this.english=english;this.platform=platform;this.genre=genre;this.bundledArt=art&&!artKey.startsWith("auto-")&&!artKey.startsWith("local-");this.art=art&&(artKey.startsWith("auto-")||artKey.startsWith("local-"));}
    }
    static final List<Game> GAMES=Collections.unmodifiableList(Arrays.asList(
        new Game("odyssey","超级马力欧 奥德赛","SUPER MARIO ODYSSEY","Switch","动作 · 冒险",true),
        new Game("dead-cells","死亡细胞","DEAD CELLS","Switch","动作 · 冒险",true),
        new Game("stardew","星露谷物语","STARDEW VALLEY","Switch","田园 · 生活",true),
        new Game("rising-hell","杀戮之源","RISING HELL","Switch","动作 · 平台",true),
        new Game("guns-gore","枪、血与意大利黑手党","GUNS, GORE & CANNOLI","Switch","横版 · 动作",true)));
    private static final Game EMPTY = new Game("", "", "", "", "", false);
    private final SharedPreferences prefs;
    final RetroGames retro;
    GameLibrary(Context context){retro=new RetroGames(context);prefs=context.getSharedPreferences("game_library",Context.MODE_PRIVATE);}
    private String string(String key,String fallback){
        try { return prefs.getString(key,fallback); }
        catch (ClassCastException malformed) { return fallback; }
    }
    private static String text(Map<String,?> data,String key,String fallback){
        Object value=data.get(key);
        return value instanceof String ? (String)value : fallback;
    }
    private boolean bool(String key){
        try { return prefs.getBoolean(key,false); }
        catch (ClassCastException malformed) { return false; }
    }
    private long number(String key){
        try{return prefs.getLong(key,0);}
        catch(ClassCastException other){Object v=prefs.getAll().get(key);return v instanceof Number?((Number)v).longValue():0;}
    }
    static Game find(String id){for(Game g:GAMES)if(g.id.equals(id))return g;return null;}
    Game selected(){String id=string("selected","");Game g=id.isEmpty()?null:lookup(id);return g==null?EMPTY:g;}

    // Resolve the initial wide selection from this render's list; no second records() parse.
    Game posterInitial(List<Game> all) {
        String id=string("selected",""), category=filter();
        Game first=null, selected=null;
        for(Game game:all){
            boolean matches="all".equals(category)||category.equals(game.platform);
            if(matches && first==null)first=game;
            if(game.id.equals(id)){
                if(matches)return game;
                selected=game;
            }
        }
        return first!=null?first:selected!=null?selected:selected();
    }

    Map<String,?> posterOverrides(){
        Map<String,?> values=prefs.getAll();
        Map<String,Object> relevant=new HashMap<>();
        for(Map.Entry<String,?> entry:values.entrySet()){
            String key=entry.getKey();
            if(key.startsWith("metadata:retro-")||key.startsWith("edition:retro-"))
                relevant.put(key,entry.getValue());
        }
        return relevant;
    }
    void select(Game g){prefs.edit().putString("selected",g.id).apply();}
    boolean manualTitle(Game g){
        if(!prefs.contains("metadata:"+g.id))return false;
        org.json.JSONObject value=details(g);
        return value.optBoolean("manual")&&!value.optString("title").isEmpty();
    }
    String preferred(Game first){return string("edition:"+first.id,"");}
    void prefer(Game group,Game version){
        if(!group.editions.contains(version))return;
        SharedPreferences.Editor edit=prefs.edit();
        for(Game file:group.editions)edit.putString("edition:"+file.id,version.id);
        edit.apply();
    }
    boolean favorite(Game g){
        if(bool("favorite:"+g.id))return true;
        for(Game file:g.editions)if(bool("favorite:"+file.id))return true;
        return false;
    }
    void toggle(Game g){
        boolean on=!favorite(g);
        SharedPreferences.Editor edit=prefs.edit().putBoolean("favorite:"+g.id,on);
        if(!on)for(Game file:g.editions)edit.putBoolean("favorite:"+file.id,false);
        edit.apply();
    }
    String filter(){return validFilter(string("filter","all"));}
    private static String validFilter(String f){return Arrays.asList("Switch","PSP","PS1").contains(f)?f:"all";}
    void filter(String value){prefs.edit().putString("filter",value).apply();}
    List<Game> all(){return savedGames();}
    /** Read-only recovery view. Built-in recommendations are not saved records. */
    List<Game> savedGames(){return savedGames(prefs.getAll());}

    // Data is scoped to one read. A later operation must see edits made by other screens.
    private static List<Game> savedGames(Map<String,?> data) {
        List<Game> result=new ArrayList<>();
        Object detached=data.get("detached_tree_games");
        for (Game game : records(data).values()) {
            if(detached instanceof Set && ((Set<?>)detached).contains(game.id))continue;
            result.add(decorate(game,data));
        }
        return result;
    }
    private static Map<String,Game> records(Map<String,?> data){
        Map<String,Game> saved=new LinkedHashMap<>();
        Object raw=data.get("discovered");
        if(raw instanceof String)try{
            org.json.JSONArray entries=new org.json.JSONArray((String)raw);
            for(int i=0;i<entries.length();i++)try{
                org.json.JSONObject e=entries.getJSONObject(i);if(!(e.get("id") instanceof String)||!(e.get("title") instanceof String))continue;String id=e.getString("id"),name=e.getString("title");
                if(!id.isEmpty()){Game known=find(id);saved.put(id,known==null?storedGame(id,name,e.optString("platform")):known);}
            }catch(org.json.JSONException ignored){} 
        }catch(org.json.JSONException ignored){}
        for(String key:new TreeSet<>(data.keySet()))if((key.startsWith("uri:")||key.startsWith("favorite:")||key.startsWith("played:")||key.startsWith("metadata:"))&&key.indexOf(':')<key.length()-1){
            String id=key.substring(key.indexOf(':')+1);if(RetroGames.owned(id))continue;if(!saved.containsKey(id)){Game known=find(id);saved.put(id,known==null?describe(id,id):known);}
        }
        return saved;
    }
    boolean recordsMalformed(){
        Map<String,?> values=prefs.getAll();Object raw=values.get("discovered");
        if(raw!=null){if(!(raw instanceof String))return true;try{
            org.json.JSONArray entries=new org.json.JSONArray((String)raw);
            for(int i=0;i<entries.length();i++){org.json.JSONObject e=entries.getJSONObject(i);if(!(e.get("id") instanceof String)||e.getString("id").isEmpty()||!(e.get("title") instanceof String))return true;}
        }catch(Exception e){return true;}}
        for(Map.Entry<String,?> e:values.entrySet())if((e.getKey().startsWith("uri:")||e.getKey().equals("directory")||e.getKey().startsWith("metadata:"))&&!(e.getValue() instanceof String))return true;
        for(Map.Entry<String,?> e:values.entrySet()){
            String k=e.getKey();Object v=e.getValue();
            if(k.startsWith("metadata:"))try{new org.json.JSONObject((String)v);}catch(Exception bad){return true;}
            if(k.startsWith("favorite:")&&!(v instanceof Boolean))return true;
            if((k.startsWith("launch_count:")||k.startsWith("played:")||k.startsWith("shelf_scroll:"))&&!(v instanceof Number))return true;
            if((k.equals("selected")||k.equals("filter")||k.equals("pending"))&&!(v instanceof String))return true;
        }
        return false;
    }
    org.json.JSONObject exportSaved() throws org.json.JSONException {
        org.json.JSONObject source=new org.json.JSONObject();
        for(Map.Entry<String,?> e:prefs.getAll().entrySet()){
            String k=e.getKey();
            if(k.equals("discovered")||k.equals("directory")||k.startsWith("uri:")||k.startsWith("metadata:")||k.startsWith("favorite:")||k.startsWith("launch_count:")||k.startsWith("played:"))source.put(k,backupValue(k,e.getValue()));
        }
        org.json.JSONArray records=new org.json.JSONArray();
        for(Game g:savedGames())records.put(new org.json.JSONObject().put("id",g.id).put("title",g.title).put("uri",uri(g)).put("emulator",g.platform.equals("Switch")?"dev.eden.eden_emulator":""));
        return new org.json.JSONObject().put("schemaVersion",1).put("recordsMalformed",recordsMalformed()).put("records",records).put("source",source);
    }
    private static final Object METADATA_LOCK=new Object();
    private static Game decorate(Game g,Map<String,?> data){
        Object raw=data.get("metadata:"+g.id);
        if(!(raw instanceof String))return g;
        org.json.JSONObject m;
        try { m=new org.json.JSONObject((String)raw); }
        catch (org.json.JSONException malformed) { return g; }
        if(m.length()==0)return g;
        // Preserve curated names while allowing downloaded or user-selected artwork.
        boolean curated=g.bundledArt&&!m.optBoolean("manual")&&!m.optBoolean("retainDisplay");
        String tid=m.optString("titleId"),local=m.optString("localArt");String art=local.matches("local-[a-f0-9]{64}")?local:tid.matches("010[0-9A-F]{13}")?"auto-"+tid:g.artKey;
        return new Game(g.id,curated?g.title:m.optString("title",g.title),curated?g.english:m.optString("english",g.english),g.platform,curated?g.genre:m.optString("genre",g.genre),g.art||!art.equals(g.artKey),art);
    }
    org.json.JSONObject details(Game g){try{return new org.json.JSONObject(string("metadata:"+g.id,"{}"));}catch(Exception e){return new org.json.JSONObject();}}
    static org.json.JSONObject publicDetails(org.json.JSONObject value) throws org.json.JSONException {
        // Older automatic matches also set manual when the user picked art; that flag alone
        // cannot establish who supplied the cached description.
        if (value.optInt("localSchema")==1) return value;
        org.json.JSONObject safe=new org.json.JSONObject();
        for(String key:new String[]{"titleId","localArt","manual","rematch","retainDisplay"})
            if(value.has(key))safe.put(key,value.get(key));
        if(value.optBoolean("manual") && !value.optBoolean("richIndex") && !value.has("source"))
            for(String key:new String[]{"title","overview"})if(value.has(key))safe.put(key,value.get(key));
        return safe.put("localSchema",1);
    }
    static Object backupValue(String key,Object value) throws org.json.JSONException {
        if(!key.startsWith("metadata:"))return value;
        return publicDetails(new org.json.JSONObject((String)value)).toString();
    }
    String overview(Game g){return details(g).optString("overview");}
    String matchedId(Game g){return details(g).optString("titleId");}
    void metadata(Game g,String tid,org.json.JSONObject record,boolean manual){
        synchronized(METADATA_LOCK){try{org.json.JSONObject old=details(g);if(!manual&&old.optBoolean("manual"))return;
        org.json.JSONObject value=new org.json.JSONObject(record.toString()).put("localSchema",1).put("titleId",tid).put("manual",manual);
        if(old.has("localArt"))value.put("localArt",old.get("localArt"));
        value.put("richIndex",true);
        value.put("title",record.optString("title",g.title)).put("genre",record.optString("genre",g.genre));
        for(String field:new String[]{"overview","source","english"})if(value.optString(field).isEmpty()&&!old.optString(field).isEmpty()&&tid.equals(old.optString("titleId")))value.put(field,old.get(field));
        if(!prefs.edit().putString("metadata:"+g.id,value.toString()).commit())throw new IllegalStateException("资料未能写入，请重试");}catch(Exception e){throw new IllegalStateException(e);}}
    }
    boolean saveDownloadedOverview(Game game,String tid,String text) throws org.json.JSONException {
        synchronized(METADATA_LOCK){
            org.json.JSONObject current=details(game);
            if(text.isEmpty() || text.length()>12000 || current.optBoolean("manual") ||
               !tid.equals(current.optString("titleId")) || !current.optString("overview").isEmpty())return false;
            current.put("overview",text);
            return prefs.edit().putString("metadata:"+game.id,current.toString()).commit();
        }
    }
    void editText(Game g,String title,String overview){synchronized(METADATA_LOCK){try{if(title.trim().isEmpty()||title.length()>300||overview.length()>12000)throw new IllegalArgumentException("名称不能为空，简介请少于12000字");org.json.JSONObject value=details(g);value.put("title",title.trim()).put("overview",overview.trim()).put("manual",true);if(!prefs.edit().putString("metadata:"+g.id,value.toString()).commit())throw new IllegalStateException("资料未能写入，请重试");}catch(org.json.JSONException e){throw new IllegalStateException(e);}}}
    boolean capturedArt(Game game,String key,boolean replace,java.util.function.BooleanSupplier active)
            throws org.json.JSONException {
        return capturedArt(game,key,replace,null,active);
    }
    boolean capturedArt(Game game,String key,boolean replace,String expected,java.util.function.BooleanSupplier active)
            throws org.json.JSONException {
        if(!key.matches("local-[a-f0-9]{64}"))throw new IllegalArgumentException("无效图片");
        synchronized(METADATA_LOCK){
            String name="metadata:"+game.id;
            org.json.JSONObject value=new org.json.JSONObject(prefs.getString(name,"{}"));
            // An automatic upgrade may replace only this launch's last successful write.
            if(!replace && (expected==null ? value.has("localArt") : !expected.equals(value.optString("localArt"))))
                return false;
            if(!active.getAsBoolean())return false;
            // A screenshot must never change a title, its matching policy or a saved description.
            value.put("localArt",key);
            return prefs.edit().putString(name,value.toString()).commit();
        }
    }
    void localArt(Game g,String key){synchronized(METADATA_LOCK){try{if(!key.matches("local-[a-f0-9]{64}"))throw new IllegalArgumentException("无效图片");org.json.JSONObject value=details(g);value.put("localArt",key).put("manual",true);if(!prefs.edit().putString("metadata:"+g.id,value.toString()).commit())throw new IllegalStateException("资料未能写入，请重试");}catch(org.json.JSONException e){throw new IllegalStateException(e);}}}
    private static Game storedGame(String id,String name,String platform) {
        if ("PSP".equals(platform) || "PS1".equals(platform)) return new Game(id,name,"",platform,"",false);
        return describe(id,name);
    }
    Game resolveFile(String name,Uri uri,GameMetadata index){
        return resolveFile(name, uri, index, "Switch");
    }
    Game resolveFile(String name,Uri uri,GameMetadata index,String platform){
        return scanIndex(index).resolve(name,uri,platform);
    }

    ScanIndex scanIndex(GameMetadata metadata){return new ScanIndex(prefs.getAll(),metadata);}

    /** Read-only identities for a single traversal. Match file, game ID, then original title. */
    static final class ScanIndex {
        private final GameMetadata metadata;
        private final Map<String,Game> byId=new LinkedHashMap<>();
        private final Map<String,Game> byUri=new HashMap<>();
        private final Map<String,Game> originals;
        private Map<String,Game> byTitle;

        private ScanIndex(Map<String,?> data, GameMetadata metadata){
            this.metadata=metadata;
            originals=records(data);
            for(Game original:originals.values()){
                Game game=decorate(original,data);
                byId.put(game.id,game);
                String file=text(data,"uri:"+game.id,"");
                if(!file.isEmpty())byUri.putIfAbsent(file,game);
            }
        }
        private void indexTitles(){
            byTitle=new HashMap<>();
            for(Game original:originals.values()){
                if(!"Switch".equals(original.platform))continue;
                Game game=byId.get(original.id);
                String fromId=metadata.match(original.id);
                String fromName=metadata.match(original.english.isEmpty()?original.title:original.english);
                if(!fromId.isEmpty())byTitle.putIfAbsent(fromId,game);
                if(!fromName.isEmpty())byTitle.putIfAbsent(fromName,game);
            }
        }
        Game resolve(String name,Uri uri,String platform){
            boolean console="Switch".equals(platform);
            Game candidate;
            if(console)candidate=discover(name);
            else{
                String title=name.substring(0,name.lastIndexOf('.'));
                String identity=platform+"\n"+uri;
                String id="local-"+UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                candidate=storedGame(id,title,platform);
            }
            if(candidate==null)return null;
            Game saved=byUri.get(uri.toString());
            if(saved==null)saved=byId.get(candidate.id);
            if(saved!=null)return saved;
            String tid=console?metadata.match(name):"";
            if(tid.isEmpty())return candidate;
            if(byTitle==null)indexTitles();
            Game previous=byTitle.get(tid);
            return previous!=null?previous:describe("title-"+tid,GameMetadata.clean(name));
        }
    }

    Game lookup(String id){
        Map<String,?> data=prefs.getAll();
        if(RetroGames.owned(id)){
            RetroGames.Item item=retro.index().get(id);
            return item==null?null:decorate(item.game,data);
        }
        Game game=records(data).get(id);
        return game==null?null:decorate(game,data);
    }
    void remember(Game g){rememberAll(Collections.singletonList(g));}

    // Re-read at publication, since the user may have edited a game while scanning.
    boolean rememberAll(Collection<Game> games){
        if(games.isEmpty())return false;
        Map<String,?> data=prefs.getAll();
        Map<String,Game> saved=records(data);
        org.json.JSONArray entries=null;
        try {
            for(Game g:games){
                if(saved.containsKey(g.id))continue;
                if(entries==null){
                    Object raw=data.get("discovered");
                    if(raw!=null && !(raw instanceof String))throw new IllegalStateException("游戏记录格式异常");
                    entries=new org.json.JSONArray(raw==null?"[]":(String)raw);
                }
                entries.put(new org.json.JSONObject().put("id",g.id).put("title",g.title).put("platform",g.platform));
                saved.put(g.id,g);
            }
        } catch(org.json.JSONException bad){throw new IllegalStateException(bad);}
        if(entries==null)return false;
        prefs.edit().putString("discovered",entries.toString()).apply();
        return true;
    }
    List<Game> visible(){return visible(filter());}
    List<Game> visible(String filter){
        Map<String,?> history=prefs.getAll();
        List<Game> out=new ArrayList<>();
        String f=validFilter(filter);
        Object absent=history.get("scan_missing_uris");
        Set<?> missing=absent instanceof Set?(Set<?>)absent:Collections.emptySet();
        for(Game g:savedGames(history)){
            boolean matches=f.equals("all")||f.equals(g.platform);
            if(matches&&!missing.contains(text(history,"uri:"+g.id,"")))out.add(g);
        }
        out.sort((left,right)->Long.compare(launchCount(history,right),launchCount(history,left)));
        return out;
    }
    // Only a complete traversal can establish absence, and only within its own SAF tree.
    void reconcileScan(Uri tree, Set<String> observed) {
        Set<String> previous=prefs.getStringSet("scan_missing_uris",Collections.emptySet());
        Set<String> missing=new HashSet<>(previous);
        Map<String,?> data=prefs.getAll();
        for(Game game:records(data).values()){
            String association=text(data,"uri:"+game.id,"");
            if(association.isEmpty())continue;
            Uri document=Uri.parse(association);
            if(!android.provider.DocumentsContract.isTreeUri(document)
                    || !Objects.equals(tree.getAuthority(),document.getAuthority())
                    || !android.provider.DocumentsContract.getTreeDocumentId(tree).equals(
                            android.provider.DocumentsContract.getTreeDocumentId(document)))continue;
            if(observed.contains(association))missing.remove(association);
            else missing.add(association);
        }
        if(!missing.equals(previous))prefs.edit().putStringSet("scan_missing_uris",missing).apply();
    }
    int scroll(String filter){return (int)number("shelf_scroll:"+filter);}
    void scroll(String filter,int x){prefs.edit().putInt("shelf_scroll:"+filter,Math.max(0,x)).apply();}
    private static long launchCount(Map<String,?> history,Game game){
        Object count=history.get("launch_count:"+game.id);
        if(count instanceof Number)return ((Number)count).longValue();
        Object lastPlayed=history.get("played:"+game.id);
        return lastPlayed instanceof Number&&((Number)lastPlayed).longValue()>0?1:0;
    }
    long played(Game game){
        long time=number("played:"+game.id);
        for(Game file:game.editions)time=Math.max(time,number("played:"+file.id));
        return time;
    }
    void launched(Game g,long time){prefs.edit().putLong("launch_count:"+g.id,launchCount(prefs.getAll(),g)+1).putLong("played:"+g.id,time).putLong("return_pending",time).commit();}
    void markReturn(long time){prefs.edit().putLong("return_pending",time).apply();}
    boolean consumeReturn(long now){long started=prefs.getLong("return_pending",0);prefs.edit().remove("return_pending").commit();return started>0&&now>=started&&now-started<12*60*60*1000L;}
    String uri(Game g){
        if(!RetroGames.owned(g.id))return string("uri:"+g.id,"");
        RetroGames.Item item=retro.index().get(g.id);
        return item==null?"":item.uri.toString();
    }
    List<Game> retroFiles(Set<Uri> granted){
        if(granted.isEmpty())return Collections.emptyList();
        retro.prefer(granted);
        Map<String,?> data=prefs.getAll();
        List<Game> out=new ArrayList<>();
        for(RetroGames.Item item:retro.index().values())
            if(granted.contains(GameLocations.tree(item.uri.toString())))out.add(decorate(item.game,data));
        return out;
    }
    void bind(Game g,Uri uri){if(uri==null||!"content".equals(uri.getScheme()))throw new IllegalArgumentException("请选择系统文件列表中的游戏文件");SharedPreferences.Editor edit=prefs.edit().putString("uri:"+g.id,uri.toString());
        Set<String> detached=prefs.getStringSet("detached_tree_games",Collections.emptySet());
        if(detached.contains(g.id)){
            Set<String> remaining=new HashSet<>(detached);remaining.remove(g.id);
            edit.putStringSet("detached_tree_games",remaining);
        }
        edit.apply();
    }
    // Retain titles, manual art and play history so an explicit re-import restores user edits.
    void forgetTree(Uri tree){
        SharedPreferences.Editor edit=prefs.edit();
        Set<String> detached=new HashSet<>(prefs.getStringSet("detached_tree_games",Collections.emptySet()));
        Set<String> missing=new HashSet<>(prefs.getStringSet("scan_missing_uris",Collections.emptySet()));
        missing.removeIf(value->tree.equals(GameLocations.tree(value)));
        for(Map.Entry<String,?> entry:prefs.getAll().entrySet()){
            String key=entry.getKey();
            if(!key.startsWith("uri:")||!(entry.getValue() instanceof String))continue;
            if(!tree.equals(GameLocations.tree((String)entry.getValue())))continue;
            detached.add(key.substring(4));edit.remove(key);
        }
        if(tree.equals(GameLocations.tree(directory())))edit.remove("directory");
        edit.putStringSet("detached_tree_games",detached).putStringSet("scan_missing_uris",missing).apply();
        retro.forget(tree);
    }
    void unbind(Game g){prefs.edit().remove("uri:"+g.id).apply();}
    void pending(Game g){prefs.edit().putString("pending",g==null?"":g.id).apply();}
    Game pending(){return lookup(string("pending",""));}
    static boolean accepts(Game g,String name){String n=name.toLowerCase(Locale.ROOT);if(g.platform.equals("Switch"))return n.endsWith(".xci")||n.endsWith(".nsp");if(g.platform.equals("NES"))return n.endsWith(".nes");return n.endsWith(".gb")||n.endsWith(".gbc");}
    String directory(){Object value=prefs.getAll().get("directory");return value instanceof String?(String)value:"";}
    void directory(Uri uri){prefs.edit().putString("directory",uri.toString()).apply();}
    static Game match(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(!baseGame(name))return null;
        if(n.contains("0100000000010000")||n.contains("super mario odyssey")||n.contains("奥德赛"))return find("odyssey");
        String compact=n.replaceAll("[^a-z0-9]","");
        if(n.contains("0100fc000aef0000")||compact.contains("deadcells")||n.contains("死亡细胞"))return find("dead-cells");
        if(n.contains("0100e65002bb8000")||compact.contains("stardewvalley")||n.contains("星露谷"))return find("stardew");
        if(n.contains("010020c012f48000")||compact.contains("risinghell")||n.contains("杀戮之源"))return find("rising-hell");
        if(n.contains("0100934003bcc000")||compact.contains("gunsgore"))return find("guns-gore");
        return null;
    }
    static boolean baseGame(String name){String n=name.toLowerCase(Locale.ROOT);if(n.startsWith("._")||!(n.endsWith(".xci")||n.endsWith(".nsp"))||n.contains("[upd]")||n.contains("[dlc]")||n.matches(".*(?:^|[ ._\\-])dlc(?:[ ._\\-]|$).*")||n.contains("金手指")||n.contains("update")||n.contains("更新")||n.contains("补丁"))return false;String tid=GameMetadata.titleId(n);if(!tid.isEmpty()&&!tid.endsWith("000"))return false;return true;}
    static Game discover(String name){if(!baseGame(name))return null;Game known=match(name);if(known!=null)return known;String title=name.replaceFirst("(?i)\\.(xci|nsp)$", "");String id="local-"+java.util.UUID.nameUUIDFromBytes(title.toLowerCase(Locale.ROOT).getBytes(java.nio.charset.StandardCharsets.UTF_8));return describe(id,title);}
    static Game describe(String id,String title){
        String n=(id+" "+title).toLowerCase(Locale.ROOT);
        if(n.contains("01007ef00011e000")||n.contains("breath of the wild")||n.contains("旷野之息"))
            return new Game(id,"塞尔达传说：旷野之息","THE LEGEND OF ZELDA: BREATH OF THE WILD","Switch","开放世界 · 冒险",true,"zelda-botw");
        if(n.contains("0100b99019412000")||n.contains("mario vs. donkey kong")||n.contains("mario vs donkey kong")||n.contains("马力欧对咚奇刚"))
            return new Game(id,"马力欧对咚奇刚","MARIO VS. DONKEY KONG","Switch","动作 · 解谜",true,"mario-dk");
        if(n.contains("0100dc300ac78000")||n.contains("the messenger")||n.contains("信使"))
            return new Game(id,"信使","THE MESSENGER","Switch","动作 · 冒险",true,"messenger");
        if(n.contains("0100dc701a388000")||n.contains("the king of fighters xiii global match")||n.contains("拳皇13 全球对决"))
            return new Game(id,"拳皇13 全球对决","THE KING OF FIGHTERS XIII GLOBAL MATCH","Switch","格斗 · 对战",true,"kof13");
        if(n.contains("010079e01a1e0000")||n.contains("puzzle bobble everybubble!")||n.contains("益智泡泡龙：一起泡泡战"))
            return new Game(id,"益智泡泡龙：一起泡泡战","PUZZLE BOBBLE EVERYBUBBLE!","Switch","益智 · 合作",true,"everybubble");
        if(n.contains("01009b101466c000")||n.contains("502's arcade")||n.contains("502 街机厅"))
            return new Game(id,"502 街机厅","502'S ARCADE","Switch","街机 · 动作",true,"arcade502");
        if(n.contains("0100e5e01faae000")||n.contains("0100f2101faaa000")||n.contains("river city saga three kingdoms next")||n.contains("river city saga: three kingdoms next")||(n.contains("热血三国志")&&n.contains("乱世风云"))||(n.contains("熱血三國志")&&n.contains("亂世風雲")))
            return new Game(id,"热血三国志：乱世风云","RIVER CITY SAGA: THREE KINGDOMS NEXT","Switch","动作 · 冒险",true,"sanguo-next");
        if(n.contains("010073401b8de000")||n.contains("metal slug attack reloaded"))
            return new Game(id,"合金弹头：攻击重装版","METAL SLUG ATTACK RELOADED","Switch","策略 · 塔防",true,"metal-reloaded");
        if(n.contains("0100abf008968000")||n.contains("pokemon sword"))
            return new Game(id,"宝可梦 剑","POKEMON SWORD","Switch","角色扮演 · 冒险",true,"pokemon-sword");
        if(n.contains("01008db008c2c000")||n.contains("pokemon shield"))
            return new Game(id,"宝可梦 盾","POKEMON SHIELD","Switch","角色扮演 · 冒险",true,"pokemon-shield");
        if(n.contains("0100152000022000")||n.contains("mario kart 8")||n.contains("马里奥赛车8"))
            return new Game(id,"马里奥赛车8 豪华版","MARIO KART 8 DELUXE","Switch","竞速 · 派对",true,"mario-kart8");
        return new Game(id,title,"","Switch","本地游戏",false);
    }
}
