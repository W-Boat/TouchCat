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
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.MainActivity
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.TouchCatApp
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.runtime.NotificationAction
import io.github.wboat.touchcat.runtime.NotificationAction.INVITE
import io.github.wboat.touchcat.runtime.NotificationAction.PAUSE
import io.github.wboat.touchcat.runtime.NotificationAction.RESUME
import io.github.wboat.touchcat.runtime.NotificationAction.STOP
import io.github.wboat.touchcat.runtime.ScreenRecovery
import io.github.wboat.touchcat.runtime.ScreenRecovery.Signal
import io.github.wboat.touchcat.runtime.ScrollReconnect
import io.github.wboat.touchcat.runtime.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val screenRecovery = ScreenRecovery()
    private var screenCheck: Job? = null
    private var lastDisplayState = Display.STATE_UNKNOWN
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = onDisplayChanged(displayId)
        override fun onDisplayRemoved(displayId: Int) = onDisplayChanged(displayId)
        override fun onDisplayChanged(displayId: Int) {
            if (!started || displayId != Display.DEFAULT_DISPLAY) return
            val state = displayState()
            if (state == lastDisplayState) return // Ignore refresh-rate changes.
            lastDisplayState = state
            refresh(if (displayOn(state)) Signal.WAKE else Signal.SLEEP)
        }
    }
    private val reconnect = ScrollReconnect()
    private var accessTimeout: Job? = null
    private var retry: Job? = null
    private var failures = 0
    private var lastLoss = 0L
    private var canInvite = false
    private val ops by lazy { requireNotNull(getSystemService(AppOpsManager::class.java)) }
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch { if (!Settings.canDrawOverlays(this@CatService)) stopCat() }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SHUTDOWN) {
                if (started && !paused) Session.onShutdown(context)
                return
            }
            refresh(if (intent.action == Intent.ACTION_SCREEN_OFF) Signal.SLEEP else Signal.WAKE)
        }
    }

    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val restore = intent == null || action == RESTORE
        if (NotificationAction.shouldStop(action, started, Settings.canDrawOverlays(this)) ||
            (restore && !started && !Session.mayResume(this, fromBoot = action == RESTORE))) {
            stopCat()
            return START_NOT_STICKY
        }
        if (action == INVITE) {
            if (!paused && windows != null) app.settings.value?.let {
                if (it.visits.mode != VisitMode.OFF) app.change(it.copy(visitRequest = SystemClock.uptimeMillis()))
            }
            return if (paused) START_NOT_STICKY else START_STICKY
        }
        if (action == PAUSE || action == RESUME) {
            val requestedPause = action == PAUSE
            if (requestedPause != paused) {
                paused = requestedPause
                Session.pause(this, paused)
                refresh()
                updateNotification()
            }
            return if (paused || !started) START_NOT_STICKY else START_STICKY
        }
        if (started) {
            refresh()
            return if (paused || !started) START_NOT_STICKY else START_STICKY
        }
        paused = false
        canInvite = app.settings.value?.visits?.mode?.let { it != VisitMode.OFF } == true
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
            addAction(Intent.ACTION_SHUTDOWN)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
        started = true
        lastDisplayState = displayState()
        displays?.registerDisplayListener(displayListener, null)
        Session.started(this, restore)
        app.serviceActive.value = true
        scope.launch {
            combine(app.settings, app.settingsVisible, app.scrollConnected) { _, _, _ -> Unit }
                .collect { refresh() }
        }
        return if (started) START_STICKY else START_NOT_STICKY
    }

    private fun updateNotification() {
        if (started && (Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            getSystemService(NotificationManager::class.java)?.notify(1, createNotification())
        }
    }

    private fun displayState() = displays?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_UNKNOWN
    private fun displayOn(state: Int) = state == Display.STATE_ON || state == Display.STATE_VR

    private fun screenState(signal: Signal, now: Long): ScreenRecovery.State {
        val state = screenRecovery.check(signal, power?.isInteractive == true, displayOn(displayState()),
            keyguard?.isKeyguardLocked != false || keyguard?.isDeviceLocked != false, now)
        if (signal != Signal.UPDATE || paused || state != ScreenRecovery.State.WAIT) {
            screenCheck?.cancel()
            screenCheck = null
        }
        if (!paused && state == ScreenRecovery.State.WAIT && screenCheck == null) {
            // Only the live foreground service may recheck. No wake lock, no alarm.
            screenCheck = scope.launch {
                delay(screenRecovery.retryDelay(now))
                screenCheck = null
                refresh()
            }
        }
        return state
    }

    private fun refresh(signal: Signal = Signal.UPDATE) {
        if (!started) return
        if (!Settings.canDrawOverlays(this)) return stopCat()
        val settings = app.settings.value
        val scroll = settings?.follow == FollowMode.SCROLL
        if (settings?.follow == FollowMode.FULLSCREEN || settings?.follow == FollowMode.WALLPAPER) return stopCat()
        if (settings != null && canInvite != (settings.visits.mode != VisitMode.OFF)) {
            canInvite = !canInvite
            updateNotification()
        }
        val now = SystemClock.elapsedRealtime()
        val ready = screenState(signal, now) == ScreenRecovery.State.READY
        // Accessibility can be suspended for the entire time the device is locked.
        // Give it the full reconnect interval after unlock, even on a sticky restart.
        when (reconnect.update(scroll, paused, app.scrollConnected.value, now, ready)) {
            ScrollReconnect.Result.EXPIRED -> return fail()
            ScrollReconnect.Result.WAIT -> {
                // Reconnection will recreate the window. An older retry would count it twice.
                cancelWindowRetry()
                hide()
                if (accessTimeout == null) {
                    Session.status.value = Session.status.value.copy(waiting = true)
                    accessTimeout = scope.launch {
                        delay(ScrollReconnect.TIMEOUT_MS)
                        refresh()
                    }
                }
                return
            }
            ScrollReconnect.Result.RECOVERED -> recovered()
            ScrollReconnect.Result.IDLE -> if (accessTimeout != null) {
                Session.status.value = Session.status.value.copy(waiting = false)
            }
        }
        accessTimeout?.cancel()
        accessTimeout = null
        if (settings == null || paused || !ready || (!scroll && app.settingsVisible.value)) {
            cancelWindowRetry()
            failures = 0
            hide()
            return
        }
        if (retry != null) return
        if (windows?.scrollMode != scroll || windows?.outsidePress != (scroll && settings.blankTap) ||
            windows?.diagnostics != (scroll && settings.followDebug)) hide()
        if (windows == null) {
            val display = displays?.getDisplay(Display.DEFAULT_DISPLAY)
                ?: return onWindowLost()
            val displayContext = createDisplayContext(display)
            val context = if (Build.VERSION.SDK_INT >= 30) {
                displayContext.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else displayContext
            val surface = try { OverlayWindows(context, settings, ::onWindowLost) }
                catch (_: WindowManager.InvalidDisplayException) { return onWindowLost() }
                catch (_: SecurityException) { return fail() }
            windows = surface
            if (scroll) app.scrollTarget.value = surface::follow
        } else windows?.update(settings)
    }

    private fun recovered() {
        val status = Session.status.value
        Session.status.value = status.copy(waiting = false, restores = status.restores + 1)
    }

    private fun cancelWindowRetry() {
        retry?.cancel()
        retry = null
    }

    private fun onWindowLost() {
        hide()
        if (!started || retry != null) return
        val now = SystemClock.elapsedRealtime()
        if (screenState(Signal.UPDATE, now) != ScreenRecovery.State.READY) return refresh()
        if (now - lastLoss > 30_000) failures = 0
        lastLoss = now
        if (!Settings.canDrawOverlays(this) || failures >= 2) return fail()
        failures++
        retry = scope.launch {
            delay(if (failures == 1) 500L else 2_000L)
            retry = null
            refresh()
            if (windows != null) recovered()
        }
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
        Session.status.value = Session.Status(error = true)
    }

    private fun stopCat() {
        Session.disarm(this)
        release()
        stopSelf()
    }

    private fun release() {
        hide()
        app.eventTest.value = false
        if (started) {
            started = false
            displays?.unregisterDisplayListener(displayListener)
            screenCheck?.cancel()
            screenCheck = null
            screenRecovery.reset()
            cancelWindowRetry()
            accessTimeout?.cancel()
            accessTimeout = null
            reconnect.reset()
            Session.status.value = Session.Status()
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
            .apply {
                if (canInvite && !paused) addAction(Notification.Action.Builder(Icon.createWithResource(this@CatService,
                    R.drawable.ic_notification), getString(R.string.invite_now), PendingIntent.getService(this@CatService,
                    3, Intent(this@CatService, CatService::class.java).setAction(INVITE), flags)).build())
            }
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_notification),
                getString(R.string.overlay_stop), stop).build())
            .build()
    }

    companion object {
        internal const val RESTORE = "io.github.wboat.touchcat.RESTORE"
        private const val CHANNEL = "floating_cat"
    }
}
