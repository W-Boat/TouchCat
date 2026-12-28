package io.github.wboat.touchcat.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameInputTest {
    @Test fun preservesReversalsSignedScrollAndReleaseAcrossBatches() {
        val buffer = FrameInput()
        val actions = listOf(Gesture.TRACK, Gesture.YARN, Gesture.MOVE, Gesture.MOVE, Gesture.RELEASE,
            Gesture.SCROLL, Gesture.CHASE_TAP, Gesture.CANCEL)
        var received = 0
        val sink = FrameInput.Sink { action, x, y, time ->
            assertEquals(actions[received % actions.size], action)
            assertEquals(if (received % 2 == 0) 125f else 50f, x, 0f)
            assertEquals(-received.toFloat(), y, 0f)
            assertEquals(5_000_000_000L + received / 2, time)
            received++
        }
        repeat(201) { i ->
            if (buffer.full) buffer.drain(sink)
            buffer.add(actions[i % actions.size], if (i % 2 == 0) 125f else 50f, -i.toFloat(), 5_000_000_000L + i / 2)
        }
        buffer.drain(sink)
        buffer.drain(sink)
        assertTrue(buffer.empty)
        assertEquals(201, received)
    }
}
