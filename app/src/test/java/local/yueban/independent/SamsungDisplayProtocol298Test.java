package local.yueban.independent;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Run the production read-only boundary with synthetic system reports. */
public class SamsungDisplayProtocol298Test {
    private static final String PAIR = """
            Display id 0: DisplayInfo{"inside", displayId 0, type INTERNAL, state OFF}
            Display id 1: type INTERNAL,
            Display id 54: type EXTERNAL, state OFF
            """;
    private static final String MODE = "DeviceState{identifier=4, name=\"CONCURRENT_INNER_DEFAULT\"}";
    private static final String BASE = "mBaseState=Optional[DeviceState{identifier=0, name=\"CLOSED\"}]\n";
    private static final String STATE = BASE+"mOverrideState=Optional.empty\n"
            +"a\nb\nc\nd\ne\nf\ng\nmDeviceStates={4="+MODE+"}\n";
    private static final String ACTIVE = BASE+"mCommittedState=Optional["+MODE+"]\nmOverrideState=Optional["+MODE+"]\n";

    private static String run(String screens, String state, String script) throws Exception {
        assertFalse(script.contains("cmd device_state"));
        assertFalse(script.contains("input -d"));
        ProcessBuilder b = new ProcessBuilder("/bin/sh","-c","""
                cmd(){ [ "$*" = 'display get-displays' ] && printf '%s\\n' "$SCREENS"; }
                dumpsys(){
                    case "$*" in
                        device_state) printf '%s\\n' "$STATE" ;;
                        'window policy') echo inputRestricted=false ;;
                        *) exit 99 ;;
                    esac
                }
                """+script);
        b.environment().put("SCREENS", screens);
        b.environment().put("STATE", state);
        Process process=b.redirectErrorStream(true).start();
        assertTrue(process.waitFor(5,TimeUnit.SECONDS));
        assertEquals(0,process.exitValue());
        return new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
    }

    private static boolean eligible(String screens,String state) throws Exception {
        return SamsungDisplayProtocol.available(54,script->run(screens,state,script));
    }

    @Test public void closedStartAcceptsCompleteDialectEvenBelowOldHeader() throws Exception {
        assertTrue(eligible(PAIR,STATE));
        assertTrue(eligible(PAIR,STATE.replace("\"","")));
        assertFalse(SamsungDisplayProtocol.available(1,script->{throw new AssertionError();}));
    }
    @Test public void reusedOrRenumberedModeNeverAuthorizesOverride() throws Exception {
        assertFalse(eligible(PAIR,STATE.replace("CONCURRENT_INNER_DEFAULT","OPEN")));
        assertFalse(eligible(PAIR,STATE.replace("INNER_DEFAULT","INNER_DEFAULT_ALT")));
        assertFalse(eligible(PAIR,STATE.replace("4","14")));
        assertFalse(eligible(PAIR,STATE.replace("CLOSED","CLOSED_ALT")));
        assertFalse(eligible(PAIR,STATE.replace("identifier=0","identifier=10")));
    }
    @Test public void contradictoryStateOrForeignOverrideWaits() throws Exception {
        assertFalse(eligible(PAIR,STATE+BASE));
        assertFalse(eligible(PAIR,STATE.replace("Optional.empty","Optional["+MODE+"]")));
        assertFalse(eligible(PAIR,STATE.replace("4="+MODE,"4="+MODE+", 4=DeviceState{identifier=4, name=OPEN}")));
        assertFalse(eligible(PAIR,STATE+"mOverrideState=Optional.empty\n"));
    }
    @Test public void missingSourceOrRepurposedPanelDoesNotUseSamsung() throws Exception {
        assertFalse(eligible(PAIR.substring(PAIR.indexOf("Display id 1")),STATE));
        assertFalse(eligible(PAIR.replace("id 1:","id 7:"),STATE));
        assertFalse(eligible(PAIR.replace("1: type INTERNAL","1: type EXTERNAL"),STATE));
        assertFalse(eligible(PAIR.replace("1: type INTERNAL","1: type VIRTUAL"),STATE));
    }
    @Test public void quotedNameAndDuplicateOrAmbiguousOutputCannotGrantControl() throws Exception {
        assertFalse(eligible(PAIR.replace("type EXTERNAL","DisplayInfo{\"fake, type EXTERNAL, tv\", type VIRTUAL"),STATE));
        assertFalse(eligible(PAIR+"Display id 54: type EXTERNAL,\n",STATE));
        assertFalse(eligible(PAIR+"Display id 55: type HDMI,\n",STATE));
        assertTrue(eligible(PAIR+"Display id 10: type VIRTUAL,\n",STATE));
    }
    @Test public void keyDispatchRequiresBothOverrideAndCommittedMode() throws Exception {
        String script="("+SamsungDisplayProtocol.guard(54)+") && echo YES || echo NO";
        assertEquals("YES",run(PAIR,ACTIVE,script));
        assertEquals("NO",run(PAIR,ACTIVE.replaceFirst("CONCURRENT_INNER_DEFAULT","OPEN"),script));
        assertEquals("NO",run(PAIR,ACTIVE.replace("mOverrideState","oldOverrideState"),script));
        assertEquals("NO",run(PAIR,ACTIVE.replace("identifier=4","identifier=14"),script));
    }
}
