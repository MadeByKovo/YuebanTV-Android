package local.yueban.independent;

import android.app.Activity;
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
    private final Activity owner;
    private volatile long generation;

    CoverTarget(Activity owner){this.owner=owner;app=owner.getApplicationContext();}
    void cancel(){generation++;}

    // The package comes from the launcher's installed ComponentName, never a
    // command supplied by the companion. It must also match at dispatch time.
    static boolean application(String name){
        return name!=null && name.length()<=255 && name.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")
                && !name.matches(BLOCKED) && !"local.yueban.android".equals(name) && !CoverExtension.PKG.equals(name);
    }

    // Independent tasks require the exact controller and foreground app in
    // the same snapshot. No fold-state command or default-display key fallback.
    static String independentCommand(int panel,int sink,String pkg,int action,boolean folded)throws IOException{
        if(panel<0 || sink<0 || sink==Display.DEFAULT_DISPLAY || sink==panel
                || !application(pkg) || action<0 || action>6)throw new IOException("无效的独立输出目标");
        String check=DisplayCommandGuard.screens(panel,sink,false)+" && "
                +"dumpsys window policy | grep 'inputRestricted=false' >/dev/null && "
                +(folded?SamsungCoverInput.FOLDED:"")
                +"dumpsys window displays | awk -v panel="+panel+" -v target="+sink+" -v expected="+pkg+" '"
                +EXTERNAL+"'";
        if(action==0)return "("+check+" && echo OK || echo WAIT)";
        int code=action==6 ? 4 : 18+action;
        return "("+check+" && input -d "+sink+" keyevent "+code+" && echo OK)";
    }

    private static final String EXTERNAL="""
        /Display: mDisplayId=/{d=$2;sub("mDisplayId=","",d)}
        d==panel || d==target {
          if($1~/^mFocusedApp=ActivityRecord/ && $2=="u0"){app[d]=$3;seen[d]++}
          if($1~/^mCurrentFocus=/){w[d]=($1=="mCurrentFocus=null"?"":($2=="u0"?$3:"?"));focus[d]++}
          if($1~/^mFocusedApp=ActivityRecord|^mCurrentFocus=Window/ && $2!="u0")foreign=1
        }
        END {
          launcher="local.yueban.android/local.yueban.independent.HomeActivity"
          dialog=w[panel]=="" || w[panel]~/^YuebanCover[}]?$/ || index(w[panel],"local.yueban.android/")==1
          exit !(seen[panel]==1 && seen[target]==1 && focus[panel]==1 && focus[target]==1 &&
            !foreign && dialog && app[panel]==launcher && index(app[target],expected "/")==1 &&
            index(w[target],expected "/")==1)
        }
        """;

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
        boolean mirror=SamsungCoverInput.controller(owner);
        int panel=ScreenRoute.target(owner);
        long serial=SamsungCoverInput.lease(owner,sink);
        if(mirror ? serial<0 || display!=SamsungCoverInput.SOURCE
                : display!=sink || !CoverHost.localController(owner,DisplayRoute.read(owner)) || !independent(sink)){
            reply.accept(false);
            return;
        }
        long connection=DisplaySession.connection(app);
        boolean protocol=mirror || SamsungCoverInput.foldGuard(owner,panel);
        long lease=mirror && action==0?CoverSession.receiptLease(sink):-1;
        long until=SystemClock.elapsedRealtime()+(action==0?2500:1800);
        BooleanSupplier live=()->ticket==generation && SystemClock.elapsedRealtime()<until
                && DisplaySession.sameConnection(connection)
                && CoverExtension.enabled(app) && !CoverExtension.locked(app)
                && (mirror ? CoverSession.controlsOutput(sink,serial)
                : DisplayRoute.read(app).local(panel) && independent(sink)
                  && protocol==SamsungCoverInput.foldGuard(app,panel));
        (action==0?queries:keys).execute(()->{
            String[] result={""};
            try{
                boolean capture=lease>=0 || (mirror && action==0 && pkg==null);
                String script=capture ? SamsungCoverInput.command(sink,display,pkg,action,true)
                        : protocol ? SamsungCoverInput.command(sink,display,pkg,action)
                        : independentCommand(panel,sink,pkg,action,false);
                ControlConnection.use(app,2,live,(client,port)->client.runDisplayOperation(port,sh->{
                    if(live.getAsBoolean())result[0]=sh.run(script).trim();
                }));
            }catch(Exception | LinkageError unavailable){ /* no retry after a key */ }
            main.post(()->{
                if(ticket!=generation)return;
                boolean fresh=DisplaySession.connection(app)==connection && live.getAsBoolean()
                        && (!mirror || serial==SamsungCoverInput.lease(owner,sink));
                boolean captured=mirror && action==0 && result[0].matches("OK t[1-9][0-9]{0,9}[}]");
                if(fresh && captured && reply instanceof Observation observation){
                    observation.observed(true,()->{
                        if(live.getAsBoolean() && serial==SamsungCoverInput.lease(owner,sink))
                            CoverSession.rememberForeground(lease,sink,pkg,result[0].substring(3));
                    });
                }else reply.accept(fresh && (captured || "OK".equals(result[0])));
            });
        });
    }

    private boolean independent(int sink){
        DisplayRoute route=DisplayRoute.read(app);
        return CoverHost.independent(route,sink) && CoverExtension.enabled(app)
                && CoverHost.hasLayout(CoverExtension.installed(app));
    }
}
