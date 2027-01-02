package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Replay the Samsung report format through the production read-only shell queries. */
public class SamsungFoldState299Test {
    private static final String CLOSED = "DeviceState{identifier=0, name='CLOSED', "
            + "app_accessible=false, cancel_when_requester_not_on_top=false}";
    private static final String MODE = "DeviceState{identifier=4, name='CONCURRENT_INNER_DEFAULT', "
            + "app_accessible=true, cancel_when_requester_not_on_top=true}";
    private static final String BASE = "mBaseState=Optional[" + CLOSED + "]";
    private static final String COMMITTED = "mCommittedState=Optional[" + CLOSED + "]";
    private static final String EMPTY = "mOverrideState=Optional.empty";
    private static final String HEADER = COMMITTED + "\n" + BASE + "\n" + EMPTY
            + "\nmDeviceStates={0=" + CLOSED + ", 4=" + MODE + "}\n";
    private static final String SENSOR = """
            DeviceStatePolicy
              FoldingSensorPolicy:
                mLidOpen=false
                mBaseState=0
            """;
    private static final String IDLE = HEADER + SENSOR;
    private static final String ACTIVE = IDLE.replace(COMMITTED, "mCommittedState=Optional[" + MODE + "]")
            .replace(EMPTY, "mOverrideState=Optional[" + MODE + "]");
    private static final String SERVICES = """
            cmd(){
              [ "$*" = 'display get-displays' ] || exit 70
              echo 'Display id 0: type INTERNAL, state OFF
            Display id 1: type INTERNAL, state ON
            Display id 59: type EXTERNAL, state ON'
            }
            dumpsys(){
              case "$*" in
                device_state) printf '%s' "$STATE" ;;
                'window policy') echo inputRestricted=false ;;
                'window displays') echo 'Display: mDisplayId=0 (organized)
              mSleeping=true
              mCurrentFocus=null
              mFocusedApp=null
                * Task{abb #105 type=home U=0 visible=true mode=fullscreen sz=1}
                  * ActivityRecord{ccd u0 com.sec.android.app.launcher/.activities.LauncherActivity t105}
            Display: mDisplayId=1 (organized)
              mCurrentFocus=Window{aac u0 local.yueban.android/local.yueban.independent.HomeActivity}
              mFocusedApp=ActivityRecord{aac u0 local.yueban.android/local.yueban.independent.HomeActivity t207}' ;;
                *) exit 71 ;;
              esac
            }
            """;

    private static String run(String state, String script) throws Exception {
        assertFalse(script.contains("cmd device_state") || script.contains("input -") || script.contains("am start"));
        ProcessBuilder builder = new ProcessBuilder("/bin/sh", "-c", SERVICES + script);
        builder.environment().put("STATE", state);
        Process process = builder.redirectErrorStream(true).start();
        try {
            assertTrue(process.waitFor(5, TimeUnit.SECONDS));
            String reply = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            assertEquals(reply, 0, process.exitValue());
            return reply;
        } finally {
            process.destroyForcibly();
        }
    }

    private static boolean available(String state) throws Exception {
        return SamsungDisplayProtocol.available(59, script -> run(state, script));
    }

    private static void check(String script, String state, boolean allowed) throws Exception {
        assertEquals(allowed ? "YES" : "NO", run(state, "(" + script + ") && echo YES || echo NO"));
    }

    @Test public void singleQuotedNamesWorkWithoutSensorSection() throws Exception {
        assertTrue(available(HEADER));
        check(SamsungDisplayProtocol.folded(), HEADER, true);
    }

    @Test public void sensorNumberDoesNotDuplicateOrReplaceStructuredBase() throws Exception {
        String legacy = HEADER.replace("'", "\"");
        assertTrue(available(legacy));
        assertTrue(available(legacy + SENSOR));
        String missing = IDLE.replace(BASE, "");
        assertFalse(available(missing));
        check(SamsungDisplayProtocol.folded(), missing, false);
    }

