package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.view.Display;
import android.view.View;
import android.os.Looper;
import java.io.IOException;

/**
 * The companion controller is a client of a verified concurrent session.
 * Only this protocol uses Android's default display as the HDMI task source.
 * An ordinary wired connection never grants access to the phone.
 */
final class SamsungCoverInput {
    private SamsungCoverInput() {}

    static final int SOURCE = Display.DEFAULT_DISPLAY;
    static final String FOLDED = SamsungDisplayProtocol.folded()+" && ";

    static boolean controller(Activity owner) {
        return owner instanceof CoverRemoteActivity;
    }

    static boolean replacesContent(Activity owner, int previous) {
        if (!controller(owner) || previous == SOURCE) return false;
        Display controller = owner.getWindowManager().getDefaultDisplay();
        return controller != null && controller.isValid() && controller.getDisplayId() == previous;
    }

    static long lease(Activity owner, int sink) {
        if (!controller(owner) || sink < 0 || sink == SOURCE || !CoverSession.controls(owner, sink))
            return -1;
        return CoverSession.controlLease(owner, sink);
    }

    static boolean controls(Activity owner, int sink) {
        return lease(owner, sink) >= 0;
    }

    // Only the visible in-app setup window may receive a local synthesized
    // key. Never fall back to global accessibility, HOME or a different app.
    static View setupWindow(Activity owner, int sink) {
        if (Looper.myLooper() != Looper.getMainLooper() || !controls(owner, sink)) return null;
        Activity page = PhoneRemoteInput.televisionActivity(SOURCE, false);
        if (!(page instanceof PhonePairActivity setup) || setup.setup == null) return null;
        return PhoneRemoteInput.televisionWindow(page.getWindow().getDecorView(), SOURCE, false);
    }

    static void setupKey(Activity owner, int sink, int action) throws PhoneSetupConfig.InputError {
        View window = setupWindow(owner, sink);
        String key = CoverBridge.command(action);
        if (window == null || key == null || action == 7 || !PhoneRemoteInput.press(window, PhoneRemoteInput.keyCode(key)))
            throw new PhoneSetupConfig.InputError("设置页面暂时无法响应");
    }

    static boolean key(Activity owner, int sink, int action) {
        if (CoverBridge.command(action) == null || !controls(owner, sink)) return false;
        CoverSession.key(owner, sink, action);
        return true;
    }

    static int source(int panel, int sink) {
        return panel == CoverExtension.COVER && sink >= 0 && sink != panel && sink != SOURCE
                ? SOURCE : Display.INVALID_DISPLAY;
    }

    static boolean foldGuard(Context context, int panel) {
        return panel == CoverExtension.COVER && CoverSession.observedProtocol()
                && SamsungCoverCapabilities.protocol(context);
    }

    static String command(int sink,int display,String pkg,int action)throws IOException{
        return command(sink,display,pkg,action,false);
    }
    static String command(int sink,int display,String pkg,int action,boolean capture)throws IOException{
        boolean mirror=display==SOURCE;
        if(source(CoverExtension.COVER, sink)<0 || (!mirror && display!=sink) || action<0 || action>6
                || (!(mirror && action==0 && pkg==null) && !CoverTarget.application(pkg)))
            throw new IOException("无效的副屏目标");
        if(!mirror)return CoverTarget.independentCommand(CoverExtension.COVER,sink,pkg,action,true);
        String check=SamsungDisplayProtocol.guard(sink)+" && dumpsys window displays | awk -v mode=key"
                +" -v target="+display+(pkg==null?"":" -v expected="+pkg)
                +(action>=1 && action<=5?" -v navigation=1":"")
                +(capture && action==0?" -v capture=1":"")+" '"+SamsungDisplayProtocol.WINDOWS+"'";
        // A rejected probe is an ordinary negative reply, not a broken transport.
        if(capture && action==0)return "("+check+" || echo WAIT)";
        if(action==0)return "("+check+" && echo OK || echo WAIT)";
        int code=switch(action){case 1,2,3,4,5->18+action;case 6->4;default->throw new IOException();};
        return "("+check+" && input -d "+display+" keyevent "+code+" && echo OK)";
    }

}
