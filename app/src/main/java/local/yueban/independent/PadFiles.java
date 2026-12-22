package local.yueban.independent;

import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static local.yueban.independent.WirelessAdbClient.DisplayCommand;

/** Explicit user action only. Two fixed files, never an emulator process or a save folder. */
final class PadFiles {
    static final String EDEN="/sdcard/Android/data/dev.eden.eden_emulator/files/config/config.ini";
    static final String RETRO="/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg";
    private static final String BUSY="pidof dev.eden.eden_emulator com.retroarch.aarch64";
    private static final int BLOCK=32768;
    static final class Problem extends Exception { Problem(String message){super(message);} }
    private static String digest(String value) throws Exception {
        byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex=new StringBuilder();
        for(byte b:bytes)hex.append(String.format(Locale.ROOT,"%02x",b&255));
        return hex.toString();
    }
    private static String quote(String data){return "'"+data.replace("'","'\\''")+"'";}
    private static String read(DisplayCommand shell,String file) throws Exception {
        String info=shell.run("if [ -f "+file+" ] && [ ! -L "+file+" ]; then wc -c < "+file+"; else echo 0; fi").trim();
        int size=Integer.parseInt(info);
        if(size<=0 || size>524288)throw new Problem("未找到标准配置，请先分别打开并退出两款模拟器");
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        for(int i=0;i*BLOCK<size;i++){
            String b64=shell.run("dd if="+file+" bs="+BLOCK+" skip="+i+" count=1 2>/dev/null | base64");
            byte[] part=Base64.getDecoder().decode(b64.replace("\n","").replace("\r",""));
            if(part.length!=Math.min(BLOCK,size-i*BLOCK))throw new Problem("配置读取不完整，未写入");
            data.write(part);
        }
        String value=data.toString("UTF-8");
        if(!Arrays.equals(value.getBytes(StandardCharsets.UTF_8),data.toByteArray()))throw new Problem("不支持此配置编码");
        return value;
    }
    static final class Patch {
        final Map<String,String> old=new LinkedHashMap<>();
        final String before,after;
        final List<String> edits=new ArrayList<>();
        Patch(String text,Map<String,String> target,boolean eden) throws Exception {
            before=digest(text);
            String[] lines=text.split("\n",-1);
            boolean controls=false;
            for(int i=0;i<lines.length;i++){
                String line=lines[i],trim=line.trim();
                if(eden && trim.startsWith("["))controls=trim.equals("[Controls]");
                int eq=line.indexOf('=');
                if(eq<0)continue;
                String key=line.substring(0,eq).trim();
                if(!target.containsKey(key))continue;
                if((eden && !controls) || old.containsKey(key))throw new Problem("手柄配置有冲突，未写入");
                String value=target.get(key);
                if(value==null || value.indexOf('\r')>=0 || value.indexOf('\n')>=0 || value.indexOf('\0')>=0)
                    throw new Problem("按键数据无效");
                int from=eq+1;
                while(from<line.length() && line.charAt(from)==' ')from++;
                String end=line.endsWith("\r")?"\r":"";
                String original=line.substring(from,line.length()-end.length());
                old.put(key,original);
                if(original.equals(value))continue;
                lines[i]=line.substring(0,from)+value+end;
                String replacement=lines[i].replace("\\","\\\\").replace("&","\\&").replace("|","\\|");
                // Match the exact property, never a numeric line address.
                String prefix=line.substring(0,eq).replace("\\","\\\\");
                edits.add("s|^"+prefix+"=.*$|"+replacement+"|");
            }
            if(old.size()!=target.size() || old.isEmpty())throw new Problem("当前版本缺少玩家 1 的配置项，未写入");
            after=digest(String.join("\n",lines));
        }
        // Keep each ADB OPEN comfortably below the legacy command limit.
        String stage(DisplayCommand shell,String file,String suffix) throws Exception {
            String src=file;
            for(int i=0;i<edits.size();){
                StringBuilder script=new StringBuilder();
                do{script.append(edits.get(i++)).append('\n');}
                while(i<edits.size() && script.length()+edits.get(i).length()<900);
                String out=file+suffix+(src.endsWith(".a")?".b":".a");
                String cmd="sed "+quote(script.toString())+" "+src+" > "+out+" && echo ok";
                if(cmd.getBytes(StandardCharsets.UTF_8).length>3900 || !"ok".equals(shell.run(cmd).trim()))
                    throw new Problem("无法准备新配置，未应用");
                src=out;
            }
            return src;
        }
    }
    private static String matches(String file,String sha){
        return "[ \"$(sha256sum "+file+" | cut -c1-64)\" = "+sha+" ]";
    }
    private static String commit(String suffix,Patch e,Patch r,String nextE,String nextR){
        String backup=EDEN+suffix+".old";
        String checks=matches(EDEN,e.before)+" && "+matches(RETRO,r.before)+" && "+
                matches(nextE,e.after)+" && "+matches(nextR,r.after);
        String undo=nextE.equals(EDEN)?"true":matches(EDEN,e.after)+" && mv -f "+backup+" "+EDEN;
        return "if "+checks+" && cp "+EDEN+" "+backup+" && "+matches(backup,e.before)
                +" && ! "+BUSY+" >/dev/null; then "
                +(nextE.equals(EDEN)?"true":"mv -f "+nextE+" "+EDEN)
                +" && { if "+(nextR.equals(RETRO)?"true":"mv -f "+nextR+" "+RETRO)
                +"; then echo done; else "+undo+" && echo undone; fi; }; else echo changed; fi";
    }
    private static Map<String,String> saved(SharedPreferences prefs,Set<String> allowed){
        Map<String,String> result=new LinkedHashMap<>();
        for(String key:allowed)if(prefs.contains(key))result.put(key,prefs.getString(key,null));
        return result;
    }
    static String sync(DisplayCommand shell,SharedPreferences backup,UnifiedPad pad,boolean restore) throws Exception {
        String busy=shell.run("if pidof dev.eden.eden_emulator >/dev/null; then echo Eden; elif pidof com.retroarch.aarch64 >/dev/null; then echo RetroArch; else echo idle; fi").trim();
        if(!"idle".equals(busy))throw new Problem(busy+" 仍在运行，请先存档并完全退出，再点一次");
        Map<String,String> a=restore?saved(backup,pad.eden.keySet()):pad.eden;
        Map<String,String> b=restore?saved(backup,pad.retro.keySet()):pad.retro;
        if(a.isEmpty() || b.isEmpty())throw new Problem("暂无可恢复的按键备份");
        Patch e=new Patch(read(shell,EDEN),a,true);
        Patch r=new Patch(read(shell,RETRO),b,false);
        String suffix=".yb-"+UUID.randomUUID();
        if(!e.edits.isEmpty() || !r.edits.isEmpty()){
            try{
                String nextE=e.stage(shell,EDEN,suffix);
                String nextR=r.stage(shell,RETRO,suffix);
                if(!restore){
                    SharedPreferences.Editor writer=backup.edit();
                    for(Map<String,String> old:Arrays.asList(e.old,r.old))
                        for(String key:old.keySet())if(!backup.contains(key))writer.putString(key,old.get(key));
                    if(!writer.commit())throw new Problem("无法备份，未应用");
                }
                String result=shell.run(commit(suffix,e,r,nextE,nextR)).trim();
                if("changed".equals(result))throw new Problem("模拟器已启动或配置校验失败，未应用");
                if("undone".equals(result))throw new Problem("RetroArch 写入失败，已撤回此次变更");
                if(!"done".equals(result))throw new Problem("未确认同步，请检查并按需恢复原按键");
            }finally{
                StringBuilder clean=new StringBuilder("rm -f");
                for(String path:Arrays.asList(EDEN,RETRO))for(String ext:Arrays.asList(".a",".b",".old"))
                    clean.append(' ').append(path).append(suffix).append(ext);
                shell.run(clean+" && echo ok");
            }
        }
        if(!"ok".equals(shell.run(matches(EDEN,e.after)+" && "+matches(RETRO,r.after)+" && echo ok").trim()))
            throw new Problem("回读未通过，请检查配置");
        if(restore && !backup.edit().clear().commit())throw new Problem("原按键已恢复，备份仍保留");
        return restore?"已恢复两款模拟器的原按键":"已同步并核对 Eden 和 RetroArch · 玩家 1";
    }
}
