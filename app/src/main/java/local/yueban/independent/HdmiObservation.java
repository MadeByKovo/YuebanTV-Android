package local.yueban.independent;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Passive 1A. Call sites must guard even argument evaluation with ENABLED.
 * No transport, application objects, raw strings, time source or retry path. */
final class HdmiObservation {
    static final boolean ENABLED=false;
    static final int GENERATIONS=6, ENTRIES=10, ATTEMPTS=32, CHILDREN=64, UNBOUND=16, PORTS=16, PHASES=13;
    static final int PENDING=0, PASS=1, STOP=2, SKIP=3, FAIL=4, UNKNOWN=5, OBSERVED=6;
    static final int EVENT=0, FIRST=1, RECHECK=2, BEFORE_FIRST=3, BEFORE_RECHECK=4,
            GUARD=5, WRITE=6, READBACK=7, POLL_FIRST=8, POLL_RECHECK=9, RESTORE_FIRST=10,
            RESTORE_RECHECK=11, RESULT=12;
    // Only codes needed by this slice. Extend the closed list alongside approved callers.
    static final int WAITING=0, LEGACY_GATE=1, READBACK_OK=2, NOT_OBSERVED=3, REPLY_UNKNOWN=4,
            ERROR=5, UNBOUND_HISTORY=6, CONTROL_MISSING=7, SOURCE_UNKNOWN=8, RESTORING=9,
            ARRIVED=10, NOT_SCHEDULED=11, RESTORED=12, WAIT=13, MAX_REASON=13;
    static final long LIMIT=Long.MAX_VALUE-1048576;
    private static final AtomicReference<Store> LIVE=new AtomicReference<>();
    private HdmiObservation(){}
    static Store peek(){return LIVE.get();}
    // For a future, approved, unlocked registration point only. Export never calls this.
    static Store acquire(){
        Store s=LIVE.get();
        if(s!=null)return s;
        Store fresh=new Store();
        if(LIVE.compareAndSet(null,fresh))return fresh;
        s=LIVE.get();
        if(s.take()!=0)s.drop(s.dropInit);
        return null;
    }

    /** Input triples are logical id, role code, observed flags. Never retain the caller array. */
    static final class Ports {
        final int total, kept;
        private final int[] triples;
        Ports(int total,int[] input){
            if(total<0 || input==null || input.length%3!=0 || input.length/3>total)
                throw new IllegalArgumentException();
            this.total=total;
            kept=Math.min(PORTS,input.length/3);
            triples=new int[kept*3];
            System.arraycopy(input,0,triples,0,triples.length);
        }
        int value(int item,int field){return triples[3*item+field];}
        boolean incomplete(){return kept!=total;}
    }

    static final class Fact {
        final long seq,parent;
        final int phase,stage,outcome,reason,gaps;
        Fact(long seq,long parent,int phase,int stage,int outcome,int reason,int gaps){
            this.seq=seq;this.parent=parent;this.phase=phase;this.stage=stage;
            this.outcome=outcome;this.reason=reason;this.gaps=gaps;
        }
        boolean same(Fact f){
            return parent==f.parent && phase==f.phase && stage==f.stage && outcome==f.outcome
                    && reason==f.reason && gaps==f.gaps;
        }
    }
    static final class Span {
        final Fact first,last;
        final long count;
        Span(Span old,Fact f){
            first=old==null?f:old.first;last=f;count=old==null?1:old.count+1;
        }
    }
    static final class Attempt {
        final long id,trace;
        final int entry;
        final Fact at;
        final boolean done;
        final Span[] phases;
        final Ports firstPorts,lastPorts;
        Attempt(Attempt old,int entry,long trace,Fact f,boolean done,Ports ports){
            this.entry=entry;this.trace=trace;this.id=old==null?f.seq:old.id;
            this.at=f;this.done=done;
            phases=old==null?new Span[PHASES]:old.phases.clone();
            phases[f.phase]=new Span(phases[f.phase],f);
            firstPorts=old!=null && old.firstPorts!=null?old.firstPorts:ports;
            lastPorts=ports!=null?ports:old==null?null:old.lastPorts;
        }
    }
    static final class Summary {
        final long starts,ends;
        final Attempt first,earliest,reject,latest,completed;
        Summary(Summary old,Attempt a,boolean start){
            starts=(old==null?0:old.starts)+(start?1:0);
            ends=(old==null?0:old.ends)+(a.done?1:0);
            first=old==null || a.id<=old.first.id?a:old.first;
            latest=old==null || a.id>=old.latest.id?a:old.latest;
            Attempt e=old==null?null:old.earliest,r=old==null?null:old.reject;
            earliest=a.done && (e==null || a.id<e.id)?a:e;
            reject=a.done && (a.at.outcome==FAIL || a.at.outcome==STOP || a.at.outcome==SKIP)
                    && (r==null || a.id<r.id)?a:r;
            completed=a.done?a:old==null?null:old.completed;
        }
    }

