package io.github.wboat.touchcat.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.input.InputManager
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.core.graphics.withTranslation
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.CatView
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.Sprites
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Drag mode keeps a small hit window. Scroll mode only draws, never takes input. */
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
    private val passThroughAlpha = if (Build.VERSION.SDK_INT >= 31) {
        requireNotNull(context.getSystemService(InputManager::class.java))
            .maximumObscuringOpacityForTouch.coerceIn(0f, 0.8f)
    } else 1f
    private val catParams = parameters("TouchCat", scrollMode)
    private val toyParams = parameters("TouchCat toy", true)
    private val unit = (12 * density).roundToInt().coerceAtLeast(1)
    private var lastScroll = 0L
    private var aimX = screen.width() * 0.5f
    private var aimY = screen.height() * 0.5f
    private val overflow = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            canvas.withTranslation(-toyArea.left.toFloat(), -toyArea.top.toFloat()) {
                // The part inside the cat window is already composited in the original depth order.
                clipOutRect(catArea)
                cat.sprites?.drawToy(this)
            }
        }
    }
    private var catAdded = false
    private var toyAdded = false
    private var closed = false

    init {
        cat.settings = settings
        if (scrollMode) {
            cat.isClickable = false
            cat.isFocusable = false
            cat.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        cat.renderer = Animation(screen.width(), screen.height(), density, settings, ::show)
    }

    fun update(settings: CatSettings) {
        if (settings.size != cat.settings.size) catArea.setEmpty()
        cat.settings = settings
    }

    fun followScroll(dx: Int, dy: Int) {
        if (closed || !scrollMode) return
        val now = SystemClock.uptimeMillis()
        if (dx == 0 && dy == 0) {
            cat.renderer?.input(Gesture.TAP, aimX / density, aimY / density, now)
            return
        }
        val width = screen.width().toFloat()
        val height = screen.height().toFloat()
        // Scroll deltas describe the viewport, so content moves in the opposite direction.
        // A fresh swipe can get the cat moving again after reaching a display edge.
        if (now - lastScroll > 650) {
            aimX = aimX.coerceIn(width * .35f, width * .65f)
            aimY = aimY.coerceIn(height * .35f, height * .65f)
        }
        lastScroll = now
        aimX = (aimX - dx.toFloat().coerceIn(-width * .32f, width * .32f)).coerceIn(width * .09f, width * .91f)
        aimY = (aimY - dy.toFloat().coerceIn(-height * .32f, height * .32f)).coerceIn(height * .12f, height * .94f)
        cat.renderer?.input(Gesture.TRACK, aimX / density, aimY / density, now)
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
        if (scrollMode) catArea.set(screen) else fitCat(frame)
        cat.offsetX = catArea.left
        cat.offsetY = catArea.top
        cat.displayFrame(frame)
        try {
            place(cat, catParams, catArea, catAdded)
            catAdded = true
            if (scrollMode) return
            frame.toyBounds.roundOut(toyArea)
            if (frame.info[4] > 0f && toyArea.intersect(screen) && !catArea.contains(toyArea)) {
                // Avoid a surface resize every frame while the finger travels along an edge.
                val w = minOf(frame.toyBounds.width().roundToInt(), screen.width())
                val h = minOf(frame.toyBounds.height().roundToInt(), screen.height())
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

    private fun place(view: View, p: LayoutParams, rect: Rect, added: Boolean) {
        if (!added || p.x != rect.left || p.y != rect.top || p.width != rect.width() || p.height != rect.height()) {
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
        cat.dispose()
        for (view in listOf(overflow, cat)) {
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
