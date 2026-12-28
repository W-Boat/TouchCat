package io.github.wboat.touchcat.overlay

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.view.accessibility.AccessibilityEventCompat
import io.github.wboat.touchcat.TouchCatApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An optional, positionless reaction when no stronger event arrives. Never
 * inspect an outside event's coordinates, reconstruct a path or replay input. */
internal class OutsidePress(private val service: AccessibilityService, private val scope: CoroutineScope) {
    private val app get() = service.application as TouchCatApp
    private val lock by lazy { service.getSystemService(KeyguardManager::class.java) }
    private val listener: () -> Unit = ::onPress
    private var job: Job? = null
    private var blockedUntil = 0L

    fun connect() { app.onOutsidePress = listener }

    fun disconnect() {
        if (app.onOutsidePress === listener) app.onOutsidePress = null
        cancel()
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun observe(event: AccessibilityEvent) {
        if (app.settings.value?.blankTap != true) return
        val sensitive = event.isPassword || (Build.VERSION.SDK_INT >= 34 && event.isAccessibilityDataSensitive)
        if (!sensitive && event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            event.contentChangeTypes and (AccessibilityEventCompat.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION or
                AccessibilityEventCompat.CONTENT_CHANGE_TYPE_CHECKED) == 0 && event.fromIndex < 0 &&
            event.scrollX <= 0 && event.scrollY <= 0 && event.maxScrollX <= 0 && event.maxScrollY <= 0) return
        cancel()
        // Late delivery from the same interaction must also disarm the fallback.
        blockedUntil = SystemClock.uptimeMillis() + if (sensitive) 1000L else 90L
    }

    private fun active() = app.onOutsidePress === listener && app.settings.value?.blankTap == true &&
        app.serviceActive.value && app.scrollConnected.value && !app.settingsVisible.value &&
        lock?.isKeyguardLocked == false && app.settings.value?.apps?.isEmpty() != true

    private fun onPress() {
        val target = app.scrollTarget.value ?: return
        val now = SystemClock.uptimeMillis()
        if (now < blockedUntil || !active()) return
        cancel()
        blockedUntil = now + 290L
        job = scope.launch {
            delay(310)
            if (!active()) return@launch
            val pkg = withContext(Dispatchers.IO) { activeApplication() } ?: return@launch
            if (SystemClock.uptimeMillis() - now <= 540 && active() && app.scrollTarget.value === target &&
                pkg != service.packageName && app.settings.value?.apps?.contains(pkg) != false) {
                target(CatSignal.Pat)
            }
        }
    }

    // Look only at foreground window metadata and input-focus flags. Decline
    // ambiguous, system, keyboard, editing and locked contexts. No tree walks.
    @Suppress("DEPRECATION")
    private fun activeApplication(): String? {
        val windows = try { service.windows } catch (_: RuntimeException) { return null }
        try {
            if (windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) return null
            val win = windows.singleOrNull { it.isActive && it.isFocused &&
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION } ?: return null
            val root = (if (Build.VERSION.SDK_INT >= 33) win.getRoot(0) else win.root) ?: return null
            try {
                if (root.isPassword || root.isEditable || (Build.VERSION.SDK_INT >= 34 && root.isAccessibilityDataSensitive)) return null
                val focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                try {
                    if (focus != null && (focus.isPassword || focus.isEditable ||
                            (Build.VERSION.SDK_INT >= 34 && focus.isAccessibilityDataSensitive))) return null
                } finally {
                    if (focus !== root && Build.VERSION.SDK_INT < 33) focus?.recycle()
                }
                return root.packageName?.toString()?.takeIf { it.isNotEmpty() }
            } finally {
                if (Build.VERSION.SDK_INT < 33) root.recycle()
            }
        } catch (_: RuntimeException) {
            return null
        } finally {
            if (Build.VERSION.SDK_INT < 33) windows.forEach { it.recycle() }
        }
    }
}