    // One immutable generation version includes its ten entry slots and both bounded histories.
    // One CAS publishes all three, so a reader can never splice detail from another version.
    static final class Generation {
        final long key,tag,version;
        final boolean closed;
        final Summary[] entries;
        final Attempt[] attempts;
        final Fact[] children;
        final int next;
        Generation(long key,long tag){
            this.key=key;this.tag=tag;version=tag;closed=false;next=0;
            entries=new Summary[ENTRIES];attempts=new Attempt[ATTEMPTS];children=new Fact[CHILDREN];
        }
        Generation(Generation g,long seq,int slot,Attempt a,boolean start,boolean child){
            key=g.key;tag=g.tag;version=seq;closed=a==null;
            entries=closed?g.entries:g.entries.clone();
            attempts=closed?g.attempts:g.attempts.clone();
            children=child?g.children.clone():g.children;
            next=child?(g.next+1)%CHILDREN:g.next;
            if(!closed){
                attempts[slot]=a;
                entries[a.entry]=new Summary(g.entries[a.entry],a,start);
                if(child)children[g.next]=a.at;
            }
        }
    }

    static final class Store {
        final AtomicReferenceArray<Generation> generations=new AtomicReferenceArray<>(GENERATIONS);
        final AtomicReferenceArray<Attempt> unbound=new AtomicReferenceArray<>(UNBOUND);
        final AtomicLong seen=new AtomicLong(),published=new AtomicLong(),folded=new AtomicLong();
        final AtomicLong dropInit=new AtomicLong(),dropMapping=new AtomicLong(),dropContention=new AtomicLong(),
                dropFull=new AtomicLong(),dropLate=new AtomicLong(),dropGeneration=new AtomicLong(),
                dropUnbound=new AtomicLong(),dropPort=new AtomicLong(),evictedDetail=new AtomicLong(),
                evictedUnbound=new AtomicLong(),evictedGeneration=new AtomicLong();
        volatile boolean stopped;
        long take(){
            if(stopped)return 0;
            long id=seen.incrementAndGet();
            if(id<=0 || id>=LIMIT){stopped=true;dropFull.incrementAndGet();return 0;}
            return id;
        }
        long drop(AtomicLong type){type.incrementAndGet();return 0;}
        long dropped(){
            return dropInit.get()+dropMapping.get()+dropContention.get()+dropFull.get()
                    +dropLate.get()+dropGeneration.get()+dropUnbound.get();
        }
        // Registration is restricted to the single original connection owner.
        // Callbacks use the returned process-local tag, never a fresh lookup by connection.
        long open(long key){
            long seq=take();
            if(seq==0)return 0;
            if(key<0)return drop(dropMapping);
            int slot=-1;
            Generation prior=null;
            for(int i=0;i<GENERATIONS;i++){
                Generation g=generations.get(i);
                if(g!=null && g.key==key){
                    if(g.closed)return drop(dropLate);
                    folded.incrementAndGet();return g.tag;
                }
                if(g==null){if(slot<0 || prior!=null){slot=i;prior=null;}}
                else if(g.closed && (slot<0 || prior!=null && g.tag<prior.tag)){slot=i;prior=g;}
            }
            if(slot<0)return drop(dropGeneration);
            if(!generations.compareAndSet(slot,prior,new Generation(key,seq)))return drop(dropContention);
            if(prior!=null)evictedGeneration.incrementAndGet();
            published.incrementAndGet();return seq;
        }
        long close(long tag){return update(tag,0,0,0,EVENT,0,OBSERVED,ARRIVED,0,null,3);}
        long start(long tag,int entry,long trace){
            return update(tag,entry,trace,0,EVENT,0,PENDING,WAITING,0,null,0);
        }
        long child(long tag,int entry,long id,int phase,int stage,int reason,int gaps,Ports ports){
            return update(tag,entry,0,id,phase,stage,OBSERVED,reason,gaps,ports,1);
        }
        long end(long tag,int entry,long id,int stage,int outcome,int reason,int gaps){
            return update(tag,entry,0,id,RESULT,stage,outcome,reason,gaps,null,2);
        }
        private long update(long tag,int entry,long trace,long id,int phase,int stage,int outcome,
                            int reason,int gaps,Ports ports,int op){
            long seq=take();
            if(seq==0)return 0;
            if(entry<0 || entry>=ENTRIES || stage<0 || stage>14 || phase<0 || phase>=PHASES
                    || outcome<0 || outcome>OBSERVED || reason<0 || reason>MAX_REASON
                    || op==2 && (outcome==PENDING || reason==WAITING) || trace<0 || id<0
                    || op!=0 && op!=3 && id==0 || tag<0 || op==3 && tag==0)return drop(dropMapping);
            final boolean start=op==0;
            int gi=-1;
            Generation g=null;
            if(tag!=0){
                for(int i=0;i<GENERATIONS;i++){
                    Generation candidate=generations.get(i);
                    if(candidate!=null && candidate.tag==tag){gi=i;g=candidate;break;}
                }
                if(g==null || g.closed)return drop(dropLate);
                if(g.version>=seq)return drop(dropContention);
                if(op==3){
                    for(Attempt t:g.attempts)if(t!=null && !t.done)return drop(dropFull);
                    if(!generations.compareAndSet(gi,g,new Generation(g,seq,0,null,false,false)))
                        return drop(dropContention);
                    published.incrementAndGet();return seq;
                }
            }
            int slot=-1;
            Attempt old=null;
            for(int i=0;i<(g==null?UNBOUND:ATTEMPTS);i++){
                Attempt t=g==null?unbound.get(i):g.attempts[i];
                if(!start){
                    if(t!=null && t.id==id && t.entry==entry){slot=i;old=t;break;}
                }else if(t==null){slot=i;old=null;break;}
                else if(t.done && (old==null || t.id<old.id)){slot=i;old=t;}
            }
            if(slot<0)return drop(!start?dropLate:g==null?dropUnbound:dropFull);
            if(!start && old.at.seq>=seq)return drop(dropContention);
            Fact f=new Fact(seq,start?seq:id,phase,stage,outcome,reason,gaps);
            if(!start && old.done){
                if(op!=2 || !old.at.same(f))return drop(dropLate);
                folded.incrementAndGet();return id;
            }
            boolean repeat=op==1 && ports==null && old.at.same(f);
            Attempt a=new Attempt(start?null:old,entry,start?trace:old.trace,f,op==2,ports);
            if(g==null){
                if(!unbound.compareAndSet(slot,old,a))return drop(dropContention);
                if(start && old!=null)evictedUnbound.incrementAndGet();
            }else{
                boolean child=op==1 && !repeat;
                Generation next=new Generation(g,seq,slot,a,start,child);
                if(!generations.compareAndSet(gi,g,next))return drop(dropContention);
                if(start && old!=null || child && g.children[g.next]!=null)evictedDetail.incrementAndGet();
            }
            if(ports!=null && ports.incomplete())dropPort.addAndGet(ports.total-ports.kept);
            if(repeat)folded.incrementAndGet();else published.incrementAndGet();
            return a.id;
        }
    }
}
