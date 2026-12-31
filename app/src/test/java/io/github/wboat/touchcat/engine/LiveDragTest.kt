package io.github.wboat.touchcat.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDragTest {
    private val drag = LiveDrag(400f, 800f)

    @Test fun grabKeepsItsOffsetThroughSlowFramesAndUp() {
        drag.grab(-19f, 11f)
        assertTrue(drag.needsOffset)
        assertFalse(drag.carryingPet)
        drag.move(215f, 410f, 20, false)
        assertTrue(drag.carryingPet)
        val submitted = drag.revision
        assertFalse(drag.needsOffset)
        drag.move(275f, 474f, 24, false)
        assertTrue(drag.place(submitted, 26, 100f, 196f, 421f, 20f))
        assertEquals(256f, drag.centerX, .001f)
        assertEquals(485f, drag.centerY, .001f)
        drag.end(280f, 480f, false)
        assertFalse(drag.carryingPet)
        assertTrue(drag.place(submitted, 32, 100f, 256f, 485f, 20f))
        assertEquals(261f, drag.centerX, .001f)
        assertFalse(drag.place(drag.revision, 40, 100f, 261f, 491f, 20f))
        drag.move(330f, 365f, 50, false)
        assertFalse(drag.carryingPet)
    }

    @Test fun leadIsBoundedAndStopsOnReversalOrStaleSamples() {
        drag.grab(0f, 0f)
        repeat(3) { drag.move(100f + 12 * it, 144f, 100L + 6 * it, false) }
        fun project(at: Long): Float {
            assertTrue(drag.place(0, at, 100f, 112f, 144f, 26f))
            return drag.centerX
        }
        assertEquals(122f, project(114), .001f)
        assertEquals(130f, project(118), .001f)
        assertEquals(130f, project(122), .001f)
        assertEquals(124f, project(140), .001f)
        drag.move(118f, 144f, 146, false)
        assertEquals(118f, project(146), .001f)
        drag.move(110f, 144f, 154, false)
        drag.move(102f, 144f, 162, false)
        drag.move(110f, 144f, 170, false)
        assertEquals(110f, project(170), .001f)
        drag.end(0f, 0f, true)
        assertEquals(110f, project(171), .001f)
    }

    @Test fun a120HzGripAdvancesOnEvery144HzFrameWithoutDrifting() {
        val start = 1_304_000_000L
        val grip = LiveDrag(1600f, 800f)
        grip.grab(-12f, 0f)
        var sample = 0
        var previous = 0f
        for (frame in 0..144) {
            val ms = frame * 1000.0 / 144
            while (sample * 1000.0 / 120 <= ms) {
                val at = (sample++ * 1000L) / 120
                grip.move(200f + at, 300f, start + at, false)
            }
            assertTrue(grip.place(grip.revision, start + ms.toLong(), 100f, previous, 300f, 22f,
                (ms - ms.toLong()).toFloat()))
            if (frame > 5) {
                assertTrue(grip.centerX - previous in 5.9f..8f)
                assertEquals(188f + ms.toFloat() - 4.2f, grip.centerX, .6f)
            }
            previous = grip.centerX
        }
        grip.end(1200f, 300f, false)
        assertTrue(grip.place(0, start + 1001, 100f, previous, 300f, 22f))
        assertEquals(1188f, grip.centerX, .001f)
    }

    @Test fun estimatesAreBoundedAndDoNotMoveAnUpToDateOrUnrelatedPose() {
        drag.move(395f, 432f, 10, true)
        assertTrue(drag.place(0, 20, 100f, 100f, 400f, 16f))
        assertEquals(116f, drag.centerX, .001f)
        assertFalse(drag.place(drag.revision, 28, 100f, 116f, 400f, 16f))
        drag.reset()
        assertFalse(drag.place(0, 40, 100f, 100f, 400f, 16f))
    }

    @Test fun gripClampsToBodyMarginsEvenOnTinySurfaces() {
        val small = LiveDrag(60f, 50f)
        small.grab(8f, -3f)
        small.move(58f, 2f, 100, false)
        assertTrue(small.place(0, 102, 180f, 15f, 15f, 55f))
        assertEquals(30f, small.centerX, .001f)
        assertEquals(25f, small.centerY, .001f)
    }
}
