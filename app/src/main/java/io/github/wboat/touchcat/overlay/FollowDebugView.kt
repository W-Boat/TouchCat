package io.github.wboat.touchcat.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityEvent
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.Gesture
import kotlin.math.roundToInt

/** A separate, input-transparent window. Only the last dispatched reaction is
 * held, never a node, accessibility event, package name, text or event log. */
internal class FollowDebugView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val clips = resources.getStringArray(R.array.studio_clips)
    private val origin = IntArray(2)
    private val box = RectF()
    private val panel = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = 14f * dp
    }
    private val dash = DashPathEffect(floatArrayOf(6 * dp, 4 * dp), 0f)
    private var frames = 0
    private var start = 0L
    private var fps = "—"
    private var action = clips.first()
    private var event = ""
    private var location = ""
    private var markerX = Float.NaN
    private var markerY = Float.NaN
    private var estimated = false
    private var placeBelow = false

    init {
        isFocusable = false
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            fps = (1000f * frames / (now - start).coerceAtLeast(1)).roundToInt().toString()
            frames = 0
            start = now
            invalidate()
            postDelayed(this, 1000)
        }
    }
    private val expire = Runnable {
        event = ""
        location = ""
        box.setEmpty()
        markerX = Float.NaN
        markerY = Float.NaN
        placeBelow = false
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        start = SystemClock.uptimeMillis()
        frames = 0
        postDelayed(tick, 1000)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        removeCallbacks(expire)
        expire.run()
        super.onDetachedFromWindow()
    }

    fun frame(clip: Int, coat: Int, holding: Boolean) {
        frames++
        val name = when {
            clip == 14 && coat == 4 -> context.getString(R.string.studio_hiss)
            clip == 14 && coat == 5 -> context.getString(R.string.studio_blep)
            else -> clips.getOrNull(clip) ?: clips.first()
        }
        val latest = if (holding) context.getString(R.string.debug_yarn, name) else name
        if (latest != action) {
            action = latest
            invalidate()
        }
    }

    private fun kind(type: Int, hold: Boolean) = when (type) {
        AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> R.string.debug_selection
        AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> R.string.debug_hold
        AccessibilityEvent.TYPE_VIEW_SELECTED -> R.string.debug_select
        AccessibilityEvent.TYPE_VIEW_FOCUSED -> R.string.debug_focus
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> R.string.debug_state
        else -> if (hold) R.string.debug_hold else R.string.debug_click
    }

    fun reaction(signal: CatSignal, aimX: Float, aimY: Float) {
        if (!isAttachedToWindow) return
        getLocationOnScreen(origin)
        removeCallbacks(expire)
        box.setEmpty()
        markerX = Float.NaN
        estimated = false
        location = context.getString(R.string.debug_no_position)
        fun markBounds(rect: Rect?) {
            if (rect == null || rect.isEmpty) return
            box.set(rect)
            box.offset(-origin[0].toFloat(), -origin[1].toFloat())
            if (!box.intersect(2 * dp, 2 * dp, width - 2 * dp, height - 2 * dp)) box.setEmpty()
        }
        fun mark(localX: Float, localY: Float, label: Int) {
            markerX = localX
            markerY = localY
            location = context.getString(label, localX.roundToInt() + origin[0], localY.roundToInt() + origin[1])
        }
        val label = when (signal) {
            is CatSignal.Point -> {
                markBounds(signal.bounds)
                estimated = signal.estimated
                val character = signal.type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED && !box.isEmpty
                mark(aimX, if (character) box.centerY() else aimY, when {
                    estimated -> R.string.debug_estimate
                    character -> R.string.debug_character
                    else -> R.string.debug_center
                })
                kind(signal.type, signal.hold)
            }
            is CatSignal.Scroll -> {
                markBounds(signal.bounds)
                if (signal.dx != 0 || signal.dy != 0) {
                    estimated = true
                    mark(aimX, aimY, R.string.debug_estimate)
                }
                if (signal.type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) R.string.debug_list else R.string.debug_scroll
            }
            is CatSignal.AtCat -> kind(signal.type, signal.hold)
            CatSignal.Pat -> R.string.debug_outside
            is CatSignal.Progress -> if (signal.active) R.string.debug_progress else R.string.debug_done
            CatSignal.EndSelection -> R.string.debug_release
            is CatSignal.Direct -> when (signal.action) {
                Gesture.MEOW -> R.string.debug_key
                Gesture.CANCEL, Gesture.RELEASE -> R.string.debug_release
                Gesture.TRACK -> if (signal.targetBounds != null) {
                    markBounds(signal.targetBounds)
                    mark(aimX, aimY, R.string.debug_center)
                    R.string.debug_target
                } else {
                    mark(aimX, aimY, R.string.debug_position)
                    R.string.debug_down
                }
                else -> {
                    mark(aimX, aimY, R.string.debug_position)
                    when (signal.action) {
                        Gesture.YARN -> R.string.debug_hold
                        Gesture.MOVE -> R.string.debug_drag
                        else -> R.string.debug_click
                    }
                }
            }
        }
        event = context.getString(label)
        if (signal is CatSignal.Scroll && (signal.dx != 0 || signal.dy != 0)) {
            event += "   Δ ${signal.dx}, ${signal.dy}"
        }
        placeBelow = markerX.isFinite() && markerY < 112 * dp
        invalidate()
        postDelayed(expire, 2300)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val green = 0xff23ff88.toInt()
        val dot = if (estimated) 0xffffcf38.toInt() else green
        paint.style = Paint.Style.STROKE
        for (outline in 1 downTo 0) {
            paint.strokeWidth = if (outline == 1) 5f * dp else 2.6f * dp
            paint.color = if (outline == 1) Color.BLACK else green
            if (!box.isEmpty) canvas.drawRoundRect(box, 5 * dp, 5 * dp, paint)
            if (markerX.isFinite()) {
                if (outline == 0) paint.color = dot
                if (estimated) paint.pathEffect = dash
                canvas.drawCircle(markerX, markerY, 10 * dp, paint)
                paint.pathEffect = null
                canvas.drawCircle(markerX, markerY, 1.7f * dp, paint)
            }
        }
        paint.style = Paint.Style.FILL
        val title = "$fps FPS    $action"
        val w = minOf(width - 20 * dp, maxOf(paint.measureText(title), paint.measureText(event),
            paint.measureText(location)) + 24 * dp)
        val h = if (event.isEmpty()) 36 * dp else 78 * dp
        val top = if (placeBelow) height - h - 10 * dp else 10 * dp
        panel.set(10 * dp, top, 10 * dp + w, top + h)
        paint.color = 0xff081410.toInt()
        canvas.drawRoundRect(panel, 11 * dp, 11 * dp, paint)
        fun line(text: String, baseline: Int, color: Int) {
            paint.color = color
            paint.textScaleX = ((w - 24 * dp) / paint.measureText(text).coerceAtLeast(1f)).coerceIn(.6f, 1f)
            canvas.drawText(text, 22 * dp, top + baseline * dp, paint)
            paint.textScaleX = 1f
        }
        line(title, 23, Color.WHITE)
        if (event.isNotEmpty()) {
            line(event, 44, Color.WHITE)
            line(location, 65, if (markerX.isFinite()) dot else Color.WHITE)
        }
    }
}
