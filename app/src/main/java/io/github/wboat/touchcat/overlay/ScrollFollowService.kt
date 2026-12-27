package io.github.wboat.touchcat.overlay

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityEvent.*
import io.github.wboat.touchcat.TouchCatApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Observes completed UI events only. Never takes ownership of a gesture. */
class ScrollFollowService : AccessibilityService() {
    private val app get() = application as TouchCatApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queries = Dispatchers.IO.limitedParallelism(1)
    private var subscription: Job? = null
    private var lookup: Job? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private var lastProgress = 0L
    private var lastWindow = -1
    private var lastIndex = -1
    private var previousX = -1
    private var previousY = -1

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.scrollConnected.value = true
        subscription?.cancel()
        subscription = scope.launch {
            combine(app.scrollTarget, app.settingsVisible, app.eventTest, app.settings) { target, visible, test, settings ->
                val packages = if (visible) setOf(packageName) else settings?.apps
                Pair(target != null && (!visible || test) && packages?.isEmpty() != true, packages)
            }.distinctUntilChanged().collect { (active, packages) ->
                reset()
                val info = serviceInfo ?: return@collect
                // Send an explicit empty list when leaving a restricted package set.
                info.packageNames = packages.orEmpty().toTypedArray()
                info.eventTypes = if (active) TYPE_VIEW_SCROLLED or TYPE_VIEW_CLICKED or
                    TYPE_VIEW_LONG_CLICKED or TYPE_WINDOW_CONTENT_CHANGED or TYPE_VIEW_SELECTED or
                    TYPE_WINDOW_STATE_CHANGED else 0
                serviceInfo = info
            }
        }
    }

    private fun reset() {
        lookup?.cancel()
        lastWindow = -1
        previousX = -1
        previousY = -1
        lastIndex = -1
    }

    private fun allowed(own: Boolean) = app.serviceActive.value &&
        (!own || app.eventTest.value) && (!app.settingsVisible.value || own) &&
        keyguard?.isKeyguardLocked == false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val dispatch = app.scrollTarget.value ?: return
        if (event == null || event.isPassword) return
        val pkg = event.packageName?.toString() ?: return
        val own = pkg == packageName
        if (!own && app.settings.value?.apps?.contains(pkg) == false) return
        if (!allowed(own)) return
        if (Build.VERSION.SDK_INT >= 37 && event.displayId > Display.DEFAULT_DISPLAY) return
        val now = SystemClock.uptimeMillis()
        when (event.eventType) {
            TYPE_WINDOW_STATE_CHANGED -> {
                lastWindow = -1
                if (lastProgress != 0L) dispatch(CatSignal.Progress(false))
                lastProgress = 0L
            }
            TYPE_VIEW_CLICKED, TYPE_VIEW_LONG_CLICKED -> resolve(event, own, dispatch)
            TYPE_VIEW_SCROLLED -> if (Build.VERSION.SDK_INT >= 28) {
                var dx = event.scrollDeltaX
                var dy = event.scrollDeltaY
                if (dx == 0 && dy == 0 && lastWindow == event.windowId) {
                    if (previousX >= 0 && event.scrollX >= 0) dx = event.scrollX - previousX
                    if (previousY >= 0 && event.scrollY >= 0) dy = event.scrollY - previousY
                    if (dx == 0 && dy == 0 && lastIndex >= 0 && event.fromIndex >= 0) {
                        dy = (event.fromIndex - lastIndex).coerceIn(-4, 4) * (64 * resources.displayMetrics.density).toInt()
                    }
                }
                lastWindow = event.windowId
                previousX = event.scrollX
                previousY = event.scrollY
                lastIndex = event.fromIndex
                if (dx != 0 || dy != 0) {
                    lookup?.cancel()
                    dispatch(CatSignal.Scroll(dx, dy))
                }
            }
            TYPE_WINDOW_CONTENT_CHANGED, TYPE_VIEW_SELECTED -> {
                if (event.className?.toString()?.endsWith("ProgressBar") != true) {
                    val stateChanged = Build.VERSION.SDK_INT >= 30 &&
                        event.contentChangeTypes and CONTENT_CHANGE_TYPE_STATE_DESCRIPTION != 0
                    if (stateChanged || event.eventType == TYPE_VIEW_SELECTED) resolve(event, own, dispatch)
                    return
                }
                val done = event.itemCount > 0 && event.currentItemIndex >= event.itemCount
                if (done || now - lastProgress >= 250L) {
                    lastProgress = if (done) 0L else now
                    dispatch(CatSignal.Progress(!done))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolve(event: AccessibilityEvent, own: Boolean, dispatch: (CatSignal) -> Unit) {
        // A node query can wait for the source application. Never perform that IPC on the UI thread.
        lookup?.cancel()
        val copy = AccessibilityEvent.obtain(event)
        lookup = scope.launch {
            try {
                val point = withContext(queries) {
                    if (SystemClock.uptimeMillis() - copy.eventTime > 850) return@withContext null
                    val node = try {
                        if (Build.VERSION.SDK_INT >= 33) copy.getSource(0) else copy.source
                    } catch (_: RuntimeException) { null } ?: return@withContext null
                    try {
                        if (node.isPassword || node.isEditable || !node.isVisibleToUser) return@withContext null
                        if (copy.eventType == TYPE_WINDOW_CONTENT_CHANGED && !node.isCheckable && !node.isClickable) return@withContext null
                        val b = Rect()
                        node.getBoundsInScreen(b)
                        val m = resources.displayMetrics
                        if (!b.intersect(0, 0, m.widthPixels, m.heightPixels) || b.isEmpty ||
                            (b.width() > m.widthPixels * .92f && b.height() > m.heightPixels * .75f)) null
                        else CatSignal.Point(b.exactCenterX(), b.exactCenterY(), copy.eventType == TYPE_VIEW_LONG_CLICKED)
                    } finally {
                        if (Build.VERSION.SDK_INT < 33) node.recycle()
                    }
                }
                if (point != null && app.scrollTarget.value === dispatch && allowed(own) &&
                    SystemClock.uptimeMillis() - copy.eventTime <= 850) dispatch(point)
            } finally {
                if (Build.VERSION.SDK_INT < 33) copy.recycle()
            }
        }
    }

    override fun onInterrupt() = reset()

    override fun onUnbind(intent: Intent?): Boolean {
        subscription?.cancel()
        reset()
        app.scrollConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        app.scrollConnected.value = false
        super.onDestroy()
    }
}
