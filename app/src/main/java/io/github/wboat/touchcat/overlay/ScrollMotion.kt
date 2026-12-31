package io.github.wboat.touchcat.overlay

/** Pixel deltas can arrive several display frames apart. Keep the destination separate from the
 * last position submitted to the engine, so sampling never loses a small scroll or adds distance. */
internal class ScrollMotion(private val width: Int, private val height: Int) {
    var x = 0f
        private set
    var y = 0f
        private set
    var targetX = 0f
        private set
    var targetY = 0f
        private set
    private var last = -1L
    private var sampled = 0L
    private var remaining = 0L

    fun reset() {
        last = -1L
        remaining = 0L
    }

    fun scroll(dx: Int, dy: Int, now: Long, visibleX: Float, visibleY: Float, area: RowBox?) {
        val gap = now - last
        val fresh = last < 0 || gap > 400
        val left = area?.left ?: 0
        val top = area?.top ?: 0
        val w = area?.width ?: width
        val h = area?.height ?: height
        if (fresh) {
            x = visibleX
            y = visibleY
            targetX = x
            targetY = y
        }
        fun advance(position: Float, goal: Float, delta: Int, start: Int, extent: Int): Float {
            // On reversal discard the unfinished part of the old direction immediately.
            val anchor = if ((goal - position) * delta > 0f) position else goal
            val local = anchor - start
            val origin = if (local < 0 || local > extent) extent / 2f else local
            if (delta == 0) return start + origin
            return start + (origin - delta).coerceIn(minOf(origin, extent * .08f), maxOf(origin, extent * .92f))
        }
        targetX = advance(x, targetX, dx, left, w)
        targetY = advance(y, targetY, dy, top, h)
        if (fresh || remaining == 0L) sampled = now
        remaining = if (fresh) 32L else gap.coerceIn(14L, 64L)
        last = now
    }

    fun sample(now: Long): Boolean {
        if (remaining == 0L || now <= sampled) return false
        val elapsed = minOf(now - sampled, remaining)
        val fraction = elapsed.toFloat() / remaining
        x += (targetX - x) * fraction
        y += (targetY - y) * fraction
        sampled = now
        remaining -= elapsed
        return true
    }
}
