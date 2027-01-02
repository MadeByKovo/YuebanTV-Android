package local.yueban.independent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Run the actual shell guards against local fixtures. Only the input stub can record a key. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class CoverTargetTest {
    private static final int HDMI = 12;
    private static final String APP = "org.example.video";
    private static final String SERVICES = """
        cmd() {
          [ "$*" = "display get-displays" ] || return 1
          case "$SCENARIO" in
            replug) echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL, state ON,
        Display id 112: type EXTERNAL, state ON,' ;;
            virtual) echo 'Display id 12: test type VIRTUAL,' ;;
            *) echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL, state ON,
        Display id 12: type EXTERNAL, state ON,' ;;
          esac
        }
        dumpsys() {
          case "$*" in
            "window policy")
              if [ "$SCENARIO" = locked ]; then echo inputRestricted=true; else echo inputRestricted=false; fi ;;
            device_state)
              if [ "$SCENARIO" = unfolded ]; then
                echo 'mBaseState=Optional[DeviceState{identifier=2, name=OPEN}]'
              else
                echo 'mBaseState=Optional[DeviceState{identifier=0, name=CLOSED}]'
              fi
              if [ "$CONTENT" = 0 ]; then
                echo 'mCommittedState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
                if [ "$SCENARIO" != noOverride ]; then
                  echo 'mOverrideState=Optional[DeviceState{identifier=4, name=CONCURRENT_INNER_DEFAULT}]'
                fi
              else
                echo 'mCommittedState=Optional[DeviceState{identifier=0, name=CLOSED}]'
              fi ;;
            "window displays")
              if [ "$CONTENT" = 0 ]; then
                owner=CoverRemoteActivity; other=12; dialog=mCurrentFocus=null
              else
                owner=HomeActivity; other=0; dialog='mCurrentFocus=Window{9 u0 YuebanCover}'
              fi
              case "$SCENARIO" in
                coverLost) owner=OtherActivity ;;
                coverOverlay) dialog='mCurrentFocus=Window{9 u0 com.android.systemui/.Dialog}' ;;
              esac
              echo 'Display: mDisplayId=1 (organized)'
              echo "mFocusedApp=ActivityRecord{123 u0 local.yueban.android/local.yueban.independent.$owner t10}"
              echo "$dialog"
              # A matching package on the wrong display must never authorize a key.
              echo "Display: mDisplayId=$other (organized)"
              echo 'mFocusedApp=ActivityRecord{234 u0 org.example.video/.Player t12}'
              echo 'mCurrentFocus=Window{345 u0 org.example.video/.Player}'
              app=org.example.video
              case "$SCENARIO" in
                otherApp) app=org.example.video.other ;;
                home) app=local.yueban.android ;;
                settings) app=com.android.settings ;;
              esac
              echo "Display: mDisplayId=$CONTENT (organized)"
              echo "mFocusedApp=ActivityRecord{456 u0 $app/.Player t20}"
              case "$SCENARIO" in
                noFocus) echo 'mCurrentFocus=null' ;;
                overlay) echo 'mCurrentFocus=Window{789 u0 com.android.systemui/.Dialog}' ;;
                *) echo "mCurrentFocus=Window{789 u0 $app/.Player}" ;;
              esac ;;
            *) return 1 ;;
          esac
        }
        input() {
          echo "$*" >> "$EVENTS"
          [ "$SCENARIO" != refused ]
        }
        """;

    private void check(int display, String pkg, int action, String scenario,
                       String expectedReceipt, String expectedEvents) throws Exception {
        String label = scenario + " display=" + display + " action=" + action;
        String command = SamsungCoverInput.command(HDMI, display, pkg, action);
        Path events = Files.createTempFile("cover-target", ".txt");
        try {
            ProcessBuilder shell = new ProcessBuilder("/bin/sh", "-c",
                    SERVICES + PermissionShellOutput.command(command));
            shell.environment().put("CONTENT", String.valueOf(display));
            shell.environment().put("SCENARIO", scenario);
            shell.environment().put("EVENTS", events.toString());
            Process process = shell.redirectErrorStream(true).start();
            String raw = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(label + " " + raw, 0, process.waitFor());
            assertEquals(label, expectedEvents, Files.readString(events));
            if (expectedReceipt == null) {
                assertEquals(label, PermissionShellOutput.FOOTER + "1\n", raw);
                assertThrows(IOException.class, () -> PermissionShellOutput.completed(raw));
            } else {
                assertEquals(label, expectedReceipt, PermissionShellOutput.completed(raw));
            }
        } finally {
            Files.deleteIfExists(events);
        }
    }

    @Test public void foregroundChecksDoNotSendAnyKey() throws Exception {
        check(0, APP, 0, "ok", "OK", "");
        check(0, null, 0, "ok", "OK", "");
        check(HDMI, APP, 0, "ok", "OK", "");
        check(0, null, 0, "settings", "WAIT", "");
    }

    @Test public void confirmedBackGoesToContentOnceAndNeverTheCover() throws Exception {
        check(0, APP, 6, "ok", "OK", "-d 0 keyevent 4\n");
        check(HDMI, APP, 6, "ok", "OK", "-d 12 keyevent 4\n");
    }

    @Test public void directionsAndCenterUseTheExactContentDisplay() throws Exception {
        int[] keys = {19, 20, 21, 22, 23};
        for (int i = 0; i < keys.length; i++) {
            check(HDMI, APP, i + 1, "ok", "OK", "-d 12 keyevent " + keys[i] + "\n");
            check(0, APP, i + 1, "ok", "OK", "-d 0 keyevent " + keys[i] + "\n");
        }
    }

    @Test public void lateAppCommandsNeverHitTheResumedHome() throws Exception {
        for(int action = 1; action <= 6; action++){
            check(0, APP, action, "home", null, "");
            check(HDMI, APP, action, "home", null, "");
        }
        check(0, null, 0, "home", "OK", "");
    }

    private void reject(int display, String scenario) throws Exception {
        check(display, APP, 0, scenario, "WAIT", "");
        check(display, APP, 6, scenario, null, "");
    }

    @Test public void physicalStateAndOutputAreRecheckedForEveryKey() throws Exception {
        for (String scenario : new String[]{"locked", "unfolded", "replug", "virtual"}) {
            reject(0, scenario);
            reject(HDMI, scenario);
        }
        reject(0, "noOverride");
    }

    @Test public void coverAndTargetMustBothOwnTheirWindows() throws Exception {
        for (String scenario : new String[]{"otherApp", "overlay", "noFocus", "coverLost", "coverOverlay"}) {
            reject(0, scenario);
            reject(HDMI, scenario);
        }
        check(HDMI, APP, 1, "otherApp", null, "");
    }

    @Test public void rejectedInputIsNeitherAcknowledgedNorRetried() throws Exception {
        check(0, APP, 6, "refused", null, "-d 0 keyevent 4\n");
        check(HDMI, APP, 5, "refused", null, "-d 12 keyevent 23\n");
    }

    @Test public void invalidOrReservedPackageCannotProduceACommand() {
        for (String pkg : new String[]{null, "", "video", "org..video", "org.example/.Player",
                "org.example'video", "org.example;echo", "org.example\nextra", "org." + "x".repeat(252),
                "local.yueban.android", CoverExtension.PKG, "com.android.settings", "com.android.systemui",
                "com.android.permissioncontroller", "com.sec.android.app.launcher"}) {
            assertFalse(pkg, CoverTarget.application(pkg));
            assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, HDMI, pkg, 0));
            assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, 0, pkg, 6));
        }
    }

    @Test public void noUnboundKeyOrCrossDisplayCommandCanBeConstructed() {
        assertThrows(IOException.class, () -> SamsungCoverInput.command(1, 0, APP, 6));
        assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, 1, APP, 6));
        assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, 13, APP, 6));
        assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, HDMI, null, 6));
        assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, 0, null, 1));
        assertThrows(IOException.class, () -> SamsungCoverInput.command(HDMI, HDMI, APP, 7));
    }
}
