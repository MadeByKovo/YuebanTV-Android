package local.yueban.independent;

import android.app.Application;
import android.hardware.display.DisplayManager;
import android.view.Display;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.getStaticField;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35},application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverDiagnostics301Test {
    private final Application app=RuntimeEnvironment.getApplication();

    @Before @After public void resetTrace(){
        ArrayDeque<?> traces=getStaticField(CoverDiagnostics.class,"traces");
        traces.clear();
    }
    private Display add(String name){
        int id=ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
        Display d=app.getSystemService(DisplayManager.class).getDisplay(id);
        shadowOf(d).setName(name);
        shadowOf(d).setFlags(Display.FLAG_PRESENTATION);
        shadowOf(d).setState(Display.STATE_ON);
        return d;
    }
    private String report(){return CoverDiagnostics.report(app);}

    @Test public void addedSnapshotSurvivesRemovalAndEventFloodWithoutActivityOrName(){
        DisplaySession.install(app);
        DisplaySession session=getStaticField(DisplaySession.class,"current");
        int id=add("HDMI").getDisplayId();
        session.onDisplayAdded(id);
        long generation=DisplaySession.observedConnection();
        CoverDiagnostics.mirror("接入外屏","主动跳过","首次缺少控制权");
        CoverDiagnostics.mirror("接入外屏","写入失败","复核失败");
        CoverDiagnostics.mirror("接入外屏","已成功","已核对尺寸");
        for(int n=0;n<120;n++){
            session.onDisplayChanged(id);
            CoverDiagnostics.observed("重复显示变化 "+n);
            CoverDiagnostics.info("快速回调 "+n);
            CoverDiagnostics.mirror("接入外屏","主动跳过","本次已调整");
        }
        assertTrue(DisplaySession.sameConnection(generation));
        ShadowDisplayManager.removeDisplay(id);
        session.onDisplayRemoved(id);
        assertFalse(DisplaySession.sameConnection(generation));
        String text=report();
        assertTrue(text,text.contains("H 有线输出  未识别"));
        assertTrue(text,text.contains("接线时可见显示  首次"));
        assertTrue(text,text.contains("新增="+id+"  目标="+id));
        assertTrue(text,text.contains(id+"/ON/"));
        assertTrue(text,text.contains("主动跳过 · 首次缺少控制权"));
        assertTrue(text,text.contains("主动跳过 · 本次已调整（共123次）"));
        assertTrue(text,text.contains("已成功 1 次，写入失败 1 次"));
        assertTrue(text,text.contains("桌面复查  未进入"));
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void uncertainDisplayIsStillCapturedAndProbeStagesStayWithOriginalConnection(){
        DisplaySession.install(app);
        DisplaySession session=getStaticField(DisplaySession.class,"current");
        // API 28 supplies a real EXTERNAL type while 35's fixture omits it.
        // A private display is ineligible on either API, independent of type.
        Display privateDisplay=add("private-connector");
        shadowOf(privateDisplay).setFlags(Display.FLAG_PRESENTATION | Display.FLAG_PRIVATE);
        int id=privateDisplay.getDisplayId();
        session.onDisplayAdded(id);
        long before=DisplaySession.observedConnection();
        CoverDiagnostics.probe(before,"first","missing-local-1");
        CoverDiagnostics.probe(before,"first","passed");
        ShadowDisplayManager.removeDisplay(id);
        session.onDisplayRemoved(id);
        int next=add("HDMI").getDisplayId();
        session.onDisplayAdded(next);
        long after=DisplaySession.observedConnection();
        assertNotEquals(before,after);
        CoverDiagnostics.mirror("接入外屏","已成功","新连接核对完成");
        CoverDiagnostics.probe(before,"recheck","changed");
        CoverDiagnostics.mirror(before,"接入外屏","写入失败","原连接已失效");
        String text=report();
        int start=text.indexOf("\n连接 "+before+"\n"),split=text.indexOf("\n连接 "+after+"\n");
        assertTrue(text,start>=0 && split>start);
        String old=text.substring(start,split),current=text.substring(split);
        assertTrue(old,old.contains("新增="+id+"  目标=未确定"));
        assertTrue(old,old.contains("first/missing-local-1"));
        assertTrue(old,old.contains("first/passed"));
        assertTrue(old,old.contains("recheck/changed"));
        assertTrue(old,old.contains("写入失败 · 原连接已失效"));
        assertTrue(current,current.contains("已成功 · 新连接核对完成"));
        assertTrue(current,current.contains("主动探测脚本复核  无记录"));
        assertFalse(current.contains("原连接已失效"));
        assertFalse(text.contains("private-connector"));
    }

    @Test public void boundedHistoryDropsExpiredRepliesAndUnsafeProbeText(){
        for(int n=0;n<10;n++)CoverDiagnostics.mirror(n,"桌面恢复","主动跳过","连接样例="+n);
        CoverDiagnostics.mirror(0,"桌面恢复","已成功","过期回执");
        CoverDiagnostics.probe(9,"first","raw\nprivate-input");
        String text=report();
        assertFalse(text.contains("连接样例=3"));
        assertTrue(text,text.contains("连接样例=4"));
        assertTrue(text,text.contains("连接样例=9"));
        assertFalse(text.contains("过期回执"));
        assertFalse(text.contains("private-input"));
        assertTrue(text,text.contains("first/unknown"));
    }

    @Test public void panelRecordIsReadOnlyHistoricalEvidenceAndNeverAnActiveProbe() throws Exception{
        Path file=app.getExternalFilesDir(null).toPath().resolve("yueban_panel_status");
        byte[] record="301 1798516800 ok changed on\n".getBytes(StandardCharsets.US_ASCII);
        Files.write(file,record);
        String text=report();
        assertTrue(text,text.contains("不能归入本次接线"));
        assertTrue(text,text.contains("首查 first/ok  复核 recheck/changed  结果 on"));
        assertTrue(text,text.contains("主动探测脚本首查  无记录"));
        assertTrue(text,text.contains("主动探测脚本复核  无记录"));
        assertArrayEquals(record,Files.readAllBytes(file));
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void rejectForgedMultilineOrOversizeExternalStatusWithoutEchoingIt() throws Exception{
        Path file=app.getExternalFilesDir(null).toPath().resolve("yueban_panel_status");
        for(String candidate:new String[]{"300 1798516800 ok ok off\n","301 1798516800 private-input ok off",
                "301 1798516800 ok ok off\nprivate-input\n","301 1798516800 ok ok off\n".repeat(8)}){
            Files.write(file,candidate.getBytes(StandardCharsets.US_ASCII));
            String text=report();
            assertTrue(text,text.contains("历史格式无效"));
            assertFalse(text.contains("private-input"));
            assertFalse(text.contains("复核 recheck/ok"));
        }
    }
}
