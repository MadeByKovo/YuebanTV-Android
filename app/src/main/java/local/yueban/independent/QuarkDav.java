package local.yueban.independent;

import android.content.*;
import android.net.Uri;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

/** Read-only local adapter. Account tokens remain inside the quarkDav service. */
final class QuarkDav {
 static final boolean SHOW_IN_MEDIA = false;
 static final String ORIGIN="http://127.0.0.1:18080";
 final Context context;
 QuarkDav(Context context){this.context=context.getApplicationContext();}
 String root(){String value=context.getSharedPreferences("quarkdav",0).getString("mount","");return value.matches("/dav/[A-Za-z0-9_-]+/?")?value.replaceAll("/$","")+"/":"";}
 boolean configured(){return !root().isEmpty();}
 String url(String path)throws IOException{String root=root();if(root.isEmpty()||!path.startsWith(root)||path.contains("\r")||path.contains("\n"))throw new IOException("本机媒体源尚未配置");Uri u=Uri.parse(ORIGIN+path);if(!"127.0.0.1".equals(u.getHost())||u.getPort()!=18080)throw new IOException("媒体地址无效");return u.toString();}
 static final class Entry {
  final String id,name,path;final boolean directory;final long size;
  Entry(JSONObject item)throws JSONException{id=item.getString("id");name=item.getString("name");path=item.getString("href");directory=item.getBoolean("directory");size=item.optLong("size");}
 }
 List<Entry> list(String path)throws Exception{
  HttpURLConnection connection=(HttpURLConnection)new URL(url(path)+"?list=1").openConnection();
  connection.setConnectTimeout(5000);connection.setReadTimeout(15000);connection.setInstanceFollowRedirects(false);
  try{
   if(connection.getResponseCode()!=200){String message="";try(InputStream err=connection.getErrorStream()){if(err!=null){byte[] b=new byte[4096];int n=err.read(b);if(n>0)message=new String(b,0,n,java.nio.charset.StandardCharsets.UTF_8);}}throw MediaFailure.response(connection.getResponseCode(),message);}
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=connection.getInputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>8*1024*1024)throw new IOException("目录过大，请分级浏览");bytes.write(buffer,0,n);}}
   JSONArray files=new JSONObject(bytes.toString("UTF-8")).getJSONArray("files");List<Entry> entries=new ArrayList<>();SharedPreferences.Editor cache=context.getSharedPreferences("dav_paths",0).edit();
   for(int i=0;i<files.length();i++){Entry e=new Entry(files.getJSONObject(i));url(e.path);entries.add(e);if(!e.directory)cache.putString(e.id,e.path);}
   cache.apply();return entries;
  }finally{connection.disconnect();}
 }
 String find(String id)throws Exception{
  String cached=context.getSharedPreferences("dav_paths",0).getString(id,"");if(!cached.isEmpty()){url(cached);return cached;}
  ArrayDeque<String> queue=new ArrayDeque<>();queue.add(root());int folders=0;
  while(!queue.isEmpty()&&folders++<120){if(Thread.currentThread().isInterrupted())throw new IOException("已取消");List<Entry> entries=list(queue.removeFirst());for(Entry e:entries){if(!e.directory&&e.id.equals(id))return e.path;if(e.directory){if(e.name.contains("电影源"))queue.addFirst(e.path);else queue.addLast(e.path);}}}
  throw new IOException("暂未找到这部影片，可从夸克实时目录选择或使用官方播放");
 }
 static final class Quality {final String key,label;Quality(JSONObject j){key=j.optString("key");label=j.optInt("width")+" × "+j.optInt("height")+" · 夸克转码";}}
 String qualityUrl(String id,String key)throws IOException {if(!id.matches("[a-f0-9]{32}")||!key.matches("list|low|high|super|4k"))throw new IOException("清晰度无效");return url(root())+"?quality="+key+"&fid="+id;}
 List<Quality> qualities(String id)throws Exception {
  HttpURLConnection c=(HttpURLConnection)new URL(qualityUrl(id,"list")).openConnection();c.setConnectTimeout(5000);c.setReadTimeout(15000);
  try{if(c.getResponseCode()!=200)throw new IOException("暂时无法读取其他清晰度");ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>65536)throw new IOException("清晰度数据异常");bytes.write(b,0,n);}}JSONArray list=new JSONObject(bytes.toString("UTF-8")).getJSONArray("qualities");List<Quality> out=new ArrayList<>();for(int i=0;i<list.length();i++){JSONObject j=list.getJSONObject(i);String key=j.optString("key");if(key.matches("low|high|super|4k")&&j.optInt("width")>0&&j.optInt("height")>0)out.add(new Quality(j));}return out;}finally{c.disconnect();}
 }
 static boolean video(String name){return name.toLowerCase(Locale.ROOT).matches(".*\\.(mkv|mp4|mov|avi|ts|m2ts|webm|m4v)$");}
}
