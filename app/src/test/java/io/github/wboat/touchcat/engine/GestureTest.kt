package io.github.wboat.touchcat.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureTest {
    private val actions = mutableListOf<Int>()
    private var lastX = 0f
    private var lastY = 0f
    private val input = Gesture(8f, 500L) { action, x, y, _ ->
        actions.add(action)
        lastX = x
        lastY = y
    }

    @Test fun tapAfterJitter() {
        input.down(3, 40f, 55f, 0)
        input.move(43f, 53f, 20)
        assertTrue(actions.isEmpty())
        assertTrue(input.up(40f, 55f, 100))
        assertEquals(listOf(Gesture.TAP), actions)
        assertEquals(-1, input.pointer)
    }

    @Test fun dragDoesNotTriggerTapOrYarn() {
        input.down(4, 0f, 0f, 10)
        input.move(80f, 50f, 40)
        input.hold(510)
        assertEquals(80f, lastX, 0f)
        assertEquals(50f, lastY, 0f)
        assertFalse(input.up(80f, 50f, 550))
        assertEquals(listOf(Gesture.MOVE, Gesture.RELEASE), actions)
    }

    @Test fun holdRollsBallAndReleasesOnce() {
        input.down(0, 80f, 80f, 0)
        input.hold(499)
        assertTrue(actions.isEmpty())
        input.hold(500)
        input.move(120f, 80f, 800)
        assertFalse(input.up(120f, 80f, 850))
        input.cancel(900)
        assertEquals(listOf(Gesture.YARN, Gesture.MOVE, Gesture.RELEASE), actions)
    }

    @Test fun cancelDoesNotFling() {
        input.down(2, 50f, 80f, 10)
        input.move(55f, 83f, 600)
        input.cancel(800)
        input.hold(900)
        assertFalse(input.up(55f, 83f, 910))
        assertEquals(listOf(Gesture.YARN, Gesture.MOVE, Gesture.CANCEL), actions)
    }

    @Test fun selectedYarnStartsOnDownWithoutLongPress() {
        input.allowYarn = false
        input.down(2, 50f, 80f, 10, yarnToy = true)
        input.hold(650)
        input.move(98f, 80f, 660)
        input.up(98f, 80f, 670)
        assertEquals(listOf(Gesture.YARN, Gesture.MOVE, Gesture.RELEASE), actions)
    }

    @Test fun yarnDisabledKeepsDrag() {
        input.allowYarn = false
        input.down(2, 50f, 80f, 10)
        input.hold(590)
        input.move(10f, 80f, 640)
        input.up(10f, 80f, 680)
        assertEquals(listOf(Gesture.MOVE, Gesture.RELEASE), actions)
    }
}
