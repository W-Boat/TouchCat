package io.github.wboat.touchcat

internal data class MotionSettings(
    val sensitivity: Float = 1f,
    val amplitude: Float = 1f,
    val speed: Float = 1f,
    val force: Float = 1f,
    val stiffness: Float = 1f,
    val damping: Float = 1f,
) {
    fun encode() = floatArrayOf(sensitivity, amplitude, speed, force, stiffness, damping)

    companion object {
        fun decode(values: FloatArray): MotionSettings {
            fun at(i: Int): Float = values.getOrNull(i)?.takeIf { it.isFinite() }?.let {
                if (i == 0) it.coerceIn(.4f, 2.5f) else it.coerceIn(.5f, 1.5f)
            } ?: 1f
            return MotionSettings(at(0), at(1), at(2), at(3), at(4), at(5))
        }
    }
}
