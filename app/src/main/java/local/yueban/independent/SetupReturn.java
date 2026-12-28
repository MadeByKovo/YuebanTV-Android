package local.yueban.independent;

import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.SparseArray;

import java.lang.ref.WeakReference;

import static local.yueban.independent.TvDiagnostics.Action;
import static local.yueban.independent.TvDiagnostics.Id;

/** Main thread only. A launcher role change can create a new HOME task while the
 * wizard remains stopped in the ordinary task. Never persist a HOME redirect. */
final class SetupReturn {
    private static final String TICKET="ordinary.setup.return";
    private static final String INCOMPLETE="guide.unsatisfied";
    private static final String ACCEPTED="guide.returned";
    private static final long HOME_MS=90_000, MANUAL_MS=10*60_000;
    private static final SparseArray<SetupReturn> stopped=new SparseArray<>();
    private static long sequence;

    private final WeakReference<PhonePairActivity> source;
    private final boolean diagnostic;
    private final long pausedAt=SystemClock.elapsedRealtime();
    private final Bundle step=new Bundle();
    private boolean homeChange;
    private long ticket, openingUntil;

    private SetupReturn(PhonePairActivity owner,OrdinarySetupFlow flow,Action action){
        source=new WeakReference<>(owner);
        diagnostic=flow.targeted;
        save(flow,action,step);
        homeChange=action==Action.HOME_SETTINGS && flow.current==Id.HOME
                && flow.state!=null && !Boolean.TRUE.equals(flow.state.home);
    }

    static void save(OrdinarySetupFlow flow,Action action,Bundle out){
        flow.save(out);
        // Re-read the operation's result. Button zero becomes Continue on success.
        if(action!=null && !flow.targeted)out.putInt("guide.focus",0);
        if(action!=null && flow.targeted && out.containsKey("guide.before"))out.putBoolean("guide.review",true);
        out.putBoolean(INCOMPLETE,incomplete(flow));
    }

    static boolean incomplete(OrdinarySetupFlow flow){
        if(flow.targeted || flow.screen!=OrdinarySetupFlow.Screen.STEP)return false;
        TvDiagnostics.Item item=flow.report.find(flow.current);
        return item!=null && item.tone!=TvDiagnostics.Tone.OK;
    }

    static boolean incomplete(Bundle saved){
        return saved!=null && saved.getBoolean(INCOMPLETE);
    }

    static void paused(PhonePairActivity owner,OrdinarySetupFlow flow,Action action){
        if(owner.isFinishing() || owner.getIntent().hasExtra(TICKET))return;
        int display=ScreenRoute.target(owner);
        SetupReturn prior=stopped.get(display);
        // The chooser may briefly resume its caller without ever giving it window focus.
        if(prior!=null && prior.source.get()==owner && (prior.homeChange || prior.ticket!=0))return;
        // A diagnostic may follow its own launcher change, never a wizard request.
        if(flow.targeted && (flow.current!=Id.HOME || action!=Action.HOME_SETTINGS))return;
        // The phone can also open Android settings directly, without pressing a wizard button.
        stopped.put(display,new SetupReturn(owner,flow,action));
    }

    private static SetupReturn previous(int display){
        SetupReturn visit=stopped.get(display);
        if(visit==null)return null;
        PhonePairActivity original=visit.source.get();
        long age=SystemClock.elapsedRealtime()-visit.pausedAt;
        if(original==null || original.isFinishing() || original.isDestroyed() || age<0 || age>MANUAL_MS
                || ScreenRoute.target(original)!=display){
            stopped.remove(display);
            return null;
        }
        return visit;
    }

