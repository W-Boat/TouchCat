package io.github.wboat.touchcat.engine

import kotlin.math.hypot

/** A gesture belongs to its first finger until that finger leaves or Android cancels it. */
internal class Gesture(
    private val slop: Float,
    private val holdMillis: Long,
    private val emit: (Int, Float, Float, Long) -> Unit,
) {
    private enum class Mode { IDLE, PENDING, CHASE, YARN }
    private var mode = Mode.IDLE
    private var startX = 0f
    private var startY = 0f
    private var started = 0L
    var pointer = -1
        private set
    var allowYarn = true
    var sensitivity = 1f
    private var threshold = slop

    fun down(id: Int, x: Float, y: Float, time: Long, yarnToy: Boolean = false) {
        cancel(time)
        pointer = id
        threshold = slop / sensitivity.coerceIn(.4f, 2.5f)
        startX = x
        startY = y
        started = time
        mode = if (yarnToy) Mode.YARN else Mode.PENDING
        if (yarnToy) emit(YARN, x, y - OFFSET, time)
    }

    fun hold(time: Long) {
        if (mode == Mode.PENDING && allowYarn && time - started >= holdMillis) {
            mode = Mode.YARN
            emit(YARN, startX, startY - OFFSET, time)
        }
    }

    fun move(x: Float, y: Float, time: Long) {
        if (mode == Mode.IDLE || time < started) return
        if (mode == Mode.PENDING) {
            if (hypot(x - startX, y - startY) < threshold) {
                hold(time)
                if (mode == Mode.PENDING) return
            } else mode = Mode.CHASE
        }
        emit(MOVE, x, y - OFFSET, time)
    }

    fun up(x: Float, y: Float, time: Long): Boolean {
        if (mode == Mode.IDLE) return false
        if (mode == Mode.PENDING) move(x, y, time)
        val tap = mode == Mode.PENDING
        emit(if (tap) TAP else RELEASE, x, y - OFFSET, time)
        clear()
        return tap
    }

    fun cancel(time: Long) {
        if (mode != Mode.IDLE) emit(CANCEL, 0f, 0f, time)
        clear()
    }

    private fun clear() {
        mode = Mode.IDLE
        pointer = -1
    }

    companion object {
        const val MOVE = 0
        const val TAP = 1
        const val YARN = 2
        const val RELEASE = 3
        const val CANCEL = 4
        const val TRACK = 5
        const val CHASE_TAP = 6
        const val LOADING = 7
        const val LOADED = 8
        const val SCROLL = 9
        const val PAT = 10
        const val MEOW = 11
        const val GRAB_OFFSET = 12
        const val CONTACT = 13 // Consumed by the presenting looper before the native queue.
        const val OFFSET = 0f
    }
}
