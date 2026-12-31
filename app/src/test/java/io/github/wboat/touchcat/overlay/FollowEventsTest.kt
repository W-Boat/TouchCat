package io.github.wboat.touchcat.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowEventsTest {
    private val history = ScrollHistory()
    private val source = ScrollSource(7, "List", 31)
    private val rows = ScrollReading(first = 3, last = 8, count = 30)
    private val hint = FollowPoint(7, "Button", 1000, 42f, 108f, hint = true)

    @Test fun scrollingPaneIsClippedToTheUsableOverlay() {
        assertEquals(RowBox(40, 0, 180, 650), visibleScrollArea(40, -50, 220, 900, 320, 650))
        assertEquals(RowBox(0, 200, 320, 150), visibleScrollArea(-40, 200, 350, 350, 320, 650))
        assertNull(visibleScrollArea(320, 10, 350, 300, 320, 650))
        assertNull(visibleScrollArea(0, 710, 320, 900, 320, 650))
    }

    @Test fun slidersUseRangeAndDirectionWithoutReadingLabels() {
        val box = RowBox(100, 90, 400, 60)
        val a = requireNotNull(thumbPosition(box, 10f, 90f, 30f, false))
        val b = requireNotNull(thumbPosition(box, 10f, 90f, 30f, true))
        assertTrue(a.first < 230f && b.first > 370f && a.second == 120f)
        assertEquals(600f, a.first + b.first, .01f)
        assertTrue(requireNotNull(thumbPosition(RowBox(20, 10, 60, 240), 0f, 1f, 1f, false)).second < 40f)
        assertNull(thumbPosition(box, 1f, 1f, 1f, false))
        assertNull(thumbPosition(box, 0f, 1f, Float.NaN, false))
        assertNull(thumbPosition(RowBox(0, 0, 40, 40), 0f, 1f, 1f, false))
    }

    @Test fun ageUsesEventTimeAndRejectsImpossibleOrExpiredReports() {
        assertTrue(freshEvent(1000, 1850))
        assertFalse(freshEvent(1000, 1851))
        assertFalse(freshEvent(1001, 1000))
        assertFalse(freshEvent(0, 40))
    }

    @Test fun deletedClickSourceMayBorrowOnlyAVeryRecentMatchingControl() {
        assertTrue(hint.matches(7, "Button", 1090))
        assertTrue(hint.matches(7, "Button", 900))
        assertFalse(hint.matches(7, "Button", 1091))
        assertFalse(hint.matches(7, "Button", 840))
        assertFalse(hint.matches(6, "Button", 1000))
        assertFalse(hint.matches(7, "RadioButton", 1000))
        assertFalse(hint.copy(window = -1).matches(-1, "Button", 1000))
        assertFalse(hint.copy(widget = null).matches(7, null, 1000))
        assertFalse(hint.copy(hint = false).matches(7, "Button", 1000))
    }

    @Test fun coalesceFocusCheckAndClickButKeepRealDoubleTaps() {
        val tap = hint.copy(hint = false, time = 1080)
        assertTrue(tap.repeats(hint))
        assertTrue(tap.copy(time = 1100).repeats(tap))
        assertTrue(hint.copy(time = 1200).repeats(tap))
        assertFalse(tap.copy(time = 1170).repeats(tap))
        assertFalse(tap.copy(window = 1).repeats(hint))
        assertFalse(tap.copy(y = 300f).repeats(hint))
    }

    @Test fun followTheMovingHandleIncludingReversedAndCrossingRanges() {
        val selection = SelectionRange(7, 4, 10)
        assertEquals(9, selection.movingCharacter(null))
        assertEquals(1, SelectionRange(7, 1, 10).movingCharacter(selection))
        assertEquals(13, SelectionRange(7, 4, 14).movingCharacter(selection))
        assertEquals(1, SelectionRange(7, 1, 4).movingCharacter(selection))
        assertEquals(13, SelectionRange(7, 14, 10).movingCharacter(selection))
        assertEquals(3, SelectionRange(7, 10, 3).movingCharacter(null))
        assertEquals(9, SelectionRange(8, 1, 10).movingCharacter(selection))
        assertFalse(SelectionRange(7, -1, 10).valid)
        assertTrue(SelectionRange(7, 3, 3).empty)
    }

    @Test fun waitingForTheViewportRetainsDistanceWithoutSwallowingReversals() {
        assertEquals(34, pendingDistance(18, 16))
        assertEquals(-20, pendingDistance(-20, 0))
        assertEquals(-3, pendingDistance(34, -3))
        assertEquals(Int.MAX_VALUE, pendingDistance(Int.MAX_VALUE, 5))
        assertEquals(Int.MIN_VALUE, pendingDistance(-1, Int.MIN_VALUE))
    }

    @Test fun undefinedAxisDoesNotCreateSidewaysDrift() {
        assertFalse(ScrollReading().hasDelta)
        assertEquals(Motion(0, 70), history.update(source, ScrollReading(deltaY = 70), 1000, 64))
        assertEquals(Motion(-23, 0), history.update(source, ScrollReading(deltaX = -23), 1020, 64))
        assertEquals(Motion(-1, 0), history.update(source, ScrollReading(deltaX = -1, deltaY = 0), 1040, 64))
        assertFalse(ScrollReading(maxY = 90, deltaY = 0).hasDelta)
        assertFalse(rows.copy(deltaY = 0).hasDelta)
    }

    @Test fun firstAbsoluteOnlyReportIsTentativeAndNextFrameCanReverseIt() {
        val first = ScrollReading(y = 450, maxY = 1800)
        assertEquals(Motion(0, 64, true), history.update(source, first, 1000, 64))
        assertEquals(Motion(0, -130), history.update(source, first.copy(y = 320), 1100, 64))
        assertNull(history.update(source, first.copy(y = 112), 1050, 64))
        assertEquals(Motion(0, -20), history.update(source, first.copy(y = 300), 1200, 64))
        assertNull(history.update(source, first.copy(y = 300), 1220, 64))
        history.clear()
        assertEquals(Motion(0, -64, true), history.update(source, first.copy(y = 0), 1300, 64))
    }

    @Test fun indexOnlyListsUseFirstVisibleItemAndBoundLargeJumps() {
        assertEquals(Motion(0, 64, true), history.update(source, rows, 1000, 64))
        assertNull(history.update(source, rows.copy(last = 10), 1100, 64))
        assertEquals(Motion(0, 320), history.update(source, rows.copy(first = 18, last = 22), 1200, 64))
        assertEquals(Motion(0, -320), history.update(source, rows, 1250, 64))
    }

    @Test fun horizontalPagerWithOnlyAnIndexStaysHorizontal() {
        val pager = source.copy(widget = "androidx.viewpager2.widget.ViewPager2")
        assertEquals(Motion(64, 0, true), history.update(pager, rows, 1000, 64))
        assertEquals(Motion(-64, 0), history.update(pager, rows.copy(first = 2), 1150, 64))
        assertEquals(Motion(0, 50), history.update(pager, rows.copy(deltaY = 50), 1200, 64))
    }

    @Test fun distinguishDuplicateFromRepeatedSteadyDeltaAndZeroFinalFrame() {
        val delta = ScrollReading(deltaY = 50)
        assertEquals(Motion(0, 50), history.update(source, delta, 1000, 64))
        assertNull(history.update(source, delta, 1000, 64))
        assertEquals(Motion(0, 50), history.update(source, delta, 1016, 64))
        val absolute = delta.copy(y = 150, maxY = 1900)
        assertEquals(Motion(0, 50), history.update(source, absolute, 1050, 64))
        assertNull(history.update(source, absolute, 1070, 64))
        assertNull(history.update(source, absolute.copy(deltaY = 0), 1100, 64))
        assertTrue(absolute.echoes(absolute.copy(deltaY = 0)))
        assertFalse(absolute.echoes(absolute.copy(y = 153)))
    }

    @Test fun subtreeNeedsRealMovementInTheSameNodeAndWindow() {
        val moved = rows.copy(first = 6, last = 11)
        assertNull(history.update(source, rows, 1000, 64, subtree = true))
        assertNull(history.update(source.copy(window = 8), moved, 1100, 64, subtree = true))
        assertNull(history.update(source.copy(node = 32), moved, 1100, 64, subtree = true))
        assertEquals(Motion(0, 192), history.update(source, moved, 1150, 64, subtree = true))
        assertEquals(Motion(0, -192), history.update(source, rows, 1370, 64, subtree = true))
        assertNull(history.update(source, rows.copy(last = 6), 1600, 64, subtree = true))
        assertNull(history.update(source, moved.copy(count = 42), 1800, 64, subtree = true))
        assertNull(history.update(source, rows.copy(last = 78), 1900, 64, subtree = true))
    }

    @Test fun subtreeSupportsPixelOffsetsAndDoesNotDriftOnAStationaryRedraw() {
        val pixel = ScrollReading(x = 120, maxX = 500)
        assertNull(history.update(source, pixel, 1000, 64, subtree = true))
        assertNull(history.update(source, pixel, 1500, 64, subtree = true))
        assertEquals(Motion(-70, 0), history.update(source, pixel.copy(x = 50), 1700, 64, subtree = true))
        assertNull(history.update(source, pixel, 10000, 64, subtree = true))
        assertEquals(Motion(35, 0), history.update(source, pixel.copy(deltaX = 35), 10100, 64, subtree = true))
    }

    @Test fun staleListsDoNotAccumulateAcrossWindows() {
        for (id in 1..13) {
            assertNull(history.update(source.copy(node = id), rows, 1000, 64, subtree = true))
        }
        assertNull(history.update(source.copy(node = 1), rows.copy(first = 5), 1200, 64, subtree = true))
    }

    @Test fun movingRowsCanResolveASubRowScrollWithoutAnyPixelDelta() {
        val viewport = RowBox(0, 50, 360, 720)
        val first = RowBox(0, 100, 360, 85)
        val second = first.copy(top = 185)
        val old = RowSample(source, viewport, mapOf(21 to first, 22 to second), 1000)
        val moved = old.copy(rows = mapOf(21 to first.copy(top = 72), 22 to second.copy(top = 157)), time = 1100)
        assertEquals(Motion(0, 28), moved.shiftFrom(old))
        assertNull(moved.copy(time = 1500).shiftFrom(old))
        assertNull(moved.copy(viewport = viewport.copy(left = 14)).shiftFrom(old))
        assertNull(moved.copy(source = source.copy(node = 32)).shiftFrom(old))
        assertNull(moved.copy(rows = moved.rows - 21).shiftFrom(old))
        assertNull(moved.copy(rows = moved.rows + (21 to first.copy(top = 72, height = 63))).shiftFrom(old))
        assertNull(moved.copy(rows = moved.rows + (21 to first.copy(top = 69))).shiftFrom(old))
        assertNull(old.copy(time = 1100).shiftFrom(old))
    }
}