    static boolean homeIntent(Intent intent){
        return intent!=null && Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)
                && intent.getData()==null && !intent.hasExtra("remote_action")
                && (intent.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)==0;
    }

    private static boolean ownsHome(Context app){
        try{
            Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            if(WiredHomeRotation.ownsDefaultHome(app,
                    app.getPackageManager().resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)))return true;
            if(Build.VERSION.SDK_INT>=29){
                RoleManager roles=app.getSystemService(RoleManager.class);
                return roles!=null && roles.isRoleHeld(RoleManager.ROLE_HOME);
            }
        }catch(RuntimeException unavailable){ /* Leave HOME alone without ownership evidence. */ }
        return false;
    }

    static boolean resumeHome(HomeActivity home){
        if(home.getClass()!=HomeActivity.class)return false;
        SetupReturn visit=previous(ScreenRoute.target(home));
        if(visit==null || !visit.homeChange)return false;
        visit.homeChange=false; // Only the first HOME event after choosing the launcher.
        if(SystemClock.elapsedRealtime()-visit.pausedAt>HOME_MS || !ownsHome(home))return false;
        PhonePairActivity original=visit.source.get();
        if(original==null)return false;
        // Keep the existing HDMI constraints and first-run style, never the old task flags.
        Intent next=new Intent(original.getIntent()).setFlags(0);
        visit.attach(next,original);
        try{
            home.openSetup(next,null);
            return true;
        }catch(RuntimeException unavailable){
            visit.openingUntil=0;
            return false;
        }
    }

    /** A paired user explicitly requested the wizard. Keep RemoteSetup's new HDMI request. */
    static void resumeRequested(Intent intent,int target) throws PhoneSetupConfig.InputError {
        if(!"setup-wizard".equals(intent.getStringExtra(OrdinarySetup.MODE)))return;
        SetupReturn visit=previous(target);
        if(visit==null || visit.diagnostic)return;
        if(SystemClock.elapsedRealtime()<visit.openingUntil)
            throw new PhoneSetupConfig.InputError("正在返回设置向导，请稍候");
        PhonePairActivity original=visit.source.get();
        if(original!=null)visit.attach(intent,original);
    }

    private void attach(Intent next,PhonePairActivity original){
        homeChange=false;
        ticket=++sequence;
        openingUntil=SystemClock.elapsedRealtime()+4_000;
        next.putExtra(TICKET,ticket);
        if(original.getIntent().getBooleanExtra("welcome",false))next.putExtra("welcome",true);
    }

    private static SetupReturn transfer(PhonePairActivity host){
        SetupReturn visit=previous(ScreenRoute.target(host));
        return visit!=null && visit.ticket!=0 && host.getIntent().getLongExtra(TICKET,0)==visit.ticket?visit:null;
    }

    static Bundle restore(PhonePairActivity host,Bundle saved){
        // System task restoration can replay the original launch Intent with its spent ticket.
        long accepted=saved==null?0:saved.getLong(ACCEPTED);
        if(accepted!=0 && host.getIntent().getLongExtra(TICKET,accepted)==accepted){
            host.acceptedSetupReturn=accepted;
            host.getIntent().removeExtra(TICKET);
        }
        if(saved!=null || !host.getIntent().hasExtra(TICKET))return saved;
        SetupReturn visit=transfer(host);
        return visit==null?null:visit.step;
    }

    static void saveAcceptance(PhonePairActivity host,Bundle saved){
        if(!host.getIntent().hasExtra(TICKET))saved.putLong(ACCEPTED,host.acceptedSetupReturn);
    }

    static boolean valid(PhonePairActivity host){
        return !host.getIntent().hasExtra(TICKET) || transfer(host)!=null;
    }

    static void resumed(PhonePairActivity host){
        int display=ScreenRoute.target(host);
        SetupReturn visit=stopped.get(display);
        if(visit!=null && visit.source.get()==host && (host.hasWindowFocus()
                || (!visit.homeChange && visit.ticket==0)))stopped.remove(display);
    }

    static void focused(PhonePairActivity host){
        int display=ScreenRoute.target(host);
        if(host.setup.flow.targeted && !host.getIntent().hasExtra(TICKET)){
            SetupReturn paused=stopped.get(display);
            if(paused!=null && paused.source.get()==host)stopped.remove(display);
            return;
        }
        SetupReturn visit=transfer(host);
        stopped.remove(display);
        if(visit!=null)host.acceptedSetupReturn=visit.ticket;
        host.getIntent().removeExtra(TICKET);
        if(visit!=null){
            PhonePairActivity original=visit.source.get();
            if(original!=null && original!=host)original.finish();
        }
    }

    static void destroyed(PhonePairActivity host){
        for(int i=stopped.size()-1;i>=0;i--){
            SetupReturn visit=stopped.valueAt(i);
            if(visit.source.get()==host)stopped.removeAt(i);
            else if(visit.ticket!=0 && host.getIntent().getLongExtra(TICKET,0)==visit.ticket)visit.openingUntil=0;
        }
    }
}
