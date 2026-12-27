package io.github.wboat.touchcat.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.TouchInteractionController
import android.app.KeyguardManager
import android.graphics.Rect
import android.view.Display
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi

/** Optional, per-application first contact only. No injection, gesture replay or event storage. */
@RequiresApi(33)
internal class Landing(
    private val service: AccessibilityService,
    private val allowed: Set<String>,
    private val target: (Float, Float) -> Unit,
) : TouchInteractionController.Callback, AutoCloseable {
    private val manager = requireNotNull(service.getSystemService(AccessibilityManager::class.java))
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val controller = service.getTouchInteractionController(Display.DEFAULT_DISPLAY)
    private val region = Rect()
    private var enabled = false
    private var closed = false
    private var failed = false
    private val servicesChanged = AccessibilityManager.AccessibilityServicesStateChangeListener {
        if (enabled && otherExplorer()) pause()
    }

    init { manager.addAccessibilityServicesStateChangeListener(service.mainExecutor, servicesChanged) }

    private fun otherExplorer() = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { it.resolveInfo.serviceInfo.packageName != service.packageName && it.flags and EXPLORE != 0 }

    private fun allowedWindow(): Boolean {
        if (keyguard?.isKeyguardLocked != false) return false
        val windows = service.windows
        if (windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) return false
        val active = windows.singleOrNull { it.isActive && it.isFocused } ?: return false
        if (active.type != AccessibilityWindowInfo.TYPE_APPLICATION) return false
        val root = active.getRoot(0) ?: return false
        if (root.isPassword || root.isEditable || root.packageName?.toString() !in allowed) return false
        active.getBoundsInScreen(region)
        return !region.isEmpty
    }

    fun refresh() {
        if (closed || failed) return
        if (!runCatching { allowedWindow() && !otherExplorer() }.getOrDefault(false)) return pause()
        if (enabled || manager.isTouchExplorationEnabled) return
        val info = service.serviceInfo ?: return
        try {
            controller.registerCallback(service.mainExecutor, this)
            enabled = true
            info.flags = info.flags or EXPLORE
            service.serviceInfo = info
        } catch (_: RuntimeException) {
            failed = true
            pause()
        }
    }

    override fun onMotionEvent(event: MotionEvent) {
        if (!enabled || closed || event.actionMasked != MotionEvent.ACTION_DOWN) return
        // Return control before doing any work. The system owns all following motion.
        try {
            controller.requestDelegating()
        } catch (_: RuntimeException) {
            failed = true
            pause()
            return
        }
        if (event.pointerCount != 1 || !runCatching { allowedWindow() }.getOrDefault(false)) return
        val x = event.rawX
        val y = event.rawY
        if (region.contains(x.toInt(), y.toInt())) target(x, y)
    }

    override fun onStateChanged(state: Int) = Unit

    fun pause() {
        if (!enabled) return
        enabled = false
        region.setEmpty()
        runCatching {
            service.serviceInfo?.let { info ->
                info.flags = info.flags and EXPLORE.inv()
                service.serviceInfo = info
            }
        }
        runCatching { controller.unregisterCallback(this) }
    }

    override fun close() {
        closed = true
        pause()
        manager.removeAccessibilityServicesStateChangeListener(servicesChanged)
    }

    private companion object {
        const val EXPLORE = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
    }
}
