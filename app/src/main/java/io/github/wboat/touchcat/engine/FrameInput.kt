package io.github.wboat.touchcat.engine

/** Owned by one thread at a time. Preserve the sample clock and reversals within a display frame. */
internal class FrameInput {
    fun interface Sink {
        fun emit(action: Int, x: Float, y: Float, time: Long)
    }

    private val actions = IntArray(64)
    private val xs = FloatArray(actions.size)
    private val ys = FloatArray(actions.size)
    private val times = LongArray(actions.size)
    private var count = 0
    val empty get() = count == 0
    val full get() = count == actions.size

    fun add(action: Int, x: Float, y: Float, time: Long) {
        actions[count] = action
        xs[count] = x
        ys[count] = y
        times[count++] = time
    }

    fun drain(sink: Sink) {
        for (i in 0 until count) sink.emit(actions[i], xs[i], ys[i], times[i])
        count = 0
    }
}
