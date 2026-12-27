package io.github.wboat.touchcat.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import io.github.wboat.touchcat.TouchCatApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Only receives semantic events while the visible, touch-through scroll cat is running. */
class ScrollFollowService : AccessibilityService() {
    private val app get() = application as TouchCatApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var subscription: kotlinx.coroutines.Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.scrollConnected.value = true
        subscription?.cancel()
        subscription = scope.launch {
            app.scrollTarget.map { it != null }.distinctUntilChanged().collect { active ->
                val info = serviceInfo ?: return@collect
                info.eventTypes = if (active) AccessibilityEvent.TYPE_VIEW_SCROLLED or
                    AccessibilityEvent.TYPE_VIEW_CLICKED else 0
                serviceInfo = info
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val dispatch = app.scrollTarget.value ?: return
        if (event == null || event.isPassword || app.settingsVisible.value || !app.serviceActive.value) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> dispatch(0, 0)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (Build.VERSION.SDK_INT >= 28) {
                val dx = event.scrollDeltaX
                val dy = event.scrollDeltaY
                if (dx != 0 || dy != 0) dispatch(dx, dy)
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        subscription?.cancel()
        app.scrollConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        app.scrollConnected.value = false
        super.onDestroy()
    }
}
