package io.github.wboat.touchcat.overlay

/** Accessibility times use uptime, including when events from different windows arrive out of order. */
internal fun freshEvent(time: Long, now: Long) = time > 0 && time <= now && now - time <= 850

internal data class SelectionRange(val window: Int, val start: Int, val end: Int) {
    val valid get() = start >= 0 && end >= 0
    val empty get() = start == end

    /** The high edge is exclusive. Some providers swap start/end as a handle crosses the other. */
    fun movingCharacter(previous: SelectionRange?): Int {
        val moveStart = previous?.window == window && start != previous.start && start != previous.end &&
            (end == previous.end || end == previous.start)
        val edge = if (moveStart) start else end
        return if (edge == maxOf(start, end)) edge - 1 else edge
    }
}

internal data class FollowPoint(
    val window: Int, val widget: String?, val time: Long, val x: Float, val y: Float,
    val hint: Boolean,
) {
    // A short-lived, verified virtual control may disappear before the click source is queried.
    fun matches(window: Int, widget: String?, time: Long) = hint && window >= 0 && this.window == window &&
        !widget.isNullOrBlank() && this.widget == widget && this.time - time in -90L..110L

    fun repeats(old: FollowPoint?): Boolean {
        if (old == null || window != old.window || x != old.x || y != old.y) return false
        // Coalesce focus/checked/selected/click notifications. Keep real rapid taps distinct.
        return time - old.time in 0L..(if (hint || old.hint) 210L else 36L)
    }
}

internal data class ScrollSource(val window: Int, val widget: String?, val node: Int? = null) {
    val pager get() = widget?.contains("ViewPager") == true
}

internal data class ScrollReading(
    val x: Int = 0, val y: Int = 0, val maxX: Int = 0, val maxY: Int = 0,
    val deltaX: Int = -1, val deltaY: Int = -1,
    val first: Int = -1, val last: Int = -1, val count: Int = -1,
) {
    // Both axes default to -1. Some virtual providers only set the axis that moved.
    val dx get() = if (deltaX == -1 && (deltaY != 0 || (maxY > 0 || hasRange) && maxX <= 0)) 0 else deltaX
    val dy get() = if (deltaY == -1 && (deltaX != 0 || maxX > 0 && maxY <= 0)) 0 else deltaY
    val hasDelta get() = dx != 0 || dy != 0
    val hasRange get() = first >= 0 && last >= first && last < count
    val hasPosition get() = hasRange || maxX > 0 || maxY > 0 || x > 0 || y > 0
    val horizontal get() = (x > 0 || maxX > 0) && y <= 0 && maxY <= 0

    fun echoes(other: ScrollReading): Boolean {
        if (hasPosition && other.hasPosition) return x == other.x && y == other.y &&
            first == other.first && last == other.last && count == other.count
        return hasDelta && dx == other.dx && dy == other.dy
    }
}

internal data class Motion(val dx: Int, val dy: Int, val provisional: Boolean = false)

/** While a viewport query is pending, preserve same-direction distance but honor a reversal. */
internal fun pendingDistance(before: Int, next: Int): Int =
    if ((before < 0 && next > 0) || (before > 0 && next < 0)) next
    else (before.toLong() + next).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

/** Ignore resizing rows, one animated child and a viewport that moved as a whole. */
internal data class RowBox(val left: Int, val top: Int, val width: Int, val height: Int)

internal fun visibleScrollArea(left: Int, top: Int, right: Int, bottom: Int, width: Int, height: Int): RowBox? {
    val x = maxOf(left, 0)
    val y = maxOf(top, 0)
    val r = minOf(right, width)
    val b = minOf(bottom, height)
    if (r <= x || b <= y) return null
    return RowBox(x, y, r - x, b - y)
}

