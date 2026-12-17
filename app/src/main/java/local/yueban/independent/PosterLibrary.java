package local.yueban.independent;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;
import local.yueban.independent.GameLibrary.Game;

/** Read-only labels and edition groups for the wide poster list. Never rename a document. */
final class PosterLibrary {
    private static final Pattern HAN=Pattern.compile("[\\p{IsHan}]");
    private static final Pattern OTHER=Pattern.compile("[ぁ-ヿｦ-ﾟ가-힣]");
    private static final Pattern TAG=Pattern.compile("[（(【\\[][^()（）【】\\[\\]]*[)）】\\]]");
    private static final Pattern TAIL=Pattern.compile(
        "(?i)(?:[\\s._-]*(?:v(?:er(?:sion)?)?\\.?\\s*\\d+(?:\\.\\d+)*[a-z]?|rev\\.?\\s*[a-z0-9]+|\\d+(?:\\.\\d+)?\\s*[kmgt](?:i?b|bit)|汉化版?|简体中文|繁体中文|中文版|美版|欧版|日版|原版|修订版|[\\s._-]+(?:jpn?|usa?|eur?|eng|chs|cht|cn|rom|nes|fc|sfc|md)))+$");
    private static final Pattern CHINESE=Pattern.compile("(?i)简体|繁体|汉化|中文|[（(【\\[ _-](?:简|繁|中|cn|chs|cht|zh)[)）】\\] _-]");
    private static final Pattern SUSPECT=Pattern.compile("(?i)\\[(?:b\\d*|o\\d*|h\\d*|t\\d*)\\]|坏档|损坏|坏版|bad dump");
    private static final Pattern BLANK=Pattern.compile("[\\s._·:：—-]+");
    private static final Pattern ENGLISH=Pattern.compile("(?i)(?:\\s+[/-]?\\s*|[-_/])(?:[a-z]{3,}\\b[ a-z0-9'!&.-]*)$");
    private static final class Names {
        static final Map<String,String> TITLES=new HashMap<>();
        static {
            for(Game g:GameLibrary.GAMES)TITLES.put(GameMetadata.normalize(g.english),g.title);
            for(String pair:new String[]{
                    "Sea of Stars|星之海","Echo Generation|回声世代","Endless Ocean Luminous|永恒蔚蓝 流光",
                    "Teenage Mutant Ninja Turtles The Cowabunga Collection|忍者神龟：经典合集",
                    "Ghostpia Season One|幽灵镇 第一季",
                    "Guns Gore and Cannoli|枪、血与意大利黑手党",
                    "Hollow Knight|空洞骑士","Hollow Knight Silksong|空洞骑士：丝之歌","It Takes Two|双人成行",
                    "Cat Quest|猫咪斗恶龙","Cat Quest II|猫咪斗恶龙 2","Cat Quest III|猫咪斗恶龙 3",
                    "Overcooked! Special Edition|胡闹厨房 特别版","Overcooked! 2|胡闹厨房 2",
                    "Overcooked! All You Can Eat|胡闹厨房 全都好吃","Cuphead|茶杯头","Hades|哈迪斯",
                    "The Legend of Zelda Tears of the Kingdom|塞尔达传说 王国之泪",
                    "The Legend of Zelda Breath of the Wild|塞尔达传说 旷野之息",
                    "The Legend of Zelda Echoes of Wisdom|塞尔达传说 智慧的再现",
                    "The Legend of Zelda Link's Awakening|塞尔达传说 织梦岛",
                    "Animal Crossing New Horizons|集合啦！动物森友会","Super Mario Bros Wonder|超级马力欧兄弟 惊奇",
                    "Super Mario 3D World + Bowser's Fury|超级马力欧 3D 世界 ＋ 狂怒世界",
                    "Mario Kart 8 Deluxe|马力欧卡丁车 8 豪华版","Super Mario Party|超级马力欧派对",
                    "Mario Party Superstars|马力欧派对 超级巨星","Super Smash Bros Ultimate|任天堂明星大乱斗 特别版",
                    "New Super Mario Bros U Deluxe|新超级马力欧兄弟 U 豪华版","Luigi's Mansion 3|路易吉洋馆 3",
                    "Kirby and the Forgotten Land|星之卡比 探索发现","Splatoon 3|斯普拉遁 3",
                    "Xenoblade Chronicles 2|异度神剑 2","Xenoblade Chronicles 3|异度神剑 3",
                    "Triangle Strategy|三角战略","Octopath Traveler|歧路旅人","Octopath Traveler II|歧路旅人 2",
                    "Monster Hunter Rise|怪物猎人 崛起","13 Sentinels Aegis Rim|十三机兵防卫圈",
                    "Pokémon Scarlet|宝可梦 朱","Pokémon Violet|宝可梦 紫","Pokémon Legends Arceus|宝可梦传说 阿尔宙斯",
                    "Fire Emblem Three Houses|火焰纹章 风花雪月","Metroid Dread|密特罗德 生存恐惧",
                    "Ring Fit Adventure|健身环大冒险","Minecraft|我的世界","Terraria|泰拉瑞亚",
                    "Ori and the Blind Forest Definitive Edition|奥日与黑暗森林 终极版",
                    "Ori and the Will of the Wisps|奥日与萤火意志","Celeste|蔚蓝","Unravel Two|毛线小精灵 2",
                    "Moving Out|胡闹搬家","Moving Out 2|胡闹搬家 2","Slay the Spire|杀戮尖塔",
                    "Little Nightmares II|小小梦魇 2","Dave the Diver|潜水员戴夫","Balatro|小丑牌",
                    "Human Fall Flat|人类一败涂地","Portal Companion Collection|传送门 经典合集"}){
                int split=pair.indexOf('|');
                TITLES.put(GameMetadata.normalize(pair.substring(0,split)),pair.substring(split+1));
            }
        }
    }

