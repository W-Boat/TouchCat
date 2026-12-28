package io.github.wboat.touchcat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SizeTest {
    @Test fun appliedWallpaperRetainsItsMediaAndOpacityInEveryMode() {
        val installed = CatSettings(follow = FollowMode.WALLPAPER, wallpaperOpacity = 63,
            wallpaperUri = "content://test/pond", wallpaperVideo = true, cropX = .32f, cropZoom = 1.7f)
        for (mode in FollowMode.entries) {
            val selected = installed.copy(follow = mode)
            val desktop = selected.forWallpaper(true, 1080, 2160, screenOn = true, preview = false)
            assertEquals(installed, desktop)
            assertEquals(63, desktop?.opacity)
            assertEquals(mode, selected.follow)
            assertNull(selected.forWallpaper(false, 1080, 2160, true, false))
            assertNull(selected.forWallpaper(true, 0, 2160, true, false))
            assertNull(selected.forWallpaper(true, 1080, 0, true, false))
        }
    }

    @Test fun drawingWhenCoveredIsOptInSilentAndLimitedToTheInstalledWallpaper() {
        val value = CatSettings(follow = FollowMode.SCROLL, sounds = true, showCursor = true)
        assertNull(value.forWallpaper(false, 1080, 2160, true, false))
        val enabled = value.copy(drawWhenCovered = true)
        assertEquals(enabled.copy(follow = FollowMode.WALLPAPER, sounds = false, showCursor = false,
            powerSaving = true, visits = VisitSettings(mode = VisitMode.OFF)),
            enabled.forWallpaper(false, 1080, 2160, true, false))
        assertEquals(enabled.copy(follow = FollowMode.WALLPAPER), enabled.forWallpaper(true, 1080, 2160, true, false))
        assertNull(enabled.forWallpaper(false, 1080, 2160, true, true))
        assertNull(enabled.forWallpaper(false, 1080, 2160, false, false))
        assertNull(enabled.forWallpaper(true, 1080, 2160, false, false))
    }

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
