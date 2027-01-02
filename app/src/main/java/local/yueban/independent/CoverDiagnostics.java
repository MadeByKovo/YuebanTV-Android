package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local observations only. No pairing probe, shell, logcat, or persistent writes. */
final class CoverDiagnostics {
    private static final String TAG="YuebanCover";
    private static final ArrayDeque<String> recent=new ArrayDeque<>(40);
    private static final DisplayHistory history=new DisplayHistory();

    static void begin(Context app,long ticket,int sink,DisplayHistory.Origin origin){
        history.start(ticket,SystemClock.elapsedRealtime(),System.currentTimeMillis(),origin,sink,
                read(()->DisplayInventory.snapshot(app,true)));
    }
    static void entry(long ticket,String reason){
        history.reject(ticket,reason);
        info(reason);
    }
    static void step(long ticket,DisplayHistory.Step step){
        history.progress(ticket,SystemClock.elapsedRealtime(),step);
    }
    static void observed(String event){
        history.observe(System.currentTimeMillis(),event);
    }
    static void displays(Context app,String event){
        observed(event+"  "+read(()->DisplayInventory.compact(app)));
    }
    static void attachment(android.app.Activity owner,android.view.Window window){
        warn("副屏窗口 普通面板未挂载，"+read(()->{
            android.view.View decor=window.peekDecorView();
            Display actual=decor==null?null:decor.getDisplay();
            return "页面="+ScreenRoute.target(owner)+" 窗口="+(actual==null?"未知":actual.getDisplayId());
        }));
    }
    static void choice(HomeActivity home,Display television){
        observed("桌面选屏  "+read(()->"页面="+ScreenRoute.target(home)+"  目标="+
                (television==null?"保留原屏":television.getDisplayId()))+"  对照 "+
                read(()->DisplayInventory.snapshot(home,true)));
    }
    static void focus(HomeActivity home,boolean focused){
        // Do not inflate a window or request focus just to obtain a diagnosis.
        observed("悦伴桌面"+(focused?"获得焦点":"失去焦点")+"  "+read(()->{
            android.view.View decor=home.getWindow().peekDecorView();
            Display actual=decor==null?null:decor.getDisplay();
            return "页面="+ScreenRoute.target(home)+" 窗口="+(actual==null?"未知":actual.getDisplayId());
        }));
    }

    // Callers pass only fixed event descriptions, display IDs and exception class names.
    // Never include the exception message or stack in the user's report.
    private static void remember(String level,String event){
        String line=String.format(Locale.ROOT,"%tT %s %s",new Date(),level,event);
        synchronized(recent){
            if(recent.size()==40)recent.removeFirst();
            recent.addLast(line);
        }
    }
    static void info(String event){Log.i(TAG,event);remember("I",event);}
    static void warn(String event){Log.w(TAG,event);remember("W",event);}
    static void warn(String event,Throwable cause){
        Log.w(TAG,event,cause);
        remember("W",event+" ("+cause.getClass().getSimpleName()+")");
    }

