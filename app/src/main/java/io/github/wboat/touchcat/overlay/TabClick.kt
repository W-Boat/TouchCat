package io.github.wboat.touchcat.overlay

import kotlin.math.abs

/** Distinguish the horizontal animation of a clicked tab from an independent scroll. */
internal class TabClick(val window: Int, private val time: Long) {
    private var selected = false
    private var lastPageFrame: Long? = null

    fun select(at: Long) {
        // Views may set their selected state in the handler before View.performClick posts CLICKED.
        if (at - time in -90L..180L) selected = true
    }

    fun isPageFrame(at: Long, dx: Int, dy: Int, width: Int, pager: Boolean): Boolean {
        val age = at - time
        if (age !in 0L..950L || dy !in -1..1) return false
        // The last few pixels can arrive in a separate event after a long frame.
        // Only extend the window for the same burst, with a hard stop for inertia.
        val continuing = lastPageFrame?.let { at - it in 0L..360L } == true
        val horizontal = dx != 0 && abs(dx.toLong()) >= abs(dy.toLong())
        if (!horizontal && !(pager && dy == 0)) return false
        if (!continuing && !(selected && age <= 700) &&
            !(age <= 480 && (pager || abs(dx.toLong()) >= width / 2))) return false
        lastPageFrame = at
        return true
    }
}
