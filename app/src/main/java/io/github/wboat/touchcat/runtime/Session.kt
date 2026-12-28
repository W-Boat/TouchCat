package io.github.wboat.touchcat.runtime

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import io.github.wboat.touchcat.overlay.CatService
import kotlinx.coroutines.flow.MutableStateFlow

/** Only the service can mark a session as started. The boot preference alone never starts a pet. */
internal object Session {
    data class Status(val since: Long = 0, val paused: Boolean = false, val waiting: Boolean = false,
        val restores: Int = 0, val error: Boolean = false)
    val status = MutableStateFlow(Status())

    private fun prefs(context: Context) = context.getSharedPreferences("floating_session", Context.MODE_PRIVATE)
    fun boot(context: Context) = prefs(context).getBoolean("after_boot", false)
    fun boot(context: Context, allowed: Boolean) = prefs(context).edit().putBoolean("after_boot", allowed).apply()
    private fun arm(context: Context) = prefs(context).edit().remove("shutdown_boot")
        .putLong("started", System.currentTimeMillis()).apply()

    private fun bootCount(context: Context) = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    // Only a live, unpaused service receives this system broadcast. Persist the
    // marker before returning, as the process is about to be terminated.
    fun onShutdown(context: Context) {
        val state = status.value
        if (state.since == 0L || state.paused || state.waiting || !boot(context)) return
        val data = prefs(context)
        if (!data.contains("started")) return
        val count = runCatching { bootCount(context) }.getOrDefault(-1)
        if (count >= 0) data.edit().putInt("shutdown_boot", count).commit()
    }

    fun started(context: Context, restored: Boolean) {
        arm(context)
        status.value = Status(since = SystemClock.elapsedRealtime(), restores = if (restored) 1 else 0)
    }

    fun pause(context: Context, paused: Boolean) {
        if (paused) disarm(context) else arm(context)
        status.value = status.value.copy(paused = paused, waiting = false)
    }

    fun disarm(context: Context) = prefs(context).edit().remove("started").remove("shutdown_boot").apply()

    fun mayResume(context: Context, fromBoot: Boolean): Boolean = runCatching {
        val data = prefs(context)
        canRestoreSession(data.getLong("started", 0L), Settings.canDrawOverlays(context),
            fromBoot, boot(context), data.getInt("shutdown_boot", -1), if (fromBoot) bootCount(context) else -1) {
            latestBlockingExit(context)
        }
    }.getOrDefault(false)

    private fun latestBlockingExit(context: Context): Long {
        if (Build.VERSION.SDK_INT < 30) return 0L
        // Task Manager can stop a foreground service without calling onDestroy.
        val manager = requireNotNull(context.getSystemService(ActivityManager::class.java))
        return manager.getHistoricalProcessExitReasons(context.packageName, 0, 8).filter {
            it.reason == ApplicationExitInfo.REASON_USER_REQUESTED || it.reason == ApplicationExitInfo.REASON_USER_STOPPED ||
                it.reason == ApplicationExitInfo.REASON_CRASH || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                it.reason == ApplicationExitInfo.REASON_ANR
        }.maxOfOrNull { it.timestamp } ?: 0L
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED || Session.status.value.since != 0L) return
        if (!Session.mayResume(context, fromBoot = true)) return Session.disarm(context)
        // Android may restrict this start. Never retry in a loop or request a background exemption.
        runCatching { context.startForegroundService(Intent(context, CatService::class.java).setAction(CatService.RESTORE)) }
            .onFailure { Session.disarm(context) }
    }
}