/** SeekBar exposes progress, not the finger or exact track padding. Keep that distinction visible. */
internal fun thumbPosition(box: RowBox, low: Float, high: Float, value: Float, rtl: Boolean): Pair<Float, Float>? {
    if (!low.isFinite() || !high.isFinite() || !value.isFinite() || high <= low ||
        !(high - low).isFinite() || box.width < 1 || box.height < 1) return null
    val fraction = (value.coerceIn(low, high) - low) / (high - low)
    if (box.width >= box.height * 2) {
        val pad = minOf(box.height * .35f, box.width * .12f)
        return box.left + pad + (box.width - 2 * pad) * (if (rtl) 1 - fraction else fraction) to
            box.top + box.height / 2f
    }
    if (box.height < box.width * 2) return null
    val pad = minOf(box.width * .35f, box.height * .12f)
    return box.left + box.width / 2f to box.top + pad + (box.height - 2 * pad) * (1 - fraction)
}

internal data class RowSample(
    val source: ScrollSource, val viewport: RowBox, val rows: Map<Int, RowBox>, val time: Long,
) {
    fun shiftFrom(old: RowSample?): Motion? {
        if (old == null || old.source != source || old.viewport != viewport || time - old.time !in 1L..480L) return null
        val shifts = rows.mapNotNull { (id, box) ->
            val prior = old.rows[id] ?: return@mapNotNull null
            if (prior.width != box.width || prior.height != box.height) return@mapNotNull null
            Motion(prior.left - box.left, prior.top - box.top)
        }
        return shifts.firstOrNull { (it.dx != 0 || it.dy != 0) && shifts.count { other -> other == it } >= 2 }
    }
}

/** Bounded, session-only scroll metadata. A subtree redraw alone never starts a scroll. */
internal class ScrollHistory {
    private data class Sample(val reading: ScrollReading, val time: Long)
    private val samples = linkedMapOf<ScrollSource, Sample>()

    fun clear() = samples.clear()

    fun update(source: ScrollSource, reading: ScrollReading, time: Long, rowHeight: Int,
               subtree: Boolean = false): Motion? {
        val old = samples[source]?.takeIf { time - it.time < 8000 }
        if (old != null && (time < old.time || (reading == old.reading && time == old.time))) return null
        if (samples.size >= 12 && source !in samples) samples.remove(samples.keys.first())
        samples[source] = Sample(reading, time)
        if (reading.hasDelta) {
            // Repeated equal deltas with no absolute position are normal during a steady swipe.
            if (old != null && reading.hasPosition && reading == old.reading && time - old.time < 40) return null
            return Motion(reading.dx, reading.dy)
        }
        val horizontal = reading.horizontal || (source.pager && reading.y <= 0 && reading.maxY <= 0)
        if (old != null) {
            val before = old.reading
            fun difference(a: Int, b: Int) = if (a >= 0 && b >= 0) a - b else 0
            val dx = difference(reading.x, before.x)
            val dy = difference(reading.y, before.y)
            if (dx != 0 || dy != 0) return Motion(dx, dy)
            // The last visible index alone can change when a row expands or the IME appears.
            val rows = difference(reading.first, before.first).coerceIn(-5, 5)
            if (rows != 0 && (!subtree || (reading.hasRange && before.hasRange && reading.count == before.count))) {
                return if (horizontal) Motion(rows * rowHeight, 0) else Motion(0, rows * rowHeight)
            }
            if (time - old.time < 400) return null
        }
        if (subtree) return null
        // Give the next position or a pair of stable rows a chance to establish the actual sign.
        // A directionless, isolated SCROLLED can still animate in place.
        return when {
            horizontal -> Motion(when {
                reading.x > 0 -> minOf(reading.x, rowHeight)
                reading.first > 0 -> rowHeight
                else -> -rowHeight
            }, 0, true)
            reading.y > 0 || reading.first > 0 -> Motion(0, rowHeight, true)
            reading.maxY > 0 && reading.y == 0 -> Motion(0, -rowHeight, true)
            else -> Motion(0, 0, true)
        }
    }
}
