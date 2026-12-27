package io.github.wboat.touchcat.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Choreographer
import androidx.core.graphics.createBitmap
import io.github.wboat.touchcat.CatSettings
import kotlin.math.roundToInt

/** Local sprites. The transparent area between the toy and the cat is never rasterized. */
internal class Sprites(private val size: Int, density: Float) {
    private val sideDp = intArrayOf(200, 240, 300)[size]
    private val sidePx = (sideDp * density.coerceAtMost(1.6f)).roundToInt().coerceAtLeast(1)
    val cat = createBitmap(sidePx, sidePx)
    val toy = createBitmap(sidePx, sidePx)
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
    private val worker = HandlerThread("TouchCat rendering").apply { start() }
    private val queue = Handler(worker.looper)
    private val width = widthPx / density
    private val height = heightPx / density
    private var handle = 0L
    private var front: Sprites? = null
    private var back: Sprites? = null
    private var retired: Sprites? = null
    @Volatile private var ready: Sprites? = null
    private var closed = false
    private var lastFrame = 0L
    private var nextSlowFrame = 0L
    private var activeUntil = 0L
    private var busy = false
    var settings = initial
        set(value) {
            if (value == field || closed) return
            field = value
            queue.post { configure(value) }
            activeUntil = SystemClock.uptimeMillis() + 300L
            nextSlowFrame = 0L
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
        if (!settings.powerSaving) nextSlowFrame = 0L
        queue.post {
            NativeCat.input(handle, action, x.coerceIn(0f, width), y.coerceIn(0f, height), time)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (closed) return
        choreographer.postFrameCallback(this)
        // Publish before this vsync's traversal. Leave one full display interval between
        // retiring a bitmap and handing it back to the rasterizer.
        ready?.let { frame ->
            ready = null
            busy = false
            if (frame.forSize(settings.size)) {
                back = retired
                retired = front
                front = frame
                present(frame)
            }
        }
        if (closed) return
        if (busy) return
        val now = frameTimeNanos / 1_000_000L
        val resting = now >= activeUntil && front?.info?.get(5) == 2f
        if (resting || settings.powerSaving) {
            if (frameTimeNanos + 500_000L < nextSlowFrame) return
            val interval = 1_000_000_000L / 30
            nextSlowFrame = if (nextSlowFrame == 0L || frameTimeNanos - nextSlowFrame >= interval)
                frameTimeNanos + interval else nextSlowFrame + interval
        } else nextSlowFrame = 0L // Always use the current display's vsync during motion.
        val dt = if (lastFrame == 0L) 1f / 60f else
            (frameTimeNanos - lastFrame).coerceIn(1L, 120_000_000L) / 1_000_000_000f
        lastFrame = frameTimeNanos
        busy = true
        val size = settings.size
        val spare = back
        back = null
        queue.post {
            val frame = spare?.takeIf { it.forSize(size) } ?: Sprites(size, density)
            NativeCat.frame(handle, now, dt, frame.cat, frame.toy, frame.info)
            frame.place(density)
            ready = frame
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        choreographer.removeFrameCallback(this)
        queue.post {
            ready = null
            NativeCat.destroy(handle)
            worker.quitSafely()
        }
        front = null
        back = null
        retired = null
    }
}
