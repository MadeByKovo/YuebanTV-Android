package local.yueban.independent;

import android.graphics.Bitmap;
import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/** An explicit, bounded interchange format. No preferences dump or file paths. */
final class DesktopLayoutFile {
    static final int LIMIT=2*1024*1024;
    private static final String FORMAT="yueban.desktop/1";
    private static final Pattern CONTROL=Pattern.compile("[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069]");
    static boolean hasControl(String text){return CONTROL.matcher(text).find();}
    // Only for local labels. Never repair an untrusted document during validation.
    static String localLabel(String value){return CONTROL.matcher(value).replaceAll("").trim();}
    final List<String> pages=new ArrayList<>(), slots=new ArrayList<>();
    final Map<String,String> names=new TreeMap<>(), aliases=new TreeMap<>(), icons=new TreeMap<>();
    String start;
    int count;

    String encode() throws JSONException {
        return new JSONObject().put("format",FORMAT).put("pages",new JSONArray(pages))
                .put("start",start).put("names",new JSONObject(names))
                .put("count",count).put("slots",new JSONArray(slots))
                .put("aliases",new JSONObject(aliases)).put("icons",new JSONObject(icons)).toString();
    }

    private static void check(boolean ok) throws IOException {
        if(!ok)throw new IOException("无效的桌面文件");
    }
    private static String text(JsonReader in,int max) throws IOException {
        check(in.peek()==JsonToken.STRING);
        String s=in.nextString();
        check(!s.trim().isEmpty() && s.length()<=max && !hasControl(s));
        return s;
    }
    private static void component(String id)throws IOException {
        check(id.length()<=512 && id.matches("[\\p{L}\\p{N}_.$]+/[\\p{L}\\p{N}_.$]+"));
    }
    private static void list(JsonReader in,List<String> dest,int max)throws IOException {
        in.beginArray();
        while(in.hasNext()){
            String id=text(in,512);
            check(dest.size()<max && !dest.contains(id));
            dest.add(id);
        }
        in.endArray();
    }
    private static void entries(JsonReader in,Map<String,String> dest,int max,int width)throws IOException{
        in.beginObject();
        while(in.hasNext()){
            String key=in.nextName();
            check(dest.size()<max && !dest.containsKey(key));
            dest.put(key,text(in,width));
        }
        in.endObject();
    }

    static DesktopLayoutFile read(InputStream stream,List<String> allowed)throws IOException {
        if(stream==null)throw new IOException();
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        byte[] block=new byte[8192];
        for(int n;(n=stream.read(block))!=-1;){
            check(n>0 && data.size()+n<=LIMIT);
            data.write(block,0,n);
        }
        String raw=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data.toByteArray())).toString();
        return parse(raw,allowed);
    }

    static DesktopLayoutFile parse(String raw,List<String> allowed)throws IOException {
        check(raw!=null && raw.length()<=LIMIT && raw.getBytes(StandardCharsets.UTF_8).length<=LIMIT);
        DesktopLayoutFile f=new DesktopLayoutFile();
        Set<String> seen=new HashSet<>();
        try(JsonReader in=new JsonReader(new StringReader(raw))){
            in.beginObject();
            while(in.hasNext()){
                String key=in.nextName();
                check(seen.add(key));
                switch(key){
                    case "format":check(FORMAT.equals(text(in,40)));break;
                    case "pages":list(in,f.pages,allowed.size());break;
                    case "start":f.start=text(in,40);break;
                    case "names":entries(in,f.names,allowed.size(),256);break;
                    case "count":check(in.peek()==JsonToken.NUMBER);f.count=in.nextInt();break;
                    case "slots":list(in,f.slots,8);break;
                    case "aliases":entries(in,f.aliases,1024,24);break;
                    case "icons":entries(in,f.icons,24,40000);break;
                    default:throw new IOException();
                }
            }
            in.endObject();
            check(in.peek()==JsonToken.END_DOCUMENT && seen.size()==8);
        }catch(IllegalStateException|IllegalArgumentException e){throw new IOException(e);}
        check(allowed.containsAll(f.pages) && f.pages.contains(f.start) && allowed.containsAll(f.names.keySet()));
        check(f.count>=4 && f.count<=8 && f.slots.size()<=f.count);
        for(String id:f.slots)component(id);
        for(String id:f.aliases.keySet())component(id);
        for(Map.Entry<String,String> entry:f.icons.entrySet()){
            component(entry.getKey());
            Bitmap decoded=TvDesktop.decode(entry.getValue());
            check(decoded!=null);
            decoded.recycle();
        }
        return f;
    }
}
