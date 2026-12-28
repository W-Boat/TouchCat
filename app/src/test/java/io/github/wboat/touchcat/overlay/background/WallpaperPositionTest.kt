package io.github.wboat.touchcat.overlay.background

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperPositionTest {
    @Test fun fixedIgnoresEveryPage() {
        assertEquals(0.25f, wallpaperPosition(0.25f, 0f, false), 0f)
        assertEquals(1f, wallpaperPosition(1.2f, 0.5f, false), 0f)
        assertEquals(0f, wallpaperPosition(-0.2f, Float.POSITIVE_INFINITY, false), 0f)
    }

    @Test fun scrollingSharesCropBetweenAxisExtremesAndClampsOverscroll() {
        val crop = 0.3f
        assertEquals(crop, wallpaperPosition(crop, 0.5f, true), 0f)
        assertEquals(0f, wallpaperPosition(crop, 0f, true), 0f)
        assertEquals(1f, wallpaperPosition(crop, 1f, true), 0f)
        assertEquals(0f, wallpaperPosition(crop, -0.1f, true), 0f)
        assertEquals(1f, wallpaperPosition(crop, 1.1f, true), 0f)
    }

    @Test fun scrollingInterpolatesLinearlyOnEachSideOfCrop() {
        for (crop in listOf(0f, 0.4f, 0.5f, 0.7f, 1f)) {
            assertEquals(crop, wallpaperPosition(crop, 0.5f, true), 0f)
            assertEquals(crop / 4f, wallpaperPosition(crop, 0.125f, true), 0.00001f)
            assertEquals(crop / 2f, wallpaperPosition(crop, 0.25f, true), 0.00001f)
            assertEquals((3f * crop + 1f) / 4f, wallpaperPosition(crop, 0.625f, true), 0.00001f)
            assertEquals((crop + 1f) / 2f, wallpaperPosition(crop, 0.75f, true), 0.00001f)
        }
    }

    @Test fun scrollingKeepsCropForInvalidPageOrCrop() {
        for (page in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals(0.4f, wallpaperPosition(0.4f, page, true), 0f)
            assertEquals(1f, wallpaperPosition(2f, page, false), 0f)
            assertEquals(0f, wallpaperPosition(-1f, page, false), 0f)
        }
        for (crop in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            for (page in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                assertEquals(page, wallpaperPosition(crop, page, true), 0f)
            }
        }
    }
}
