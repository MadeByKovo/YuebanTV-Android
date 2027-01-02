package local.yueban.independent;

import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35}, application=RemoteInput.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverOutcome296Test {
    private static final String PRIVATE_PACKAGE = "private.example.video";
    private static final String BOUNDARY = "CoverOutcome296Test begin";
    // The diagnostic buffer outlives a test when the runner reuses its sandbox.
    // Inspect only this action, without clearing the process history.
    @Before public void markStart() { CoverDiagnostics.info(BOUNDARY); }
    private final CoverLaunch launches = new CoverLaunch(new Handler(Looper.getMainLooper()));
    private final List<Consumer<Boolean>> replies = new ArrayList<>();
    private int submitted, completed, failed;
    private boolean current = true;

    private void launch(int display) {
        launches.start(display, display == 1, PRIVATE_PACKAGE, () -> current, () -> { submitted++; return true; },
                (id, pkg, reply) -> replies.add(reply), () -> completed++, () -> failed++,
                () -> fail("unexpected rejection"));
    }

    private static void advance(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    private static String report() {
        String text = CoverDiagnostics.report(RuntimeEnvironment.getApplication());
        assertFalse(text.contains(PRIVATE_PACKAGE));
        int boundary = text.lastIndexOf(BOUNDARY);
        assertTrue("test marker missing or evicted", boundary >= 0);
        return text.substring(boundary + BOUNDARY.length());
    }

    private static void once(String text, String event) {
        assertTrue(text, text.contains(event));
        assertEquals(text, text.indexOf(event), text.lastIndexOf(event));
    }

    @Test public void pollsAndRepeatKeysKeepTheFirstOutcomeAndWindowChanges() {
        CoverHost.Outcomes outcomes = new CoverHost.Outcomes();
        outcomes.window(54, false, false);
        for (int i = 0; i < 100; i++) {
            outcomes.window(54, true, true);
            outcomes.key(CoverHost.Outcomes.Key.MIRROR);
            outcomes.key(CoverHost.Outcomes.Key.DISPATCHED);
            outcomes.key(CoverHost.Outcomes.Key.FAILED);
        }
        outcomes.reset();
        outcomes.window(55, false, true);
        String text = report();
        once(text, "电视窗口 独立输出窗口未确认，输出=54");
        once(text, "电视窗口 备用投屏窗口就绪，输出=54");
        once(text, "电视窗口 独立输出窗口就绪，输出=55");
        once(text, "副屏按键 已请求并发输入，未验证响应");
        once(text, "副屏按键 已收到发送回执，未验证应用响应");
        once(text, "副屏按键 未确认送达");
    }

    @Test public void submissionIsNotForegroundConfirmationAndRepeatedReplyIsIgnored() {
        launch(0);
        advance(300);
        once(report(), "副屏启动 请求已提交，内容屏=0");
        assertFalse(report().contains("副屏启动 目标前台已确认，内容屏=0"));
        replies.get(0).accept(false);
        advance(300);
        replies.get(1).accept(true);
        replies.get(1).accept(true);
        once(report(), "副屏启动 目标前台已确认，内容屏=0");
        assertEquals(1, submitted);
        assertEquals(1, completed);
        assertEquals(0, failed);
    }

    @Test public void timeoutDoesNotSubmitAgainOrAcceptALateReply() {
        launch(54);
        advance(CoverLaunch.LIMIT_MS + 300);
        replies.get(0).accept(true);
        once(report(), "副屏启动 前台确认超时，内容屏=54");
        assertFalse(report().contains("副屏启动 目标前台已确认，内容屏=54"));
        assertEquals(1, submitted);
        assertEquals(0, completed);
        assertEquals(1, failed);
    }

    @Test public void blockedAndChangedTargetHaveNoSubmissionOrProbe() {
        for (int i = 0; i < 80; i++) launches.blocked(CoverLaunch.Blocked.CONTROL);
        current = false;
        launch(77);
        once(report(), "副屏启动 无线控制条件不足");
        once(report(), "副屏启动 提交前目标已变化，内容屏=77");
        assertFalse(report().contains("副屏启动 请求已提交，内容屏=77"));
        assertEquals(0, submitted);
        assertTrue(replies.isEmpty());
        assertEquals(1, failed);
    }

    @Test public void cancelOnlyStopsObservation() {
        launch(26);
        advance(300);
        launches.cancel();
        replies.get(0).accept(true);
        advance(CoverLaunch.LIMIT_MS);
        once(report(), "副屏启动 停止等待前台，内容屏=26");
        assertFalse(report().contains("副屏启动 目标前台已确认，内容屏=26"));
        assertFalse(report().contains("副屏启动 前台确认超时，内容屏=26"));
        assertEquals(0, completed);
        assertEquals(0, failed);
    }
}
