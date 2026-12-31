package io.github.wboat.touchcat.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollMotionTest {
    private val path = ScrollMotion(1000, 1500)

    @Test fun newSwipeMovesOnlyTheReportedPixelsEvenNearAnEdge() {
        path.scroll(0, 8, 1000, 380f, 1420f, null)
        assertFalse(path.sample(999))
        assertTrue(path.sample(1016))
        assertEquals(1416f, path.y, .001f)
        assertTrue(path.sample(1032))
        assertEquals(1412f, path.y, .001f)
        assertFalse(path.sample(1040))
        path.scroll(-4, 0, 1500, 104f, 200f, null)
        assertTrue(path.sample(1550))
        assertEquals(108f, path.x, .001f)
        assertEquals(200f, path.y, .001f)
    }

    @Test fun frequentAndSparseEventsArriveAtTheSameDestination() {
        for (gap in listOf(4, 8, 16, 32, 64)) {
            path.reset()
            var previous = 980f
            for (ms in 0..400) {
                if (ms < 320 && ms % gap == 0) path.scroll(0, gap, 1000L + ms, 430f, 980f, null)
                if (ms % 7 == 0 && path.sample(1000L + ms)) {
                    assertTrue(path.y <= previous)
                    previous = path.y
                }
            }
            assertEquals(660f, path.y, .01f)
            assertEquals(430f, path.x, .01f)
            assertFalse(path.sample(1500))
        }
    }

    @Test fun directionChangeAndCancellationDiscardOutstandingTravel() {
        path.scroll(100, 0, 1000, 500f, 800f, null)
        path.sample(1008)
        val turn = path.x
        path.scroll(-12, 0, 1010, 500f, 800f, null)
        path.sample(1015)
        assertTrue(path.x > turn)
        assertEquals(turn + 12f, path.targetX, .001f)
        path.reset()
        assertFalse(path.sample(1030))
    }

    @Test fun enterASiblingPaneOnceAndKeepItsLocalPositionAcrossBursts() {
        val right = RowBox(640, 400, 360, 880)
        path.scroll(0, 180, 1000, 100f, 100f, right)
        path.sample(1040)
        assertEquals(820f, path.x, .001f)
        assertEquals(660f, path.y, .001f)
        path.scroll(0, -6, 1800, path.x, path.y, right)
        path.sample(1840)
        assertEquals(666f, path.y, .001f)
        path.scroll(0, Int.MIN_VALUE, 1850, path.x, path.y, right)
        path.sample(1960)
        assertEquals(400f + 880f * .92f, path.y, .01f)
    }
}
