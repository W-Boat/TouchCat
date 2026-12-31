package io.github.wboat.touchcat.engine

import kotlin.math.hypot

/** Owned by the presenting looper. All positions and offsets are in screen dp. */
internal class LiveDrag(private val width: Float, private val height: Float) {
    var revision = 0L
        private set
    private var grabbed = false
    private var moving = false
    private var ending = false
    private var indirect = false
    private var time = -1L
    private var vx = 0f
    private var vy = 0f
    private var period = 0f
    private var horizon = 0f
    var offsetX = 0f
        private set
    var offsetY = 0f
        private set
    var x = 0f
        private set
    var y = 0f
        private set
    var centerX = 0f
        private set
    var centerY = 0f
        private set
    val active get() = moving && !ending
    val needsOffset get() = grabbed && !moving
    val carryingPet get() = grabbed && active

    fun reset() {
        revision++
        moving = false
        ending = false
        grabbed = false
        time = -1L
        vx = 0f
        vy = 0f
        period = 0f
        horizon = 0f
    }

    fun grab(dx: Float, dy: Float) {
        reset()
        grabbed = true
        offsetX = dx
        offsetY = dy
    }

    fun move(px: Float, py: Float, at: Long, estimate: Boolean) {
        if (ending || moving && indirect != estimate) reset()
        revision++
        moving = true
        indirect = estimate
        val dt = at - time
        // Only resample two consistent touch intervals. A reversal, a coalesced
        // timestamp or an accessibility estimate cancels it immediately.
        val valid = time >= 0 && dt in 2..24 && !estimate
        val dx = if (valid) (px - x) / dt else 0f
        val dy = if (valid) (py - y) / dt else 0f
        val speed = hypot(dx, dy)
        val previous = hypot(vx, vy)
        val stable = speed in .12f..3.2f && previous in speed * .55f..speed * 1.65f &&
            dx * vx + dy * vy > .92f * previous * speed
        period = if (stable) dt.toFloat() else 0f
        horizon = if (stable) minOf(6f, 6f / speed) else 0f
        vx = dx
        vy = dy
        x = px
        y = py
        time = at
    }

    fun end(px: Float, py: Float, cancel: Boolean) {
        if (!moving) { reset(); return }
        revision++
        if (grabbed && !cancel) { x = px; y = py }
        ending = true
    }

    /** A raster that already consumed the latest sample owns the final resting position. */
    fun place(sample: Long, now: Long, size: Float, fromX: Float, fromY: Float, maxStep: Float,
              fractionMs: Float = 0f): Boolean {
        if (!moving || sample == revision && (ending || indirect || !grabbed)) return false
        val ratio = size / 100f
        // A fixed lead repeats the last position on every vsync without input. Sample
        // half a touch period behind vsync so most corrections stay within ±6 dp.
        // Subtract the integer timestamps first to retain precision after long uptimes.
        val age = (now - time).toFloat() + fractionMs
        val shift = when {
            ending || horizon == 0f || age < -8f || age >= 24f -> 0f
            !grabbed -> if (age <= 12f) minOf(5f, horizon) else 0f
            else -> (age - period * .5f).coerceIn(-horizon, horizon) * ((24f - age) / 12f).coerceAtMost(1f)
        }
        val targetX = x + (if (grabbed) offsetX else 0f) + vx * shift
        val targetY = y + (if (grabbed) offsetY else -32f * ratio) + vy * shift
        val mx = minOf(width / 2, 48f * .78f * ratio)
        val my = minOf(height / 2, 56f * .78f * ratio)
        val dx = targetX.coerceIn(mx, maxOf(mx, width - mx)) - fromX
        val dy = targetY.coerceIn(my, maxOf(my, height - my)) - fromY
        // A distant point can be a button in another app. Don't teleport to it.
        val amount = if (grabbed) 1f else minOf(1f, maxStep / hypot(dx, dy).coerceAtLeast(.001f))
        centerX = fromX + amount * dx
        centerY = fromY + amount * dy
        return true
    }
}
