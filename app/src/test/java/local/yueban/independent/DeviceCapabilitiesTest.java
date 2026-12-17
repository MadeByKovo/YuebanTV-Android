package local.yueban.independent;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DeviceCapabilitiesTest {
    @Test public void presentationEligibilityUsesLiveDisplayProperties() {
        Context context = RuntimeEnvironment.getApplication();
        DisplayManager displays = context.getSystemService(DisplayManager.class);
        assertFalse(DeviceCapabilities.isPresentation(displays.getDisplay(Display.DEFAULT_DISPLAY)));
        assertNull(DeviceCapabilities.presentationDisplay(context));
        int id = PhoneBasicSettingsTest.addPresentation(2);
        Display output = displays.getDisplay(id);
        assertTrue(DeviceCapabilities.isPresentation(output));
        Shadows.shadowOf(output).setFlags(Display.FLAG_PRESENTATION | Display.FLAG_PRIVATE);
        assertFalse(DeviceCapabilities.isPresentation(output));
        Shadows.shadowOf(output).setFlags(Display.FLAG_PRESENTATION);
        Shadows.shadowOf(output).setState(Display.STATE_OFF);
        assertFalse(DeviceCapabilities.isPresentation(output));
    }
}
