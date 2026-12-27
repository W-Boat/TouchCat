package io.github.wboat.touchcat.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import io.github.wboat.touchcat.CatSettings
import kotlin.math.roundToInt

/** Local sprites. The transparent area between the toy and the cat is never rasterized. */
internal class Sprites(private val size: Int, density: Float) {
    private val sideDp = intArrayOf(200, 240, 300)[size]
    private val sidePx = (sideDp * density.coerceAtMost(2f)).roundToInt().coerceAtLeast(1)
    val cat = Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888)
    val toy = Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888)
    val info = FloatArray(12)
    val catBounds = RectF()
    val toyBounds = RectF()
    val touchBounds = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun forSize(requested: Int) = size == requested

    fun place(density: Float) {
        val side = density * sideDp
        val x = info[0] * density
        val y = info[1] * density
        val u = info[2] * density
        val v = info[3] * density
        catBounds.set(x, y, x + side, y + side)
        toyBounds.set(u, v, u + side, v + side)
        touchBounds.set(x + info[7] * density, y + info[8] * density,
            x + info[9] * density, y + info[10] * density)
    }

    fun draw(canvas: Canvas) {
        if (info[6] == 0f) drawToy(canvas)
        canvas.drawBitmap(cat, null, catBounds, paint)
        if (info[6] != 0f) drawToy(canvas)
    }

    fun drawToy(canvas: Canvas) {
        if (info[4] <= 0f) return
        paint.alpha = (info[4] * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(toy, null, toyBounds, paint)
        paint.alpha = 255
    }
}

/** Owns one native handle. All JNI work is serialized off the UI thread, including disposal. */
internal class Animation(
    widthPx: Int,
    heightPx: Int,
    private val density: Float,
    initial: CatSettings,
    private val present: (Sprites) -> Unit,
) : Choreographer.FrameCallback, AutoCloseable {
    private val choreographer = Choreographer.getInstance()
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("TouchCat rendering").apply { start() }
    private val queue = Handler(worker.looper)
    private val width = widthPx / density
    private val height = heightPx / density
    private var handle = 0L
    private var front: Sprites? = null
    private var back: Sprites? = null
    private var closed = false
    private var lastFrame = 0L
    private var lastUpdate = 0L
    private var activeUntil = 0L
    private var busy = false
    var settings = initial
        set(value) {
            if (value == field || closed) return
            field = value
            queue.post { configure(value) }
            activeUntil = SystemClock.uptimeMillis() + 300L
        }

    init {
        queue.post {
            handle = NativeCat.create(width, height)
            configure(initial)
        }
        choreographer.postFrameCallback(this)
    }

    private fun configure(s: CatSettings) {
        NativeCat.configure(handle, s.coat, s.size, s.toy, s.funEnabled)
    }

    fun input(action: Int, x: Float, y: Float, time: Long) {
        if (closed) return
        activeUntil = time + 1100L
        queue.post {
            NativeCat.input(handle, action, x.coerceIn(0f, width), y.coerceIn(0f, height), time)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (closed) return
        choreographer.postFrameCallback(this)
        if (busy) return
        val now = SystemClock.uptimeMillis()
        val resting = now >= activeUntil && front?.info?.get(5) == 2f
        val period = if (resting || settings.powerSaving) 33_333_333L else 16_666_666L
        // A small tolerance avoids displaying at half speed on a 59.94 Hz panel.
        if (lastFrame != 0L && frameTimeNanos - lastFrame + 750_000L < period) return
        val dt = if (lastUpdate == 0L) 1f / 60f else (now - lastUpdate).coerceIn(1L, 50L) / 1000f
        lastFrame = frameTimeNanos
        lastUpdate = now
        busy = true
        val size = settings.size
        val spare = back
        queue.post {
            val frame = spare?.takeIf { it.forSize(size) } ?: Sprites(size, density)
            NativeCat.frame(handle, now, dt, frame.cat, frame.toy, frame.info)
            frame.place(density)
            main.post {
                busy = false
                if (!closed && settings.size == size) {
                    back = front
                    front = frame
                    present(frame)
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        choreographer.removeFrameCallback(this)
        queue.post {
            NativeCat.destroy(handle)
            worker.quitSafely()
        }
        front = null
        back = null
    }
}
