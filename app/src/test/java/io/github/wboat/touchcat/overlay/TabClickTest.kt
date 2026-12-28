package io.github.wboat.touchcat.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabClickTest {
    private val tap = TabClick(1, 1000)

    @Test fun clockPageAndDelayedFinalPixelStayWithTheTab() {
        tap.select(1000)
        assertTrue(tap.isPageFrame(1178, 2085, 0, 1080, false))
        assertTrue(tap.isPageFrame(1297, 74, 0, 1080, false))
        assertTrue(tap.isPageFrame(1530, 1, 0, 1080, false))
        assertTrue(tap.isPageFrame(1650, 0, 0, 1080, true))
        assertFalse(tap.isPageFrame(1960, 25, 0, 1080, true))
    }

    @Test fun verticalSwipesFollowEvenImmediatelyAfterSelection() {
        tap.select(1010)
        assertFalse(tap.isPageFrame(1020, 0, 1, 1080, false))
        assertFalse(tap.isPageFrame(1030, 0, -80, 1080, true))
        assertFalse(tap.isPageFrame(1100, 25, 400, 1080, false))
    }

    @Test fun ordinaryClicksDoNotDisableHorizontalScrolling() {
        assertFalse(tap.isPageFrame(1025, -30, 0, 1080, false))
        assertTrue(tap.isPageFrame(1196, -1080, 0, 1080, false))
        assertTrue(tap.isPageFrame(1510, -46, 0, 1080, false))
        assertFalse(tap.isPageFrame(1910, 15, 0, 1080, false))
    }

    @Test fun tabMayBeSelectedBeforeTheClickIsPosted() {
        tap.select(940)
        assertTrue(tap.isPageFrame(1180, 34, 0, 1080, false))
        assertFalse(tap.isPageFrame(1182, 0, -28, 1080, false))
    }

    @Test fun staleSelectionsCannotTurnIndependentSwipesIntoTabAnimations() {
        tap.select(890)
        assertFalse(tap.isPageFrame(1180, 34, 0, 1080, false))
        assertFalse(tap.isPageFrame(950, 1080, 0, 1080, true))
    }

    @Test fun delayedFullPageAfterSelectionDoesNotPullTheCatToTheEdge() {
        assertTrue(tap.select(1000))
        assertTrue(tap.isPageFrame(1785, 1040, 0, 1080, false))
        assertTrue(tap.isPageFrame(2220, 40, 0, 1080, false))
        assertFalse(tap.isPageFrame(2260, 1080, 0, 1080, false))
    }

    @Test fun slowPageExceptionRequiresASelectionAndHorizontalPageGeometry() {
        assertFalse(tap.select(1220))
        assertFalse(tap.isPageFrame(1850, -1080, 0, 1080, false))
        assertTrue(tap.select(1020))
        assertFalse(tap.isPageFrame(1850, -580, 0, 1080, false))
        assertFalse(tap.isPageFrame(1851, -1080, 100, 1080, false))
        assertTrue(tap.isPageFrame(1930, -2160, 0, 1080, false))
    }
}
