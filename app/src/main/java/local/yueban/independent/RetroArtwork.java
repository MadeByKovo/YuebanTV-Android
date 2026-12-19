package local.yueban.independent;

import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.LruCache;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** One visit to the wide game list. Only the current preview or the visible grid page reads game files. */
final class RetroArtwork {
    private static final String STORAGE="com.android.externalstorage.documents", PREFS="retro_artwork_v1";
    private static final String[] TYPES={"Named_Boxarts","Named_Snaps","Named_Titles"};
    private static final int MAX_IMAGE=6*1024*1024;
    private final Context context;
    private final Uri folder;
    private String current="";
    // FC, SFC and MD can alternate on every tile. Bound the combined footprint
    // to one full scan. Keep only one platform's potentially large ROM database.
    private static final int MAX_ENTRIES=30000;
    private final LruCache<String,Index> indexes=new LruCache<String,Index>(MAX_ENTRIES){
        @Override protected int sizeOf(String platform,Index value){return Math.max(1,value.size);}
    };
    private Map<Integer,String> database;
    private final LruCache<String,String> verified=new LruCache<>(512);
    private static final java.util.concurrent.atomic.AtomicLong visits=new java.util.concurrent.atomic.AtomicLong();
    private final long visit=visits.incrementAndGet();
    RetroArtwork(Context c,Uri root){context=c.getApplicationContext();folder=root;}
    static Uri initial(){
        return DocumentsContract.buildTreeDocumentUri(STORAGE,"primary:RetroArch/thumbnails");
    }
    static boolean valid(Uri tree){
        if(tree==null||!STORAGE.equals(tree.getAuthority())||!tree.equals(GameLocations.tree(tree.toString())))return false;
        String id=DocumentsContract.getTreeDocumentId(tree);
        int colon=id.indexOf(':');
        if(colon<=0||id.indexOf('\\')>=0||id.indexOf(0)>=0)return false;
        String[] parts=id.substring(colon+1).split("/",-1);
        for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals(".."))return false;
        return "thumbnails".equalsIgnoreCase(parts[parts.length-1]);
    }
    static Uri stored(Context c){
        String raw=c.getSharedPreferences(PREFS,0).getString("tree","");
        Uri tree=raw.isEmpty()?null:Uri.parse(raw);
        return valid(tree)?tree:null;
    }
    static boolean granted(Context c,Uri tree){
        if(!valid(tree))return false;
        try{
            for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())
                if(grant.isReadPermission()&&tree.equals(grant.getUri()))return true;
        }catch(RuntimeException ignored){}
        return false;
    }
    static void link(Context c,Uri tree){
        if(!valid(tree))throw new IllegalArgumentException();
        boolean held=granted(c,tree);
        SharedPreferences pref=c.getSharedPreferences(PREFS,0);
        Uri old=stored(c);
        boolean own=pref.getBoolean("own",false);
        if(!held)c.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(!granted(c,tree))throw new SecurityException();
        pref.edit().putString("tree",tree.toString()).putBoolean("own",!held||tree.equals(old)&&own).apply();
        if(old!=null&&!old.equals(tree))GameLocations.releaseUnused(c,old,own);
    }
    static boolean unlink(Context c,Uri expected){
        if(expected==null||!expected.equals(stored(c)))return false;
        SharedPreferences pref=c.getSharedPreferences(PREFS,0);
        boolean own=pref.getBoolean("own",false);
        pref.edit().remove("tree").remove("own").apply();
        GameLocations.releaseUnused(c,expected,own);
        return true;
    }
    static String system(String platform){
        switch(platform){
            case "FC": return "Nintendo - Nintendo Entertainment System";
            case "SFC": return "Nintendo - Super Nintendo Entertainment System";
            case "MD": return "Sega - Mega Drive - Genesis";
            default:return "";
        }
    }
    private static boolean platformFolder(String value,String platform){
        return value.equalsIgnoreCase(system(platform))||value.equalsIgnoreCase(platform)
            ||"FC".equals(platform)&&value.equalsIgnoreCase("NES")
            ||"SFC".equals(platform)&&value.equalsIgnoreCase("SNES")
            ||"MD".equals(platform)&&(value.equalsIgnoreCase("Genesis")||value.equalsIgnoreCase("Mega Drive"));
    }
    private static final Pattern INVALID=Pattern.compile("[&*/:\u0060<>?\\\\|\"]");
    private static final Pattern SPACE=Pattern.compile("[\\s._-]+");
    private static String exact(String name){
        return INVALID.matcher(name.trim().toLowerCase(Locale.ROOT)).replaceAll("_");
    }
    private static String base(String name){
        int end=name.indexOf(" (");
        if(end<0)end=name.indexOf(" [");
        return SPACE.matcher(exact(end<0?name:name.substring(0,end))).replaceAll("");
    }
    // Each alias belongs to a single system. Never guess by partial title or strip sequel numbers.
    private static final Map<String,List<String>> ALIASES=new HashMap<>();
    private static void aliases(String platform,String... rows){
        for(String row:rows){
            String[] items=row.split("\\|");
            for(String title:items)ALIASES.put(platform+":"+base(title),Arrays.asList(items));
        }
    }
    static {
        aliases("FC","坦克大战|Battle City","三目童子|Mitsume ga Tooru","三只小猪|Pooyan",
            "人间兵器|Ningen Heiki - Dead Fox|Code Name - Viper","魂斗罗|Contra","超级魂斗罗|Super C|Super Contra",
            "超级马里奥兄弟|超级玛丽|Super Mario Bros.","超级马里奥兄弟3|Super Mario Bros. 3",
            "敲冰块|Ice Climber","气球大战|Balloon Fight","越野机车|Excitebike","冒险岛|Adventure Island",
            "双截龙|Double Dragon","忍者龙剑传|Ninja Gaiden","炸弹人|Bomberman","俄罗斯方块|Tetris",
            "吃豆人|Pac-Man","大金刚|Donkey Kong","打鸭子|Duck Hunt","马戏团|Circus Charlie",
            "宇宙巡航机|Gradius","塞尔达传说|The Legend of Zelda|Legend of Zelda, The",
            "中国麻将|Zhong Guo Mahjong","三国志 赤壁之战|Sanguozhi - Chibi Zhi Zhan",
            "三国志 蜀汉风云|Sanguozhi - Shuhan Fengyun","三国志 傲视天地|Sanguozhi - Zhi Aoshi Tiandi");
        aliases("SFC","哆啦A梦4 - 大雄和月之王国|哆啦A梦4|Doraemon 4 - Nobita to Tsuki no Oukoku|Doraemon 4 - In the Moon Kingdom",
            "斩3|Zan III Spirits","兰古瑞萨Der|Der Langrisser","热血高校躲避球全员集合|Kunio-kun no Dodge Ball Da yo Zenin Shuugou!",
            "超级马里奥世界|Super Mario World","超级银河战士|Super Metroid","超级大金刚|Donkey Kong Country",
            "时空之轮|Chrono Trigger","魂斗罗3|Contra III - The Alien Wars","马里奥赛车|Super Mario Kart",
            "塞尔达传说 众神的三角力量|Legend of Zelda, The - A Link to the Past");
        aliases("MD","斩-夜叉圆舞曲|Zan - Yasha Enbukyoku","冒险世界4|Monster World IV","梦幻模拟战2|Langrisser II","梦幻模拟战|Langrisser",
            "刺猬索尼克|Sonic the Hedgehog","刺猬索尼克2|Sonic the Hedgehog 2",
            "怒之铁拳|Streets of Rage","怒之铁拳2|Streets of Rage 2","怒之铁拳3|Streets of Rage 3",
            "火枪英雄|Gunstar Heroes","魂斗罗 铁血兵团|Contra - Hard Corps|Contra - The Hard Corps","光明力量2|Shining Force II");
    }
    static final class Index {
        final Map<String,Uri> full=new HashMap<>(),shortNames=new HashMap<>();
        int size;
        private static void add(Map<String,Uri> map,String key,Uri file){
            if(!map.containsKey(key))map.put(key,file);
            else if(!file.equals(map.get(key)))map.put(key,null);
        }
        void put(String kind,String filename,Uri file){
            int dot=filename.lastIndexOf('.');
            if(dot<=0||filename.length()>512)return;
            String ext=filename.substring(dot+1).toLowerCase(Locale.ROOT);
            if(!ext.equals("png")&&!ext.equals("jpg")&&!ext.equals("jpeg")&&!ext.equals("webp"))return;
            String title=filename.substring(0,dot);
            if(title.startsWith(".")||base(title).isEmpty())return;
            add(full,kind+":"+exact(title),file);
            add(shortNames,kind+":"+base(title),file);
            size++;
        }
        LinkedHashSet<Uri> candidates(String platform,String crcTitle,String raw,String displayed){
            LinkedHashSet<String> names=new LinkedHashSet<>();
            if(!crcTitle.isEmpty())names.add(crcTitle);
            names.add(raw);names.add(PosterLibrary.clean(raw));names.add(displayed);
            for(String name:new ArrayList<>(names)){
                List<String> aliases=ALIASES.get(platform+":"+base(name));
                if(aliases!=null)names.addAll(aliases);
            }
            LinkedHashSet<Uri> files=new LinkedHashSet<>();
            for(String type:TYPES){
                for(String name:names){
                    if(name.isEmpty())continue;
                    files.add(full.get(type+":"+exact(name)));
                    files.add(shortNames.get(type+":"+base(name)));
                }
            }
            files.remove(null);
            return files;
        }
    }
    private static List<GameScanner.Entry> children(Context c,Uri tree,String parent)throws Exception{
        List<GameScanner.Entry> entries=GameScanner.list(c,tree,parent);
        entries.removeIf(e->e.name==null||e.name.contains("/")||e.name.equals(".")||e.name.equals("..")
                ||!(parent+"/"+e.name).equals(e.id));
        return entries;
    }
    static Index scan(Context c,Uri tree,String platform)throws Exception{
        Index found=new Index();
        if(!valid(tree)||system(platform).isEmpty())return found;
        for(GameScanner.Entry console:children(c,tree,DocumentsContract.getTreeDocumentId(tree))){
            if(!console.folder||!platformFolder(console.name,platform))continue;
            for(GameScanner.Entry type:children(c,tree,console.id)){
                if(!type.folder||!Arrays.asList(TYPES).contains(type.name))continue;
                for(GameScanner.Entry file:children(c,tree,type.id)){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    if(found.size>=MAX_ENTRIES)return found;
                    if(!file.folder&&file.size!=0&&file.size<=MAX_IMAGE)
                        found.put(type.name,file.name,DocumentsContract.buildDocumentUriUsingTree(tree,file.id));
                }
            }
        }
        return found;
    }
    private String identify(String platform,Uri file){
        String identity=platform+"/"+file;
        String prior=verified.get(identity);
        if(prior!=null)return prior;
        String result="";
        if(database==null){
            database=Collections.emptyMap();
            try{
                ActivityInfo player=RetroGames.player(context);
                if(player!=null&&player.applicationInfo.sourceDir!=null)
                    database=RetroDatabase.fromPackage(player.applicationInfo.sourceDir,system(platform));
            }catch(IOException|RuntimeException unavailable){ /* Local filenames remain useful. */ }
        }
        if(!database.isEmpty()){
            try(InputStream stream=context.getContentResolver().openInputStream(file)){
                result=RetroDatabase.lookup(stream,platform,database);
            }catch(IOException|RuntimeException unavailable){return "";}
        }
        verified.put(identity,result);
        return result;
    }
    private Bitmap decode(Uri uri,boolean small)throws IOException{
        try(InputStream stream=context.getContentResolver().openInputStream(uri)){
            if(stream==null)return null;
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            byte[] chunk=new byte[16384];
            for(int n;(n=stream.read(chunk))!=-1;){
                if(n==0||bytes.size()+n>MAX_IMAGE)return null;
                bytes.write(chunk,0,n);
            }
            byte[] image=bytes.toByteArray();
            android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeByteArray(image,0,image.length,opts);
            if(opts.outWidth<=0||opts.outHeight<=0||(long)opts.outWidth*opts.outHeight>32000000L)return null;
            opts.inJustDecodeBounds=false;opts.inSampleSize=1;
            while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>(small?384:1280))opts.inSampleSize*=2;
            return android.graphics.BitmapFactory.decodeByteArray(image,0,image.length,opts);
        }
    }
    // All file access stays on image workers, serialized per visit.
    synchronized Bitmap preview(String platform,Uri file,String title,GameImageLoader.RetroRequest cache)throws Exception{
        return lookup(platform,file,title,false,cache);
    }
    synchronized Bitmap preview(String platform,Uri file,String title)throws Exception{
        return lookup(platform,file,title,false,GameImageLoader.directRetro(context));
    }
    synchronized Bitmap thumbnail(String platform,Uri file,String title)throws Exception{
        return lookup(platform,file,title,true,GameImageLoader.directRetro(context));
    }
    synchronized Bitmap thumbnail(String platform,Uri file,String title,GameImageLoader.RetroRequest cache)throws Exception{
        return lookup(platform,file,title,true,cache);
    }
    private Bitmap lookup(String platform,Uri file,String title,boolean small,GameImageLoader.RetroRequest cache)throws Exception{
        String path=RetroGames.relative(file);
        if(path==null||system(platform).isEmpty()||!folder.equals(stored(context))||!granted(context,folder))return null;
        Index index=indexes.get(platform);
        if(index==null){
            index=scan(context,folder,platform);
            indexes.put(platform,index);
        }
        if(index.size==0)return null;
        if(!current.equals(platform)){
            database=null;current=platform;
        }
        String raw=path.substring(path.lastIndexOf('/')+1);
        int dot=raw.lastIndexOf('.');
        if(dot<=0)return null;
        String key=identify(platform,file);
        for(Uri image:index.candidates(platform,key,raw.substring(0,dot),title)){
            if(!folder.equals(stored(context)))return null;
            try{
                Bitmap result=cache==null ? decode(image,small)
                    : cache.read(visit+(small?"/thumb/":"/hero/")+image,()->decode(image,small));
                if(result!=null)return folder.equals(stored(context))?result:null;
            }catch(IOException|RuntimeException broken){ /* Try the next local image. */ }
        }
        return null;
    }
}
