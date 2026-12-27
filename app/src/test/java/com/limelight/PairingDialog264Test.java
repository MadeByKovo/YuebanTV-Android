package com.limelight;

import android.app.AlertDialog;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@LooperMode(LooperMode.Mode.PAUSED)
public class PairingDialog264Test {
    private void checkExit(String action) {
        PcView host = Robolectric.buildActivity(PcView.class).get();
        PairingAttempt attempt = PairingAttempt.begin(action);
        AtomicInteger aborted = new AtomicInteger();
        assertTrue(attempt.attach(aborted::incrementAndGet));
        ReflectionHelpers.setField(host, "pairing", attempt);
        try {
            if ("finish".equals(action)) host.finish();
            else if ("destroy".equals(action)) host.onDestroy();
            else {
                ReflectionHelpers.callInstanceMethod(host, "showMaterialPin",
                        ClassParameter.from(String.class, "PC"), ClassParameter.from(String.class, "1234"));
                AlertDialog pin = ReflectionHelpers.getField(host, "pinDialog");
                assertTrue(pin.isShowing());
                if ("button".equals(action)) pin.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
                else pin.cancel();
                shadowOf(Looper.getMainLooper()).idle();
                assertFalse(pin.isShowing());
            }
            if (!"destroy".equals(action)) assertTrue(host.isFinishing());
            assertEquals(1, aborted.get());
            assertFalse(attempt.active());
            assertNull(PairingAttempt.begin(action));
            assertNull(shadowOf(host).getNextStartedActivity());
        } finally {
            attempt.release();
        }
    }
    @Test public void negativeButtonAbortsPairing() { checkExit("button"); }
    @Test public void dismissAbortsPairing() { checkExit("back"); }
    @Test public void finishBeforePinStopsWaiting() { checkExit("finish"); }
    @Test public void destructionBeforePinStopsWaiting() { checkExit("destroy"); }
}
