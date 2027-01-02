package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import local.yueban.independent.WirelessAdbClient.DisplayCommand;

/** Canvas permission grants neither panel power nor an independent task. */
enum SamsungMirrorFit {
    COVER, OPEN, CANVAS, PICKER, UNFOLDED;

    // One family for open, folded and reconnect. The region does not determine
    // mirror ownership. A longer variant code also needs the Flip5 device ID.
    private static final Pattern FLIP5_MODEL = Pattern.compile("SM-F731[A-Z0-9]([0-9])?");

    static boolean flip5() {
        if (!"samsung".equals(Build.MANUFACTURER) || Build.MODEL == null) return false;
        Matcher model = FLIP5_MODEL.matcher(Build.MODEL);
        return model.matches() && (model.group(1) == null || "b5q".equals(Build.DEVICE));
    }

    static boolean product(DisplayRoute route,int id) {
        return flip5() && SamsungCoverCapabilities.output(route,id)
                && DisplayInventory.wired(DisplayInventory.connection(route.mirror()));
    }

    private static boolean opened(Context app,DisplayRoute route,int id) {
        if(!flip5() || !SamsungCoverCapabilities.output(route,id)
                || (!route.confirmed() && !product(route,id)) || !route.local(0)
                || route.localDisplay(1).getState()!=Display.STATE_OFF
                || CoverSession.mirroring() || CoverExtension.locked(app))return false;
        return CoverExtension.enabled(app) || SharedHdmiPairing.canRecover(app);
    }

