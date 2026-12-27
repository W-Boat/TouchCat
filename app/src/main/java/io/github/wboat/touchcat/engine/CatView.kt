package io.github.wboat.touchcat.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R

/** Shared touch target for the in-app playground and the small movable window. */
internal open class CatView(context: Context, overlay: Boolean) : View(context) {
    protected val density = resources.displayMetrics.density
    internal var renderer: Animation? = null
    var sprites: Sprites? = null
    var offsetX = 0
    var offsetY = 0
    private var originX = 0f
    private var originY = 0f
    private val holdMs = ViewConfiguration.getLongPressTimeout().toLong()
    private val gesture = Gesture(ViewConfiguration.get(context).scaledTouchSlop / density, holdMs) { action, x, y, t ->
        renderer?.input(action, x, y, t)
    }
    private val hold = Runnable {
        if (gesture.allowYarn) {
            gesture.hold(SystemClock.uptimeMillis())
        }
    }
    var settings: CatSettings = CatSettings()
        set(value) {
            if (value != field) {
                if (field.size != value.size || field.yarn != value.yarn) cancelGesture()
                field = value
                gesture.allowYarn = value.yarn
                renderer?.settings = value
            }
        }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(if (overlay) R.string.pet_description else R.string.preview_description)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(-offsetX.toFloat(), -offsetY.toFloat())
        sprites?.draw(canvas)
        canvas.restore()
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(true)
            // Keep the coordinate origin stable as WindowManager moves the cat under the finger.
            originX = event.rawX - event.x - offsetX
            originY = event.rawY - event.y - offsetY
            gesture.down(event.getPointerId(0), (event.x + offsetX) / density,
                (event.y + offsetY) / density, event.eventTime)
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
            MotionEvent.ACTION_MOVE -> gesture.move(x, y, event.eventTime)
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> if (event.actionIndex == index) {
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

    private fun cancelGesture() {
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

internal class PreviewView(context: Context) : CatView(context, false) {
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

    private fun refresh() {
        if (!visible || !isAttachedToWindow || width <= 0 || height <= 0 || !getGlobalVisibleRect(bounds)) {
            if (renderer != null) dispose()
        } else if (renderer == null) {
            renderer = Animation(width, height, density, settings) {
                sprites = it
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(visibilityCheck)
        super.onDetachedFromWindow()
    }
}
