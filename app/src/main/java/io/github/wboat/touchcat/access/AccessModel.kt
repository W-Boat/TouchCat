package io.github.wboat.touchcat.access

import android.app.ActivityManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.wboat.touchcat.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import rikka.shizuku.Shizuku

// System pages never enter the optional privileged grant path.
internal enum class SystemPage { OVERLAY, NOTIFICATIONS, BATTERY, APP_INFO }

internal data class AccessState(
    val overlay: Boolean = false,
    val notifications: Boolean = false,
    val ignoringBattery: Boolean? = null,
    val restricted: Boolean = false,
    val shizuku: Connection = Connection.OFFLINE,
    val running: Route? = null,
    val lastRoute: Route? = null,
    val feedback: Int? = null,
) {
    fun granted(grant: Grant) = when (grant) {
        Grant.CHECK -> false
        Grant.OVERLAY -> overlay
        Grant.NOTIFICATIONS -> notifications
    }
}

internal class AccessModel(private val app: Application) : AndroidViewModel(app) {
    private val current = MutableStateFlow(AccessState())
    val state = current.asStateFlow()
    private val setup = app.getSharedPreferences("overlay_setup", Context.MODE_PRIVATE)
    fun needsSetup() = !setup.getBoolean("started_from_guide", false) || !current.value.overlay
    fun startedFromGuide() = setup.edit { putBoolean("started_from_guide", true) }
    fun firstNotificationRequest(): Boolean {
        if (setup.getBoolean("requested_notifications", false)) return false
        setup.edit { putBoolean("requested_notifications", true) }
        return true
    }
    private val connected = Shizuku.OnBinderReceivedListener { refresh() }
    private val lost = Shizuku.OnBinderDeadListener { refresh() }

    init {
        Shizuku.addBinderReceivedListenerSticky(connected)
        Shizuku.addBinderDeadListener(lost)
        refresh()
    }

    fun refresh() {
        val old = current.value
        val next = old.copy(
            overlay = Settings.canDrawOverlays(app),
            notifications = app.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true,
            ignoringBattery = runCatching {
                app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(app.packageName)
            }.getOrNull(),
            restricted = Build.VERSION.SDK_INT >= 28 &&
                app.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true,
            shizuku = ShizukuAccess.connection(),
        )
        current.value = if (next != old) next.copy(lastRoute = null, feedback = null) else next
    }

    fun request(route: Route, grant: Grant) {
        if (current.value.running != null) return
        refresh()
        if (current.value.granted(grant)) return
        current.value = current.value.copy(running = route, lastRoute = null, feedback = null)
        viewModelScope.launch {
            val status = try {
                when (route) {
                    Route.ROOT -> runInterruptible(Dispatchers.IO) {
                        runOnce(grant.asRoot(Process.myUid(), Build.VERSION.SDK_INT), 35)
                    }
                    Route.SHIZUKU -> ShizukuAccess.run(app, grant)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                Exit.DENIED
            } catch (_: Exception) {
                Exit.DISCONNECTED
            }
            refresh()
            // AppOps and the notification manager may finish dispatching after cmd exits.
            if (status == Exit.SUCCESS && grant != Grant.CHECK && !current.value.granted(grant)) {
                delay(450)
                refresh()
            }
            val result = when {
                current.value.granted(grant) -> R.string.access_applied
                status == Exit.TIMEOUT -> R.string.access_timeout
                status == Exit.UNSUPPORTED -> R.string.access_unsupported
                status == Exit.DISCONNECTED -> R.string.access_disconnected
                status == Exit.UNAVAILABLE && route == Route.ROOT -> R.string.access_no_su
                status != Exit.SUCCESS -> R.string.access_denied
                grant == Grant.CHECK -> R.string.access_verified
                else -> R.string.access_not_applied
            }
            current.value = current.value.copy(running = null, lastRoute = route, feedback = result)
        }
    }

    override fun onCleared() {
        Shizuku.removeBinderReceivedListener(connected)
        Shizuku.removeBinderDeadListener(lost)
    }
}
