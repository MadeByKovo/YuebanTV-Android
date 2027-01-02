package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercise the production watch loop and exit trap against local, simulated shell services. */
public class SamsungWatch299Test {
    private static final String OVERRIDE =
            "mOverrideState=Optional[DeviceState{identifier=4, name='CONCURRENT_INNER_DEFAULT', "
            + "app_accessible=true, cancel_when_requester_not_on_top=true}]";
    private static final String CLOSED = "mBaseState=Optional[DeviceState{identifier=0, name='CLOSED'}]"
            + "\nFoldingSensorPolicy:\n  mLidOpen=false\n  mBaseState=0\n";
    private static final String OPEN = "mBaseState=Optional[DeviceState{identifier=3, name='OPENED'}]"
            + "\nFoldingSensorPolicy:\n  mLidOpen=true\n  mBaseState=3\n";

    private static String watch(String base, String current, String last, boolean own) throws Exception {
        String setup = SamsungDisplayProtocol.WATCH.substring(0,
                SamsungDisplayProtocol.WATCH.indexOf(SamsungDisplayProtocol.PRECHECK));
        assertTrue(SamsungDisplayProtocol.COLD_WATCH.startsWith(setup));
        String precheck = SamsungDisplayProtocol.PRECHECK;
        String verify = precheck.substring(precheck.indexOf("verify(){"), precheck.indexOf("returned=0"));
        String script = """
                cmd(){ [ "$*" = "device_state state reset" ] || exit 90; echo reset; }
                dumpsys(){ [ "$*" = device_state ] || exit 91; printf '%s\\n' "$LAST"; }
                phone(){ printf '%s\\n' "$CURRENT"; }
                sleep(){ :; }
                check(){ return 0; }
                windows(){ echo observed; return 1; }
                """ + setup + SamsungDisplayProtocol.bind(verify, 59, "")
                + "own=$OWN\n" + SamsungDisplayProtocol.WATCH_LOOP + "exit 0\n";
        Path dir = Files.createTempDirectory("watch299-");
        try {
            ProcessBuilder builder = new ProcessBuilder("/bin/sh", "-c", script, "watch", dir.toString());
            builder.environment().put("OWN", own ? "1" : "0");
            builder.environment().put("CURRENT", base + current);
            builder.environment().put("LAST", last);
            Process process = builder.redirectErrorStream(true).start();
            try {
                assertTrue(process.waitFor(5, TimeUnit.SECONDS));
                String reply = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                assertEquals(reply, 0, process.exitValue());
                assertFalse(Files.exists(dir));
                return reply;
            } finally {
                process.destroyForcibly();
            }
        } finally {
            Files.deleteIfExists(dir);
        }
    }

    @Test public void exactOwnedModeSurvivesPollAndResetsOnceOnExit() throws Exception {
        for (String value : List.of(OVERRIDE, OVERRIDE.replace("'", "\""), OVERRIDE.replace("'", ""))) {
            assertEquals("observed\nreset", watch(CLOSED, value, value, true));
        }
    }

    @Test public void malformedForeignOrRepeatedOverrideStopsAndNeverResets() throws Exception {
        for (String value : List.of(OVERRIDE.replace("=4,", "=14,"), OVERRIDE.replace("DEFAULT", "DEFAULT_ALT"),
                OVERRIDE.replace("DEFAULT'", "DEFAULT\""), OVERRIDE + "\n" + OVERRIDE,
                "mOverrideState=Optional.empty", "")) {
            assertEquals("", watch(CLOSED, value, value, true));
        }
    }

    @Test public void cleanupRechecksBothOwnershipAndLastOverride() throws Exception {
        assertEquals("observed", watch(CLOSED, OVERRIDE, OVERRIDE, false));
        assertEquals("observed", watch(CLOSED, OVERRIDE, OVERRIDE.replace("=4,", "=14,"), true));
    }

    @Test public void unfoldStopsBeforeWindowPollAndCleansUpOwnOverride() throws Exception {
        assertEquals("reset", watch(OPEN, OVERRIDE, OVERRIDE, true));
        assertEquals("", watch(OPEN, OVERRIDE, "mOverrideState=Optional.empty", true));
    }
}
