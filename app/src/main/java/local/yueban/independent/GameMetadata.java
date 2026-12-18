package local.yueban.independent;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Local file identity, user-initiated name lookup and imported images only. */
final class GameMetadata {
 private static final Map<String,GameMetadata> INSTANCES = new java.util.concurrent.ConcurrentHashMap<>();
 private static final Object WRITE_LOCK = new Object();
 private final JSONObject index;
 private final Map<String,String> names = new HashMap<>();
 private final Set<String> ambiguous = new HashSet<>();

 static GameMetadata get(Context context) throws Exception {
  String path = context.getFilesDir().getAbsolutePath();
  synchronized (INSTANCES) {
   GameMetadata ready = INSTANCES.get(path);
   if (ready != null) return ready;
   JSONObject records;
   try (InputStream input = context.getAssets().open("game-title-index.json")) {
    records = new JSONObject(okio.Okio.buffer(okio.Okio.source(input)).readUtf8());
   }
   File previousIndex = new File(context.getFilesDir(), "game-metadata-v1/index.json");
   if (previousIndex.isFile()) {
    try {
     byte[] bytes = new android.util.AtomicFile(previousIndex).readFully();
     mergeSavedNames(records, new JSONObject(new String(bytes, StandardCharsets.UTF_8)));
    } catch (IOException | JSONException ignored) {
     // The bundled name table remains usable if the previous optional index is unreadable.
    }
   }
   ready = new GameMetadata(records);
   INSTANCES.put(path, ready);
   return ready;
  }
 }

 static void mergeSavedNames(JSONObject target, JSONObject old) throws JSONException {
  for (Iterator<String> keys = old.keys(); keys.hasNext();) {
   String id = keys.next();
   JSONObject record = old.optJSONObject(id);
   if (record == null || !id.matches("010[0-9A-F]{13}") || record.optString("title").isEmpty()) continue;
   JSONObject names = new JSONObject().put("title", record.getString("title"));
   JSONArray aliases = record.optJSONArray("aliases");
   if (aliases != null) names.put("aliases", aliases);
   if (!target.has(id)) target.put(id, names);
  }
 }

 GameMetadata(JSONObject data){index=data;for(Iterator<String> it=index.keys();it.hasNext();){String id=it.next();JSONObject r=index.optJSONObject(id);if(r==null)continue;JSONArray aliases=r.optJSONArray("aliases");if(aliases==null)aliases=new JSONArray().put(r.optString("title"));for(int i=0;i<aliases.length();i++){String name=normalize(aliases.optString(i));String previous=names.putIfAbsent(name,id);if(previous!=null&&!previous.equals(id))ambiguous.add(name);}}addAliases("01007EF00011E000","塞尔达传说 旷野之息","塞尔达传说 荒野之息");addAliases("0100F2C0115B6000","塞尔达传说 王国之泪");addAliases("0100633007D48000","空洞骑士");addAliases("010013C00E930000","空洞骑士 丝之歌");addAliases("0100ABF008968000","宝可梦 剑");addAliases("01008DB008C2C000","宝可梦 盾");addAliases("01008D7016438000","十三机兵防卫圈","13机兵防卫圈");}
 private void addAliases(String id,String... aliases){if(!index.has(id))return;for(String alias:aliases){String key=normalize(alias),previous=names.putIfAbsent(key,id);if(previous!=null&&!previous.equals(id))ambiguous.add(key);}}

