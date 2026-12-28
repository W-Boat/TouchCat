package io.github.wboat.touchcat.overlay

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.MainActivity
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.TouchCatApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class CatService : Service() {
    private val app get() = application as TouchCatApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windows: OverlayWindows? = null
    private var started = false
    private var paused = false
    private var screenOff = false
    private val ops by lazy { requireNotNull(getSystemService(AppOpsManager::class.java)) }
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch { if (!Settings.canDrawOverlays(this@CatService)) stopCat() }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOff = intent.action == Intent.ACTION_SCREEN_OFF
            refresh()
        }
    }

    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == STOP || !Settings.canDrawOverlays(this)) {
            stopCat()
            return START_NOT_STICKY
        }
        if (intent.action == PAUSE || intent.action == RESUME) {
            if (!started) {
                stopSelf()
                return START_NOT_STICKY
            }
            paused = intent.action == PAUSE
            refresh()
            if (started && (Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED)) {
                getSystemService(NotificationManager::class.java)?.notify(1, createNotification())
            }
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        paused = false
        val notification = createNotification()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(1, notification)
            }
        } catch (_: SecurityException) {
            fail()
            return START_NOT_STICKY
        } catch (_: IllegalStateException) {
            fail()
            return START_NOT_STICKY
        }
        ContextCompat.registerReceiver(this, screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
        started = true
        app.serviceActive.value = true
        scope.launch {
            combine(app.settings, app.settingsVisible, app.scrollConnected) { _, _, _ -> Unit }
                .collect { refresh() }
        }
        return START_NOT_STICKY
    }

    private fun refresh() {
        if (!started) return
        if (!Settings.canDrawOverlays(this)) return stopCat()
        val settings = app.settings.value
        val scroll = settings?.follow == FollowMode.SCROLL
        if (settings != null && ((scroll && !app.scrollConnected.value) ||
                settings.follow == FollowMode.FULLSCREEN || settings.follow == FollowMode.WALLPAPER)) {
            return stopCat()
        }
        if (settings == null || paused || (!scroll && app.settingsVisible.value) || screenOff ||
            getSystemService(PowerManager::class.java)?.isInteractive != true ||
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        ) {
            hide()
            return
        }
        if (windows?.scrollMode != scroll || windows?.outsidePress != (scroll && settings.blankTap) ||
            windows?.diagnostics != (scroll && settings.followDebug)) hide()
        if (windows == null) {
            val display = getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                ?: return fail()
            val displayContext = createDisplayContext(display)
            val context = if (Build.VERSION.SDK_INT >= 30) {
                displayContext.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else displayContext
            val surface = OverlayWindows(context, settings, ::fail)
            windows = surface
            if (scroll) app.scrollTarget.value = surface::follow
        } else windows?.update(settings)
    }

    private fun hide() {
        app.scrollTarget.value = null
        windows?.close()
        windows = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hide()
        refresh()
    }

    private fun fail() {
        Toast.makeText(this, R.string.overlay_failed, Toast.LENGTH_LONG).show()
        stopCat()
    }

    private fun stopCat() {
        release()
        stopSelf()
    }

    private fun release() {
        hide()
        app.eventTest.value = false
        if (started) {
            started = false
            unregisterReceiver(screen)
            ops.stopWatchingMode(permissionListener)
        }
        app.serviceActive.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        scope.cancel()
        release()
        super.onDestroy()
    }

    private fun createNotification(): Notification {
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            getString(R.string.overlay_channel), NotificationManager.IMPORTANCE_LOW))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 1, Intent(this, CatService::class.java).setAction(STOP), flags)
        val change = PendingIntent.getService(this, 2, Intent(this, CatService::class.java)
            .setAction(if (paused) RESUME else PAUSE), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (paused) R.string.overlay_paused else R.string.overlay_running))
            .setContentText(if (paused) null else getString(if (app.settings.value?.follow == FollowMode.SCROLL)
                R.string.scroll_hint else R.string.overlay_hint))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_notification),
                getString(if (paused) R.string.overlay_resume else R.string.overlay_pause), change).build())
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_notification),
                getString(R.string.overlay_stop), stop).build())
            .build()
    }

    private companion object {
        const val CHANNEL = "floating_cat"
        const val STOP = "io.github.wboat.touchcat.STOP"
        const val PAUSE = "io.github.wboat.touchcat.PAUSE"
        const val RESUME = "io.github.wboat.touchcat.RESUME"
    }
}
