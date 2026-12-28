package io.github.wboat.touchcat.engine

import io.github.wboat.touchcat.MotionSettings
import org.junit.Assert.*
import org.junit.Test

class MotionSettingsTest {
    @Test fun independentBoundsAndOldDefaults() {
        assertEquals(MotionSettings(), MotionSettings.decode(floatArrayOf()))
        val saved = MotionSettings(.8f, .9f, .76f, 1.2f, 1.4f, 1.3f)
        assertEquals(saved, MotionSettings.decode(saved.encode()))
        assertEquals(MotionSettings(2.5f, 1f, .5f, 1.5f),
            MotionSettings.decode(floatArrayOf(90f, Float.NaN, 0f, 9f, Float.POSITIVE_INFINITY)))
    }

    @Test fun sensitivityOnlyAffectsDragThresholdOnTheNextPress() {
        val events = mutableListOf<Pair<Int, Long>>()
        val gesture = Gesture(4f, 400) { action, _, _, time -> events.add(action to time) }
        gesture.down(2, 10f, 10f, 100)
        gesture.sensitivity = 2f
        assertTrue(gesture.up(13f, 10f, 160))
        gesture.down(3, 10f, 10f, 200)
        gesture.move(13f, 10f, 208)
        gesture.move(10f, 10f, 212)
        assertFalse(gesture.up(10f, 10f, 216))
        assertEquals(listOf(Gesture.TAP to 160L, Gesture.MOVE to 208L, Gesture.MOVE to 212L,
            Gesture.RELEASE to 216L), events)
    }
}
