package local.yueban.independent;

import android.hardware.display.DisplayManager;
import android.view.Display;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35},application=RemoteInput.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class DisplayReport296Test {
    private final RemoteInput app=(RemoteInput)RuntimeEnvironment.getApplication();
    @Test public void staleInputIsSeparateFromCurrentInventoryEvenAfterRecentLogWraps()throws Exception{
        ShadowBuild.setModel("SM-F731B");
        int id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display d=app.getSystemService(DisplayManager.class).getDisplay(id);
        shadowOf(d).setState(Display.STATE_ON);
        shadowOf(d).setName("private-connector");
        CoverDiagnostics.begin(app,42,id,DisplayHistory.Origin.MANUAL);
        assertEquals("",SamsungDisplayProtocol.prepareManual(54,c->"unavailable-33",()->{
            fail("unexpected release");return false;
        },reason->CoverDiagnostics.entry(42,reason)));
        CoverDiagnostics.step(42,DisplayHistory.Step.FALLBACK);
        ShadowDisplayManager.removeDisplay(id);
        CoverDiagnostics.begin(app,44,58,DisplayHistory.Origin.FOLD);
        CoverDiagnostics.step(44,DisplayHistory.Step.REQUESTED);
        CoverDiagnostics.step(44,DisplayHistory.Step.ATTACHED);
        for(int n=0;n<45;n++)CoverDiagnostics.info("safe"+n);
        String report=CoverDiagnostics.report(app);
        assertTrue(report,report.contains("有线候选 未发现"));
        assertTrue(report,report.contains(id+"/ON/"));
        assertTrue(report,report.contains("未读取到折叠状态"));
        assertTrue(report,report.contains("并发遥控窗口已挂载"));
        assertFalse(report.contains("private-connector"));
        assertFalse(report.contains("safe0"));
    }
    @Test public void romNameDoesNotSelectShadowCandidateOrLaunchAnything(){
        int id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display d=app.getSystemService(DisplayManager.class).getDisplay(id);
        shadowOf(d).setState(Display.STATE_ON);
        shadowOf(d).setName("private-connector");
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        var prefs=CoverExtension.prefs(app).getAll();
        String reference=DisplayInventory.describe(app);
        for(String model:new String[]{"SM-F9460","SM-F731B","SM-F731N","Generic"}){
            ShadowBuild.setModel(model);
            String report=CoverDiagnostics.report(app);
            assertTrue(report,report.contains(reference));
            assertFalse(report.contains("private-connector"));
            assertTrue(report.contains("实际出画和按键效果需现场核对"));
            assertEquals(prefs,CoverExtension.prefs(app).getAll());
            assertNull(shadowOf(app).getNextStartedActivity());
            assertFalse(CoverSession.mirroring());
        }
    }
}
