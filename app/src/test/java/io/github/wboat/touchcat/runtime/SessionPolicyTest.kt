package io.github.wboat.touchcat.runtime

import io.github.wboat.touchcat.runtime.ScrollReconnect.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPolicyTest {
    @Test fun notificationStopAlwaysStopsAndOtherActionsNeedALiveSession() {
        for (started in listOf(false, true)) {
            assertTrue(NotificationAction.shouldStop("io.github.wboat.touchcat.STOP", started, true))
            for (action in listOf("PAUSE", "RESUME", "INVITE")) {
                assertEquals(!started, NotificationAction.shouldStop("io.github.wboat.touchcat.$action", started, true))
            }
            assertFalse(NotificationAction.shouldStop(null, started, true))
        }
    }

    @Test fun revokedOverlayBlocksCommandsAndBothTypesOfRestart() {
        for (started in listOf(false, true)) {
            for (action in listOf(null, NotificationAction.RESUME, NotificationAction.INVITE, NotificationAction.PAUSE)) {
                assertTrue(NotificationAction.shouldStop(action, started, false))
            }
        }
        for (boot in listOf(false, true)) {
            assertFalse(canRestoreSession(123, false, boot, true, 5, 6) { error("must not query exit history") })
        }
    }

    @Test fun bootPreferenceAloneNeverRestoresAStoppedOrPausedSession() {
        for (boot in listOf(false, true)) {
            assertFalse(canRestoreSession(0, true, boot, true, 5, 6) { error("no session") })
        }
    }

    @Test fun bootOptInIsCheckedAgainButStickyRestartDoesNotRequireIt() {
        assertTrue(canRestoreSession(123, true, true, true, 5, 6) { 0 })
        assertFalse(canRestoreSession(123, true, true, false, 5, 6) { error("boot disabled") })
        assertTrue(canRestoreSession(123, true, false, false) { 0 })
    }

    @Test fun taskManagerStopBlocksRebootEvenWhenExitHistoryIsEmpty() {
        assertFalse(canRestoreSession(123, true, true, true, -1, 6) { 0 })
        assertFalse(canRestoreSession(123, true, true, true, -1, 0) { 0 })
        assertFalse(canRestoreSession(123, true, true, true, -1, -1) { 0 })
    }

    @Test fun shutdownProofIsOnlyValidOnTheVeryNextBoot() {
        assertTrue(canRestoreSession(123, true, true, true, 0, 1) { 0 })
        for (count in listOf(-1, 4, 5, 7)) {
            assertFalse(canRestoreSession(123, true, true, true, 5, count) { error("stale proof") })
        }
    }

    @Test fun blockingExitOnlyVetoesSessionsThatHadAlreadyStarted() {
        assertTrue(canRestoreSession(123, true, true, true, 5, 6) { 122 })
        assertFalse(canRestoreSession(123, true, true, true, 5, 6) { 123 })
        assertFalse(canRestoreSession(123, true, false, false) { 124 })
    }

    @Test fun shortDisconnectRecoversOnceAndAnotherDisconnectHasItsOwnDeadline() {
        val link = ScrollReconnect()
        assertEquals(Result.IDLE, link.update(true, false, true, 1))
        assertEquals(Result.WAIT, link.update(true, false, false, 100))
        assertEquals(Result.RECOVERED, link.update(true, false, true, 15_099))
        assertEquals(Result.IDLE, link.update(true, false, true, 15_100))
        assertEquals(Result.WAIT, link.update(true, false, false, 16_000))
        assertEquals(Result.RECOVERED, link.update(true, false, true, 30_999))
    }

    @Test fun repeatedRefreshesAndLateReconnectCannotExtendTheDeadline() {
        for (connected in listOf(false, true)) {
            val link = ScrollReconnect()
            assertEquals(Result.WAIT, link.update(true, false, false, 0))
            assertEquals(Result.WAIT, link.update(true, false, false, 14_999))
            assertEquals(Result.EXPIRED, link.update(true, false, connected, 15_000))
            assertEquals(Result.EXPIRED, link.update(true, false, true, 16_000))
        }
    }

    @Test fun pauseCancelsTimeoutAndResumeStartsAFreshWait() {
        val link = ScrollReconnect()
        assertEquals(Result.WAIT, link.update(true, false, false, 0))
        assertEquals(Result.IDLE, link.update(true, true, false, 100))
        assertEquals(Result.IDLE, link.update(true, true, false, 20_000))
        assertEquals(Result.WAIT, link.update(true, false, false, 30_000))
        assertEquals(Result.RECOVERED, link.update(true, false, true, 31_000))
    }

    @Test fun stopOrLeavingScrollDiscardsPendingRecovery() {
        val link = ScrollReconnect()
        link.update(true, false, false, 0)
        link.reset()
        assertEquals(Result.IDLE, link.update(true, false, true, 30_000))
        link.update(true, false, false, 31_000)
        assertEquals(Result.IDLE, link.update(false, false, false, 32_000))
        assertEquals(Result.IDLE, link.update(true, false, true, 70_000))
    }
}
