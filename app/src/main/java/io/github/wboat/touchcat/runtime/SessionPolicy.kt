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

/** Wake broadcasts and display changes can arrive before the keyguard is actually gone. */
internal class ScreenRecovery {
    enum class Signal { UPDATE, SLEEP, WAKE }
    enum class State { OFF, WAIT, READY }

    private var settlingUntil = 0L
    private var waitingSince: Long? = null

    fun check(signal: Signal, interactive: Boolean, displayOn: Boolean, locked: Boolean, now: Long): State {
        if (signal == Signal.SLEEP) {
            reset()
            // Hide immediately. If a stale OFF arrives after ON, reconcile once
            // with the live display instead of waiting for another broadcast.
            return if (interactive && displayOn) State.WAIT else State.OFF
        }
        if (signal == Signal.WAKE) {
            settlingUntil = now + 3_000
            waitingSince = null
        }
        // Never latch OFF until another broadcast. A display callback or returning to
        // the activity can also repair a missed wake notification.
        if (interactive && displayOn && !locked) {
            reset()
            return State.READY
        }
        if ((!interactive || !displayOn) && now >= settlingUntil) {
            reset()
            return State.OFF
        }
        if (waitingSince == null) waitingSince = now
        return State.WAIT
    }

    fun retryDelay(now: Long): Long = when (now - (waitingSince ?: now)) {
        in 0L..999L -> 120L
        in 1_000L..4_999L -> 500L
        else -> 2_000L
    }

    fun reset() {
        settlingUntil = 0L
        waitingSince = null
    }
}

/** A delayed main-thread callback must not extend the reconnection window. */
internal class ScrollReconnect {
    enum class Result { IDLE, WAIT, RECOVERED, EXPIRED }

    private var disconnectedAt: Long? = null

    fun update(scroll: Boolean, paused: Boolean, connected: Boolean, now: Long, screenReady: Boolean = true): Result {
        val since = disconnectedAt
        if (!scroll || paused || !screenReady) {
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
