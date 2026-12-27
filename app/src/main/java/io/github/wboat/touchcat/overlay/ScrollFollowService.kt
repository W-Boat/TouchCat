package io.github.wboat.touchcat.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityEvent.*
import io.github.wboat.touchcat.TouchCatApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Gesture delegation is off unless a user-selected app is focused and the cat is visible. */
class ScrollFollowService : AccessibilityService() {
    private val app get() = application as TouchCatApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var subscription: kotlinx.coroutines.Job? = null
    private var landing: Landing? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val bounds = Rect()
    private var lastProgress = 0L
    private var lastDirect = -10_000L
    private var lastWindow = -1
    private var lastIndex = -1

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.scrollConnected.value = true
        subscription?.cancel()
        subscription = scope.launch {
            combine(app.scrollTarget, app.settings) { target, settings ->
                Pair(target != null, if (target != null) settings?.touchApps.orEmpty() else emptySet())
            }.distinctUntilChanged().collect { (active, allowed) ->
                resetLanding()
                val info = serviceInfo ?: return@collect
                info.eventTypes = if (active) TYPE_VIEW_SCROLLED or TYPE_VIEW_CLICKED or
                    TYPE_VIEW_LONG_CLICKED or TYPE_WINDOW_CONTENT_CHANGED or TYPE_VIEW_SELECTED or
                    TYPE_WINDOW_STATE_CHANGED else 0
                val direct = active && allowed.isNotEmpty() && Build.VERSION.SDK_INT >= 33
                if (direct) {
                    info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    info.eventTypes = info.eventTypes or TYPE_WINDOWS_CHANGED or TYPE_VIEW_FOCUSED
                } else info.flags = info.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS.inv()
                serviceInfo = info
                if (Build.VERSION.SDK_INT >= 33 && direct) {
                    landing = Landing(this@ScrollFollowService, allowed) { x, y ->
                        val send = app.scrollTarget.value
                        if (send != null && allowedNow()) {
                            lastDirect = SystemClock.uptimeMillis()
                            send(CatSignal.Point(x, y))
                        }
                    }.also { it.refresh() }
                }
            }
        }
    }

    private fun allowedNow() = !app.settingsVisible.value && app.serviceActive.value &&
        keyguard?.isKeyguardLocked == false

    private fun resetLanding() {
        if (Build.VERSION.SDK_INT >= 33) landing?.close()
        landing = null
        lastDirect = -10_000L
        lastWindow = -1
        lastIndex = -1
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val dispatch = app.scrollTarget.value ?: return
        if (event == null) return
        if (event.isPassword || !allowedNow()) {
            if (Build.VERSION.SDK_INT >= 33) landing?.pause()
            return
        }
        if (Build.VERSION.SDK_INT >= 37 && event.displayId > Display.DEFAULT_DISPLAY) return
        if (Build.VERSION.SDK_INT >= 33) {
            when (event.eventType) {
                TYPE_WINDOWS_CHANGED, TYPE_WINDOW_STATE_CHANGED -> landing?.refresh()
                TYPE_VIEW_FOCUSED -> if (event.className?.toString()?.endsWith("EditText") == true) landing?.pause()
            }
        }
        if (event.packageName == packageName) return
        val now = SystemClock.uptimeMillis()
        when (event.eventType) {
            TYPE_WINDOW_STATE_CHANGED -> {
                lastIndex = -1
                if (lastProgress != 0L) dispatch(CatSignal.Progress(false))
                lastProgress = 0L
            }
            TYPE_VIEW_CLICKED, TYPE_VIEW_LONG_CLICKED -> {
                val hold = event.eventType == TYPE_VIEW_LONG_CLICKED
                if (now - lastDirect in 0L..(if (hold) 1500L else 650L)) {
                    if (hold) dispatch(CatSignal.Hold)
                    return
                }
                val point = clickCenter(event, hold)
                if (point != null) dispatch(point) else dispatch(CatSignal.Swat)
            }
            TYPE_VIEW_SCROLLED -> if (Build.VERSION.SDK_INT >= 28) {
                val dx = event.scrollDeltaX
                var dy = event.scrollDeltaY
                if (dx == 0 && dy == 0 && lastWindow == event.windowId && lastIndex >= 0 && event.fromIndex >= 0) {
                    dy = (event.fromIndex - lastIndex).coerceIn(-4, 4) * (64 * resources.displayMetrics.density).toInt()
                }
                lastWindow = event.windowId
                lastIndex = event.fromIndex
                if (dx != 0 || dy != 0) dispatch(CatSignal.Scroll(dx, dy))
            }
            TYPE_WINDOW_CONTENT_CHANGED, TYPE_VIEW_SELECTED -> {
                // Only real progress indicators. Generic layout changes and media sliders don't qualify.
                if (event.className?.toString()?.endsWith("ProgressBar") != true) return
                val done = event.itemCount > 0 && event.currentItemIndex >= event.itemCount
                if (done || now - lastProgress >= 250L) {
                    lastProgress = if (done) 0L else now
                    dispatch(CatSignal.Progress(!done))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun clickCenter(event: AccessibilityEvent, hold: Boolean): CatSignal.Point? {
        val source = if (Build.VERSION.SDK_INT >= 33) event.getSource(0) else event.source
        source ?: return null
        try {
            if (source.isPassword || source.isEditable || !source.isVisibleToUser) return null
            source.getBoundsInScreen(bounds)
            val metrics = resources.displayMetrics
            if (bounds.isEmpty || !bounds.intersect(0, 0, metrics.widthPixels, metrics.heightPixels)) return null
            if (bounds.width() > metrics.widthPixels * .92f && bounds.height() > metrics.heightPixels * .75f) return null
            return CatSignal.Point(bounds.exactCenterX(), bounds.exactCenterY(), hold)
        } finally {
            if (Build.VERSION.SDK_INT < 33) source.recycle()
        }
    }

    override fun onInterrupt() {
        if (Build.VERSION.SDK_INT >= 33) landing?.pause()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        subscription?.cancel()
        resetLanding()
        app.scrollConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        resetLanding()
        app.scrollConnected.value = false
        super.onDestroy()
    }
}