    private static String read(Callable<String> field){
        try{return field.call();}
        catch(Exception | LinkageError denied){return "未知";}
    }
    private static String toggle(Boolean on){return on==null?"未知":on?"开启":"关闭";}
    private static String extension(Context app){
        PackageInfo p;
        try{p=app.getPackageManager().getPackageInfo(CoverExtension.PKG,PackageManager.MATCH_DISABLED_COMPONENTS);}
        catch(PackageManager.NameNotFoundException absent){return "未安装或不可见";}
        return "已安装 #"+CnbRelease.code(p)+(p.applicationInfo==null?"":p.applicationInfo.enabled?"，系统已启用":"，系统已停用");
    }
    private static String home(Context app){
        OrdinaryChecks check=new OrdinaryChecks();
        check.readHome(app,app.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY));
        return check.homeChooser?"未选择":check.home==null?"未知":check.home?"悦伴":"其他桌面";
    }
    private static String screen(Display d){
        if(d==null)return "未识别";
        if(!d.isValid())return "已失效";
        int state=d.getState();
        String name=state==Display.STATE_ON?"ON":state==Display.STATE_OFF?"OFF":
                state==Display.STATE_DOZE?"DOZE":state==Display.STATE_DOZE_SUSPEND?"DOZE_SUSPEND":"状态码 "+state;
        Display.Mode mode=d.getMode();
        return "id="+d.getDisplayId()+" "+name+" flags=0x"+Integer.toHexString(d.getFlags())
                +(mode==null?"":" "+mode.getPhysicalWidth()+"×"+mode.getPhysicalHeight()+"@"+Math.round(mode.getRefreshRate())+"Hz");
    }

    static String report(Context app){
        String entries;
        String summary="悦伴 "+BuildConfig.VERSION_NAME+" #"+BuildConfig.VERSION_CODE
                +String.format(Locale.ROOT,"  %tF %<tT",new Date())
                +"\n机型  "+Build.MANUFACTURER+" "+Build.MODEL
                +"\n系统  Android "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT+" / "+Build.ID
                +"\n副屏扩展  "+read(()->extension(app))
                +"\n悦伴内副屏开关  "+read(()->toggle(CoverExtension.enabled(app)))
                +"\n扩展校验  "+read(()->{
                    PackageInfo p=CoverExtension.installed(app);
                    if(p==null)return "未确认可用";
                    return CoverHost.hasLayout(p) && p.applicationInfo.metaData.getInt(CoverV2.UI)==2
                            ?"通过，支持并发界面":"通过，非并发界面";
                })
                +"\n默认桌面  "+read(()->home(app))
                +"\n无线调试开关  "+read(()->toggle(OrdinaryChecks.setting(app,SharedHdmiPairing.WIRELESS_SETTING)))
                +"\n本地配对凭据  "+read(()->WirelessAdbClient.hasSavedIdentity(app)?"有":"无")+"（未测试连接）"
                +"\n\n统一选屏  "+read(()->DisplayRoute.read(app).summary())
                +"\n导出时可见显示 · 通用判断仅供对照\n"+read(()->DisplayInventory.describe(app))
                +"\n\n现行逻辑 · 0 和 1 为逻辑编号，不能证明物理面板存在"
                +"\n0 主屏  "+read(()->screen(app.getSystemService(DisplayManager.class).getDisplay(0)))
                +"\n1 候选副屏  "+read(()->screen(app.getSystemService(DisplayManager.class).getDisplay(1)))
                +"\nH 有线输出  "+read(()->screen(DisplayRoute.read(app).cable()))
                +"\n副屏识别  "+read(()->!SamsungCoverCapabilities.protocol(app)?"未确认双本地屏":
                        CoverExtension.panel(app)==null?"未就绪（展开时可能正常）":"可用")
                +"\n三星并发条件  "+read(()->SamsungCoverCapabilities.describe(app))
                +"\n并发会话  "+(CoverSession.active()?"已建立（窗口另行确认）":CoverSession.mirroring()?"启动中":"未运行")
                +"\n电视实际出画和按键效果需现场核对。"
                +"\n\n面板监测脚本 · 上次状态变化（独立历史，可能跨进程，未经核实，不能归入本次接线）"
                +"\n"+panelHistory(app)
                +"\n\n以下历史仅在本进程保留。"
                +"\n\n"+(entries=mirrorHistory())
                +"\n\n"+history.summary()
                +"\n\nYuebanCover · 本次运行最近 40 条关键事件，重启后清空\n";
        String legacy;
        synchronized(recent){legacy=summary+(recent.isEmpty()?"暂无记录":String.join("\n",recent));}
        if(HdmiObservation.ENABLED){
            try{return HdmiObservationReport.append(legacy);}
            catch(RuntimeException | LinkageError | AssertionError unavailable){return legacy;}
        }
        return appendEntryReview(legacy,entries);
    }

    // Only the immutable history already included in this report. Never read live records here.
    private static String appendEntryReview(String legacy,String entries){
        try{
            StringBuilder review=new StringBuilder("\n\n镜像适配 · 七入口对照\n原因和时间见上文同一连接的入口记录。");
            String[] lines=entries.split("\n",-1);
            int i=3; // The three introductory lines of mirrorHistory.
            if(i>=lines.length)return legacy;
            while(i<lines.length){
                if(lines.length-i<ENTRIES.length+4)return legacy;
                String header=lines[i++];
                if(!header.startsWith("连接 ") && !header.equals("未观察到连接或适配记录"))return legacy;
                if(!lines[i++].startsWith("  接线时可见显示  "))return legacy;
                review.append("\n【").append(header).append('】');
                StringBuilder missing=new StringBuilder();
                for(String entry:ENTRIES){
                    String row=lines[i++], prefix="  "+entry+"  ";
                    if(!row.startsWith(prefix))return legacy;
                    if(row.equals(prefix+"未进入")){
                        if(missing.length()>0)missing.append('、');
                        missing.append(entry);
                        continue;
                    }
                    if(!row.startsWith("首次 ",prefix.length()))return legacy;
                    int recent=row.indexOf("  最近 ",prefix.length());
                    review.append("\n  ").append(entry).append("  首次").append(entryResult(row,prefix.length()));
                    if(recent>=0)review.append(" → 最近").append(entryResult(row,recent+2));
                }
                if(missing.length()>0)review.append("\n  未覆盖  ").append(missing);
                if(!lines[i++].startsWith("  主动探测脚本首查  ")
                        || !lines[i++].startsWith("  主动探测脚本复核  "))return legacy;
            }
            return legacy+review.append("\n未覆盖表示没有入口记录。中间尝试的具体原因、冷接入请求前的退出及已清除的历史无法还原。"
                    +"\n脚本结果按连接记录，无法据此确认自动与手动使用同一来源。调整成功也不能证明电视出画或允许关屏。");
        }catch(RuntimeException | LinkageError | AssertionError | OutOfMemoryError unavailable){
            return legacy;
        }
    }

    // Keep detailed reasons in their original sections, especially for older connections.
    private static String entryResult(String row,int from){
        int start=row.indexOf("  ",from);
        if(start<0)return "结果未知";
        start+=2;
        int end=start;
        while(end<row.length() && row.charAt(end)!=' ' && row.charAt(end)!='（')end++;
        return switch(row.substring(start,end)){
            case "未进入","主动跳过","检查失败","写入失败","已成功" -> row.substring(start,end);
            default -> "结果未知";
        };
    }

    // Keep the first exit independently of the rolling event logs. A busy display or
    // focus callback can repeat many times before the user opens the diagnostics.
    private static final String[] ENTRIES={"桌面恢复","接入外屏","桌面复查","副屏开关","遥控挂载","唤醒前","手动调整"};
    private static final int CONNECTIONS=6;
    private static final ArrayDeque<Trace> traces=new ArrayDeque<>(CONNECTIONS);
    private static final class Outcomes {
        String first,last;
        long start,end;
        int count,successes,failures;
        void add(String result,String text){
            end=System.currentTimeMillis();
            last=text;
            if(count++==0){first=last;start=end;}
            if("已成功".equals(result))successes++;
            if("写入失败".equals(result))failures++;
        }
        String summary(){
            String line=String.format(Locale.ROOT,"首次 %tT  %s",start,first);
            if(count>1)line+=String.format(Locale.ROOT,"  最近 %tT  %s（共%d次）",end,last,count);
            if(count>2 && (successes>0 || failures>0))
                line+="  已成功 "+successes+" 次，写入失败 "+failures+" 次";
            return line;
        }
    }
    private static final class Trace {
        final long generation;
        final HashMap<String,Outcomes> records=new HashMap<>();
        Trace(long generation){this.generation=generation;}
        void add(String key,String result,String text){
            records.computeIfAbsent(key,k->new Outcomes()).add(result,text);
        }
        String row(String key,String missing){
            Outcomes o=records.get(key);
            return "\n  "+key+"  "+(o==null?missing:o.summary());
        }
        void append(StringBuilder b){
            b.append(row("接线时可见显示","未捕获新增显示或选定目标"));
            for(String entry:ENTRIES)b.append(row(entry,"未进入"));
            b.append(row("主动探测脚本首查","无记录")).append(row("主动探测脚本复核","无记录"));
        }
    }
    // Call only while holding traces. Late replies can fill an old row, never
    // create a new row for an expired connection or replace the latest one.
    private static Trace trace(long generation){
        for(Trace t:traces)if(t.generation==generation)return t;
        if(!traces.isEmpty() && generation<traces.peekLast().generation)return null;
        if(traces.size()==CONNECTIONS)traces.removeFirst();
        Trace t=new Trace(generation);
        traces.addLast(t);
        return t;
    }
    static void connection(Context app,long generation,int added,int target){
        String snapshot=(added<0?"首次选定":"新增="+added)+"  目标="+(target<0?"未确定":target)
                +"  "+read(()->DisplayInventory.snapshot(app,true));
        synchronized(traces){
            Trace t=trace(generation);
            if(t!=null)t.add("接线时可见显示","",snapshot);
        }
    }
    static void mirror(String entry,String result,String reason){
        mirror(DisplaySession.observedConnection(),entry,result,reason);
    }
    // Fixed descriptions from the application only. Do not pass raw responses,
    // display names, credentials or exception text.
    static void mirror(long connection,String entry,String result,String reason){
        for(String key:ENTRIES)if(key.equals(entry)){
            synchronized(traces){
                Trace t=trace(connection);
                if(t!=null)t.add(key,result,result+(reason==null || reason.isEmpty()?"":" · "+reason));
            }
            return;
        }
    }
    static void probe(long connection,String stage,String reason){
        if(!"first".equals(stage) && !"recheck".equals(stage))return;
        if(reason==null || !reason.matches("[a-z0-9-]{1,40}"))reason="unknown";
        synchronized(traces){
            Trace t=trace(connection);
            if(t!=null)t.add("first".equals(stage)?"主动探测脚本首查":"主动探测脚本复核","",stage+"/"+reason);
        }
    }
    private static String mirrorHistory(){
        StringBuilder b=new StringBuilder("镜像适配 · 最近 6 个连接代号（含尚未选定输出的阶段）"
                +"\n接线快照在选屏后立即单独读取默认显示列表。未列出的屏幕仍可能按编号查到。"
                +"\n未进入表示该阶段未见入口记录。脚本首查、复核分别统计。");
        synchronized(traces){
            if(traces.isEmpty()){
                b.append("\n未观察到连接或适配记录");
                new Trace(0).append(b);
            }
            for(Trace t:traces){
                b.append("\n连接 ").append(t.generation);
                t.append(b);
            }
        }
        return b.toString();
    }

    // An optional, untrusted status snapshot. Only accept one short record with
    // enumerated tokens. Never parse a command, open another path or infer access.
    private static final String PANEL_REASON="(ok|none|arguments|displays|topology|missing-local-1|mirror|"
            +"changed|user|model|posture|windows|keyguard|no-control|panel|waiting|power|disconnected|suspended)";
    private static final Pattern PANEL_STATUS=Pattern.compile("301 ([1-9][0-9]{9}) "+PANEL_REASON+" "
            +PANEL_REASON+" (on|off|waiting|restore-failed)\\n?");
    private static String panelHistory(Context app){
        String absent="无可读历史，首查和复核结果未知";
        String invalid="历史格式无效，首查和复核结果未知";
        try{
            File dir=app.getExternalFilesDir(null);
            if(dir==null)return absent;
            Path path=new File(dir,"yueban_panel_status").toPath();
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))return absent;
            byte[] bytes=new byte[128];
            int length=0;
            try(InputStream input=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){
                while(length<bytes.length){
                    int n=input.read(bytes,length,bytes.length-length);
                    if(n<0)break;
                    if(n==0)return invalid;
                    length+=n;
                }
            }
            if(length==bytes.length)return invalid;
            Matcher m=PANEL_STATUS.matcher(new String(bytes,0,length,StandardCharsets.US_ASCII));
            if(!m.matches())return invalid;
            long wall=Long.parseLong(m.group(1))*1000L;
            return String.format(Locale.ROOT,"%tF %<tT  首查 first/%s  复核 recheck/%s  结果 %s（none 表示未检查）",
                    wall,m.group(2),m.group(3),m.group(4));
        }catch(IOException | RuntimeException | LinkageError denied){return absent;}
    }
}
