package io.github.wboat.touchcat.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.Display
import android.hardware.display.DisplayManager
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.core.graphics.withTranslation
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.TouchCatApp
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.CatView
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.Sprites
import io.github.wboat.touchcat.engine.TouchPointer.Source
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

internal sealed interface CatSignal {
    data class Scroll(val dx: Int, val dy: Int, val bounds: Rect? = null, val type: Int = 0) : CatSignal
    data class Point(val x: Float, val y: Float, val hold: Boolean = false,
                     val bounds: Rect? = null, val type: Int = 0, val estimated: Boolean = false) : CatSignal
    data class AtCat(val hold: Boolean, val type: Int = 0) : CatSignal
    data object Pat : CatSignal
    data class Direct(val action: Int, val x: Float, val y: Float, val targetBounds: Rect? = null) : CatSignal
    data object EndSelection : CatSignal
    data class Progress(val active: Boolean) : CatSignal
}

/** Android 13+ can move a hit region without repositioning a window or splitting sprites. */
internal class OverlayWindows(
    context: Context,
    settings: CatSettings,
    private val onWindowLost: () -> Unit,
) : AutoCloseable {
    private val wm = requireNotNull(context.getSystemService(WindowManager::class.java))
    private val density = context.resources.displayMetrics.density
    private val screen = if (Build.VERSION.SDK_INT >= 30) {
        val metrics = wm.currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        Rect(0, 0, metrics.bounds.width() - bars.left - bars.right,
            metrics.bounds.height() - bars.top - bars.bottom)
    } else {
        val metrics = context.resources.displayMetrics
        Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
    }
    private val cat = CatView(context).apply {
        contentDescription = context.getString(R.string.pet_description)
    }
    private val catArea = Rect()
    private val toyArea = Rect()
    val scrollMode = settings.follow == FollowMode.SCROLL
    val outsidePress = scrollMode && settings.blankTap
    val diagnostics = scrollMode && settings.followDebug
    private val debug = if (diagnostics) FollowDebugView(context) else null
    private val passThroughAlpha = if (Build.VERSION.SDK_INT >= 31) {
        requireNotNull(context.getSystemService(InputManager::class.java))
            .maximumObscuringOpacityForTouch.coerceIn(0f, 0.8f).let { limit ->
                // Two overlapping windows of this UID must stay below the
                // combined limit 1 - (1 - a)^2 or Android drops touches.
                if (diagnostics) (1f - kotlin.math.sqrt(1f - limit) - .002f).coerceAtLeast(0f) else limit
            }
    } else 1f
    private val fixedSurface = scrollMode || Build.VERSION.SDK_INT >= 33
    private val catParams = parameters("TouchCat", fixedSurface)
    private val toyParams = parameters("TouchCat toy", true)
    private val debugParams = parameters("TouchCat diagnostics", true)
    private val hitBounds = Rect()
    private val hitRegion = Region()
    private val origin = IntArray(2)
    private val handler = Handler(Looper.getMainLooper())
    private var holding = false
    private val release = Runnable { finishHold(Gesture.RELEASE) }
    private val unit = (12 * density).roundToInt().coerceAtLeast(1)
    private val scroll = ScrollMotion(screen.width(), screen.height())
    private var lastScroll = 0L
    private var aimX = screen.width() * 0.5f
    private var aimY = screen.height() * 0.5f
    private val overflow = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            canvas.withTranslation(-toyArea.left.toFloat(), -toyArea.top.toFloat()) {
                // The part inside the cat window is already composited in the original depth order.
                clipOutRect(catArea)
                cat.sprites?.drawGuests(this, cat.settings.opacity)
                cat.sprites?.drawToy(this)
            }
        }
    }
    private var catAdded = false
    private var toyAdded = false
    private var closed = false

    private val activeRate = run {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        if (display != null) {
            val mode = display.mode
            display.supportedModes.filter {
                it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight
            }.maxOfOrNull { it.refreshRate } ?: 0f
        } else 0f
    }

    init {
        cat.settings = settings
        // A system-initiated detach disposes the renderer even if no subsequent
        // updateViewLayout throws. Defer recovery until WindowManager has finished.
        cat.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                if (!closed) handler.post { if (!closed) onWindowLost() }
            }
        })
        if (scrollMode) {
            cat.isClickable = false
            cat.isFocusable = false
            cat.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            if (outsidePress) {
                // Reuse the NOT_TOUCHABLE cat surface. Only use the presence of the
                // outside notification. It has no reliable cross-app coordinates.
                catParams.flags = catParams.flags or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                val app = context.applicationContext as TouchCatApp
                cat.outsidePress = { if (!closed && !holding) app.onOutsidePress?.invoke() }
            }
        }
        cat.renderer = Animation(context, screen.width(), screen.height(), density, settings,
            overlay = true, present = ::show)
    }

    fun update(settings: CatSettings) {
        if (holding && ((!settings.yarn && !settings.yarnToy) || settings.size != cat.settings.size)) finishHold(Gesture.CANCEL)
        if (settings.size != cat.settings.size) {
            catArea.setEmpty()
            scroll.reset()
        }
        cat.settings = settings
    }

    private fun finishHold(action: Int) {
        handler.removeCallbacks(release)
        if (holding) cat.renderer?.input(action, 0f, 0f, SystemClock.uptimeMillis())
        holding = false
    }

    private fun aim(x: Float, y: Float) {
        if (cat.isAttachedToWindow) cat.getLocationOnScreen(origin)
        aimX = (x - origin[0]).coerceIn(0f, screen.width().toFloat())
        aimY = (y - origin[1]).coerceIn(0f, screen.height().toFloat())
    }

    private fun point(hold: Boolean, automatic: Boolean, now: Long) {
        handler.removeCallbacks(release)
        val yarn = hold && (cat.settings.yarn || cat.settings.yarnToy)
        val action = when {
            !yarn -> Gesture.CHASE_TAP
            holding -> Gesture.MOVE
            else -> Gesture.YARN
        }
        holding = yarn
        cat.renderer?.input(action, aimX / density, aimY / density, now)
        if (automatic && yarn) handler.postDelayed(release, 1150)
    }

    fun follow(signal: CatSignal) {
        if (closed || !scrollMode) return
        val now = SystemClock.uptimeMillis()
        val renderer = cat.renderer ?: return
        when (signal) {
            is CatSignal.Progress -> if (!holding) {
                renderer.input(if (signal.active) Gesture.LOADING else Gesture.LOADED, 0f, 0f, now)
            }
            is CatSignal.Point -> {
                scroll.reset()
                aim(signal.x, signal.y)
                // For selections the cat leaves space for the handles. Keep the pointer on the text.
                val text = signal.type == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
                val markerY = if (text && signal.bounds != null) signal.bounds.exactCenterY() - origin[1] else aimY
                cat.showPointer(aimX, markerY, if (signal.estimated) Source.ESTIMATE else Source.CONTROL)
                point(signal.hold, true, now)
            }
            is CatSignal.AtCat -> {
                scroll.reset()
                cat.clearPointer()
                if (signal.hold) point(true, true, now) else {
                    finishHold(Gesture.RELEASE)
                    renderer.input(Gesture.PAT, 0f, 0f, now)
                }
            }
            CatSignal.Pat -> {
                if (holding || now - lastScroll <= 420L) return
                cat.clearPointer()
                renderer.input(Gesture.PAT, 0f, 0f, now)
            }
            CatSignal.EndSelection -> {
                cat.clearPointer()
                finishHold(Gesture.RELEASE)
            }
            is CatSignal.Scroll -> followScroll(signal.dx, signal.dy, now, signal.bounds)
            is CatSignal.Direct -> {
                if (signal.action == Gesture.MEOW) {
                    renderer.input(Gesture.MEOW, 0f, 0f, now)
                    debug?.reaction(signal, aimX, aimY)
                    return
                }
                scroll.reset()
                val previousX = aimX
                val previousY = aimY
                if (signal.action == Gesture.CANCEL) cat.clearPointer() else {
                    aim(signal.x, signal.y)
                    val down = signal.targetBounds == null && signal.action != Gesture.RELEASE && signal.action != Gesture.TAP
                    cat.showPointer(aimX, aimY, if (signal.targetBounds == null) Source.TOUCH else Source.CONTROL, held = down)
                }
                when (signal.action) {
                    Gesture.RELEASE, Gesture.CANCEL -> finishHold(signal.action)
                    Gesture.TAP, Gesture.YARN -> point(signal.action == Gesture.YARN, false, now)
                    Gesture.TRACK -> {
                        finishHold(Gesture.CANCEL)
                        renderer.input(Gesture.TRACK, aimX / density, aimY / density, now)
                    }
                    Gesture.MOVE -> if (holding) point(true, false, now) else {
                        renderer.input(Gesture.TRACK, aimX / density, aimY / density, now)
                        renderer.input(Gesture.SCROLL, (previousX - aimX) / density, (previousY - aimY) / density, now)
                    }
                }
            }
        }
        debug?.reaction(signal, aimX, aimY)
    }

    private fun followScroll(dx: Int, dy: Int, now: Long, bounds: Rect?) {
        lastScroll = now
        // A list may only say it scrolled. Roll in place until its direction is known.
        if (dx == 0 && dy == 0) {
            cat.clearPointer()
            if (!holding) cat.renderer?.input(Gesture.SCROLL, 0f, 72f, now)
            return
        }
        // A narrow pane should never move the pointer into a sibling list or a toolbar.
        if (bounds != null && cat.isAttachedToWindow) cat.getLocationOnScreen(origin)
        val area = bounds?.let {
            visibleScrollArea(it.left - origin[0], it.top - origin[1], it.right - origin[0], it.bottom - origin[1],
                screen.width(), screen.height())
        }
        // A track point is at the feet. Rebase a new swipe on the visible sprite, even after idle.
        val body = cat.sprites?.catBounds?.takeUnless { holding }
        scroll.scroll(dx, dy, now, body?.centerX() ?: aimX,
            if (body == null) aimY else body.centerY() + 32f * density * cat.settings.size / 100f, area)
        aimX = scroll.targetX
        aimY = scroll.targetY
        cat.showPointer(aimX, aimY, Source.ESTIMATE)
        // Auto-scrolling during selection must keep the same ball and its velocity.
        if (holding) {
            scroll.reset()
            point(true, true, now)
        } else cat.renderer?.input(Gesture.SCROLL, dx / density, dy / density, now)
    }

    private fun updateHitArea(frame: Sprites) {
        if (Build.VERSION.SDK_INT < 33 || scrollMode || !cat.isAttachedToWindow) return
        val root = cat.rootSurfaceControl ?: return
        val b = frame.touchBounds
        val pad = 5 * density
        if (!hitBounds.isEmpty && hitBounds.contains(b.left.toInt(), b.top.toInt(),
                ceil(b.right).toInt(), ceil(b.bottom).toInt()) &&
            hitBounds.width() < b.width() + pad * 4 && hitBounds.height() < b.height() + pad * 4) return
        hitBounds.set((b.left - pad).toInt(), (b.top - pad).toInt(),
            ceil(b.right + pad).toInt(), ceil(b.bottom + pad).toInt())
        if (!hitBounds.intersect(screen)) { hitBounds.setEmpty(); return }
        hitRegion.set(hitBounds)
        root.setTouchableRegion(hitRegion)
        // Add the window as pass-through. Enable input only after the region exists.
        if (catParams.flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0) {
            catParams.flags = catParams.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            wm.updateViewLayout(cat, catParams)
        }
    }

    private fun fitCat(frame: Sprites) {
        val b = frame.touchBounds
        val pad = 3 * density
        if (!catArea.isEmpty && b.left >= catArea.left + pad && b.top >= catArea.top + pad &&
            b.right <= catArea.right - pad && b.bottom <= catArea.bottom - pad) return
        // A small guard band absorbs breathing, blinks and tail motion without a relayout.
        // Keep the surface allocation stable across poses. Moving within it is a draw only.
        fun extent(old: Int, span: Float, limit: Int) =
            max(old, ceil((span + 16 * density) / unit).toInt() * unit).coerceIn(1, limit)
        val w = extent(catArea.width(), b.width(), screen.width())
        val h = extent(catArea.height(), b.height(), screen.height())
        fun anchor(body: Float, start: Float, end: Float, span: Int, limit: Int): Int {
            val low = end + pad - span
            val high = start - pad
            val origin = if (low <= high) (body - span / 2f).coerceIn(low, high) else (start + end - span) / 2f
            return origin.roundToInt().coerceIn(0, limit - span)
        }
        val x = anchor(frame.catBounds.centerX(), b.left, b.right, w, screen.width())
        val y = anchor(frame.catBounds.centerY(), b.top, b.bottom, h, screen.height())
        catArea.set(x, y, x + w, y + h)
    }

    private fun show(frame: Sprites) {
        if (closed) return
        if (frame.touchBounds.isEmpty) return
        // The animation drains input immediately after presentation. Feed one track position
        // per rendered frame, with no second vsync loop or speculative movement between events.
        val now = frame.presentationTimeNanos / 1_000_000L
        if (scrollMode && scroll.sample(now)) {
            cat.renderer?.input(Gesture.TRACK, scroll.x / density, scroll.y / density, now)
        }
        if (fixedSurface) catArea.set(screen) else fitCat(frame)
        cat.offsetX = catArea.left
        cat.offsetY = catArea.top
        cat.displayFrame(frame)
        try {
            val rate = if (cat.renderer?.highRate == true) activeRate else 0f
            val rateChanged = catParams.preferredRefreshRate != rate
            catParams.preferredRefreshRate = rate
            place(cat, catParams, catArea, catAdded, rateChanged)
            catAdded = true
            if (debug != null) {
                if (debug.parent == null) place(debug, debugParams, screen, false)
                debug.frame(frame.info[14].toInt(), cat.settings.coat, holding)
            }
            if (fixedSurface) {
                updateHitArea(frame)
                return
            }
            // Pre-33 devices keep the original small touch window. Reuse the single pass-through
            // toy window for visitors so Android's combined obscuring opacity never increases.
            if (frame.guestCount > 0) toyArea.set(screen) else frame.toyBounds.roundOut(toyArea)
            if ((frame.guestCount > 0 || frame.info[4] > 0f) && toyArea.intersect(screen) && !catArea.contains(toyArea)) {
                // Avoid a surface resize every frame while the finger travels along an edge.
                val w = if (frame.guestCount > 0) screen.width() else minOf(frame.toyBounds.width().roundToInt(), screen.width())
                val h = if (frame.guestCount > 0) screen.height() else minOf(frame.toyBounds.height().roundToInt(), screen.height())
                val x = toyArea.left.coerceAtMost(screen.width() - w)
                val y = toyArea.top.coerceAtMost(screen.height() - h)
                toyArea.set(x, y, x + w, y + h)
                place(overflow, toyParams, toyArea, toyAdded)
                overflow.invalidate()
                toyAdded = true
            } else if (toyAdded) {
                wm.removeViewImmediate(overflow)
                toyAdded = false
            }
        } catch (_: WindowManager.BadTokenException) {
            onWindowLost()
        } catch (_: WindowManager.InvalidDisplayException) {
            onWindowLost()
        } catch (_: SecurityException) {
            onWindowLost()
        } catch (_: IllegalArgumentException) {
            // Revoking overlay access can detach a view between frames.
            onWindowLost()
        }
    }

    private fun place(view: View, p: LayoutParams, rect: Rect, added: Boolean, changed: Boolean = false) {
        if (changed || !added || p.x != rect.left || p.y != rect.top || p.width != rect.width() || p.height != rect.height()) {
            p.x = rect.left
            p.y = rect.top
            p.width = rect.width()
            p.height = rect.height()
            if (added) wm.updateViewLayout(view, p) else wm.addView(view, p)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        handler.removeCallbacks(release)
        cat.dispose()
        for (view in listOfNotNull(debug, overflow, cat)) {
            if (view.parent != null) {
                try {
                    wm.removeViewImmediate(view)
                } catch (_: IllegalArgumentException) {
                    // System has already removed this window.
                }
            }
        }
    }

    private fun parameters(name: String, passThrough: Boolean) = LayoutParams(
        1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        @Suppress("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT // Physical screen coordinates, independent of language.
        windowAnimations = 0
        if (passThrough) {
            flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE
            alpha = passThroughAlpha
        }
        title = name
    }
}
