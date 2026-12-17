package local.yueban.independent;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import org.json.*;

/** Reads the user's stored catalog without opening a network source or modifying AtomicFile state. */
final class MediaLibrary {
    static final String FILE_NAME = "quark-library-v1.json";
    private MediaLibrary() {}

    static byte[] readLegacyCatalog(Path directory) throws Exception {
        Path base = directory.resolve(FILE_NAME);
        Path backup = directory.resolve(FILE_NAME + ".bak");
        Path pending = directory.resolve(FILE_NAME + ".new");
        Path saved;
        if (!Files.notExists(backup, LinkOption.NOFOLLOW_LINKS)) saved = backup;
        else if (!Files.notExists(base, LinkOption.NOFOLLOW_LINKS)) saved = base;
        else if (Files.notExists(pending, LinkOption.NOFOLLOW_LINKS)) return null;
        else throw new IOException("旧资料仅有未完成的写入，原文件已保留");

        if (!Files.isRegularFile(saved, LinkOption.NOFOLLOW_LINKS)) throw new IOException("旧资料文件不可读");
        byte[] bytes = Files.readAllBytes(saved);
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        // Android's JSONArray(String) also accepts trailing tokens and some malformed input.
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.beginArray();
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) throw new IOException("旧资料条目格式异常");
                reader.skipValue();
            }
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("旧资料包含多余内容");
        }
        return bytes;
    }

 // Add/update only: missing files, incomplete server listings and changed scan scope never erase favorites/history.
 static JSONArray merge(JSONArray old,JSONArray incoming)throws Exception{
  LinkedHashMap<String,JSONObject> items=new LinkedHashMap<>();for(int i=0;i<old.length();i++){JSONObject o=new JSONObject(old.getJSONObject(i).toString());items.put(o.getString("kind")+":"+o.getString("id"),o);}
  for(int i=0;i<incoming.length();i++){JSONObject n=new JSONObject(incoming.getJSONObject(i).toString());String key=n.getString("kind")+":"+n.getString("id");JSONObject prior=items.get(key);
   if(n.getString("kind").equals("series")){LinkedHashMap<String,JSONObject> eps=new LinkedHashMap<>();if(prior!=null){JSONArray a=prior.optJSONArray("episodes");if(a!=null)for(int j=0;j<a.length();j++)eps.put(a.getJSONObject(j).getString("id"),a.getJSONObject(j));}
    JSONArray a=n.optJSONArray("episodes");if(a!=null)for(int j=0;j<a.length();j++){JSONObject ep=a.getJSONObject(j);JSONObject previous=eps.get(ep.getString("id"));if(previous!=null){JSONObject combined=new JSONObject(previous.toString());for(Iterator<String> it=ep.keys();it.hasNext();){String field=it.next();if(field.equals("number")){if(ep.optBoolean("numberExplicit",false))combined.put(field,ep.get(field));}else if(previous.optString(field).isEmpty())combined.put(field,ep.get(field));}ep=combined;}eps.put(ep.getString("id"),ep);}
    List<JSONObject> ordered=new ArrayList<>(eps.values());ordered.sort((x,y)->{int c=Integer.compare(x.optInt("number"),y.optInt("number"));return c!=0?c:LibrarySync.naturalCompare(x.optString("title"),y.optString("title"));});JSONArray sorted=new JSONArray();for(JSONObject ep:ordered)sorted.put(ep);n.put("episodes",sorted);if(n.optString("overview").isEmpty())n.put("overview","共 "+sorted.length()+" 个已关联剧集");
   }
   if(prior!=null){for(Iterator<String> it=prior.keys();it.hasNext();){String field=it.next();if(!field.equals("episodes")&&!field.equals("parent")&&!prior.optString(field).isEmpty())n.put(field,prior.get(field));}}
   items.put(key,n);
  }JSONArray result=new JSONArray();for(JSONObject o:items.values())result.put(o);return result;
 }

}