    static boolean chinese(String s){return HAN.matcher(s).find()&&!OTHER.matcher(s).find();}
    static String translated(GameMetadata index,String id,String name){
        String clean=GameMetadata.clean(name);
        if(chinese(clean))return clean;
        String key=id.isEmpty()&&index!=null?index.match(name):id;
        if(!key.isEmpty()){
            Game known=GameLibrary.match(key+".nsp");
            if(known!=null)return known.title;
            Game curated=GameLibrary.describe("title-"+key,"");
            if(chinese(curated.title))return curated.title;
        }
        if(index!=null&&!key.isEmpty()){
            JSONObject record=index.record(key);
            String title=record.optString("title");
            String translated=Names.TITLES.get(GameMetadata.normalize(title));
            if(translated!=null)return translated;
            String exact=Names.TITLES.get(GameMetadata.normalize(name));
            if(exact!=null&&key.equals(index.match(name)))return exact;
            if(chinese(title))return title;
            JSONArray aliases=record.optJSONArray("aliases");
            if(aliases!=null)for(int i=0;i<aliases.length();i++){
                String alias=aliases.optString(i);
                if(chinese(alias))return alias;
            }
            if(!title.isEmpty())return name;
        }
        String known=Names.TITLES.get(GameMetadata.normalize(name));
        return known==null?name:known;
    }

    static String clean(String raw){
        String value=TAG.matcher(raw).replaceAll(" ").trim();
        value=TAIL.matcher(value).replaceFirst("").trim();
        if(chinese(value)&&!value.matches(".*[ -][IVXLCDM]+$"))value=ENGLISH.matcher(value).replaceFirst("");
        value=value.replaceAll("^[\\s._-]+|[\\s._-]+$","").replaceAll("\\s+"," ");
        if(value.isEmpty())return raw;
        return value;
    }
    /** One saved game ID, several base files. A launch choice never changes the game's identity. */
    static final class SwitchFiles {
        private static final Pattern LANGUAGE=Pattern.compile(
            "(?i)中文|汉化|漢化|简体|繁体|簡體|繁體|[\\[( _.-](?:chs|cht|zh|cn|zho|zh-hans|zh-hant|简|繁|中)[\\]) _.-]");
        final Map<String,Map<Uri,String>> games=new LinkedHashMap<>();
        void add(Game game,Uri file,String name){
            if(!"Switch".equals(game.platform)||!GameLibrary.baseGame(name))return;
            games.computeIfAbsent(game.id,id->new LinkedHashMap<>()).put(file,name);
        }
        static int priority(String name){
            return (LANGUAGE.matcher(name).find()?2:0)+(name.toLowerCase(Locale.ROOT).endsWith(".xci")?1:0);
        }
        static List<Uri> ordered(Map<Uri,String> names){
            List<Uri> result=new ArrayList<>(names.keySet());
            result.sort(Comparator.<Uri>comparingInt(uri->priority(names.get(uri))).reversed().thenComparing(Uri::toString));
            return result;
        }
    }