 JSONArray candidates(String query){String wanted=normalize(query);JSONArray results=new JSONArray();if(wanted.isEmpty())return results;String exact=match(query);if(!exact.isEmpty())try{results.put(new JSONObject(record(exact).toString()).put("titleId",exact));}catch(Exception ignored){}
  List<String> ids=new ArrayList<>();for(Iterator<String> it=index.keys();it.hasNext();)ids.add(it.next());Collections.sort(ids);for(String id:ids){if(id.equals(exact))continue;JSONObject r=record(id);JSONArray aliases=r.optJSONArray("aliases");boolean found=id.toLowerCase(Locale.ROOT).contains(wanted)||normalize(r.optString("title")).contains(wanted);if(aliases!=null)for(int i=0;i<aliases.length()&&!found;i++)found=normalize(aliases.optString(i)).contains(wanted);if(found)try{results.put(new JSONObject(r.toString()).put("titleId",id));}catch(Exception ignored){}if(results.length()>=40)break;}return results;
 }
 static void write(File file,byte[] data)throws Exception{synchronized(WRITE_LOCK){android.util.AtomicFile atomic=new android.util.AtomicFile(file);FileOutputStream out=null;try{out=atomic.startWrite();out.write(data);atomic.finishWrite(out);}catch(Exception e){if(out!=null)atomic.failWrite(out);throw e;}}}
 static String importImage(Context c,InputStream input)throws Exception{byte[] bytes;try(ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=input.read(b))!=-1){if(out.size()+n>8*1024*1024)throw new IOException("图片请小于8MB");out.write(b,0,n);}bytes=out.toByteArray();}return importBytes(c,bytes);}
 static String importBytes(Context c,byte[] bytes)throws Exception{
  if(bytes.length>8*1024*1024)throw new IOException("图片请小于8MB");
  validateImage(bytes);
  byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);StringBuilder hash=new StringBuilder();for(byte v:digest)hash.append(String.format(Locale.ROOT,"%02x",v&255));String key="local-"+hash;File dir=new File(c.getFilesDir(),"game-metadata-v1");dir.mkdirs();synchronized(WRITE_LOCK){File file=new File(dir,key+".jpg");if(!file.isFile())write(file,bytes);}return key;}
 static void validateImage(byte[] bytes)throws IOException{if(bytes.length<12||!((bytes[0]&255)==255&&(bytes[1]&255)==216||bytes[0]==(byte)137&&bytes[1]==80&&bytes[2]==78&&bytes[3]==71||new String(bytes,0,6,StandardCharsets.US_ASCII).startsWith("GIF8")||new String(bytes,0,4,StandardCharsets.US_ASCII).equals("RIFF")&&new String(bytes,8,4,StandardCharsets.US_ASCII).equals("WEBP")))throw new IOException("不支持的图片格式");android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>32000000)throw new IOException("图片无效或过大");}
 static InputStream localImage(Context c,String key)throws Exception{if(!key.matches("local-[a-f0-9]{64}-(cover|hero)"))throw new IOException("无效图片");return new FileInputStream(new File(c.getFilesDir(),"game-metadata-v1/"+key.replaceFirst("-(cover|hero)$","")+".jpg"));}
 static String titleId(String raw){java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)(?<![a-f0-9])(010[a-f0-9]{13})(?![a-f0-9])").matcher(raw);return m.find()?m.group(1).toUpperCase(Locale.ROOT):"";}
 static String clean(String raw){
  String value=java.text.Normalizer.normalize(raw.replaceAll("[™®©]",""),java.text.Normalizer.Form.NFKC).replaceFirst("(?i)\\.(nsp|xci)$","");
  // Brackets often contain the entire title. Strip only recognized distribution tags.
  java.util.regex.Matcher tags=java.util.regex.Pattern.compile("\\[([^\\]]*)\\]").matcher(value);StringBuffer cleaned=new StringBuffer();
  while(tags.find()){String text=tags.group(1).trim();String replacement=packagingTag(text)?" ":" "+text+" ";tags.appendReplacement(cleaned,java.util.regex.Matcher.quoteReplacement(replacement));}tags.appendTail(cleaned);value=cleaned.toString();
  value=value.replaceAll("(?i)\\((?:[0-9]+G(?:\\+[0-9]+U)?|NSP|XCI|USA|EUR|Europe|Japan|JPN|Asia|World|中文|中文版|简体中文|繁体中文|汉化版|美版|欧版|日版|港版)\\)"," ")
    .replaceFirst("(?i)[ ._-]+v[0-9][0-9.]*.*$","").replaceFirst("\\s+游戏本体\\s*$","").trim();
  return value;
 }
 private static boolean packagingTag(String text){return text.matches("(?i)(?:APP|NSP|XCI|NSZ|XCZ|BASE|USA?|EUR?|Europe|Japan|JPN?|Asia|World|中文|中文版|简体中文|繁体中文|汉化版|美版|欧版|日版|港版|游戏本体|v?[0-9]+(?:\\.[0-9]+)+|[0-9]+G(?:\\+[0-9]+[UD])*|010[0-9a-f]{13})");}
 static String normalize(String raw){return clean(raw).toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}\\p{P}™®©]","");}
 String match(String raw){String id=titleId(raw);if(!id.isEmpty())return index.has(id)?id:"";String name=normalize(raw);return ambiguous.contains(name)?"":names.getOrDefault(name,"");}
 JSONObject record(String id){JSONObject value=index.optJSONObject(id);return value==null?new JSONObject():value;}

 // Legacy index validation only. No network fetcher is registered.
 static boolean allowed(URL u){String h=u.getHost().toLowerCase(Locale.ROOT);return u.getProtocol().equals("https")&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&(h.endsWith(".nintendo.net")||h.endsWith(".nintendo.com"));}
}
