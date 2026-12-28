package local.yueban.independent;

import android.hardware.display.DisplayManager;
import android.hardware.display.DeviceProductInfo;
import android.os.Build;
import android.view.Display;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Main thread. An observation can veto stale work, never authorize input or reconnect. */
final class CoverWire {
    private static final Pattern LOCAL=Pattern.compile("\\buniqueId [\"'](local:[0-9]+)[\"']");
    private int id=Display.INVALID_DISPLAY;
    private String local,product;

    void clear(){id=Display.INVALID_DISPLAY;local=product=null;}
    boolean changed(Display d){
        if(d==null || !d.isValid()){clear();return false;}
        Matcher m=LOCAL.matcher(d.toString());
        String physical=m.find()?m.group(1):null;
        String model=null;
        if(Build.VERSION.SDK_INT>=31){
            DeviceProductInfo info=d.getDeviceProductInfo();
            if(info!=null && info.getManufacturerPnpId()!=null && info.getProductId()!=null
                    && !info.getManufacturerPnpId().isEmpty() && !info.getProductId().isEmpty())
                model=info.getManufacturerPnpId()+"/"+info.getProductId();
        }
        return changed(d.getDisplayId(),physical,model);
    }
    private boolean changed(int output,String physical,String model){
        if(output!=id){clear();id=output;}
        // Missing information is common during a mode change. Only compare like with like.
        boolean replaced=(physical!=null && local!=null && !local.equals(physical))
                || (model!=null && product!=null && !product.equals(model));
        if(replaced){clear();id=output;}
        if(physical!=null)local=physical;
        if(model!=null)product=model;
        return replaced;
    }

    static final class Observation {
        final int output;
        final long until;
        private final CoverWire identity=new CoverWire();
        private boolean withdrawn;
        Observation(Display d,long now){
            output=d.getDisplayId();
            until=now+1000;
            identity.changed(d);
        }
        boolean valid(DisplayManager dm,long now){
            Display d=dm.getDisplay(output);
            if(withdrawn || now>until || !DeviceCapabilities.coverWireHint(d) || identity.changed(d)){
                withdrawn=true;
                return false;
            }
            for(Display other:dm.getDisplays()){
                if(other.getDisplayId()>1 && other.getDisplayId()!=output
                        && (DeviceCapabilities.coverWireHint(other) || DeviceCapabilities.isPresentation(other))){
                    withdrawn=true;
                    return false;
                }
            }
            return true;
        }
    }
}
