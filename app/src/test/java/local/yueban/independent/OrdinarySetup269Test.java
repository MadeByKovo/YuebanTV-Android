package local.yueban.independent;

import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static local.yueban.independent.OrdinarySetupFlow.Screen.*;
import static local.yueban.independent.TvDiagnostics.*;
import static local.yueban.independent.TvDiagnostics.Action.*;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static local.yueban.independent.TvDiagnostics.Tone.*;
import static org.junit.Assert.*;

/** Synthetic observations only. Robolectric supplies Bundle for the recreation cases. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class OrdinarySetup269Test {
    private static OrdinaryChecks reachable() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.lan = s.paired = s.remoteEnabled = s.listening = true;
        s.lanId = "network-a";
        s.pairGeneration = 1;
        s.accessEnabled = s.bound = true;
        return s;
    }

    private static OrdinarySetupFlow start(boolean checks, OrdinaryChecks s) {
        OrdinarySetupFlow f = new OrdinarySetupFlow(checks);
        f.update(s);
        return f;
    }

    private static void inspect(OrdinarySetupFlow f, Id id) {
        assertEquals(CHECKS, f.screen);
        f.inspect(f.report.items.indexOf(f.report.find(id)));
        assertEquals(STEP, f.screen);
        assertEquals(id, f.current);
        assertEquals(id, f.report.selected);
        assertEquals(0, f.focus);
    }

    private static void expect(TvDiagnostics d, Id id, Tone tone, Action primary) {
        Item item = d.find(id);
        assertNotNull(id.name(), item);
        assertEquals(id.name(), tone, item.tone);
        assertEquals(id.name(), primary, item.primary);
    }

    private static OrdinarySetupFlow onAccess(boolean checks) {
        OrdinarySetupFlow f = start(checks, reachable());
        if (checks) inspect(f, PHONE);
        else f.advance();
        assertTrue(f.receiveDirection(true));
        if (checks) inspect(f, ACCESS);
        else f.advance();
        assertEquals(ACCESS, f.current);
        assertEquals(CROSS, f.report.find(ACCESS).primary);
        return f;
    }

    @Test public void unknownInputsNeverClaimSuccessOrFailure() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.coverSupported = s.wirelessSupported = true;
        OrdinarySetupFlow f = start(true, s);
        assertEquals(Id.values().length, f.report.items.size());
        for (Item item : f.report.items) assertEquals(item.id.name(), WAIT, item.tone);
        assertEquals(0, f.report.issues);
        assertEquals(LAN, f.report.selected);
        assertFalse(f.report.online);
    }

    @Test public void optionalFeaturesCanAllBeSkippedWithoutCreatingFaults() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.coverSupported = s.wirelessSupported = true;
        s.lan = s.paired = s.remoteEnabled = s.bound = s.accessEnabled = s.home = false;
        s.developer = s.wirelessOn = s.identity = s.external = s.wired = false;
        s.coverInstalled = s.coverEnabled = false;
        OrdinarySetupFlow f = start(false, s);
        assertEquals(WELCOME, f.screen);
        assertFalse(f.back());
        Id[] tour = { PHONE, ACCESS, HOME, WIRELESS, PAIR, PANEL, HDMI };
        for (Id id : tour) {
            f.focus = 1;
            f.advance();
            assertEquals(STEP, f.screen);
            assertEquals(id, f.current);
            assertEquals(0, f.focus);
            assertNull(f.action(1));
        }
        f.advance();
        assertEquals(RESULTS, f.screen);
        assertEquals(0, f.report.issues);
        TvWizardPage result = f.page();
        assertEquals(0, result.completed);
        assertEquals(tour.length, result.rows.length);
        for (int i = 0; i < tour.length; i++) {
            assertEquals(tour[i].title, result.rows[i][1]);
            assertEquals("", result.rows[i][3]);
        }
    }

    @Test public void olderAndroidSkipsWirelessStepsInBothDirections() {
        OrdinarySetupFlow f = start(false, new OrdinaryChecks());
        for (Id id : new Id[]{ WIRELESS, PAIR, PANEL, COVER }) assertNull(f.report.find(id));
        assertEquals(HOME, f.report.related(HDMI).id);
        Id[] tour = { PHONE, ACCESS, HOME, HDMI };
        for (Id id : tour) {
            f.advance();
            assertEquals(id, f.current);
        }
        f.advance();
        assertEquals(RESULTS, f.screen);
        assertEquals(tour.length, f.page().rows.length);
        for (int i = tour.length - 1; i >= 0; i--) {
            assertTrue(f.back());
            assertEquals(STEP, f.screen);
            assertEquals(tour[i], f.current);
        }
        assertTrue(f.back());
        assertEquals(WELCOME, f.screen);
        assertNull(f.current);
    }

    @Test public void refreshAndExternalSettingsReturnDoNotAdvanceTheTour() {
        OrdinarySetupFlow f = start(false, new OrdinaryChecks());
        f.advance();
        f.advance();
        f.advance();
        assertEquals(HOME, f.current);
        assertEquals(HOME_SETTINGS, f.action(0));
        assertNull(f.action(1));
        assertEquals(RESCAN, f.action(2));
        OrdinaryChecks s = new OrdinaryChecks();
        s.home = true;
        f.update(s);
        f.afterAction(HOME_SETTINGS);
        assertEquals(STEP, f.screen);
        assertEquals(HOME, f.current);
        assertNull(f.action(0));
        assertEquals(HOME_SETTINGS, f.action(1));
        assertEquals(HOME_SETTINGS.label, f.page().second);
        assertEquals(2, f.page().completed);
    }

    @Test public void resultMarksDifferentiateSuccessIssuesAndOptionalSteps() {
        OrdinaryChecks s = reachable();
        s.accessEnabled = true;
        s.bound = false;
        s.home = false;
        s.external = s.wired = true;
        s.resolution = "1920 × 1080";
        OrdinarySetupFlow f = start(false, s);
        f.advance();
        assertTrue(f.receiveDirection(true));
        for (int i = 0; i < 4; i++) f.advance();
        assertEquals(RESULTS, f.screen);
        TvWizardPage page = f.page();
        assertEquals(5, page.completed);
        assertEquals("yes", page.rows[0][3]);
        assertEquals("pending", page.rows[1][3]);
        assertEquals("", page.rows[2][3]);
        assertEquals(s.resolution, page.rows[3][2]);
        assertEquals("yes", page.rows[3][3]);
    }

    @Test public void targetedChecksRetainTheOriginalRowAndBeforeValueWhenFixed() {
        OrdinaryChecks s = reachable();
        s.listening = s.bound = false;
        OrdinarySetupFlow f = start(true, s);
        assertEquals(2, f.report.issues);
        assertEquals(PHONE, f.report.selected);
        f.focus = 8;
        inspect(f, ACCESS);
        Item prior = f.report.find(ACCESS);
        assertEquals(ISSUE, prior.tone);
        s = reachable();
        s.listening = false;
        f.update(s);
        assertEquals(STEP, f.screen);
        assertEquals(TvDiagnostics.Action.TEST_PHONE, f.action(0));
        assertNull(f.action(1));
        f.afterAction(PERMISSION);
        assertEquals(STEP,f.screen);
        assertEquals(ACCESS,f.current);
        assertEquals(TvDiagnostics.Action.TEST_PHONE,f.action(0));
        assertTrue(f.back());
        assertEquals(CHECKS, f.screen);
        assertTrue(f.report.reviewed);
        assertSame(prior, f.report.before);
        assertEquals(ACCESS, f.report.origin);
        assertEquals(ACCESS, f.report.items.get(f.report.index()).id);
        assertEquals(OK, f.report.find(ACCESS).tone);
        assertEquals(1, f.report.issues);
        inspect(f, PHONE);
        assertFalse(f.report.reviewed);
        assertSame(f.report.find(PHONE), f.report.before);
    }

    @Test public void backCancelsSingleCheckWithoutClaimingReview() {
        OrdinarySetupFlow f = start(true, reachable());
        f.inspect(-1);
        f.inspect(f.report.items.size());
        assertEquals(CHECKS, f.screen);
        inspect(f, HOME);
        f.focus = 2;
        assertTrue(f.back());
        assertEquals(0, f.focus);
        assertEquals(CHECKS, f.screen);
        assertFalse(f.report.reviewed);
        assertEquals(HOME, f.report.selected);
        assertFalse(f.back());
    }

    @Test public void checksOpenedFromResultsCanReturnToTheTour() {
        OrdinarySetupFlow f = start(false, reachable());
        for (int i = 0; i < 5; i++) f.advance();
        assertEquals(RESULTS, f.screen);
        f.checks();
        inspect(f, HDMI);
        f.advance();
        assertTrue(f.report.reviewed);
        assertEquals(CHECKS, f.screen);
        assertTrue(f.back());
        assertEquals(RESULTS, f.screen);
        assertFalse(f.targeted);
        f.checks();
        assertFalse(f.report.reviewed);
        assertNull(f.report.before);
        assertNull(f.report.origin);
        assertTrue(f.back());
        assertTrue(f.back());
        assertEquals(HDMI, f.current);
        assertEquals(STEP, f.screen);
    }

    @Test public void missingOptionalRowSafelyReturnsToAvailableChecks() {
        OrdinaryChecks s = reachable();
        s.coverSupported = true;
        OrdinarySetupFlow f = start(true, s);
        inspect(f, COVER);
        f.update(reachable());
        assertEquals(CHECKS, f.screen);
        assertNull(f.report.find(COVER));
        assertEquals(LAN, f.report.selected);
        assertFalse(f.report.reviewed);
    }

    @Test public void onlyPhoneDirectionsWhileTestingPhoneCount() {
        OrdinarySetupFlow f = start(false, reachable());
        assertFalse(f.receiveDirection(true));
        f.advance();
        assertFalse(f.receiveDirection(false));
        assertFalse(f.direction);
        expect(f.report, PHONE, WAIT, MANAGE);
        f.focus = 1;
        assertTrue(f.receiveDirection(true));
        assertEquals(0, f.focus);
        assertEquals(STEP, f.screen);
        assertEquals(PHONE, f.current);
        assertEquals("phoneOK", f.page().kind);
        assertEquals(1, f.page().completed);
        expect(f.report, PHONE, OK, MANAGE);
        assertNull(f.action(0));
        assertEquals(MANAGE, f.action(1));
        f.advance();
        assertFalse(f.receiveDirection(true));
    }

    @Test public void phoneDirectionReturnsToItsReviewOnlyInDiagnostics() {
        OrdinarySetupFlow f = start(true, reachable());
        assertFalse(f.receiveDirection(true));
        inspect(f, PHONE);
        assertFalse(f.receiveDirection(false));
        assertEquals(STEP, f.screen);
        assertTrue(f.receiveDirection(true));
        assertEquals(CHECKS, f.screen);
        assertTrue(f.report.reviewed);
        assertEquals(PHONE, f.report.selected);
        assertEquals(WAIT, f.report.before.tone);
        assertEquals(OK, f.report.find(PHONE).tone);
    }

    @Test public void pausedUnpairedOrUnreachablePhonesCannotPass() {
        OrdinaryChecks s = reachable();
        s.paired = false;
        OrdinarySetupFlow f = start(false, s);
        f.advance();
        expect(f.report, PHONE, WAIT, QR);
        assertFalse(f.receiveDirection(true));
        s = reachable();
        s.remoteEnabled = false;
        f.update(s);
        expect(f.report, PHONE, WAIT, MANAGE);
        assertFalse(f.receiveDirection(true));
        s = reachable();
        s.lan = false;
        f.update(s);
        expect(f.report, LAN, ISSUE, WIFI);
        expect(f.report, PHONE, WAIT, WIFI);
        assertFalse(f.receiveDirection(true));
        s = reachable();
        s.listening = false;
        f.update(s);
        expect(f.report, PHONE, ISSUE, MANAGE);
        assertFalse(f.receiveDirection(true));
        s = reachable();
        s.listening = null;
        f.update(s);
        expect(f.report, PHONE, WAIT, MANAGE);
        assertFalse(f.receiveDirection(true));
    }

    @Test public void networkPairingOrListenerChangesInvalidateBothRemoteTests() {
        OrdinaryChecks network = reachable(), paired = reachable(), lost = reachable();
        OrdinaryChecks paused = reachable(), offline = reachable();
        network.lanId = "network-b";
        paired.pairGeneration++;
        lost.listening = false;
        paused.remoteEnabled = false;
        offline.lan = false;
        for (OrdinaryChecks changed : new OrdinaryChecks[]{ network, paired, lost, paused, offline }) {
            OrdinarySetupFlow f = onAccess(false);
            f.afterAction(CROSS);
            f.answer(true);
            f.update(reachable());
            assertTrue(f.direction);
            assertEquals(Boolean.TRUE, f.cross);
            f.update(changed);
            assertFalse(f.direction);
            assertNull(f.cross);
            f.update(reachable());
            expect(f.report, PHONE, WAIT, MANAGE);
            expect(f.report, ACCESS, OK, PERMISSION);
        }
    }

    @Test public void accessNeedsBindingAndExplicitConfirmationToClaimActualReturn() {
        OrdinaryChecks s = reachable();
        s.bound = s.accessEnabled = false;
        OrdinarySetupFlow f = start(false, s);
        f.advance();
        assertTrue(f.receiveDirection(true));
        f.advance();
        expect(f.report, ACCESS, WAIT, PERMISSION);
        assertEquals(DETAILS, f.action(2));
        s = reachable();
        s.bound = false;
        f.update(s);
        expect(f.report, ACCESS, ISSUE, PERMISSION);
        f.update(reachable());
        expect(f.report, ACCESS, OK, CROSS);
        assertEquals("服务已连接", f.report.find(ACCESS).value);
        f.answer(true);
        assertNull(f.cross);
        f.afterAction(CROSS);
        assertEquals(CONFIRM, f.screen);
        assertNull(f.cross);
        f.answer(true);
        assertEquals(STEP, f.screen);
        assertEquals(Boolean.TRUE, f.cross);
        assertEquals("已确认返回", f.report.find(ACCESS).value);
    }

    @Test public void independentDisplayCannotVerifyGlobalBack() {
        OrdinarySetupFlow f = onAccess(false);
        f.afterAction(CROSS);
        assertEquals(CONFIRM,f.screen);
        OrdinaryChecks next = reachable();
        next.separateScreen = true;
        f.update(next);
        assertEquals(STEP,f.screen);
        assertNotEquals(CROSS,f.report.find(ACCESS).primary);
        assertNotEquals(CROSS,f.report.find(ACCESS).extra);
        assertTrue(f.report.find(ACCESS).body.contains("主机屏幕"));
        f.afterAction(CROSS);
        assertEquals(STEP,f.screen);
        assertNull(f.cross);
    }

    @Test public void remoteEvidenceCannotCarryOverToNewControllerOrNetwork() {
        OrdinaryChecks sender=reachable(), current=reachable();
        assertTrue(current.sameRemote(sender));
        current.pairGeneration++;
        assertFalse(current.sameRemote(sender));
        current=reachable();
        current.lanId="other";
        assertFalse(current.sameRemote(sender));
    }

    @Test public void cancelConfirmationRetainsExistingResultWithoutAcceptingAnotherAnswer() {
        OrdinarySetupFlow f = onAccess(false);
        f.afterAction(CROSS);
        f.answer(true);
        f.afterAction(CROSS);
        f.focus = 1;
        assertTrue(f.back());
        assertEquals(STEP, f.screen);
        assertEquals(0, f.focus);
        f.answer(false);
        assertEquals(Boolean.TRUE, f.cross);
        expect(f.report, ACCESS, OK, CROSS);
    }

    @Test public void failedCrossAppReturnCanBeRetriedWithoutLosingPairing() {
        OrdinarySetupFlow f = onAccess(true);
        f.afterAction(CROSS);
        assertEquals(CONFIRM, f.screen);
        f.answer(false);
        assertEquals(CHECKS, f.screen);
        assertTrue(f.report.reviewed);
        expect(f.report, ACCESS, ISSUE, PERMISSION);
        inspect(f, ACCESS);
        assertEquals(CROSS, f.action(2));
        f.afterAction(f.action(2));
        assertEquals(CONFIRM, f.screen);
        f.answer(true);
        assertEquals(CHECKS, f.screen);
        assertEquals(ISSUE, f.report.before.tone);
        assertEquals(OK, f.report.find(ACCESS).tone);
        assertEquals(Boolean.TRUE, f.cross);
        assertTrue(f.direction);
    }

    @Test public void losingBindingOrNetworkDismissesPendingConfirmation() {
        OrdinarySetupFlow f = onAccess(false);
        f.afterAction(CROSS);
        OrdinaryChecks s = reachable();
        s.bound = false;
        f.update(s);
        assertEquals(STEP, f.screen);
        assertTrue(f.direction);
        f.answer(true);
        assertNull(f.cross);
        f.update(reachable());
        f.afterAction(CROSS);
        assertEquals(CONFIRM, f.screen);
        s = reachable();
        s.lanId = "network-b";
        f.update(s);
        assertEquals(STEP, f.screen);
        assertFalse(f.direction);
        f.answer(true);
        assertNull(f.cross);
    }

    @Test public void recreationKeepsRowAndFocusButDropsConfirmationAndOldProof() {
        OrdinarySetupFlow f = onAccess(true);
        f.afterAction(CROSS);
        f.answer(true);
        inspect(f, ACCESS);
        f.afterAction(CROSS);
        f.focus = 1;
        Bundle saved = new Bundle();
        f.save(saved);
        OrdinarySetupFlow next = new OrdinarySetupFlow(false);
        next.restore(saved);
        next.update(reachable());
        assertEquals(STEP, next.screen);
        assertTrue(next.targeted);
        assertEquals(ACCESS, next.current);
        assertEquals(ACCESS, next.report.selected);
        assertEquals(1, next.focus);
        assertFalse(next.direction);
        assertNull(next.cross);
        assertNull(next.report.before);
        expect(next.report, PHONE, WAIT, MANAGE);
        assertTrue(next.back());
        assertEquals(CHECKS, next.screen);
    }

    @Test public void recreationOfChecksRetainsReturnPathToResults() {
        OrdinarySetupFlow f = start(false, reachable());
        for (int i = 0; i < 5; i++) f.advance();
        f.checks();
        inspect(f, HOME);
        f.back();
        Bundle saved = new Bundle();
        f.save(saved);
        OrdinarySetupFlow next = new OrdinarySetupFlow(false);
        next.restore(saved);
        next.update(reachable());
        assertEquals(CHECKS, next.screen);
        assertEquals(HOME, next.report.selected);
        assertTrue(next.back());
        assertEquals(RESULTS, next.screen);
        assertFalse(next.targeted);
    }

    @Test public void defaultHomeDistinguishesUnknownChooserOtherAndOwned() {
        OrdinaryChecks s = new OrdinaryChecks();
        TvDiagnostics d = start(true, s).report;
        assertEquals("待确认", d.find(HOME).value);
        s.home = false;
        s.homeChooser = true;
        d.update(s, false, null);
        assertEquals("未选择", d.find(HOME).value);
        s.homeChooser = false;
        d.update(s, false, null);
        assertEquals("其他桌面", d.find(HOME).value);
        expect(d, HOME, WAIT, HOME_SETTINGS);
        s.home = true;
        d.update(s, false, null);
        expect(d, HOME, OK, HOME_SETTINGS);
    }

    @Test public void disabledWirelessOverridesStaleConnectedAndReadyStates() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.wirelessSupported = true;
        s.developer = s.wirelessOn = false;
        s.identity = true;
        s.wireless = "connected";
        s.panel = "ready";
        TvDiagnostics d = start(true, s).report;
        expect(d, WIRELESS, WAIT, ABOUT);
        expect(d, PAIR, WAIT, ABOUT);
        expect(d, PANEL, WAIT, ABOUT);
        s.developer = true;
        d.update(s, false, null);
        expect(d, WIRELESS, WAIT, DEBUG);
        expect(d, PAIR, WAIT, DEBUG);
        assertEquals(RESCAN, d.find(PAIR).extra);
        expect(d, PANEL, WAIT, DEBUG);
    }

    @Test public void savedIdentityIsNotAConnectionAndOnlyRecordedPairingOffersStart() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.wirelessSupported = true;
        s.developer = s.wirelessOn = true;
        s.identity = false;
        s.wireless = "unpaired";
        s.panel = "disabled";
        TvDiagnostics d = start(true, s).report;
        expect(d, WIRELESS, OK, DEBUG);
        expect(d, PAIR, WAIT, DEBUG);
        assertEquals(CODE, d.find(PAIR).extra);
        assertNotEquals(START, d.find(PANEL).primary);
        s.identity = true;
        s.wireless = "unknown";
        d.update(s, false, null);
        expect(d, PAIR, WAIT, PROBE);
        assertNotEquals(START, d.find(PANEL).primary);
        s.wireless = "paired";
        d.update(s, false, null);
        expect(d, PAIR, WAIT, PROBE);
        expect(d, PANEL, WAIT, START);
        s.wireless = "disconnected";
        d.update(s, false, null);
        expect(d, PAIR, ISSUE, PROBE);
        s.wireless = "connected";
        d.update(s, false, null);
        expect(d, PAIR, OK, PROBE);
        expect(d, PANEL, WAIT, START);
    }

    @Test public void busyAndStartingDoNotOfferDuplicateListenerLaunch() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.wirelessSupported = true;
        s.wirelessOn = s.identity = true;
        s.wireless = "paired";
        s.panel = "busy";
        TvDiagnostics d = start(true, s).report;
        assertEquals(PANEL, d.selected);
        assertEquals(ISSUE, d.find(PANEL).tone);
        assertNotEquals(START, d.find(PANEL).primary);
        s.panel = "starting";
        d.update(s, false, null);
        expect(d, PANEL, WAIT, RESCAN);
        assertEquals(0, d.issues);
        s.panel = "ready";
        d.update(s, false, null);
        expect(d, PANEL, OK, RESCAN);
        expect(d, HDMI, WAIT, RESCAN);
        assertEquals(WIRELESS, d.related(PAIR).id);
        assertEquals(PAIR, d.related(PANEL).id);
        assertEquals(PANEL, d.related(HDMI).id);
    }

    @Test public void onlyWiredOutputClaimsHdmiIndependentlyOfListener() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.wirelessSupported = true;
        s.external = true;
        s.wired = false;
        s.resolution = "3840 × 2160";
        TvDiagnostics d = start(true, s).report;
        expect(d, HDMI, WAIT, DISPLAY);
        assertNotEquals(s.resolution, d.find(HDMI).value);
        s.wired = true;
        d.update(s, false, null);
        expect(d, HDMI, OK, DISPLAY);
        assertEquals(s.resolution, d.find(HDMI).value);
        assertEquals(WAIT, d.find(PANEL).tone);
    }

    @Test public void optionalCoverRequiresBothInstallationAndActivation() {
        OrdinaryChecks s = new OrdinaryChecks();
        s.coverSupported = true;
        s.coverEnabled = true;
        TvDiagnostics d = start(true, s).report;
        expect(d, COVER, WAIT, UPDATE);
        s.coverInstalled = false;
        d.update(s, false, null);
        expect(d, COVER, ISSUE, UPDATE);
        s.coverInstalled = true;
        s.coverEnabled = false;
        d.update(s, false, null);
        expect(d, COVER, WAIT, UPDATE);
        s.coverEnabled = true;
        d.update(s, false, null);
        expect(d, COVER, OK, UPDATE);
    }
}
