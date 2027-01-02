package local.yueban.independent;

import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static local.yueban.independent.CoverLaunch.Source.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverLaunchTest {
    private static final int NONE = Display.INVALID_DISPLAY;
    private CoverLaunch launches;
    private final List<Consumer<Boolean>> replies = new ArrayList<>();
    private boolean current = true;
    private int submitted, recorded, failed, back;

    @Before public void setUp() {
        launches = new CoverLaunch(new Handler(Looper.getMainLooper()));
    }

    private static void advance(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    private void open(int display) {
        launches.start(display, display == 1, "org.example.video", () -> current, () -> {submitted++; return true;},
                (id, pkg, result) -> {
                    assertEquals(display, id);
                    assertEquals("org.example.video", pkg);
                    replies.add(result);
                }, () -> recorded++, () -> failed++, () -> fail("unexpected rejection"));
    }

    @Test public void mirroredTaskUsesPrimaryEvenWhenLogicalSinkCannotHostActivities() {
        assertEquals(0, CoverLaunch.target(1, 12, 12, MIRROR, false));
        assertEquals(0, CoverLaunch.target(1, 12, 12, MIRROR, true));
        assertEquals(NONE, CoverLaunch.target(1, 12, NONE, MIRROR, false));
        assertEquals(NONE, CoverLaunch.target(1, NONE, NONE, MIRROR, false));
        assertEquals(NONE, CoverLaunch.target(1, 12, 13, MIRROR, true));
        assertEquals(NONE, CoverLaunch.target(1, 12, 12, UNAVAILABLE, true));
    }

    @Test public void onlyStableIndependentOutputOrExplicitLocalRouteCanLaunch() {
        assertEquals(12, CoverLaunch.target(1, 12, 12, HOME, true));
        assertEquals(NONE, CoverLaunch.target(1, 12, 12, HOME, false));
        assertEquals(NONE, CoverLaunch.target(1, 12, NONE, HOME, false));
        assertEquals(NONE, CoverLaunch.target(1, 12, 13, HOME, true));
        assertEquals(NONE, CoverLaunch.target(1, NONE, 12, HOME, true));
        assertEquals(NONE, CoverLaunch.target(1, -2, NONE, HOME, false));
        assertEquals(NONE, CoverLaunch.target(1, 1, 1, HOME, true));
        assertEquals(NONE, CoverLaunch.target(1, NONE, NONE, UNAVAILABLE, false));
        assertEquals(1, CoverLaunch.target(1, NONE, NONE, HOME, false));
    }

    @Test public void localAppCanCoverItsOwnHostWithoutWaitingForTv() {
        open(1);
        open(1);
        assertEquals(1, submitted);
        assertEquals(1, recorded);
        assertFalse(launches.busy());
        assertFalse(launches.queueBack(() -> back++));
        assertNull(launches.confirmedLaunch());
        advance(1000);
        assertTrue(replies.isEmpty());
    }

    @Test public void probeRetriesNeverResubmitAndOnlyCurrentReplyCommitsOnce() {
        open(0);
        Object token = launches.pendingLaunch();
        assertNotNull(token);
        advance(700);
        open(12);
        assertEquals(1, submitted);
        assertEquals(1, replies.size());
        assertEquals(0, recorded);
        replies.get(0).accept(false);
        advance(300);
        assertEquals(2, replies.size());
        replies.get(0).accept(true);
        assertEquals(0, recorded);
        replies.get(1).accept(true);
        replies.get(1).accept(true);
        assertEquals(1, recorded);
        assertSame(token, launches.confirmedLaunch());
        assertNull(launches.pendingLaunch());
        advance(CoverLaunch.LIMIT_MS);
        assertEquals(2, replies.size());
        assertEquals(0, failed);
    }

    @Test public void earlyBackOnlyOnceAndOnlyAfterConfirmation() {
        open(12);
        assertTrue(launches.queueBack(() -> {
            assertEquals(1, recorded);
            back++;
        }));
        assertTrue(launches.queueBack(() -> fail("duplicate return")));
        advance(300);
        assertEquals(0, back);
        replies.get(0).accept(true);
        assertEquals(1, back);
        assertNull(launches.confirmedLaunch());
        assertFalse(launches.queueBack(() -> back++));
    }

    @Test public void stalledProbeTimesOutAndLateSuccessCannotAffectNextLaunch() {
        open(0);
        Object old = launches.pendingLaunch();
        assertTrue(launches.queueBack(() -> back++));
        advance(CoverLaunch.LIMIT_MS + 400);
        assertEquals(1, replies.size());
        assertEquals(1, failed);
        assertFalse(launches.busy());
        open(12);
        advance(10);
        assertNotSame(old, launches.pendingLaunch());
        replies.get(0).accept(true);
        assertEquals(0, recorded);
        assertEquals(0, back);
        replies.get(1).accept(true);
        assertEquals(1, recorded);
        assertEquals(0, back);
    }

    @Test public void topologyIsCheckedBeforeSubmissionAndWhenReplyArrives() {
        current = false;
        open(0);
        assertEquals(0, submitted);
        current = true;
        open(0);
        advance(10);
        assertTrue(launches.queueBack(() -> back++));
        current = false;
        replies.get(0).accept(true);
        assertFalse(launches.busy());
        assertEquals(0, recorded);
        assertEquals(0, back);
    }

    @Test public void disconnectDuringBlockedCheckEndsWaitBeforeTimeout() {
        open(12);
        advance(10);
        current = false;
        advance(300);
        assertFalse(launches.busy());
        current = true;
        replies.get(0).accept(true);
        assertEquals(0, recorded);
        assertEquals(1, failed);
    }

    @Test public void leavingPageDiscardsQueuedBackWithoutFailureOrHistory() {
        open(0);
        advance(10);
        assertTrue(launches.queueBack(() -> back++));
        launches.cancel();
        replies.get(0).accept(true);
        advance(CoverLaunch.LIMIT_MS);
        assertEquals(0, back);
        assertEquals(0, failed);
        assertEquals(0, recorded);
        assertNull(launches.pendingLaunch());
        assertNull(launches.confirmedLaunch());
    }

    @Test public void deniedStartLeavesNoPendingRequestOrHistory() {
        assertThrows(SecurityException.class, () -> launches.start(12, false, "org.example.video",
                () -> true, () -> { throw new SecurityException(); },
                (id, pkg, result) -> fail("denied start"), () -> recorded++, () -> failed++,
                () -> fail("must propagate security exception")));
        assertFalse(launches.busy());
        assertEquals(0, recorded);
        open(1);
        assertEquals(1, recorded);
    }
}
