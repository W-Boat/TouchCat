package io.github.wboat.touchcat.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.withTranslation
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R

/** Shared touch target for the in-app playground and the small movable window. */
internal open class CatView(context: Context, scale: Float = 1f) : View(context) {
    protected val density = resources.displayMetrics.density * scale
    internal var renderer: Animation? = null
    internal var outsidePress: (() -> Unit)? = null
    var sprites: Sprites? = null
    var offsetX = 0
    var offsetY = 0
    private var originX = 0f
    private var originY = 0f
    private val pointer = TouchPointer(resources.displayMetrics.density)
    private val hidePointer = Runnable { clearPointer() }

    internal fun showPointer(x: Float, y: Float, source: TouchPointer.Source = TouchPointer.Source.TOUCH, held: Boolean = false) {
        if (!settings.showCursor) return
        pointer.point(x, y, source, held)
        removeCallbacks(hidePointer)
        if (!held) postDelayed(hidePointer, TouchPointer.LINGER_MS)
        invalidate()
    }

    internal fun clearPointer() {
        removeCallbacks(hidePointer)
        pointer.clear()
        invalidate()
    }
    private val holdMs = ViewConfiguration.getLongPressTimeout().toLong()
    private val gesture = Gesture((ViewConfiguration.get(context).scaledTouchSlop / density).coerceAtMost(3f), holdMs) { action, x, y, t ->
        renderer?.input(if (action == Gesture.TAP) Gesture.CHASE_TAP else action, x, y, t)
    }
    private val hold = Runnable {
        if (gesture.allowYarn) {
            gesture.hold(SystemClock.uptimeMillis())
        }
    }
    var settings: CatSettings = CatSettings()
        set(value) {
            if (value != field) {
                if (field.size != value.size || field.yarn != value.yarn || field.toy != value.toy) cancelGesture()
                if (field.showCursor && !value.showCursor) clearPointer()
                field = value
                gesture.allowYarn = value.yarn
                gesture.sensitivity = value.motion.sensitivity
                renderer?.settings = value
            }
        }

    init {
        isClickable = true
        isFocusable = true
    }

    private var highRate = false

    open fun displayFrame(frame: Sprites) {
        sprites = frame
        val active = renderer?.highRate == true
        if (Build.VERSION.SDK_INT >= 35 && active != highRate) {
            highRate = active
            setRequestedFrameRate(if (active) REQUESTED_FRAME_RATE_CATEGORY_HIGH else REQUESTED_FRAME_RATE_CATEGORY_DEFAULT)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.withTranslation(-offsetX.toFloat(), -offsetY.toFloat()) {
            sprites?.draw(this, settings.opacity)
            if (settings.showCursor) pointer.draw(this)
        }
    }

    private var handlingTap = false

    override fun performClick(): Boolean {
        super.performClick()
        if (!handlingTap) {
            renderer?.input(Gesture.TAP, (offsetX + width / 2f) / density,
                (offsetY + height / 2f) / density, SystemClock.uptimeMillis())
        }
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            outsidePress?.invoke()
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            requestUnbufferedDispatch(event)
            parent?.requestDisallowInterceptTouchEvent(true)
            // Keep the coordinate origin stable as WindowManager moves the cat under the finger.
            originX = event.rawX - event.x - offsetX
            originY = event.rawY - event.y - offsetY
            val x = (event.x + offsetX) / density
            val y = (event.y + offsetY) / density
            showPointer(event.x + offsetX, event.y + offsetY, held = true)
            gesture.down(event.getPointerId(0), x, y, event.eventTime, settings.yarnToy)
            if (!settings.yarnToy) renderer?.input(Gesture.CONTACT, x, y - Gesture.OFFSET, event.eventTime)
            removeCallbacks(hold)
            postDelayed(hold, holdMs)
            return true
        }
        val index = event.findPointerIndex(gesture.pointer)
        if (index < 0 || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            cancelGesture()
            return true
        }
        val x = (event.rawX + (event.getX(index) - event.x) - originX) / density
        val y = (event.rawY + (event.getY(index) - event.y) - originY) / density
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                showPointer(x * density, y * density, held = true)
                // Apply the same raw-to-window translation to the entire Android input batch.
                val dx = event.rawX - event.x - originX
                val dy = event.rawY - event.y - originY
                for (h in (event.historySize - 16).coerceAtLeast(0) until event.historySize) {
                    gesture.move((event.getHistoricalX(index, h) + dx) / density,
                        (event.getHistoricalY(index, h) + dy) / density, event.getHistoricalEventTime(h))
                }
                gesture.move(x, y, event.eventTime)
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> if (event.actionIndex == index) {
                showPointer(x * density, y * density)
                removeCallbacks(hold)
                parent?.requestDisallowInterceptTouchEvent(false)
                if (gesture.up(x, y, event.eventTime)) {
                    handlingTap = true
                    performClick()
                    handlingTap = false
                }
            }
        }
        return true
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_HOVER_MOVE && gesture.pointer < 0) {
            renderer?.input(Gesture.TRACK, (event.x + offsetX) / density,
                (event.y + offsetY) / density, event.eventTime)
        }
        return super.onHoverEvent(event)
    }

    private fun cancelGesture() {
        clearPointer()
        removeCallbacks(hold)
        if (gesture.pointer >= 0) parent?.requestDisallowInterceptTouchEvent(false)
        gesture.cancel(SystemClock.uptimeMillis())
    }

    fun dispose() {
        cancelGesture()
        renderer?.close()
        renderer = null
        sprites = null
    }

    override fun onDetachedFromWindow() {
        dispose()
        super.onDetachedFromWindow()
    }
}

internal open class PreviewView(context: Context, scale: Float = 1f,
    private val onVisitorsChanged: ((Animation?) -> Unit)? = null) : CatView(context, scale) {
    init {
        id = R.id.touchcat_preview
        contentDescription = context.getString(R.string.preview_description)
    }

    private var visible = false
    private val bounds = Rect()
    private val visibilityCheck = android.view.ViewTreeObserver.OnPreDrawListener {
        refresh()
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(visibilityCheck)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        refresh()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        dispose()
        refresh()
    }

    protected open fun ready(animation: Animation) = Unit

    private fun refresh() {
        if (!visible || !isAttachedToWindow || width <= 0 || height <= 0 || !getGlobalVisibleRect(bounds)) {
            if (renderer != null) dispose()
        } else if (renderer == null) {
            renderer = Animation(context, width, height, density, settings, present = ::displayFrame).also {
                it.onVisitorsChanged = onVisitorsChanged
                ready(it)
            }
        }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(visibilityCheck)
        super.onDetachedFromWindow()
    }
}
