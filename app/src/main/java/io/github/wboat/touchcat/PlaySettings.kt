package io.github.wboat.touchcat

internal data class PlaySettings(val automatic: Boolean = true, val energy: Int = 100) {
    fun encode() = intArrayOf(if (automatic) 1 else 0, energy.coerceIn(50, 150))
    companion object {
        fun decode(raw: IntArray) = PlaySettings(raw.getOrNull(0) != 0,
            raw.getOrNull(1)?.takeIf { it in 50..150 } ?: 100)
    }
}
