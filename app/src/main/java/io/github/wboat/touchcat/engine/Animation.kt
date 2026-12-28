package io.github.wboat.touchcat.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.view.Choreographer
import androidx.core.graphics.createBitmap
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.sound.CatSounds
import kotlin.math.roundToInt

/** Local sprites. The transparent area between the toy and the cat is never rasterized. */
internal class Sprites(sidePx: Int) {
    val cat = createBitmap(sidePx, sidePx)
    val toy = createBitmap(sidePx, sidePx)
    val info = FloatArray(15)
    val catBounds = RectF()
    val toyBounds = RectF()
    val touchBounds = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun place(density: Float) {
        val side = density * info[12]
        val x = info[0] * density
        val y = info[1] * density
        val u = info[2] * density
        val v = info[3] * density
        catBounds.set(x, y, x + side, y + side)
        toyBounds.set(u, v, u + side, v + side)
        touchBounds.set(x + info[7] * density, y + info[8] * density,
            x + info[9] * density, y + info[10] * density)
    }

    fun draw(canvas: Canvas, opacity: Int = 100) {
        if (info[6] == 0f) drawToy(canvas)
        paint.alpha = (opacity * 255 + 50) / 100
        canvas.drawBitmap(cat, null, catBounds, paint)
        paint.alpha = 255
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
    context: Context,
    widthPx: Int,
    heightPx: Int,
    private val density: Float,
    initial: CatSettings,
    private val present: (Sprites) -> Unit,
) : Choreographer.FrameCallback, AutoCloseable {
    private val choreographer = Choreographer.getInstance()
    private val worker = HandlerThread("TouchCat rendering", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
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
    private var pendingMove = -1
    private var moveX = 0f
    private var moveY = 0f
    private var moveTime = 0L
    // Reuse all three buffers throughout a continuous resize. The native scale,
    // displayed extent and hit bounds travel together in the published frame.
    private val rasterSide = (270 * density).roundToInt().coerceIn(1, 900)
    private val audio = AnimationAudio(context.applicationContext)
    private var paused = false
    private var dirty = true
    private var busy = false
    var settings = initial
        set(value) {
            if (value == field || closed) return
            val prior = field
            field = value
            dirty = true
            if (!value.sounds && prior.sounds) audio.stop()
            if (prior.coat != value.coat || prior.size != value.size || prior.toy != value.toy ||
                prior.funEnabled != value.funEnabled || prior.reactions != value.reactions) queue.post { configure(value) }
            if (prior.powerSaving != value.powerSaving) nextSlowFrame = 0L
        }

    init {
        queue.post {
            handle = NativeCat.create(width, height)
            configure(initial)
        }
        choreographer.postFrameCallback(this)
    }

    private fun configure(s: CatSettings) {
        NativeCat.configure(handle, s.coat, s.size, s.toy, s.funEnabled, s.reactions)
    }

    fun preview(clip: Int, angle: Float, playing: Boolean, seek: Float) {
        if (closed) return
        paused = !playing
        if (paused) audio.stop()
        dirty = true
        lastFrame = 0L
        queue.post { NativeCat.preview(handle, clip, angle, playing, seek) }
    }

    fun input(action: Int, x: Float, y: Float, time: Long) {
        if (closed) return
        // Keep the newest location when input is faster than presentation. Drain it
        // before ordered actions so a quick flick cannot arrive after its release.
        if (action == Gesture.MOVE || action == Gesture.TRACK) {
            pendingMove = action
            moveX = x
            moveY = y
            moveTime = time
            return
        }
        drainMove()
        send(action, x, y, time)
    }

    private fun drainMove() {
        if (pendingMove < 0) return
        send(pendingMove, moveX, moveY, moveTime)
        pendingMove = -1
    }

    private fun send(action: Int, x: Float, y: Float, time: Long) {
        queue.post {
            // Scroll arguments are signed distances, not a location on the play surface.
            if (action == Gesture.SCROLL) NativeCat.input(handle, action, x, y, time)
            else NativeCat.input(handle, action, x.coerceIn(0f, width), y.coerceIn(0f, height), time)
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
            back = retired
            retired = front
            front = frame
            val cue = frame.info[11].toInt()
            if (cue > 0 && settings.sounds && !paused) audio.play(cue, settings.coat, settings.volume)
            present(frame)
        }
        if (closed) return
        if (busy || (paused && !dirty)) return
        val now = frameTimeNanos / 1_000_000L
        if (settings.powerSaving) {
            if (frameTimeNanos + 500_000L < nextSlowFrame) return
            val interval = 1_000_000_000L / 30
            nextSlowFrame = if (nextSlowFrame == 0L || frameTimeNanos - nextSlowFrame >= interval)
                frameTimeNanos + interval else nextSlowFrame + interval
        } else nextSlowFrame = 0L // Always use the current display's vsync during motion.
        val dt = if (lastFrame == 0L) 1f / 60f else
            (frameTimeNanos - lastFrame).coerceIn(1L, 120_000_000L) / 1_000_000_000f
        lastFrame = frameTimeNanos
        busy = true
        dirty = false
        val spare = back
        back = null
        drainMove()
        queue.post {
            val frame = spare ?: Sprites(rasterSide)
            NativeCat.frame(handle, now, dt, frame.cat, frame.toy, frame.info)
            frame.place(density)
            ready = frame
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        audio.stop()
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

// The wallpaper owns a separate looper. Serialize sound requests and player
// lifetimes on the main looper for all surfaces, even during a rapid mode change.
private class AnimationAudio(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var player: CatSounds? = null

    fun play(cue: Int, coat: Int, volume: Int) {
        main.post {
            val sound = player ?: CatSounds(context).also { player = it }
            sound.play(cue, coat, volume)
        }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        main.post {
            player?.close()
            player = null
        }
    }
}
