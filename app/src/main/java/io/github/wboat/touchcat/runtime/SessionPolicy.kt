package io.github.wboat.touchcat.runtime

internal object NotificationAction {
    const val STOP = "io.github.wboat.touchcat.STOP"
    const val PAUSE = "io.github.wboat.touchcat.PAUSE"
    const val RESUME = "io.github.wboat.touchcat.RESUME"
    const val INVITE = "io.github.wboat.touchcat.INVITE"

    // A stale notification can create a new service instance after the old one died.
    fun shouldStop(action: String?, started: Boolean, overlayAllowed: Boolean): Boolean =
        !overlayAllowed || action == STOP || (!started && (action == PAUSE || action == RESUME || action == INVITE))
}

internal fun canRestoreSession(
    startedAt: Long,
    overlayAllowed: Boolean,
    fromBoot: Boolean,
    bootEnabled: Boolean,
    shutdownBoot: Int = -1,
    currentBoot: Int = -1,
    latestBlockingExit: () -> Long,
): Boolean {
    if (startedAt <= 0 || !overlayAllowed) return false
    // A task-manager stop kills the process without callbacks. Its exit reason
    // may not yet be on disk when Android reboots. Require positive evidence.
    if (fromBoot && (!bootEnabled || currentBoot <= 0 || shutdownBoot != currentBoot - 1)) return false
    return latestBlockingExit() < startedAt
}

/** A delayed main-thread callback must not extend the reconnection window. */
internal class ScrollReconnect {
    enum class Result { IDLE, WAIT, RECOVERED, EXPIRED }

    private var disconnectedAt: Long? = null

    fun update(scroll: Boolean, paused: Boolean, connected: Boolean, now: Long): Result {
        val since = disconnectedAt
        if (!scroll || paused) {
            reset()
            return Result.IDLE
        }
        if (since != null && now - since >= TIMEOUT_MS) return Result.EXPIRED
        if (!connected) {
            if (since == null) disconnectedAt = now
            return Result.WAIT
        }
        reset()
        return if (since == null) Result.IDLE else Result.RECOVERED
    }

    fun reset() { disconnectedAt = null }

    companion object { const val TIMEOUT_MS = 15_000L }
}
