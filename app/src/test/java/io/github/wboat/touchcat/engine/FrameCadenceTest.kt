package io.github.wboat.touchcat.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameCadenceTest {
    @Test fun syncTracksChangesEvenWhileSleepingOrVisiting() {
        for (hz in listOf(60, 120, 90, 144, 165, 60)) {
            assertEquals(hz.toDouble(), frameCadence(hz, 240, true, 0, 2, true, true), 0.0)
        }
        assertTrue(requestHighRate(240, true, 0, 2))
    }

    @Test fun explicitTargetOverridesIdleAndRespectsDisplay() {
        for (limit in listOf(30, 45, 60, 90, 120, 144, 165)) {
            for (hz in listOf(60, 120, 165)) {
                assertEquals(minOf(limit, hz).toDouble(), frameCadence(hz, 240, false, limit, 2, false, true), 0.0)
            }
            assertEquals(limit > 30, requestHighRate(240, false, limit, 2))
        }
    }

    @Test fun systemProtectionAlwaysWins() {
        for (cap in listOf(10, 20, 30)) for (sync in listOf(false, true)) {
            assertEquals(cap.toDouble(), frameCadence(120, cap, sync, 120, 0, false, false), 0.0)
            assertFalse(requestHighRate(cap, sync, 120, 0))
        }
    }

    @Test fun automaticTransitionsUseWholeVsyncIntervals() {
        for ((hz, fps) in listOf(60 to 60, 90 to 45, 120 to 60, 144 to 48, 165 to 55)) {
            assertEquals(fps.toDouble(), frameCadence(hz, 240, false, 0, 1, false, false), 0.0)
        }
        assertEquals(22.5, frameCadence(90, 240, false, 0, 2, false, false), 0.0)
        assertEquals(10.0, frameCadence(120, 240, false, 0, 2, false, true), 0.0)
        assertTrue(requestHighRate(240, false, 0, 1))
        assertFalse(requestHighRate(240, false, 0, 2))
    }
}