    @Test public void conflictingSensorOrUnscopedNumberDoesNotConfirmFold() throws Exception {
        for (String tail : List.of(SENSOR.replace("mBaseState=0", "mBaseState=2"), "mBaseState=0\n",
                SENSOR + SENSOR, SENSOR.replace("mBaseState", "AnotherPolicy:\n  mBaseState"))) {
            assertFalse(available(HEADER + tail));
            check(SamsungDisplayProtocol.folded(), HEADER + tail, false);
            check(SamsungDisplayProtocol.guard(59), ACTIVE.replace(SENSOR, tail), false);
        }
    }

    @Test public void completeReportAllowsAutomaticEntryAndVerifiedManualHandoff() throws Exception {
        assertTrue(available(IDLE));
        check(SamsungDisplayProtocol.folded(), IDLE, true);
        List<String> events = new ArrayList<>();
        String result = SamsungDisplayProtocol.prepareManual(59, script -> {
            events.add("read");
            return run(IDLE, script);
        }, () -> events.add("release"), events::add);
        assertEquals(List.of("read", "read", "release"), events);
        assertEquals("samsung 105", result);
    }

    @Test public void malformedDelimitersCannotAuthorizeClosedOrConcurrentMode() throws Exception {
        for (String name : List.of("'CLOSED\"", "\"CLOSED'", "'CLOSED", "CLOSED\"")) {
            String bad = IDLE.replace(BASE, BASE.replace("'CLOSED'", name));
            assertFalse(name, available(bad));
            check(SamsungDisplayProtocol.folded(), bad, false);
        }
        for (String name : List.of("'CONCURRENT_INNER_DEFAULT\"", "\"CONCURRENT_INNER_DEFAULT'",
                "CONCURRENT_INNER_DEFAULT'", "\"CONCURRENT_INNER_DEFAULT")) {
            assertFalse(name, available(IDLE.replace("'CONCURRENT_INNER_DEFAULT'", name)));
            check(SamsungDisplayProtocol.guard(59), ACTIVE.replace("'CONCURRENT_INNER_DEFAULT'", name), false);
        }
    }

    @Test public void numericSensorCannotRescueUnfoldedOrRepeatedStructuredBase() throws Exception {
        String open = "mBaseState=Optional[DeviceState{identifier=2, name='OPEN'}]";
        for (String base : List.of(open, BASE + "\n" + BASE, BASE + "\n" + open)) {
            String bad = IDLE.replace(BASE, base);
            assertFalse(base, available(bad));
            check(SamsungDisplayProtocol.folded(), bad, false);
            check(SamsungDisplayProtocol.guard(59), ACTIVE.replace(BASE, base), false);
        }
    }

    @Test public void foreignOverrideBlocksReadinessAndManualRelease() throws Exception {
        String foreign = IDLE.replace(EMPTY, "mOverrideState=Optional[" + CLOSED + "]");
        assertFalse(available(foreign));
        List<String> messages = new ArrayList<>();
        assertEquals("", SamsungDisplayProtocol.prepareManual(59, script -> run(foreign, script),
                () -> { fail("unexpected launcher release"); return false; }, messages::add));
        assertEquals(List.of("副屏入口未通过，未确认显示状态覆盖已解除"), messages);
    }

    @Test public void activeGuardRequiresBothCommittedAndOverrideToMatch() throws Exception {
        String guard = SamsungDisplayProtocol.guard(59);
        check(guard, ACTIVE, true);
        check(guard, IDLE, false);
        for (String field : List.of("mCommittedState", "mOverrideState")) {
            String row = field + "=Optional[" + MODE + "]";
            check(guard, ACTIVE.replace(row, field + "=Optional[" + CLOSED + "]"), false);
            check(guard, ACTIVE.replace(row, row + "\n" + row), false);
            check(guard, ACTIVE.replace(row, row.replace("DEFAULT'", "DEFAULT\"")), false);
        }
    }
}
