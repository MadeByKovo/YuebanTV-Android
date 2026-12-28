package local.yueban.independent;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One cover window owns these requests. Never use global accessibility actions
 * to send a key to a particular display. A probe cannot authorize a later key. */
final class CoverTarget {
    static final String BLOCKED="^(android|com[.]android[.](systemui|settings|permissioncontroller|packageinstaller|incallui)|com[.]google[.]android[.](permissioncontroller|packageinstaller)|com[.]samsung[.]android[.]incallui|com[.]sec[.]android[.]app[.]launcher)$";
    private static final Executor queries=Executors.newSingleThreadExecutor();
    private static final Executor keys=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Context app;
    private volatile long generation;

    CoverTarget(Context context){app=context.getApplicationContext();}
    void cancel(){generation++;}

    // The package comes from the launcher's installed ComponentName, never a
    // command supplied by the companion. It must also match at dispatch time.
    static boolean application(String name){
        return name!=null && name.length()<=255 && name.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")
                && !name.matches(BLOCKED) && !"local.yueban.android".equals(name) && !CoverExtension.PKG.equals(name);
    }

    static String command(int sink,int display,String pkg,int action)throws IOException{
        return command(sink,display,pkg,action,false);
    }
    static String command(int sink,int display,String pkg,int action,boolean capture)throws IOException{
        boolean mirror=display==Display.DEFAULT_DISPLAY;
        if(sink<=1 || (!mirror && display!=sink) || action<0 || action>6
                || (!(mirror && action==0 && pkg==null) && !application(pkg)))
            throw new IOException("无效的副屏目标");
        String guard=mirror?CoverSession.guard(sink)
                :"cmd display get-displays | grep '^Display id "+sink+":.*type EXTERNAL,' >/dev/null && "
                +"dumpsys window policy | grep 'inputRestricted=false' >/dev/null && "
                +"dumpsys device_state | grep 'mBaseState=.*identifier=0,' >/dev/null";
        String check=guard+" && dumpsys window displays | awk -v mode="+(mirror?"key":"external")
                +" -v target="+display+(pkg==null?"":" -v expected="+pkg)
                +(mirror && action>=1 && action<=5?" -v navigation=1":"")
                +(capture && mirror && action==0?" -v capture=1":"")+" '"+CoverSession.WINDOWS+"'";
        // A rejected probe is an ordinary negative reply, not a broken transport.
        if(capture && mirror && action==0)return "("+check+" || echo WAIT)";
        if(action==0)return "("+check+" && echo OK || echo WAIT)";
        int code=switch(action){case 1,2,3,4,5->18+action;case 6->4;default->throw new IOException();};
        return "("+check+" && input -d "+display+" keyevent "+code+" && echo OK)";
    }

    // An observed foreground may already belong to a cancelled launch or
    // replaced window. The owner accepts its task only after its own checks.
    interface Observation extends Consumer<Boolean> {
        void observed(boolean matches,Runnable remember);
        @Override default void accept(Boolean matches){observed(Boolean.TRUE.equals(matches),()->{});}
    }

    void probe(int sink,int display,String pkg,Observation reply){
        long ticket=generation;
        request(sink,display,pkg,0,(Observation)(ok,remember)->{
            if(ticket==generation)reply.observed(ok,remember);
        });
    }

    void request(int sink,int display,String pkg,int action,Consumer<Boolean> reply){
        long ticket=generation;
        long lease=display==0 && action==0?CoverSession.receiptLease(sink):-1;
        long until=SystemClock.elapsedRealtime()+(action==0?2500:1800);
        BooleanSupplier live=()->ticket==generation && SystemClock.elapsedRealtime()<until
                && CoverExtension.enabled(app) && !CoverExtension.locked(app)
                && CoverExtension.panel(app)!=null
                && (display==0?CoverSession.controlsOutput(sink):independent(sink));
        (action==0?queries:keys).execute(()->{
            String[] result={""};
            try{
                String script=command(sink,display,pkg,action,lease>=0 || (display==0 && action==0 && pkg==null));
                ControlConnection.use(app,2,live,(client,port)->client.runDisplayOperation(port,sh->{
                    if(live.getAsBoolean())result[0]=sh.run(script).trim();
                }));
            }catch(Exception | LinkageError unavailable){ /* no retry after a key */ }
            main.post(()->{
                if(ticket!=generation)return;
                boolean fresh=action!=0 || SystemClock.elapsedRealtime()<until;
                boolean captured=display==0 && action==0 && result[0].matches("OK t[1-9][0-9]{0,9}[}]");
                if(fresh && captured && reply instanceof Observation observation){
                    observation.observed(true,()->{
                        if(ticket==generation && SystemClock.elapsedRealtime()<until)
                            CoverSession.rememberForeground(lease,sink,pkg,result[0].substring(3));
                    });
                }else reply.accept(fresh && (captured || "OK".equals(result[0])));
            });
        });
    }

    private boolean independent(int sink){
        Display tv=CoverHost.television(app);
        return !CoverSession.mirroring() && tv!=null && tv.getDisplayId()==sink
                && tv.getState()==Display.STATE_ON && CoverExtension.independentOutput(app,tv);
    }
}