    // On an open Flip the default inventory can omit the sleeping panel.
    // Resolve it by ID for this check only. Never add it to the task or power route.
    private static boolean unfolded(Context app,DisplayRoute route,int id) {
        if(!flip5() || !SharedHdmiPairing.supported() || !route.onlyInnerAndMirror(id)
                || CoverSession.mirroring() || CoverSession.draining() || CoverExtension.locked(app)
                || !(CoverExtension.enabled(app) || SharedHdmiPairing.canRecover(app)))return false;
        try {
            if(!route.confirmed() && !DisplayInventory.wired(DisplayInventory.connection(route.mirror())))return false;
            Display panel=app.getSystemService(DisplayManager.class).getDisplay(CoverExtension.COVER);
            if(panel==null || !panel.isValid() || panel.getDisplayId()!=CoverExtension.COVER
                    || panel.getState()!=Display.STATE_OFF)return false;
            DisplayRoute.Port cover=new DisplayRoute.Port(panel,null);
            return cover.presentation && cover.link==DisplayPolicy.Link.LOCAL;
        } catch(RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static boolean canvas(Context app,DisplayRoute route,int id,boolean manual) {
        if(!SharedHdmiPairing.supported() || id<=0 || route.id()!=id || route.television()==null
                || !route.local(0) || route.localPeer(0) || CoverSession.mirroring() || CoverExtension.locked(app))return false;
        Display second=route.localDisplay(1);
        // A missing cover on a known foldable never promotes it to automatic single-panel mode.
        if(!manual && (flip5() || second!=null))return false;
        return (second==null || second.getState()==Display.STATE_OFF)
                && (route.confirmed() || DisplayInventory.wired(DisplayInventory.connection(route.mirror())))
                && (manual || CoverExtension.enabled(app) || SharedHdmiPairing.canRecover(app));
    }

    static boolean manual(Activity owner,DisplayRoute route,int id) {
        // The picker still has focus here. Verify the foreground window again in the shell.
        return !owner.isFinishing() && !owner.isDestroyed() && ScreenRoute.target(owner)==0
                && !CoverHost.showing() && !DisplaySession.blocked(owner,id) && canvas(owner,route,id,true);
    }

    // Capture the owner on the main thread. Never change from one owner to
    // another during discovery, even if the physical output ID is unchanged.
    static SamsungMirrorFit select(Activity owner,DisplayRoute route,int id) {
        if(owner.isFinishing() || owner.isDestroyed())return null;
        if(owner instanceof CoverRemoteActivity && product(route,id) && route.local(0)
                && route.local(1) && CoverSession.controls(owner,id))return COVER;
        if(owner instanceof HomeActivity && !CoverHost.showing() && owner.hasWindowFocus() && ScreenRoute.target(owner)==0
                && !DisplaySession.blocked(owner,id)){
            if(flip5() && route.localDisplay(CoverExtension.COVER)==null)
                return unfolded(owner,route,id)?UNFOLDED:null;
            if(flip5())return opened(owner,route,id)?OPEN:null;
            if(canvas(owner,route,id,false))return CANVAS;
        }
        return null;
    }

    boolean live(Context app,int id,long lease) {
        DisplayRoute route=DisplayRoute.read(app);
        if(this==UNFOLDED)return route.television()!=null && unfolded(app,route,id);
        if(this==CANVAS || this==PICKER)return canvas(app,route,id,this==PICKER);
        return this==OPEN ? opened(app,route,id)
                : product(route,id) && route.local(0) && route.local(1) && CoverSession.controlsOutput(id,lease);
    }

    private static final Pattern SKIP=Pattern.compile("YUEBAN_SKIP (first|recheck)/(arguments|displays|topology|missing-local-1|mirror|changed|user|model|posture|windows|keyguard|no-control|panel)(?:\nWAIT)?");
    private boolean canvasProof(String value,int id) {
        // Require the requested display, primary user, physical route, mirror layers and owner.
        String physical="[1-9][0-9]{0,18}:[0-9]{1,3}:";
        String prefix=this==UNFOLDED?"YUEBAN_UNFOLDED ":"YUEBAN_CANVAS ";
        String cover=this==PICKER?"(?:-:|1:"+physical+")":"-:";
        String owner=this==UNFOLDED?"1:1":this==CANVAS?"1:0":"[123]:[01]";
        return value.length()<=192+prefix.length() && value.matches(prefix+"0:0:"+physical+cover+id+":"+physical
                +"[23]:(?:[0-9]{1,2}:[0-9]{1,2}:[0-9]{1,2}:[0-9]+:)?[0-9]+:[0-9]+:[0-9]+:"+owner);
    }
    private String probe(int id,DisplayCommand shell)throws Exception {
        if(this==COVER)return shell.run(SamsungCoverInput.command(id,0,null,0));
        return SamsungCoverHardware.panelCommand(shell,this==OPEN?"check-home "+id:
                "check-canvas "+id+(this==CANVAS?" home":this==UNFOLDED?" unfolded":""));
    }

    boolean verify(int id,DisplayCommand shell,BooleanSupplier live,long started)throws Exception {
        return verify(id,shell,live,started,DisplaySession.observedConnection(),reason->{})!=null;
    }

    // The token stays in memory for one operation only. Never put physical IDs in reports.
    String verify(int id,DisplayCommand shell,BooleanSupplier live,long started,long connection,
                  Consumer<String> reject)throws Exception {
        if(id<=(this==CANVAS || this==PICKER?0:1) || shell==null || !live.getAsBoolean()){
            reject.accept("接线或控制窗口已变化");
            return null;
        }
        String reply=probe(id,shell);
        if(reply!=null && "WAIT".equals(reply.trim())
                && android.os.SystemClock.elapsedRealtime()-started>=1500 && live.getAsBoolean()){
            CoverDiagnostics.info("自动适配复查前台窗口，输出="+id);
            reply=probe(id,shell);
        }
        String value=reply==null?"":reply.trim().replace("\r\n","\n");
        if(this==COVER){
            if("OK".equals(value) && live.getAsBoolean())return value;
            reject.accept("遥控窗口或原任务未确认");
            return null;
        }
        Matcher skip=SKIP.matcher(value);
        if(skip.matches()){
            if("recheck".equals(skip.group(1)))CoverDiagnostics.probe(connection,"first","passed");
            CoverDiagnostics.probe(connection,skip.group(1),skip.group(2));
            reject.accept(("first".equals(skip.group(1))?"首查未通过 ":"复核未通过 ")+skip.group(2));
            return null;
        }
        if(!(this==OPEN?"YUEBAN_OPEN_MIRROR".equals(value):canvasProof(value,id))){
            CoverDiagnostics.probe(connection,"first","no-proof");
            reject.accept("未收到有效的窗口和镜像确认");
            return null;
        }
        CoverDiagnostics.probe(connection,"first","passed");
        CoverDiagnostics.probe(connection,"recheck","passed");
        if(live.getAsBoolean())return value;
        reject.accept("复核后接线或窗口已变化");
        return null;
    }
}
