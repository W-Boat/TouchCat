package io.github.wboat.touchcat

import org.junit.Assert.assertEquals
import org.junit.Test

class SizeTest {
    @Test fun independentOpacityForAllFourTargets() {
        var value = CatSettings()
        for ((i, mode) in FollowMode.entries.withIndex()) {
            value = value.copy(follow = mode).withOpacity(25 + 15 * i)
        }
        for ((i, mode) in FollowMode.entries.withIndex()) {
            assertEquals(25 + 15 * i, value.copy(follow = mode).opacity)
        }
        assertEquals(10, value.withOpacity(-5).opacity)
        assertEquals(100, value.withOpacity(101).opacity)
    }

    @Test fun preservesEveryPresetAndFractionalAdjustment() {
        for ((index, scale) in listOf(.55f, .78f, 1.16f).withIndex()) {
            assertEquals(scale, savedCatSize(null, index) * .0078f, .00001f)
        }
        assertEquals(112.875f, savedCatSize(112.875f, 1), 0f)
    }

    @Test fun sanitizesDamagedOrUnsupportedValues() {
        assertEquals(100f, savedCatSize(Float.NaN, -1), 0f)
        assertEquals(100f, savedCatSize(Float.NEGATIVE_INFINITY, null), 0f)
        assertEquals(50f, savedCatSize(0f, 2), 0f)
        assertEquals(180f, savedCatSize(300f, 0), 0f)
    }
}