    private static String fcName(String name){
        switch(name.toLowerCase(Locale.ROOT)){
            case "battle city":return "坦克大战";
            case "contra":return "魂斗罗";
            case "super c":case "super contra":return "超级魂斗罗";
            case "super mario bros":case "super mario bros.":return "超级马里奥兄弟";
            case "super mario bros. 3":case "super mario bros 3":return "超级马里奥兄弟3";
            case "ice climber":return "敲冰块";
            case "balloon fight":return "气球大战";
            case "excitebike":return "越野机车";
            case "adventure island":return "冒险岛";
            case "double dragon":return "双截龙";
            case "ninja gaiden":return "忍者龙剑传";
            case "bomberman":return "炸弹人";
            case "tetris":return "俄罗斯方块";
            case "pac-man":return "吃豆人";
            case "donkey kong":return "大金刚";
            case "duck hunt":return "打鸭子";
            case "circus charlie":return "马戏团";
            case "gradius":return "宇宙巡航机";
            case "the legend of zelda":return "塞尔达传说";
            default:return name;
        }
    }
    static final class Label {
        final String text,key;
        final int score;
        Label(Game game,boolean manual){
            String name=game.title;
            String base=manual?name:clean(name);
            text=!manual&&"FC".equals(game.platform)?fcName(base):base;
            key=BLANK.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
            score=(chinese(name)?1:0)+(SUSPECT.matcher(name).find()?-100:0)+(CHINESE.matcher(name).find()?10:0)
                +(name.contains("简")?2:0)+(name.contains("[!]")?1:0);
        }
    }
    private final Map<String,Label> labels=new HashMap<>();
    List<Game> group(List<Game> input,GameLibrary library){
        Map<Game,Label> resolved=new IdentityHashMap<>();
        Map<String,List<Game>> groups=new LinkedHashMap<>();
        if(labels.size()>input.size()*2+64)labels.clear();
        for(Game game:input){
            boolean manual=library.manualTitle(game);
            Label label=labels.computeIfAbsent(game.platform+"\n"+game.title+"\n"+manual,k->new Label(game,manual));
            resolved.put(game,label);
            String key=game.platform+"\n"+(label.key.isEmpty()?game.id:label.key);
            groups.computeIfAbsent(key,k->new ArrayList<>()).add(game);
        }
        List<Game> result=new ArrayList<>(groups.size());
        for(List<Game> group:groups.values()){
            if(group.size()>1){
                group.sort(Comparator.<Game>comparingInt(g->resolved.get(g).score).reversed().thenComparing(g->g.id));
                String preferred=library.preferred(group.get(0));
                for(int i=1;i<group.size();i++)if(preferred.equals(group.get(i).id)){
                    group.add(0,group.remove(i));break;
                }
            }
            Game g=group.get(0);
            String title=resolved.get(g).text;
            result.add(group.size()==1 && title.equals(g.title)?g:new Game(g,title,group));
        }
        return result;
    }

    // A missing size or a transient provider failure is not evidence of a corrupt file.
    // Only the scan worker touches this cache. Unknown modification times are never cached.
    private final Map<Uri,String> verified=new HashMap<>();
    boolean invalid(Context context,Uri uri,GameScanner.Entry entry){
        long size=entry.size;
        if(size<0)return false;
        if(size<16)return true;
        String path=RetroGames.relative(uri);
        if(path==null||!path.toLowerCase(Locale.ROOT).endsWith(".nes"))return false;
        String stamp=size+":"+entry.modified;
        if(entry.modified>0&&stamp.equals(verified.get(uri)))return false;
        try(InputStream in=context.getContentResolver().openInputStream(uri)){
            if(in==null)return false;
            byte[] header=new byte[16];
            new DataInputStream(in).readFully(header);
            if(header[0]=='U'&&header[1]=='N'&&header[2]=='I'&&header[3]=='F')return false;
            if(header[0]!='N'||header[1]!='E'||header[2]!='S'||header[3]!=26)return true;
            if((header[7]&12)==8)return false;
            long expected=16L+((header[6]&4)!=0?512:0)+(header[4]&255)*16384L+(header[5]&255)*8192L;
            if(size<expected)return true;
            if(verified.size()>=20000)verified.clear();
            if(entry.modified>0)verified.put(uri,stamp);
            return false;
        }catch(IOException|RuntimeException unavailable){return false;}
    }
}
