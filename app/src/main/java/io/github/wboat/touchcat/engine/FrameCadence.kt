package io.github.wboat.touchcat.engine

/** Round automatic tiers to whole display intervals, including fractional rates such as 22.5. */
internal fun frameCadence(hz: Int, cap: Int, sync: Boolean, limit: Int, tier: Int, visiting: Boolean, asleep: Boolean): Double {
    if (sync) return minOf(hz, cap).toDouble()
    if (limit > 0) return minOf(hz, cap, limit).toDouble()
    val target = when {
        tier == 0 -> cap
        visiting -> 30
        tier == 1 -> 60
        asleep -> if (cap <= 30) 5 else 10
        else -> if (cap <= 30) 15 else 24
    }.coerceAtMost(cap)
    return hz.toDouble() / ((hz + target - 1) / target)
}

internal fun requestHighRate(cap: Int, sync: Boolean, limit: Int, tier: Int): Boolean =
    cap > 30 && (sync || if (limit > 0) limit > 30 else tier < 2)
