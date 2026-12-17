package local.yueban.independent;

import org.json.*;
import java.io.*;
import java.util.*;
import java.util.function.*;
import java.util.regex.*;

/** Read-only discovery; the caller commits only a complete scan. IDs preserve playback history. */
final class LibrarySync {
 interface Source { List<QuarkDav.Entry> list(String path) throws Exception; }
 static final int MAX_FOLDERS=600, MAX_FILES=20000;
 private final Source source;
 private final BooleanSupplier cancelled;
 private final Consumer<String> progress;
 private final Map<String,JSONObject> knownSeries=new HashMap<>(),knownFiles=new HashMap<>();
 private final LinkedHashMap<String,JSONObject> found=new LinkedHashMap<>();
 private final Set<String> visited=new HashSet<>(),files=new HashSet<>();
 private int folders;
 LibrarySync(Source source, JSONArray old, BooleanSupplier cancelled, Consumer<String> progress)throws Exception {
  this.source=source;this.cancelled=cancelled;this.progress=progress;
  for(int i=0;i<old.length();i++){JSONObject item=old.getJSONObject(i);
   if(item.getString("kind").equals("series")){knownSeries.put(item.getString("id"),item);JSONArray eps=item.optJSONArray("episodes");if(eps!=null)for(int j=0;j<eps.length();j++)knownFiles.put(eps.getJSONObject(j).getString("id"),item);}
   else knownFiles.put(item.getString("id"),item);
  }
 }
 JSONArray scan(String path,String id,String title)throws Exception {
  walk(path,id,title,null,0);check();JSONArray out=new JSONArray();for(JSONObject item:found.values())out.put(item);return out;
 }
 private void check()throws IOException{if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("同步已取消，原片单已保留");}
 private void walk(String path,String id,String title,JSONObject inherited,int depth)throws Exception {
  check();if(!visited.add(path))return;
  if(++folders>MAX_FOLDERS||depth>16)throw new IOException("文件夹太多或层级太深，请选择较小的影视文件夹");
  progress.accept("正在扫描："+title+"\n已读取 "+folders+" 个文件夹 · "+files.size()+" 个视频");
  List<QuarkDav.Entry> entries=listWithRetry(path,title);check();
  List<QuarkDav.Entry> videos=new ArrayList<>();for(QuarkDav.Entry e:entries)if(!e.directory&&QuarkDav.video(e.name))videos.add(e);
  JSONObject group=knownSeries.getOrDefault(id,inherited);
  if(group!=null&&group.optBoolean("_candidate")&&videos.stream().noneMatch(e->episodeNumber(e.name)>0))group=null;
  {for(QuarkDav.Entry e:videos){JSONObject old=knownFiles.get(e.id);if(old!=null&&old.optString("kind").equals("series")){group=old;break;}}}
  // A numbered file identifies a show, even when only episode 1 has been saved so far.
  if(group==null&&!id.equals("0")&&!container(title)&&videos.stream().anyMatch(e->episodeNumber(e.name)>0))group=new JSONObject().put("kind","series").put("id",id).put("title",cleanTitle(title));
  videos.sort((a,b)->naturalCompare(a.name,b.name));
  for(QuarkDav.Entry e:videos){check();if(!files.add(e.id))continue;if(files.size()>MAX_FILES)throw new IOException("视频数量过多，请选择较小的影视文件夹");
   JSONObject old=knownFiles.get(e.id);
   JSONObject owner=old!=null&&old.optString("kind").equals("series")?old:group;
   if(old!=null&&old.optString("kind").equals("movie"))owner=null;
   if(owner!=null){String key="series:"+owner.getString("id");JSONObject show=found.get(key);
    if(show==null){show=new JSONObject(owner.toString());show.remove("_candidate");show.put("episodes",new JSONArray());found.put(key,show);}
    int number=episodeNumber(e.name);boolean explicit=number>0;if(number==0)number=show.getJSONArray("episodes").length()+1;
    JSONObject ep=new JSONObject().put("kind","episode").put("id",e.id).put("parent",id).put("title",e.name).put("number",number).put("numberExplicit",explicit).put("series",show.getString("title"));
    show.getJSONArray("episodes").put(ep);
   }else {JSONObject movie=old==null?new JSONObject().put("kind","movie").put("id",e.id).put("title",cleanTitle(e.name)):new JSONObject(old.toString());movie.put("parent",id);found.put("movie:"+e.id,movie);}
  }
  for(QuarkDav.Entry e:entries)if(e.directory){
   JSONObject childGroup=group;String childTitle=e.name;
   if(group==null&&!id.equals("0")&&!container(title)){
    if(e.name.matches("(?i)(1080[pP]?|2160[pP]?|720[pP]?|4[Kk]|高清|超清|全集|正片|视频|MP4|MKV).*"))childGroup=new JSONObject().put("kind","series").put("id",id).put("title",cleanTitle(title)).put("_candidate",true);
    else if(e.name.matches("(?i)(S[0-9]{1,2}|Season[ ._-]*[0-9]{1,2}|第[一二三四五六七八九十0-9]+季)"))childTitle=cleanTitle(title)+" "+e.name;
   }
   walk(e.path,e.id,childTitle,childGroup,depth+1);
  }
 }
 private List<QuarkDav.Entry> listWithRetry(String path,String title)throws Exception {
  for(int attempt=0;;attempt++){check();try{return source.list(path);}catch(IOException e){check();if(attempt>=2)throw e;progress.accept("目录暂时未响应，正在重试："+title+"（"+(attempt+1)+"/2）");Thread.sleep(1000L*(attempt+1));}}
 }
 static boolean container(String name){return name.matches("(?i)(电视剧|剧集|连续剧|电影|电影源|影视|影视库|视频|我的资源|TV|TV Shows|Movies|Series)");}
 static String cleanTitle(String name){
  String value=name.replaceFirst("^\\s*[0-9]{1,3}、\\s*", "").replaceFirst("(?i)\\.(mkv|mp4|mov|avi|ts|m2ts|webm|m4v)$","");
  value=value.replaceAll("(?i)[\\[【(（][^\\]】)）]*(?:1080|2160|720|4K|国语|中字|全集|全[0-9]+集)[^\\]】)）]*[\\]】)）]","");
  value=value.replaceFirst("(?i)[ ._-]+(?:2160p|1080p|720p|4k|bluray|blu-ray|webrip|web-dl|hdtv|x264|x265|h264|h265|hevc)(?:[ ._-].*)?$","");
  return value.replaceAll("[._]+"," ").replaceAll("\\s+"," ").trim();
 }
 static int episodeNumber(String name){String stem=name.replaceFirst("\\.[^.]+$","");for(String pattern:new String[]{"(?i)S[0-9]{1,2}E([0-9]{1,3})(?![0-9])","第\\s*([0-9]{1,3})\\s*[集话話]","(?i)(?:^|[^a-z])(?:EP?|Episode)[ ._-]*([0-9]{1,3})(?![0-9])","^([0-9]{1,3})(?:$|[ ._-])","(?:^|[ ._-])([0-9]{1,3})$","[\\p{IsHan}]([0-9]{1,3})$"}){Matcher m=Pattern.compile(pattern).matcher(stem);if(m.find()){int n=Integer.parseInt(m.group(1));if(n>0)return n;}}return 0;}
 static int naturalCompare(String a,String b){Matcher x=Pattern.compile("[0-9]+|[^0-9]+").matcher(a),y=Pattern.compile("[0-9]+|[^0-9]+").matcher(b);while(x.find()&&y.find()){String p=x.group(),q=y.group();int c;if(Character.isDigit(p.charAt(0))&&Character.isDigit(q.charAt(0)))c=new java.math.BigInteger(p).compareTo(new java.math.BigInteger(q));else c=p.compareToIgnoreCase(q);if(c!=0)return c;}return a.compareToIgnoreCase(b);}
}
