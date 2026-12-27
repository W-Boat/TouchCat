package io.github.wboat.touchcat.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityEvent.*
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.*
import io.github.wboat.touchcat.TouchCatApp
import io.github.wboat.touchcat.engine.Gesture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Observes UI events only. No touch exploration, gesture dispatch or motion source subscription. */
class ScrollFollowService : AccessibilityService() {
    private val app get() = application as TouchCatApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queries = Dispatchers.IO.limitedParallelism(1)
    private var subscription: Job? = null
    private var lookup: Job? = null
    private var hint: Job? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private var lastProgress = 0L
    private var lastAction = 0L
    private var lastHint = 0L
    private var lastScroll = 0L
    private var lastPackage: String? = null
    private var tap: Tap? = null
    private var selection: Selection? = null
    private var anchors: Anchors? = null
    private val lists = mutableMapOf<String, ScrollPosition>()
    private val metrics get() = resources.displayMetrics

    private data class Tap(val window: Int, val time: Long, var selected: Boolean = false)
    private data class Selection(val window: Int, val start: Int, val end: Int)
    private data class ScrollPosition(val x: Int, val y: Int, val first: Int, val last: Int, val time: Long)
    private data class Anchors(val list: Int, val bounds: Rect, val rows: Map<Int, Rect>, val time: Long)

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.scrollConnected.value = true
        subscription?.cancel()
        subscription = scope.launch {
            // The next app can register its AccessibilityManager before our onStop runs.
            // Keep the user's filter stable across activity transitions. Gate the current
            // foreground locally in allowed(), before copying an event or looking up a node.
            combine(app.scrollTarget, app.eventTest, app.settings) { target, test, settings ->
                val packages = settings?.apps?.let { if (test) it + packageName else it }
                Pair(target != null && settings != null && packages?.isEmpty() != true, packages)
            }.distinctUntilChanged().collect { (active, packages) ->
                reset()
                val info = serviceInfo ?: return@collect
                info.packageNames = packages?.toTypedArray()
                info.flags = info.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                info.eventTypes = if (!active) 0 else TYPE_VIEW_SCROLLED or TYPE_VIEW_CLICKED or
                    TYPE_VIEW_LONG_CLICKED or TYPE_VIEW_TEXT_SELECTION_CHANGED or TYPE_WINDOW_CONTENT_CHANGED or
                    TYPE_VIEW_SELECTED or TYPE_VIEW_FOCUSED or TYPE_WINDOW_STATE_CHANGED or
                    (if (Build.VERSION.SDK_INT >= 34) TYPE_VIEW_TARGETED_BY_SCROLL else 0)
                serviceInfo = info
            }
        }
    }

    private fun reset() {
        lookup?.cancel()
        hint?.cancel()
        lastPackage = null
        lastProgress = 0L
        lastScroll = 0L
        lastAction = 0L
        lastHint = 0L
        lists.clear()
        tap = null
        selection = null
        anchors = null
    }

    private fun allowed(pkg: String): Boolean {
        val own = pkg == packageName
        return app.serviceActive.value && keyguard?.isKeyguardLocked == false &&
            if (own) app.settingsVisible.value && app.eventTest.value
            else !app.settingsVisible.value && app.settings.value?.apps?.contains(pkg) != false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val dispatch = app.scrollTarget.value ?: return
        if (event == null || event.isPassword || (Build.VERSION.SDK_INT >= 34 && event.isAccessibilityDataSensitive)) return
        val pkg = event.packageName?.toString() ?: return
        if (!allowed(pkg)) return
        if (Build.VERSION.SDK_INT >= 37 && event.displayId > Display.DEFAULT_DISPLAY) return
        val now = SystemClock.uptimeMillis()
        val type = event.eventType
        if (lastPackage != pkg) {
            // A selection toolbar can post its own window notifications while the
            // text view is still resolving the endpoint. A real new action wins.
            if (selection != null && now - lastAction < 1150 && (type == TYPE_WINDOW_CONTENT_CHANGED ||
                    (type == TYPE_WINDOW_STATE_CHANGED && event.className == "android.widget.FrameLayout"))) return
            if (lastPackage != null) dispatch(CatSignal.EndSelection)
            reset()
            lastPackage = pkg
        }
        val recentTap = tap?.takeIf { it.window == event.windowId && event.eventTime - it.time in 0L..480L }
        if (type == TYPE_VIEW_SELECTED && recentTap != null && event.eventTime - recentTap.time <= 180) {
            recentTap.selected = true
        }
        when (type) {
            TYPE_WINDOW_STATE_CHANGED -> {
                lists.clear()
                anchors = null
                if (lastProgress != 0L) dispatch(CatSignal.Progress(false))
                lastProgress = 0L
            }
            TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                val a = event.fromIndex
                val b = event.toIndex
                if (a < 0 || b < 0) return
                if (a == b) {
                    if (selection?.window == event.windowId) {
                        selection = null
                        lookup?.cancel()
                        dispatch(CatSignal.EndSelection)
                    }
                    return // Ignore caret movement, including typing.
                }
                val previous = selection?.takeIf { it.window == event.windowId }
                tap = null
                selection = Selection(event.windowId, a, b)
                val movingStart = previous != null && previous.start != a && previous.end == b
                val edge = if (movingStart) a else b
                val index = if (edge == maxOf(a, b)) edge - 1 else edge
                lastAction = now
                resolve(event, pkg, dispatch, index)
            }
            TYPE_VIEW_CLICKED, TYPE_VIEW_LONG_CLICKED -> {
                // Selection handles may also emit a long click after reporting the exact range.
                if (selection != null && now - lastAction < 220) return
                selection = null
                tap = if (type == TYPE_VIEW_CLICKED) Tap(event.windowId, event.eventTime) else null
                lastAction = now
                resolve(event, pkg, dispatch)
            }
            TYPE_VIEW_SCROLLED -> {
                // Some tab strips expose a plain ViewGroup with maxScrollX == 0,
                // even when the tap slides a page by several screen widths.
                if (recentTap != null && isPageTransition(event, recentTap)) return
                hint?.cancel()
                if (selection == null && now - lastAction > 180) lookup?.cancel()
                anchors = null
                lastScroll = now
                dispatch(scroll(event, now))
            }
            TYPE_WINDOW_CONTENT_CHANGED, TYPE_VIEW_SELECTED, TYPE_VIEW_FOCUSED, TYPE_VIEW_TARGETED_BY_SCROLL -> {
                if (event.className?.toString()?.endsWith("ProgressBar") == true) {
                    val done = event.itemCount > 0 && event.currentItemIndex >= event.itemCount
                    if (done || (now - lastProgress >= 250 && now - maxOf(lastAction, lastScroll) > 450)) {
                        lastProgress = if (done) 0 else now
                        dispatch(CatSignal.Progress(!done))
                    }
                    return
                }
                val state = Build.VERSION.SDK_INT >= 30 && event.contentChangeTypes and CONTENT_CHANGE_TYPE_STATE_DESCRIPTION != 0
                val subtree = type == TYPE_WINDOW_CONTENT_CHANGED && event.contentChangeTypes and CONTENT_CHANGE_TYPE_SUBTREE != 0
                if (type == TYPE_WINDOW_CONTENT_CHANGED && !state && !subtree && event.contentChangeTypes != 0) return
                if (now - lastAction < 210 || now - lastScroll < 150 || hint?.isActive == true) return
                if (subtree && now - lastHint < 85) return
                lastHint = now
                // A weak hint must never cancel an in-flight click or selection lookup.
                hint = query(event, pkg, dispatch, fallback = null) { node ->
                    if (node == null || node.isEditable) return@query null
                    when {
                        subtree && node.isScrollable -> sampleRows(node, now)
                        subtree && !state -> null
                        type == TYPE_VIEW_FOCUSED && !node.isClickable -> null
                        type == TYPE_WINDOW_CONTENT_CHANGED && !node.isCheckable && !(state && node.isClickable) -> null
                        else -> bounds(node)?.let { b ->
                            if (large(b)) null else if (type == TYPE_VIEW_TARGETED_BY_SCROLL)
                                CatSignal.Direct(Gesture.TRACK, b.exactCenterX(), b.exactCenterY())
                            else CatSignal.Point(b.exactCenterX(), b.exactCenterY())
                        }
                    }
                }
            }
        }
    }

    private fun isPageTransition(event: AccessibilityEvent, click: Tap): Boolean {
        val dx = if (Build.VERSION.SDK_INT >= 28) kotlin.math.abs(event.scrollDeltaX.toLong()) else 0L
        val dy = if (Build.VERSION.SDK_INT >= 28) kotlin.math.abs(event.scrollDeltaY.toLong()) else 0L
        if (dy > 1) return false
        if (dx > 1 && (click.selected || dx >= metrics.widthPixels / 2)) return true
        return event.className?.contains("ViewPager") == true ||
            (event.maxScrollX > 0 && event.maxScrollY <= 0 && event.eventTime - click.time < 240)
    }

    private fun scroll(e: AccessibilityEvent, now: Long): CatSignal.Scroll {
        val key = "${e.windowId}/${e.className}"
        if (lists.size >= 12 && key !in lists) lists.clear()
        val next = ScrollPosition(e.scrollX, e.scrollY, e.fromIndex, e.toIndex, now)
        val old = lists.put(key, next)?.takeIf { now - it.time < 8000 }
        // AccessibilityRecord initializes both delta fields to UNDEFINED (-1). It also
        // uses zero offsets for index-only adapters. Never turn missing data into drift.
        var dx = if (Build.VERSION.SDK_INT >= 28) e.scrollDeltaX else 0
        var dy = if (Build.VERSION.SDK_INT >= 28) e.scrollDeltaY else 0
        if (dx == -1 && dy == -1) { dx = 0; dy = 0 }
        fun difference(current: Int, previous: Int) = if (current >= 0 && previous >= 0) current - previous else 0
        if (dx == 0 && dy == 0 && old != null) {
            dx = difference(next.x, old.x)
            dy = difference(next.y, old.y)
            if (dx == 0 && dy == 0) {
                val rows = difference(next.first, old.first).takeIf { it != 0 } ?: difference(next.last, old.last)
                dy = rows.coerceIn(-5, 5) * (64 * metrics.density).toInt()
            }
        }
        if (old == null && dx == 0 && dy == 0) {
            // First absolute-only report. Use the top/bottom boundary if available.
            val step = (80 * metrics.density).toInt()
            when {
                next.x > 0 && next.y == 0 -> dx = minOf(next.x, step)
                next.y > 0 || next.first > 0 -> dy = step
                e.maxScrollY > 0 || (next.first == 0 && next.last in 1 until e.itemCount - 1) -> dy = -step
                e.maxScrollX > 0 -> dx = -step
            }
        }
        return CatSignal.Scroll(dx, dy)
    }

    private fun resolve(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit, index: Int? = null) {
        hint?.cancel()
        lookup?.cancel()
        val hold = index != null || event.eventType == TYPE_VIEW_LONG_CLICKED
        val count = event.itemCount
        val fallback = CatSignal.AtCat(hold)
        lookup = query(event, pkg, dispatch, fallback) { node ->
            if (node == null) return@query fallback
            if (node.isEditable && !hold) return@query null
            val b = bounds(node) ?: return@query fallback
            if (index != null) {
                val box = characterBox(node, index)
                if (box != null && box.intersect(RectF(b))) {
                    return@query selectionPoint(box.centerX(), box.top, box.bottom)
                }
                if (count > index && !large(b)) {
                    val fraction = ((index + .5f) / count).coerceIn(.06f, .94f)
                    return@query selectionPoint(b.left + fraction * b.width(), b.top.toFloat(), b.bottom.toFloat())
                }
            }
            if (large(b)) fallback else CatSignal.Point(b.exactCenterX(), b.exactCenterY(), hold)
        }
    }

    // Follow the moving endpoint, leaving the word, handles and floating toolbar readable.
    private fun selectionPoint(x: Float, top: Float, bottom: Float): CatSignal.Point {
        val gap = 92f * metrics.density
        val y = if (bottom + gap < metrics.heightPixels - 42f * metrics.density) bottom + gap else top - gap
        return CatSignal.Point(x, y.coerceIn(0f, metrics.heightPixels.toFloat()), true)
    }

    private fun bounds(node: AccessibilityNodeInfo): Rect? {
        val b = Rect()
        node.getBoundsInScreen(b)
        return b.takeIf { !it.isEmpty && it.intersect(0, 0, metrics.widthPixels, metrics.heightPixels) }
    }

    private fun large(b: Rect) = b.width() > metrics.widthPixels * .92f && b.height() > metrics.heightPixels * .75f

    @Suppress("DEPRECATION")
    private fun characterBox(node: AccessibilityNodeInfo, index: Int): RectF? {
        val key = EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        if (key !in node.availableExtraData) return null
        val args = Bundle().apply {
            putInt(EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, index)
            putInt(EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 1)
        }
        if (!node.refreshWithExtraData(key, args)) return null
        return (node.extras.getParcelableArray(key)?.firstOrNull() as? RectF)?.let { RectF(it) }
    }

    // Some lists only invalidate a subtree. Compare two stable, non-editable row bounds
    // in the same viewport, never traverse the window or treat arbitrary redraws as taps.
    @Suppress("DEPRECATION")
    private suspend fun sampleRows(node: AccessibilityNodeInfo, now: Long): CatSignal? {
        val outer = bounds(node) ?: return null
        val rows = mutableMapOf<Int, Rect>()
        for (i in 0 until minOf(node.childCount, 4)) {
            val row = (if (Build.VERSION.SDK_INT >= 33) node.getChild(i, 0) else node.getChild(i)) ?: continue
            try {
                if (!row.isPassword && !row.isEditable && row.isVisibleToUser &&
                    (Build.VERSION.SDK_INT < 34 || !row.isAccessibilityDataSensitive)) {
                    val rect = Rect()
                    row.getBoundsInScreen(rect)
                    if (Rect.intersects(rect, outer)) rows[row.hashCode()] = rect
                }
            } finally { if (Build.VERSION.SDK_INT < 33) row.recycle() }
        }
        val current = Anchors(node.hashCode(), outer, rows, now)
        val old = withContext(Dispatchers.Main.immediate) { anchors.also { anchors = current } }
        if (old == null || old.list != current.list || old.bounds != outer || now - old.time > 480) return null
        val shifts = rows.mapNotNull { (id, box) ->
            val prior = old.rows[id] ?: return@mapNotNull null
            if (prior.width() != box.width() || prior.height() != box.height()) return@mapNotNull null
            CatSignal.Scroll(prior.left - box.left, prior.top - box.top)
        }
        return shifts.firstOrNull { (it.dx != 0 || it.dy != 0) && shifts.count { other -> other == it } >= 2 }
    }

    @Suppress("DEPRECATION")
    private fun query(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit,
                      fallback: CatSignal?, read: suspend (AccessibilityNodeInfo?) -> CatSignal?): Job {
        val copy = AccessibilityEvent.obtain(event)
        return scope.launch {
            try {
                val signal = withContext(queries) {
                    if (SystemClock.uptimeMillis() - copy.eventTime > 850) return@withContext null
                    try {
                        val node = if (Build.VERSION.SDK_INT >= 33) copy.getSource(0) else copy.source
                        try {
                            if (node != null && (node.isPassword || node.packageName?.toString() != pkg ||
                                    (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive))) null
                            else read(node)
                        } finally { if (node != null && Build.VERSION.SDK_INT < 33) node.recycle() }
                    } catch (_: RuntimeException) { fallback }
                }
                if (signal != null && app.scrollTarget.value === dispatch && lastPackage == pkg && allowed(pkg) &&
                    SystemClock.uptimeMillis() - copy.eventTime <= 850) dispatch(signal)
            } finally { if (Build.VERSION.SDK_INT < 33) copy.recycle() }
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
