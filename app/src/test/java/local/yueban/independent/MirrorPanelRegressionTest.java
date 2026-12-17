package local.yueban.independent;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDisplayManager;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=33)
public class MirrorPanelRegressionTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private final DisplayManager manager = app.getSystemService(DisplayManager.class);

    private int attach(int type, String name, int state) {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", type);
        Display display = manager.getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        Shadows.shadowOf(display).setName(name);
        Shadows.shadowOf(display).setState(state);
        return id;
    }

    private JSONObject panel() throws Exception {
        return RemoteHostPanel.handle(app, new JSONObject().put("panel", "mirror-picture"));
    }

    private Display.Mode mode(int id, int width, int height) throws Exception {
        return Display.Mode.class.getConstructor(int.class, int.class, int.class, float.class)
                .newInstance(id, width, height, 60f);
    }

    @Test public void mirrorSheetUsesWiredSinkWithFoldCoverPresentAndRereadsOnReconnect() throws Exception {
        int cover = attach(1, "内置屏幕", Display.STATE_UNKNOWN);
        int hdmi = attach(2, "HDMI", Display.STATE_OFF);
        int second = -1;
        try {
            ShadowDisplayManager.setSupportedModes(hdmi, mode(0,1920,1080), mode(2,1280,720));
            JSONObject attached = panel();
            assertEquals(hdmi, attached.getInt("display"));
            assertTrue(attached.getJSONArray("options").toString().contains("1280 × 720"));
            ShadowDisplayManager.removeDisplay(hdmi);
            hdmi = -1;
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            JSONObject detached = panel();
            assertFalse(detached+" "+java.util.Arrays.toString(manager.getDisplays()), detached.has("display"));
            second = attach(2, "HDMI", Display.STATE_ON);
            ShadowDisplayManager.setSupportedModes(second, mode(0,800,600));
            JSONObject reconnected = panel();
            assertEquals(second, reconnected.getInt("display"));
            String options = reconnected.getJSONArray("options").toString();
            assertTrue(options.contains("800 × 600"));
            assertFalse(options.contains("1280 × 720"));
        } finally {
            if (hdmi != -1) ShadowDisplayManager.removeDisplay(hdmi);
            if (second != -1) ShadowDisplayManager.removeDisplay(second);
            ShadowDisplayManager.removeDisplay(cover);
        }
    }
}
