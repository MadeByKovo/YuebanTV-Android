package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import static local.yueban.independent.HdmiObservation.*;

/** Local immutable publications only. Does not create a store or reconstruct events from logs. */
final class HdmiObservationReport {
    private HdmiObservationReport(){}
    static final String HEADER="\n\nHDMI 1A 观察 · 仅本进程\n";
    static final int BUDGET=65536;
    private static final String[] ENTRY={"connect","homeResume","homeRecheck","coverToggle","remoteAttach",
            "beforeWake","manual","sessionRoute","panelWatch","unplugRestore"};
    private static final String[] WHY={"pending","legacy-gate","readback-verified","not-observed",
            "unrecognized-reply","operation-error","history-unbound","control-unavailable",
            "mirror-source-unverified","restore-pending","observed","entry-not-scheduled","restore-verified","wait"};
    private static final String[] OUTCOME={"pending","pass","stop","skip","fail","unknown","observed"};
    private static final String[] PHASE={"event","first","recheck","prewrite.first","prewrite.recheck",
            "guard","write","readback","poll.first","poll.recheck","restore.first","restore.recheck","result"};
    private static final String[] STAGE={"trigger","schedule","route","eligibility","query","classify",
            "recheck","prewrite","submit","readback","attach","poll","restore","notice","export"};

    static String append(String legacy){
        try{
            String section=section(peek());
            return bytes(section)<=BUDGET?legacy+section:legacy;
        }catch(RuntimeException | LinkageError | AssertionError unavailable){return legacy;}
    }
    private static int bytes(String s){return s.getBytes(StandardCharsets.UTF_8).length;}
    private static void describe(StringBuilder b,Attempt a){
        if(a==null){b.append(" -");return;}
        Fact f=a.at;
        b.append(' ').append(a.id).append('/').append(a.trace==0?"?":Long.toString(a.trace))
                .append('/').append(f.seq).append('/').append(STAGE[f.stage]).append('/').append(PHASE[f.phase])
                .append('/').append(OUTCOME[f.outcome]).append('/').append(WHY[f.reason])
                .append('/').append(Integer.toHexString(f.gaps));
        if(!a.done && f.outcome!=PENDING)b.append("/pending");
    }
    private static void ports(StringBuilder b,Ports p){
        if(p==null){b.append(" not-collected");return;}
        b.append(' ').append(p.kept).append('/').append(p.total);
        if(p.incomplete())b.append(" incomplete");
        for(int i=0;i<p.kept;i++)b.append(' ').append(p.value(i,0)).append('/')
                .append(p.value(i,1)).append('/').append(p.value(i,2));
    }
    private static String section(Store s){
        StringBuilder b=new StringBuilder(HEADER);
        b.append("hdmi-observation/1.0 roles/1 compare/1 reasons/1\n")
         .append("export=observed executableActions=[] wouldAllow=not-evaluated\n")
         .append("导出时可见显示见原文。接线时仅列已记录的项目。无记录不代表未执行。\n")
         .append("脚本内部、面板逐轮、进程外步骤=not-observed 面板历史见原文=history-unbound\n")
         .append("Java与首查、首查与复核、初验与写前的同源性和独立性均为 unknown\n");
        if(s==null)return b.append("接线及入口=not-observed\n").toString();
        long bound=s.seen.get();
        long pub=s.published.get(),fold=s.folded.get(),drop=s.dropped();
        Generation[] view=new Generation[GENERATIONS];
        Attempt[] loose=new Attempt[UNBOUND];
        boolean partial=s.stopped || pub+fold+drop!=bound;
        for(int i=0;i<GENERATIONS;i++){
            Generation g=s.generations.get(i);
            if(g!=null && g.version>bound)partial=true;
            else view[i]=g;
        }
        for(int i=0;i<UNBOUND;i++){
            Attempt a=s.unbound.get(i);
            if(a!=null && a.at.seq>bound)partial=true;
            else loose[i]=a;
        }
        b.append("seen=").append(bound).append(" published=").append(pub).append(" folded=").append(fold)
         .append(" dropped=").append(drop).append(" dropInit=").append(s.dropInit.get())
         .append(" dropMapping=").append(s.dropMapping.get()).append(" dropContention=").append(s.dropContention.get())
         .append(" dropFull=").append(s.dropFull.get()).append(" dropLate=").append(s.dropLate.get())
         .append(" dropGeneration=").append(s.dropGeneration.get()).append(" dropUnbound=").append(s.dropUnbound.get())
         .append(" dropPort=").append(s.dropPort.get()).append(" evictedGeneration=").append(s.evictedGeneration.get())
         .append(" evictedDetail=").append(s.evictedDetail.get()).append(" evictedUnbound=").append(s.evictedUnbound.get())
         .append("\n代 入口 发起/完成 首发 最早终止 首拒 最近发起 最近完成\n")
         .append("每项为尝试/父关联/记录/阶段/步骤/结果/原因/缺口位。? 为关联未知，- 为未观察到。\n");
        if(s.stopped)b.append("counter-limit\n");
        for(Generation g:view)if(g!=null){
            b.append("connection=").append(g.key).append(" tag=").append(g.tag).append(g.closed?" closed":" open")
             .append(" 接线首份清单");
            Summary connect=g.entries[0];
            ports(b,connect==null?null:connect.first.firstPorts);
            b.append('\n');
            for(int i=0;i<ENTRIES;i++){
                Summary row=g.entries[i];
                b.append(g.tag).append(' ').append(ENTRY[i]);
                if(row==null){b.append(" not-observed\n");continue;}
                b.append(' ').append(row.starts).append('/').append(row.ends);
                describe(b,row.first);describe(b,row.earliest);describe(b,row.reject);
                describe(b,row.latest);describe(b,row.completed);b.append('\n');
            }
        }
        for(Attempt a:loose)if(a!=null){
            b.append("history-unbound ").append(ENTRY[a.entry]);describe(b,a);b.append('\n');
        }
        // Optional detail is ASCII. Reserve the trailer before appending whole lines only.
        int room=BUDGET-128-bytes(b.toString()),omitted=0;
        for(Generation g:view)if(g!=null)for(Summary row:g.entries)if(row!=null){
            Attempt[] pins={row.first,row.earliest,row.reject,row.latest,row.completed};
            for(int i=0;i<pins.length;i++){
                Attempt a=pins[i];
                if(a==null)continue;
                boolean duplicate=false;
                for(int j=0;j<i;j++)if(pins[j]==a)duplicate=true;
                if(duplicate)continue;
                for(Span p:a.phases)if(p!=null){
                    if(room<1){omitted++;continue;}
                    String line="#"+a.id+" "+PHASE[p.first.phase]+" "+p.count+" "+p.first.seq+"/"
                            +WHY[p.first.reason]+".."+p.last.seq+"/"+WHY[p.last.reason]+"\n";
                    if(line.length()>room){omitted++;room=0;}
                    else{b.append(line);room-=line.length();}
                }
            }
        }
        if(partial || s.seen.get()!=bound)b.append("视图不完整\n");
        return b.append("omittedDetail=").append(omitted).append('\n').toString();
    }
}
