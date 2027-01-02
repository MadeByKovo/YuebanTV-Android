package local.yueban.independent;

import android.hardware.display.DeviceProductInfo;
import android.view.Display;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import static org.robolectric.util.ReflectionHelpers.callInstanceMethod;

/**
 * SDK 33 and 35 shadows omit the type field from DisplayInfo. Replay the
 * connection evidence for explicitly INTERNAL addDisplay(..., 1) fixtures.
 * Real product data always wins. No fallback by name, model or display ID.
 */
@Implements(value=DisplayInventory.class,isInAndroidSdk=false)
public final class PanelInventory298 {
    @Implementation protected static int connection(Display display) {
        DeviceProductInfo info=display.getDeviceProductInfo();
        if(info!=null)return info.getConnectionToSinkType();
        int type=callInstanceMethod(display,"getType");
        return type==1 ? DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN : -1;
    }
}
