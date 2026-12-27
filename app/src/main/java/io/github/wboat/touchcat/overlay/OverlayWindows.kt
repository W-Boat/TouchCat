package io.github.wboat.touchcat.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.input.InputManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.core.graphics.withTranslation
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.CatView
import io.github.wboat.touchcat.engine.Sprites
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** A tightly cropped interactive cat and a temporary non-interactive toy. */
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
    private val catParams = parameters("TouchCat")
    private val toyParams = parameters("TouchCat toy").apply {
        flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE
        if (Build.VERSION.SDK_INT >= 31) {
            val input = requireNotNull(context.getSystemService(InputManager::class.java))
            alpha = input.maximumObscuringOpacityForTouch.coerceIn(0f, 1f)
        }
    }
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
        cat.renderer = Animation(screen.width(), screen.height(), density, settings, ::show)
    }

    fun update(settings: CatSettings) {
        cat.settings = settings
    }

    private fun show(frame: Sprites) {
        if (closed) return
        val b = frame.touchBounds
        if (b.isEmpty) return
        // Quantize window dimensions so breathing and blinking don't resize the backing surface.
        val unit = (8 * density).roundToInt().coerceAtLeast(1)
        fun extent(span: Float, limit: Int) =
            (max(6, ceil((span + 8 * density) / unit).toInt()) * unit).coerceAtMost(limit)
        val w = extent(b.width(), screen.width())
        val h = extent(b.height(), screen.height())
        val x = (b.centerX() - w / 2f).roundToInt().coerceIn(0, screen.width() - w)
        val y = (b.centerY() - h / 2f).roundToInt().coerceIn(0, screen.height() - h)
        catArea.set(x, y, x + w, y + h)
        cat.sprites = frame
        cat.offsetX = x
        cat.offsetY = y
        try {
            place(cat, catParams, catArea, catAdded)
            catAdded = true
            frame.toyBounds.roundOut(toyArea)
            if (frame.info[4] > 0f && toyArea.intersect(screen) && !catArea.contains(toyArea)) {
                place(overflow, toyParams, toyArea, toyAdded)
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
        view.invalidate()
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

    private fun parameters(name: String) = LayoutParams(
        1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        @Suppress("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT // Physical screen coordinates, independent of language.
        title = name
    }
}
