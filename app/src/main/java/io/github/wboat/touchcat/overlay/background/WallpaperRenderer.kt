package io.github.wboat.touchcat.overlay.background

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import androidx.core.graphics.withTranslation
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.Sprites
import io.github.wboat.touchcat.engine.TouchPointer
import io.github.wboat.touchcat.engine.Gesture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Surface callbacks pass immutable values. Animation, sprite references and EGL stay on one looper. */
internal class WallpaperRenderer(
    private val context: Context,
    private val holder: SurfaceHolder,
    private val reportFailure: (String) -> Unit,
) : AutoCloseable {
    private val thread = HandlerThread("TouchCat wallpaper").apply { start() }
    private val queue = Handler(thread.looper)
    private val clock by lazy { Choreographer.getInstance() }
    @Volatile private var closed = false
    private var drawing = false
    private var canvas: WallpaperCanvas? = null
    private var media: WallpaperMedia? = null
    private var animation: Animation? = null
    private var frame: Sprites? = null
    private var pointer: TouchPointer? = null
    private val hidePointer = Runnable { pointer?.clear(); schedule() }
    private var changed = false
    private var scheduled = false
    private var settings: CatSettings? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var width = 0
    private var height = 0
    private var density = 1f
    private var left = 0
    private var top = 0
    private var page = Float.NaN
    private var nextFrame = 0L
    private var waitForImageUntil = 0L
    private var requestedRate = 0f

    fun configure(sw: Int, sh: Int, w: Int, h: Int, dpi: Float, x: Int, y: Int,
        value: CatSettings?, surfaceChanged: Boolean, page: Float = Float.NaN) {
        queue.post {
            if (closed) return@post
            val resized = surfaceWidth != sw || surfaceHeight != sh || surfaceChanged
            drawing = value != null && sw > 0 && sh > 0 && holder.surface.isValid
            if (!drawing || resized) release()
            if (!drawing || value == null) return@post
            if (width != w || height != h || density != dpi) stopCat()
            surfaceWidth = sw
            surfaceHeight = sh
            width = w
            height = h
            density = dpi
            left = x
            top = y
            this.page = page
            if (canvas == null) {
                canvas = try { WallpaperCanvas(holder.surface) } catch (_: RuntimeException) { null }
            }
            val gl = canvas
            val hasSource = value.wallpaperUri.isNotBlank() || value.wallpaperScene >= 0
            if (settings?.wallpaperUri != value.wallpaperUri || settings?.wallpaperVideo != value.wallpaperVideo ||
                settings?.wallpaperScene != value.wallpaperScene || (gl != null && media == null && hasSource)) {
                media?.close()
                media = null
                // Avoid swapping a bare clear color into the launcher while a local
                // still is decoding. A slow provider must not hold up the pet indefinitely.
                waitForImageUntil = if (hasSource && !value.wallpaperVideo) System.nanoTime() + 400_000_000L else 0L
                if (hasSource) {
                    if (gl == null) reportFailure(value.wallpaperUri) else {
                        media = WallpaperMedia(context, queue, gl, ::schedule, reportFailure).also {
                            it.open(value.wallpaperUri, value.wallpaperVideo, sw, sh, value.wallpaperScene)
                        }
                    }
                }
            }
            settings = value
            if (!value.showCursor) pointer = null
            val current = animation
            if (current != null) current.settings = value else {
                animation = Animation(context, w, h, dpi, value) { sprites ->
                    val old = frame
                    frame = sprites
                    if (old == null || old.info[5] != sprites.info[5] || old.powerLimit != sprites.powerLimit) updateRate()
                    if (old !== sprites) changed = true
                    enqueueDraw(sprites.presentationTimeNanos)
                }
            }
            nextFrame = 0L
            updateRate()
            schedule()
        }
    }

    fun input(action: Int, x: Float, y: Float, time: Long, fromTouch: Boolean = true) {
        queue.post {
            animation?.input(action, x, y, time)
            if (settings?.showCursor != true || animation == null) return@post
            queue.removeCallbacks(hidePointer)
            if (action == Gesture.CANCEL || !fromTouch) pointer?.clear() else {
                val arrow = pointer ?: TouchPointer(density).also { pointer = it }
                val held = action != Gesture.RELEASE && action != Gesture.CHASE_TAP
                arrow.point(x * density, y * density, held = held)
                if (!held) queue.postDelayed(hidePointer, TouchPointer.LINGER_MS)
            }
            schedule()
        }
    }

    fun offset(x: Int, y: Int, page: Float = Float.NaN) {
        queue.post {
            if (left == x && top == y && this.page == page) return@post
            left = x
            top = y
            this.page = page
            schedule()
        }
    }

    fun redraw() { queue.post { schedule() } }

    private fun frameLimit(): Int {
        val value = settings ?: return 240
        val requested = if (value.powerSaving) 30 else value.frameRateLimit.takeIf { it > 0 } ?: 240
        return minOf(requested, frame?.powerLimit ?: 240)
    }

    private fun updateRate() {
        if (Build.VERSION.SDK_INT < 30 || !holder.surface.isValid) return
        val metrics = context.getSystemService(android.hardware.display.DisplayManager::class.java)
            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val mode = metrics?.mode
        val rate = when {
            settings == null -> 0f
            frameLimit() <= 30 -> frameLimit().toFloat()
            settings?.frameRateLimit != 0 -> frameLimit().toFloat().coerceAtMost(
                metrics?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f)
            settings?.matchRefreshRate != true && (frame?.info?.get(5) ?: 0f) >= 2f -> 0f
            else -> metrics?.supportedModes?.filter {
                mode != null && it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight
            }?.maxOfOrNull { it.refreshRate } ?: 0f
        }
        if (requestedRate != rate) {
            runCatching { holder.surface.setFrameRate(rate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
            requestedRate = rate
        }
    }

    // Video frames and sprite frames can arrive at different rates. Compose at most once per vsync.
    private val draw = Choreographer.FrameCallback { time ->
        scheduled = false
        enqueueDraw(time)
    }

    // Both callbacks run on the wallpaper looper. Merge them at the end of this
    // vsync, after the next animation worker task has been submitted.
    private var pendingTime = 0L
    private val composite = Runnable {
        val time = pendingTime
        pendingTime = 0L
        render(time)
    }

    private fun enqueueDraw(time: Long) {
        if (closed || !drawing) return
        if (pendingTime == 0L) queue.post(composite)
        pendingTime = time
    }

    private fun render(time: Long) {
        if (closed || !drawing || !holder.surface.isValid) return
        val cap = frameLimit()
        if (cap < 240) {
            if (time + 500_000L < nextFrame) {
                schedule()
                return
            }
            val period = 1_000_000_000L / cap
            nextFrame = if (time - nextFrame >= period) time + period else nextFrame + period
        } else nextFrame = 0L
        val gl = canvas
        if (gl == null) {
            drawFallback()
        } else {
            media?.latchVideoFrame()
            if (!gl.backgroundReady && time < waitForImageUntil) {
                schedule()
                return
            }
            try {
                gl.draw(surfaceWidth, surfaceHeight, left, top, frame, changed, width, height, settings, pointer,
                    page, time / 1_000_000L, settings?.powerSaving == true || (frame?.powerLimit ?: 240) <= 30)
                changed = false
            } catch (_: RuntimeException) {
                // A launcher may invalidate its surface before the destroy callback reaches us.
                media?.close()
                media = null
                gl.close()
                canvas = null
                settings?.wallpaperUri?.takeIf(String::isNotBlank)?.let(reportFailure)
            }
        }
    }

    private fun schedule() {
        if (closed || !drawing || scheduled) return
        scheduled = true
        clock.postFrameCallback(draw)
    }

    private fun drawFallback() {
        try {
            val target = holder.lockHardwareCanvas() ?: return
            try {
                target.drawColor(Color.rgb(213, 228, 218))
                target.withTranslation(left.toFloat(), top.toFloat()) {
                    frame?.draw(this, settings?.wallpaperOpacity ?: 100)
                    pointer?.draw(this)
                }
            } finally {
                holder.unlockCanvasAndPost(target)
            }
        } catch (_: RuntimeException) {
            // The launcher is replacing this surface.
        }
    }

    private fun stopCat() {
        queue.removeCallbacks(hidePointer)
        pointer = null
        animation?.close()
        animation = null
        frame = null
        changed = false
    }

    private fun release() {
        if (scheduled) clock.removeFrameCallback(draw)
        queue.removeCallbacks(composite)
        pendingTime = 0L
        scheduled = false
        stopCat()
        media?.close()
        media = null
        canvas?.close()
        canvas = null
        settings = null
        if (!closed && requestedRate != 0f) updateRate()
    }

    override fun close() {
        closed = true
        val detached = CountDownLatch(1)
        queue.postAtFrontOfQueue {
            try { release() } finally {
                thread.quit()
                detached.countDown()
            }
        }
        // SurfaceHolder expects its rendering thread detached on return. Never wait for provider IO.
        detached.await(400, TimeUnit.MILLISECONDS)
    }
}
