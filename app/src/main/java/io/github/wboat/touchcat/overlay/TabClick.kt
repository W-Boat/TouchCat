package io.github.wboat.touchcat.overlay

import kotlin.math.abs

/** Distinguish the horizontal animation of a clicked tab from an independent scroll. */
internal class TabClick(val window: Int, private val time: Long) {
    private var selected = false
    private var lastPageFrame: Long? = null
    private var travel = 0L

    fun select(at: Long): Boolean {
        // Views may set their selected state in the handler before View.performClick posts CLICKED.
        if (at - time !in -90L..180L) return false
        selected = true
        return true
    }

    fun isPageFrame(at: Long, dx: Int, dy: Int, width: Int, pager: Boolean): Boolean {
        val age = at - time
        if (age !in 0L..1250L || dy !in -1..1) return false
        // Under load ViewPager can coalesce a whole page into one late SCROLLED event,
        // or deliver a short final frame well after the previous one. Only grant the
        // extra time to a selected target with a page-sized jump or a known remainder.
        val magnitude = abs(dx.toLong())
        val pageJump = width > 0 && magnitude >= width * .85 &&
            abs(magnitude - ((magnitude + width / 2) / width) * width) <= width / 8
        val tail = lastPageFrame?.let {
            at - it in 0L..590L && magnitude in 1L..(width / 12L) &&
                abs(travel) >= width * .85 && travel % width != 0L && abs((travel + dx) % width) <= 1
        } == true
        if (selected && (pageJump || tail)) {
            travel += dx
            lastPageFrame = at
            return true
        }
        if (age > 950L) return false
        // The last few pixels can arrive in a separate event after a long frame.
        // Only extend the window for the same burst, with a hard stop for inertia.
        val continuing = lastPageFrame?.let { at - it in 0L..360L } == true
        val horizontal = dx != 0 && abs(dx.toLong()) >= abs(dy.toLong())
        if (!horizontal && !(pager && dy == 0)) return false
        if (!continuing && !(selected && age <= 700) &&
            !(age <= 480 && (pager || abs(dx.toLong()) >= width / 2))) return false
        travel += dx
        lastPageFrame = at
        return true
    }
}
