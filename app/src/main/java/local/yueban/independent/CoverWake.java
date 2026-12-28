package local.yueban.independent;

/** One short, in-memory offer to restore a sleeping mirrored Home.
 * The controller can stop before Android delivers SCREEN_OFF. Neither a
 * lifecycle callback nor a screen-on broadcast on its own authorizes a start. */
final class CoverWake {
    static final long WINDOW=30_000;
    static final long OFF_DELAY=3000;
    private enum Phase { NONE, STOPPING, POWER_PENDING, ASLEEP, AWAKE, READY }
    private Phase phase=Phase.NONE;
    private long until;
    private long offAt;
    private int output;
    private String request="";

    static boolean valid(String match){
        return match!=null && match.matches("wake:[0-9a-f]{64}:[1-9][0-9]{0,9}");
    }
    boolean pending(){return phase!=Phase.NONE;}
    boolean sameHome(int task){return task>0 && pending() && request.endsWith(":"+task);}
    boolean awaitingPower(){return phase==Phase.POWER_PENDING;}
    boolean owns(int id){return pending() && output==id;}
    void clear(){
        phase=Phase.NONE;
        request="";
        output=-1;
        until=0;
        offAt=0;
    }
    boolean stopping(long now,int id,String sink,int task,boolean interactive){
        if(pending() || interactive || id<=1 || task<=0 || sink==null || !sink.matches("[0-9a-f]{64}"))return false;
        output=id;
        request="wake:"+sink+":"+task;
        until=now+OFF_DELAY;
        phase=Phase.STOPPING;
        return true;
    }
    // SCREEN_OFF can lead PowerManager. A real broadcast is necessary, but
    // never sufficient. Without a subsequent noninteractive sample, fail closed.
    boolean beforePowerOff(long first,long now,int id,String sink,int task){
        if(now<first || now-first>=OFF_DELAY || pending() || id<=1 || task<=0
                || sink==null || !sink.matches("[0-9a-f]{64}"))return false;
        output=id;
        request="wake:"+sink+":"+task;
        until=first+OFF_DELAY;
        offAt=now;
        phase=Phase.POWER_PENDING;
        return true;
    }
    void screenOff(long now){
        if(phase!=Phase.STOPPING || now>=until){clear();return;}
        phase=Phase.ASLEEP;
        until=now+WINDOW;
    }
    void screenOn(long now){
        if(phase!=Phase.ASLEEP || now>=until){clear();return;}
        phase=Phase.AWAKE;
    }
    long remaining(long now){return Math.max(0,until-now);}
    CoverSession.Pending check(long now,int id,boolean interactive,boolean innerOff,boolean coverOn,
                               boolean unlocked){
        if(!owns(id) || now>=until || (interactive && !innerOff && !coverOn)){
            clear();
            return CoverSession.Pending.DROP;
        }
        if(awaitingPower() && !interactive){
            phase=Phase.ASLEEP;
            until=offAt+WINDOW;
        }
        if(phase!=Phase.AWAKE || !interactive || !innerOff || !coverOn || !unlocked)
            return CoverSession.Pending.WAIT;
        phase=Phase.READY;
        return CoverSession.Pending.START;
    }
    String take(){
        String value=phase==Phase.READY?request:"";
        clear();
        return value;
    }
}
