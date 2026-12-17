package local.yueban.independent;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class SharedHdmiPairingTest {
    @Test public void requiresExactAcknowledgementLine() {
        assertEquals("ready", SharedHdmiPairing.parseReadiness("log\r\nYUEBAN_SHARED_PANEL_READY\r\n"));
        assertEquals("waiting", SharedHdmiPairing.parseReadiness("echo YUEBAN_SHARED_PANEL_READY"));
    }

    @Test public void distinguishesRc4OwnershipFromSuccess() {
        assertEquals("busy", SharedHdmiPairing.parseReadiness("YUEBAN_SHARED_PANEL_BUSY\n"));
    }

    @Test public void missingAcknowledgementKeepsPairingInWaitingState() {
        assertEquals("waiting", SharedHdmiPairing.parseReadiness(""));
    }
}
