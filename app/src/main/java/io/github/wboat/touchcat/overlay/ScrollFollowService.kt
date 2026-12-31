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
import androidx.core.view.accessibility.AccessibilityEventCompat
import io.github.wboat.touchcat.TouchCatApp
import io.github.wboat.touchcat.engine.Gesture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Observes UI events only. No touch exploration, gesture dispatch or motion source subscription. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScrollFollowService : AccessibilityService() {
    private val app get() = application as TouchCatApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val outside by lazy { OutsidePress(this, scope) }
    // A slow provider serving a list of children must not hold up a click or a selection handle.
    // Cancelling a coroutine cannot interrupt a blocking Binder lookup. Leave a
    // second slot for the newest click or handle position while the old one exits.
    private val actions = Dispatchers.IO.limitedParallelism(2)
    private val hints = Dispatchers.IO.limitedParallelism(1)
    private var subscription: Job? = null
    private var lookup: Job? = null
    private var hint: Job? = null
    private var incompleteRange: Job? = null
    private var sample: Job? = null
    private var estimate: Job? = null
    private var viewportQuery: Job? = null
    private var viewport: Rect? = null
    private var viewportSource: ScrollSource? = null
    private var viewportTime = 0L
    private var pendingScroll: CatSignal.Scroll? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val metrics get() = resources.displayMetrics
    private var lastPackage: String? = null
    private var lastWindow = 0L
    private var lastProgress = 0L
    private var lastAction = 0L
    private var lastSample = 0L
    private var lastScroll = 0L
    private var lastSelected: Pair<Int, Long>? = null
    private var tap: TabClick? = null
    private var selection: SelectionRange? = null
    private var nearby: LocatedPoint? = null
    private var lastPoint: FollowPoint? = null
    private var anchors: RowSample? = null
    private var lastInferred: InferredScroll? = null
    private val lists = ScrollHistory()

    private data class LocatedPoint(val point: FollowPoint, val bounds: Rect)
    private fun Rect.rowBox() = RowBox(left, top, width(), height())
    private data class InferredScroll(val window: Int, val reading: ScrollReading, val time: Long)

    override fun onServiceConnected() {
        super.onServiceConnected()
        outside.connect()
        app.scrollConnected.value = true
        subscription?.cancel()
        subscription = scope.launch {
            // Keep the subscription stable across activity transitions. Check the current
            // foreground before copying events, and again before using asynchronous results.
            combine(app.scrollTarget, app.eventTest, app.settings) { target, test, settings ->
                val packages = settings?.apps?.let { if (test) it + packageName else it }
                val active = target != null && settings != null && packages?.isEmpty() != true
                Triple(active, packages, active && settings?.blankTap == true)
            }.distinctUntilChanged().collect { (active, packages, blankTap) ->
                reset()
                val info = serviceInfo ?: return@collect
                info.packageNames = packages?.toTypedArray()
                val windows = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                val flags = info.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                info.flags = if (blankTap) flags or windows else flags and windows.inv()
                info.eventTypes = if (!active) 0 else TYPE_VIEW_SCROLLED or TYPE_VIEW_CLICKED or
                    TYPE_VIEW_LONG_CLICKED or TYPE_VIEW_TEXT_SELECTION_CHANGED or TYPE_WINDOW_CONTENT_CHANGED or
                    TYPE_VIEW_SELECTED or TYPE_VIEW_FOCUSED or TYPE_WINDOW_STATE_CHANGED or
                    (if (Build.VERSION.SDK_INT >= 34) TYPE_VIEW_TARGETED_BY_SCROLL else 0)
                serviceInfo = info
            }
        }
    }

    private fun resetScroll() {
        clearViewport()
        estimate?.cancel()
        sample?.cancel()
        anchors = null
        lastInferred = null
        lastScroll = 0L
        lastSample = 0L
        lists.clear()
    }

    private fun clearViewport() {
        viewportQuery?.cancel()
        viewport = null
        viewportSource = null
        pendingScroll = null
    }

    private fun reset() {
        outside.cancel()
        lookup?.cancel()
        hint?.cancel()
        incompleteRange?.cancel()
        resetScroll()
        lastPackage = null
        lastWindow = 0L
        lastProgress = 0L
        lastAction = 0L
        lastSelected = null
        tap = null
        nearby = null
        lastPoint = null
        selection = null
    }

    private fun allowed(pkg: String): Boolean {
        val settings = app.settings.value ?: return false
        return app.serviceActive.value && keyguard?.isKeyguardLocked == false &&
            if (pkg == packageName) app.settingsVisible.value && app.eventTest.value
            else !app.settingsVisible.value && settings.apps?.contains(pkg) != false
    }

    private fun current(pkg: String, dispatch: (CatSignal) -> Unit, at: Long) =
        app.scrollTarget.value === dispatch && lastPackage == pkg && allowed(pkg) &&
            freshEvent(at, SystemClock.uptimeMillis())

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        outside.observe(event)
        val dispatch = app.scrollTarget.value ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg.isBlank() || !allowed(pkg)) return
        if (Build.VERSION.SDK_INT >= 37 && event.displayId > Display.DEFAULT_DISPLAY) return
        if (event.isPassword || (Build.VERSION.SDK_INT >= 34 && event.isAccessibilityDataSensitive)) {
            // Never allow a pending hint to resolve over a sensitive field.
            reset()
            dispatch(CatSignal.EndSelection)
            return
        }
        val at = event.eventTime
        val type = event.eventType
        val window = event.windowId
        if (!freshEvent(at, SystemClock.uptimeMillis())) return
        // A delayed selection notification can still explain the pager animation of a newer tap.
        if (at < maxOf(lastWindow, lastAction, lastScroll)) {
            if (pkg == lastPackage && type == TYPE_VIEW_SELECTED && tap?.window == window) tap?.select(at)
            return
        }
        if (lastPackage != pkg) {
            // Floating selection toolbars and notifications can redraw over a pending action.
            val pending = (selection != null && at - lastAction < 1150) || (tap != null && at - lastAction < 700)
            if (pending && (type == TYPE_WINDOW_CONTENT_CHANGED ||
                    (type == TYPE_WINDOW_STATE_CHANGED && event.className == "android.widget.FrameLayout"))) return
            // Package changes can just be a notification or a redraw. A normal
            // click has no selection to release and its marker should expire normally.
            if (lastPackage != null && selection != null) dispatch(CatSignal.EndSelection)
            reset()
            lastPackage = pkg
        }
        when (type) {
            TYPE_WINDOW_STATE_CHANGED -> {
                resetScroll()
                lastWindow = at
                nearby = null
                lastSelected = null
                hint?.cancel()
                incompleteRange?.cancel()
                if (lastProgress != 0L) dispatch(CatSignal.Progress(false))
                lastProgress = 0L
            }
            TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                val range = SelectionRange(window, event.fromIndex, event.toIndex)
                incompleteRange?.cancel()
                if (range.valid && range.empty) {
                    if (selection?.window == window) {
                        selection = null
                        lookup?.cancel()
                        lastAction = at
                        dispatch(CatSignal.EndSelection)
                    }
                    return // A caret move, including typing, never starts a gesture or a node query.
                }
                if (range.valid && range == selection && at - lastAction < 120) return
                resolve(event, pkg, dispatch, range)
            }
            TYPE_VIEW_CLICKED, TYPE_VIEW_LONG_CLICKED -> {
                if (selection?.window == window && at - lastAction < 220) return
                incompleteRange?.cancel()
                resolve(event, pkg, dispatch)
            }
            TYPE_VIEW_SCROLLED -> scroll(event, pkg, dispatch)
            TYPE_WINDOW_CONTENT_CHANGED, TYPE_VIEW_SELECTED, TYPE_VIEW_FOCUSED, TYPE_VIEW_TARGETED_BY_SCROLL ->
                observeHint(event, pkg, dispatch)
            else -> return
        }
    }

    private fun observeHint(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit) {
        val widget = event.className?.toString()
        val type = event.eventType
        val window = event.windowId
        val at = event.eventTime
        if (widget?.endsWith("ProgressBar") == true) {
            val done = event.itemCount > 0 && event.currentItemIndex >= event.itemCount
            if ((done && lastProgress > 0) || (!done && at - lastProgress >= 250 && at - maxOf(lastAction, lastScroll) > 450)) {
                lastProgress = if (done) 0L else at
                dispatch(CatSignal.Progress(!done))
            }
            return
        }
        if (type == TYPE_VIEW_SELECTED) {
            lastSelected = window to at
            // Some tabs publish only SELECTED, or publish it before CLICKED. Shield
            // the pending tab lookup from its own horizontal page animation.
            if (tap?.takeIf { it.window == window }?.select(at) != true &&
                selection == null && at - lastScroll > 180) {
                tap = TabClick(window, at).apply { select(at) }
            }
        }
        val changes = event.contentChangeTypes
        // Compose and Chromium can emit CHECKED even when running on an older platform.
        val checked = changes and AccessibilityEventCompat.CONTENT_CHANGE_TYPE_CHECKED != 0
        val state = changes and AccessibilityEventCompat.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION != 0
        if ((state || type == TYPE_VIEW_SELECTED) && widget?.endsWith("SeekBar") == true) {
            hint?.cancel()
            hint = query(event, pkg, dispatch, hints, read = { node ->
                if (node == null || node.isEditable || !node.isVisibleToUser) return@query null
                rangePoint(node, type)
            }) { point ->
                if (at >= maxOf(lastScroll, lastAction)) dispatch(point)
            }
            return
        }
        val subtree = type == TYPE_WINDOW_CONTENT_CHANGED && changes and CONTENT_CHANGE_TYPE_SUBTREE != 0
        if (subtree && !state && !checked) {
            if (at - lastAction >= 210 && at - lastScroll >= 150) {
                sampleList(event, pkg, dispatch, event.reading(), subtree = true)
            }
            return
        }
        if (type == TYPE_WINDOW_CONTENT_CHANGED && !state && !checked && changes != 0) return
        val forTap = tap?.window == window && lookup?.isActive == true && at - lastAction <= 110
        if (!forTap && (at - lastAction < 210 || at - lastScroll < 150)) return
        // A newly selected tab can immediately move focus into its page. Do not
        // cancel the in-flight tab lookup for that weaker, incidental event.
        if (type == TYPE_VIEW_FOCUSED && lastSelected?.let { (id, time) ->
                id == window && at - time in 0L..180L
            } == true) return
        if (hint?.isActive == true && changes == 0 && type == TYPE_WINDOW_CONTENT_CHANGED) return
        hint?.cancel()
        hint = query(event, pkg, dispatch, hints, read = { node ->
            if (node == null || node.isEditable || !node.isVisibleToUser) return@query null
            if (type == TYPE_VIEW_FOCUSED && !node.isClickable) return@query null
            if (type == TYPE_WINDOW_CONTENT_CHANGED && !node.isCheckable && !(state && node.isClickable)) return@query null
            val b = bounds(node)?.takeUnless(::large) ?: return@query null
            LocatedPoint(FollowPoint(window, widget, at, b.exactCenterX(), b.exactCenterY(), hint = true), b)
        }) { located ->
            val point = located.point
            if (type == TYPE_VIEW_TARGETED_BY_SCROLL) {
                if (at > maxOf(lastAction, lastScroll)) {
                    dispatch(CatSignal.Direct(Gesture.TRACK, point.x, point.y, located.bounds))
                }
                return@query
            }
            nearby = located
            // A focus/checked/selected notification may precede CLICKED. Let the click win.
            delay(65)
            if (current(pkg, dispatch, at) && at - lastAction >= 210 && at - lastScroll >= 150) {
                sendPoint(point, located.bounds, type, dispatch)
            }
        }
    }

    private fun sendPoint(point: FollowPoint, bounds: Rect?, type: Int, dispatch: (CatSignal) -> Unit) {
        if (!point.repeats(lastPoint)) {
            lastPoint = point
            dispatch(CatSignal.Point(point.x, point.y, bounds = bounds, type = type))
        } else if (!point.hint) lastPoint = point
    }

    private fun AccessibilityEvent.reading() = ScrollReading(
        scrollX, scrollY, maxScrollX, maxScrollY,
        if (Build.VERSION.SDK_INT >= 28) scrollDeltaX else -1,
        if (Build.VERSION.SDK_INT >= 28) scrollDeltaY else -1,
        fromIndex, toIndex, itemCount,
    )

    private fun scroll(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit) {
        val at = event.eventTime
        val widget = event.className?.toString()
        val window = event.windowId
        val reading = event.reading()
        val source = ScrollSource(window, widget)
        val movement = lists.update(source, reading, at, (64 * metrics.density).toInt())
        // Keep the absolute position even on ignored animation frames or duplicate notifications.
        val inferred = lastInferred
        if (inferred != null && inferred.window == window && at - inferred.time in 0L..100L &&
            inferred.reading.echoes(reading)) {
            lastInferred = null
            return
        }
        val recentTap = tap?.takeIf { it.window == window }
        val pager = source.pager || (reading.horizontal && !reading.hasDelta)
        if (movement != null && recentTap?.isPageFrame(at, movement.dx, movement.dy, metrics.widthPixels, pager) == true) return
        if ((movement == null || movement.provisional) && (reading.hasRange || event.isScrollable) && !reading.hasDelta &&
            reading.maxX <= 0 && reading.maxY <= 0 && window >= 0) {
            // Some adapters omit the range entirely, or move by less than one row.
            sampleList(event, pkg, dispatch, reading, subtree = false)
        }
        if (movement == null) return
        if (movement.dx != 0 || movement.dy != 0) tap = null
        hint?.cancel()
        if (selection == null && (!movement.provisional || at - lastAction > 180)) lookup?.cancel()
        val newBurst = at - lastScroll > 400 || source != viewportSource
        lastScroll = at
        estimate?.cancel()
        val signal = CatSignal.Scroll(movement.dx, movement.dy, type = TYPE_VIEW_SCROLLED)
        if (movement.provisional) {
            estimate = scope.launch {
                delay(140)
                if (current(pkg, dispatch, at)) dispatch(signal)
            }
        } else {
            sample?.cancel()
            anchors = null
            // Ask once per burst, off the UI thread. A slow provider must not stall later frames.
            if (newBurst || at - viewportTime > 850L) {
                clearViewport()
                viewportSource = source
                viewportTime = at
                pendingScroll = signal
                viewportQuery = query(event, pkg, dispatch, hints, read = { node ->
                    if (node == null) Rect() else if (node.isEditable || !node.isVisibleToUser) null
                    else bounds(node) ?: Rect()
                }) { rect ->
                    viewport = rect.takeUnless { it.isEmpty }
                    val pending = pendingScroll
                    pendingScroll = null
                    if (pending != null && at >= lastAction) dispatch(pending.copy(bounds = viewport))
                }
            } else {
                val waiting = viewportQuery?.isActive == true
                val pending = pendingScroll.takeIf { waiting && viewportTime >= lastAction }
                val merged = if (pending == null) signal else signal.copy(
                    dx = pendingDistance(pending.dx, signal.dx), dy = pendingDistance(pending.dy, signal.dy))
                if (waiting && at - viewportTime < 60L) {
                    pendingScroll = merged
                } else {
                    pendingScroll = null
                    dispatch(merged.copy(bounds = viewport))
                }
            }
        }
    }

    private fun resolve(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit,
                        range: SelectionRange? = null) {
        val at = event.eventTime
        val window = event.windowId
        val widget = event.className?.toString()
        val type = event.eventType
        val click = type == TYPE_VIEW_CLICKED
        val count = event.itemCount
        val previous = selection?.takeIf { at - lastAction < 1150 }
        val incomplete = range?.valid == false
        fun start(actual: SelectionRange?) {
            clearViewport()
            estimate?.cancel()
            sample?.cancel()
            lookup?.cancel()
            if (!click) hint?.cancel()
            lastAction = at
            selection = actual
            tap = if (click) TabClick(window, at).apply {
                lastSelected?.takeIf { it.first == window }?.let { select(it.second) }
            } else null
            lastSelected = null
        }
        // A provider with missing indexes must prove there is a non-empty selection before it
        // can supersede another action. Only ask for offsets, never the selected string.
        if (!incomplete) start(range)
        val job = query(event, pkg, dispatch, actions, read = { node ->
            if (click && (node?.isEditable == true || widget?.endsWith("EditText") == true)) return@query null
            val actual = if (incomplete) {
                node ?: return@query null
                val recovered = SelectionRange(window, node.textSelectionStart, node.textSelectionEnd)
                if (!recovered.valid) return@query null
                if (recovered.empty) {
                    if (previous?.window != window) return@query null
                    return@query recovered to CatSignal.EndSelection
                }
                recovered
            } else range
            val index = actual?.movingCharacter(previous)
            val signal = node?.let { locate(it, index, count, type) } ?: CatSignal.AtCat(!click, type)
            actual to signal
        }) { (actual, signal) ->
            if (incomplete) {
                if (at < maxOf(lastAction, lastScroll) || (selection == actual && at - lastAction < 120)) return@query
                start(actual?.takeUnless { it.empty })
            }
            if (!click) {
                dispatch(signal)
                return@query
            }
            if (signal is CatSignal.Point) {
                if (signal.estimated) {
                    dispatch(signal)
                    return@query
                }
                val point = FollowPoint(window, widget, at, signal.x, signal.y, hint = false)
                sendPoint(point, signal.bounds, type, dispatch)
            } else {
                // A same-window semantic hint can outlive a removed virtual node. Give a trailing
                // hint one short chance, then animate at the cat without scanning the window.
                if (nearby?.point?.matches(window, widget, at) != true) {
                    delay((at + 110 - SystemClock.uptimeMillis()).coerceAtLeast(0))
                }
                if (!current(pkg, dispatch, at)) return@query
                val found = nearby?.takeIf { it.point.matches(window, widget, at) }
                if (found != null) sendPoint(found.point.copy(time = at, hint = false), found.bounds, type, dispatch)
                else dispatch(signal)
            }
        }
        if (incomplete) incompleteRange = job else lookup = job
    }

    private fun rangePoint(node: AccessibilityNodeInfo, type: Int): CatSignal.Point? {
        val range = node.rangeInfo ?: return null
        val rect = bounds(node) ?: return null
        val rtl = resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val position = thumbPosition(rect.rowBox(), range.min, range.max, range.current, rtl) ?: return null
        return CatSignal.Point(position.first, position.second, bounds = rect, type = type, estimated = true)
    }

    private fun locate(node: AccessibilityNodeInfo, index: Int?, count: Int, type: Int): CatSignal? {
        if (index == null && type == TYPE_VIEW_CLICKED && !node.isEditable && node.isVisibleToUser) {
            rangePoint(node, type)?.let { return it }
        }
        val b = bounds(node) ?: return null
        if (index != null) {
            val box = try { characterBox(node, index) } catch (_: IllegalArgumentException) { null }
            if (box != null && box.intersect(RectF(b))) {
                val character = Rect().also { box.roundOut(it) }
                return selectionPoint(box.centerX(), box.top, box.bottom, character, estimated = false)
            }
            if (!large(b)) {
                val fraction = if (count > index) ((index + .5f) / count).coerceIn(.06f, .94f) else .5f
                return selectionPoint(b.left + fraction * b.width(), b.top.toFloat(), b.bottom.toFloat(), b, estimated = true)
            }
        }
        return if (large(b)) null else CatSignal.Point(b.exactCenterX(), b.exactCenterY(), type == TYPE_VIEW_LONG_CLICKED, b, type)
    }

    // Follow the moving endpoint, leaving the word, handles and floating toolbar readable.
    private fun selectionPoint(x: Float, top: Float, bottom: Float, bounds: Rect, estimated: Boolean): CatSignal.Point {
        val size = (app.settings.value?.size ?: 100f) / 100f
        val gap = (92f + 48f * (size - 1f).coerceAtLeast(0f)) * metrics.density
        val y = if (bottom + gap < metrics.heightPixels - 42f * metrics.density) bottom + gap else top - gap
        return CatSignal.Point(x, y.coerceIn(0f, metrics.heightPixels.toFloat()), true,
            bounds, TYPE_VIEW_TEXT_SELECTION_CHANGED, estimated)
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
        if (!node.refreshWithExtraData(key, args) || node.isPassword ||
            (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)) return null
        return (node.extras.getParcelableArray(key)?.firstOrNull() as? RectF)?.let { RectF(it) }
    }

    private fun sampleList(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit,
                           reading: ScrollReading, subtree: Boolean) {
        val at = event.eventTime
        if (sample?.isActive == true || at - lastSample < 85) return
        lastSample = at
        val widget = event.className?.toString()
        val window = event.windowId
        val type = event.eventType
        sample = query(event, pkg, dispatch, hints, read = { node ->
            if (node == null || node.isEditable || !node.isVisibleToUser) return@query null
            if (!scrollable(node)) return@query null
            val outer = bounds(node) ?: return@query null
            val source = ScrollSource(window, widget, node.hashCode())
            val rows = if (reading.hasDelta || reading.maxX > 0 || reading.maxY > 0) emptyMap()
                else sampleRows(node, outer, pkg, window, at)
            RowSample(source, outer.rowBox(), rows, at) to outer
        }) { (frame, outer) ->
            if (at < maxOf(lastAction, lastScroll)) return@query
            val old = anchors
            anchors = frame
            // Only a verified scrollable subtree with a changing position can stand in for
            // SCROLLED. A changed last index alone is also consistent with an expanded row.
            val measured = if (subtree && (reading.hasDelta || reading.hasPosition)) {
                lists.update(frame.source, reading, at, (64 * metrics.density).toInt(), subtree = true)
            } else null
            val movement = measured ?: frame.shiftFrom(old) ?: return@query
            if (tap?.takeIf { it.window == window }?.isPageFrame(at, movement.dx, movement.dy,
                    metrics.widthPixels, frame.source.pager || reading.horizontal) == true) return@query
            // Compose schedules subtree and real scroll events together. Prefer the real one.
            if (subtree) {
                delay(35)
                if (!current(pkg, dispatch, at) || at < maxOf(lastAction, lastScroll)) return@query
            }
            estimate?.cancel()
            lastInferred = InferredScroll(window, reading, at)
            lastScroll = at
            dispatch(CatSignal.Scroll(movement.dx, movement.dy, outer, type))
        }
    }

    // Some virtual lists expose only scroll actions. WebView's scrollable bit alone can
    // also describe a static DOM node. Require supporting position or row evidence.
    private fun scrollable(node: AccessibilityNodeInfo) = node.isScrollable || node.actionList.any { action ->
        action == AccessibilityAction.ACTION_SCROLL_FORWARD || action == AccessibilityAction.ACTION_SCROLL_BACKWARD ||
            action == AccessibilityAction.ACTION_SCROLL_UP || action == AccessibilityAction.ACTION_SCROLL_DOWN ||
            action == AccessibilityAction.ACTION_SCROLL_LEFT || action == AccessibilityAction.ACTION_SCROLL_RIGHT
    }

    @Suppress("DEPRECATION")
    private suspend fun sampleRows(node: AccessibilityNodeInfo, outer: Rect, pkg: String,
                                   window: Int, at: Long): Map<Int, RowBox> {
        val rows = mutableMapOf<Int, RowBox>()
        for (i in 0 until minOf(node.childCount, 4)) {
            currentCoroutineContext().ensureActive()
            if (!freshEvent(at, SystemClock.uptimeMillis())) break
            val row = (if (Build.VERSION.SDK_INT >= 33) node.getChild(i, 0) else node.getChild(i)) ?: continue
            try {
                if (safe(row, pkg, window) && !row.isEditable && row.isVisibleToUser) {
                    val rect = Rect()
                    row.getBoundsInScreen(rect)
                    if (Rect.intersects(rect, outer)) rows[row.hashCode()] = rect.rowBox()
                }
            } finally { if (Build.VERSION.SDK_INT < 33) row.recycle() }
        }
        return rows
    }

    private fun safe(node: AccessibilityNodeInfo, pkg: String, window: Int) =
        !node.isPassword && (Build.VERSION.SDK_INT < 34 || !node.isAccessibilityDataSensitive) &&
            node.packageName?.toString() == pkg && node.windowId == window

    @Suppress("DEPRECATION")
    private fun <T : Any> query(event: AccessibilityEvent, pkg: String, dispatch: (CatSignal) -> Unit,
                                lane: CoroutineDispatcher, read: suspend (AccessibilityNodeInfo?) -> T?,
                                deliver: suspend (T) -> Unit): Job {
        val copy = AccessibilityEvent.obtain(event)
        val at = event.eventTime
        val window = event.windowId
        return scope.launch {
            val result = try {
                withContext(lane) {
                    fun valid() = isActive && app.scrollTarget.value === dispatch &&
                        freshEvent(at, SystemClock.uptimeMillis()) && allowed(pkg)
                    if (!valid()) return@withContext null
                    try {
                        fun source() = if (Build.VERSION.SDK_INT >= 33) copy.getSource(0) else copy.source
                        val node = source() ?: if (lane === actions && window >= 0) {
                            delay(32)
                            if (!valid()) return@withContext null
                            source()
                        } else null
                        try {
                            if (!valid() || (node != null && !safe(node, pkg, window))) return@withContext null
                            val value = read(node)
                            // A refresh for character geometry can replace the queried node.
                            if (node != null && !safe(node, pkg, window)) null else value
                        } finally { if (node != null && Build.VERSION.SDK_INT < 33) node.recycle() }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: RuntimeException) { null }
                }
            } finally { if (Build.VERSION.SDK_INT < 33) copy.recycle() }
            if (result != null && current(pkg, dispatch, at)) deliver(result)
        }
    }

    override fun onInterrupt() = reset()

    override fun onUnbind(intent: Intent?): Boolean {
        subscription?.cancel()
        reset()
        outside.disconnect()
        app.scrollConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        reset()
        outside.disconnect()
        scope.cancel()
        app.scrollConnected.value = false
        super.onDestroy()
    }
}
