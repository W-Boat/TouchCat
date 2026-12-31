package io.github.wboat.touchcat.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.Display
import androidx.core.graphics.createBitmap
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.MAX_FRIENDS
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.sound.CatSounds
import kotlin.math.roundToInt

/** Local sprites. The transparent area between the toy and the cat is never rasterized. */
internal class Sprites(sidePx: Int) {
    val cat = createBitmap(sidePx, sidePx)
    private val toyPixels = (sidePx + 1) / 2
    val toy = createBitmap(toyPixels, toyPixels)
    val info = FloatArray(NativeCat.FRAME_FLOATS)
    var sample = 0L
    var presentationTimeNanos = 0L
    val catBounds = RectF()
    val toyBounds = RectF()
    val touchBounds = RectF()
    class Friend {
        lateinit var bitmap: Bitmap
        val bounds = RectF()
        var alpha = 0f
        var coat = -1
        var style: PetStyle? = null
        var lowPower = false
        var indirect = false
        var x = 0f
        var y = 0f
        var arrival = 0L
        var clip = 0
        var phase = 0f
        var yaw = 0f

        fun render(handle: Long, styles: GuestStyles, side: Int, index: Int, nowMs: Long) {
            if (!::bitmap.isInitialized) bitmap = createBitmap(side, side)
            styles.apply(handle, index, style)
            NativeCat.guest(handle, coat, clip, phase, yaw, bitmap, index, arrival, nowMs, x, y, lowPower, indirect)
        }
    }
    val friends = arrayOfNulls<Friend>(MAX_FRIENDS)
    var guestCount = 0
    var canSendHome = false
    var reply = -1
    var powerLimit = 240
    var activeVisit = false
    var owner = -1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun place(density: Float) {
        val side = density * info[12]
        val x = info[0] * density
        val y = info[1] * density
        val u = info[2] * density
        val v = info[3] * density
        catBounds.set(x, y, x + side, y + side)
        val toySide = density * info[15]
        toyBounds.set(u, v, u + toySide, v + toySide)
        touchBounds.set(x + info[7] * density, y + info[8] * density,
            x + info[9] * density, y + info[10] * density)
    }

    fun draw(canvas: Canvas, opacity: Int = 100) {
        drawGuests(canvas, opacity)
        if (info[6] == 0f) drawToy(canvas)
        paint.alpha = (opacity * 255 + 50) / 100
        canvas.drawBitmap(cat, null, catBounds, paint)
        paint.alpha = 255
        if (info[6] != 0f) drawToy(canvas)
    }

    fun visitors(handle: Long, visit: Visits, density: Float, now: Long, styles: GuestStyles?, value: CatSettings) {
        guestCount = 0
        canSendHome = false
        reply = visit.reply
        activeVisit = false
        for (g in visit.guests) {
            if (g.opacity <= 0f) continue
            if (!g.departing) canSendHome = true
            val index = guestCount++
            val image = friends[index] ?: Friend().also { friends[index] = it }
            image.alpha = g.opacity
            image.coat = g.coat
            image.style = g.look?.style
            image.lowPower = value.powerSaving || powerLimit <= 30
            image.indirect = value.follow == FollowMode.SCROLL
            val units = 160f / (.84f * g.size)
            image.x = g.x * units
            image.y = g.y * units
            image.arrival = g.arrival
            image.clip = g.clip
            image.phase = g.phase
            image.yaw = g.yaw
            val half = g.size * .5f
            image.bounds.set((g.x - half) * density, (g.y - half) * density,
                (g.x + half) * density, (g.y + half) * density)
            if ((g.clip != 3 && g.clip != 6) || now - g.clipSince < 320L) activeVisit = true
            if (styles != null) image.render(handle, styles, guestSide(density), index, now)
        }
        for (i in guestCount until friends.size) friends[i] = null
    }

    fun drawGuests(canvas: Canvas, opacity: Int) {
        for (i in 0 until guestCount) {
            val image = friends[i] ?: continue
            paint.alpha = (image.alpha * opacity * 2.55f).roundToInt().coerceIn(0, 255)
            canvas.drawBitmap(image.bitmap, null, image.bounds, paint)
        }
        paint.alpha = 255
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
    private val overlay: Boolean = false,
    private val present: (Sprites) -> Unit,
) : Choreographer.FrameCallback, AutoCloseable {
    private val choreographer = Choreographer.getInstance()
    private val worker = HandlerThread("TouchCat rendering", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val queue = Handler(worker.looper)
    private val width = widthPx / density
    private val height = heightPx / density
    private var handle = 0L
    private var inputBuffer = FrameInput()
    private var spareInput = FrameInput()
    private val drag = LiveDrag(width, height)
    private var holdingYarn = false
    private var front: Sprites? = null
    private var back: Sprites? = null
    private var retired: Sprites? = null
    @Volatile private var ready: Sprites? = null
    private var closed = false
    private var lastFrame = 0L
    private var nextSlowFrame = 0L
    private var delayed = false
    private var wakeUntil = 0L
    private var statsStart = 0L
    private var frameCount = 0
    private val pacing = FramePacing(context.applicationContext)
    private val visits = Visits(width, height, initialRequest = initial.visitRequest)
    private var guestRenderer: GuestRenderer? = null
    private var inStudio = false
    var onVisitorsChanged: ((Animation?) -> Unit)? = null
    private var showingVisitors = false
    private var discardPendingVisitors = false
    private var restricted = false
    private val displays = context.getSystemService(DisplayManager::class.java)
    private fun refreshRate() = displays?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt()?.coerceIn(1, 240) ?: 60
    private var displayHz = refreshRate()
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (closed || id != Display.DEFAULT_DISPLAY) return
            val hz = refreshRate()
            if (hz != displayHz) {
                displayHz = hz
                wake()
            }
        }
    }
    var highRate = false
        private set
    // Reuse all three buffers throughout a continuous resize. The native scale,
    // displayed extent and hit bounds travel together in the published frame.
    private val rasterSide = (240 * density).roundToInt().coerceIn(1, 900)
    private val audio = AnimationAudio(context.applicationContext)
    private val textures = io.github.wboat.touchcat.profiles.PhotoTextures(context.filesDir)
    private val guestStyles = if (overlay) null else GuestStyles(textures)
    private var texture = ""
    private var paused = false
    private var dirty = true
    private var busy = false
    var settings = initial
        set(value) {
            if (value == field || closed) return
            val prior = field
            if (prior.toy != value.toy || prior.size != value.size || prior.follow != value.follow) {
                drag.reset()
                holdingYarn = false
            }
            field = value
            if (prior.coat != value.coat || (prior.visits.mode != VisitMode.OFF && value.visits.mode == VisitMode.OFF)) {
                resetVisitors(prior.visitRequest)
            }
            wake()
            if (prior.sounds && (!value.sounds || prior.coat != value.coat ||
                    value.voiceVolume == 0 && prior.voiceVolume != 0 || value.actionVolume == 0 && prior.actionVolume != 0)) audio.stop()
            if (prior.coat != value.coat || prior.size != value.size || prior.toy != value.toy ||
                prior.funEnabled != value.funEnabled || prior.reactions != value.reactions ||
                prior.motion != value.motion || prior.style != value.style || prior.play != value.play ||
                prior.powerSaving != value.powerSaving || prior.follow != value.follow) {
                flushInput()
                queue.post { configure(value) }
            }
        }

    init {
        displays?.registerDisplayListener(displayListener, null)
        queue.post {
            handle = NativeCat.create(width, height)
            configure(initial)
        }
        choreographer.postFrameCallback(this)
    }

    private fun configure(s: CatSettings) {
        if (texture != s.style.texture) {
            texture = s.style.texture
            NativeCat.setPhoto(handle, textures.load(texture))
        }
        NativeCat.applySettings(handle, s, restricted)
    }

    private fun wake() {
        if (delayed || paused && !busy) {
            choreographer.removeFrameCallback(this)
            choreographer.postFrameCallback(this)
            delayed = false
        }
        dirty = true
        nextSlowFrame = 0L
    }

    private fun showVisitors(visible: Boolean) {
        if (showingVisitors == visible) return
        showingVisitors = visible
        onVisitorsChanged?.invoke(if (visible) this else null)
    }

    private fun resetVisitors(request: Long) {
        // At most one rendered frame can still belong to the previous host or scene.
        discardPendingVisitors = busy
        showVisitors(false)
        queue.post { visits.reset(request) }
    }

    fun visibleCoat(index: Int): Int? = front?.let { if (index in 0 until it.guestCount) it.friends[index]?.coat else null }

    fun sendOneHome() {
        if (closed || !showingVisitors) return
        val now = SystemClock.uptimeMillis()
        wake()
        // Keep taps in order on this surface's worker, independent of settings conflation.
        queue.post { visits.sendOneHome(now) }
    }

    // Used only by the isolated studio renderer. A draft never touches the saved library.
    fun previewPhoto(bytes: ByteArray) {
        if (closed) return
        wake()
        queue.post { NativeCat.setPhoto(handle, bytes) }
    }

    fun preview(clip: Int, angle: Float, playing: Boolean, seek: Float) {
        if (closed) return
        flushInput()
        drag.reset()
        holdingYarn = false
        resetVisitors(settings.visitRequest)
        wake()
        paused = clip >= 0 && !playing
        if (paused) audio.stop()
        lastFrame = 0L
        queue.post {
            inStudio = clip >= 0
            NativeCat.preview(handle, clip, angle, playing, seek)
        }
    }

    fun input(action: Int, x: Float, y: Float, time: Long) {
        if (closed || !x.isFinite() || !y.isFinite()) return
        val now = SystemClock.uptimeMillis()
        if (now >= wakeUntil) wake()
        wakeUntil = now + 850
        if (inputBuffer.full) flushInput()
        // Scroll arguments are signed distances, not a location on the play surface.
        if (action == Gesture.SCROLL) {
            inputBuffer.add(action, x, y, time)
            return
        }
        val px = x.coerceIn(0f, width)
        val py = y.coerceIn(0f, height)
        val indirect = settings.follow == FollowMode.SCROLL
        when (action) {
            Gesture.CONTACT -> {
                drag.reset()
                val frame = front
                val pad = 5f * density
                val b = frame?.touchBounds
                if (!indirect && settings.toy in 0..2 && frame != null && b != null && !b.isEmpty &&
                    px * density in (b.left - pad)..(b.right + pad) && py * density in (b.top - pad)..(b.bottom + pad)) {
                    // The visible pose can be newer than the native gesture's last position.
                    // Capture its precise offset now, before slop or a long press is resolved.
                    drag.grab(frame.catBounds.centerX() / density - px, frame.catBounds.centerY() / density - py)
                    inputBuffer.add(Gesture.CANCEL, 0f, 0f, time)
                } else inputBuffer.add(Gesture.TRACK, px, py, time)
                holdingYarn = false
                return
            }
            Gesture.MOVE -> {
                if (!holdingYarn && settings.toy in 0..2) {
                    if (drag.needsOffset) {
                        inputBuffer.add(Gesture.GRAB_OFFSET, drag.offsetX, drag.offsetY, time)
                        if (inputBuffer.full) flushInput()
                    }
                    drag.move(px, py, time, estimate = false)
                }
            }
            Gesture.TRACK -> {
                holdingYarn = false
                if (indirect) drag.move(px, py, time, estimate = true) else drag.reset()
            }
            Gesture.RELEASE, Gesture.CANCEL -> {
                drag.end(px, py, action == Gesture.CANCEL)
                holdingYarn = false
            }
            Gesture.YARN, Gesture.TAP, Gesture.CHASE_TAP -> {
                holdingYarn = action == Gesture.YARN
                drag.reset()
            }
        }
        inputBuffer.add(action, px, py, time)
    }

    private val sendInput = FrameInput.Sink { action, x, y, time ->
        NativeCat.input(handle, action, x, y, time)
    }

    // Keep input on the correct side of settings changes and preview requests.
    private fun flushInput() {
        if (inputBuffer.empty) return
        val samples = inputBuffer
        inputBuffer = FrameInput()
        queue.post { samples.drain(sendInput) }
    }

    // Only the front buffer's rectangles change here. Never touch a bitmap being
    // rasterized, replay a cue, or count a position-only update as a rendered frame.
    private fun placeLatest(frame: Sprites, nanos: Long): Boolean {
        if (frame.owner != settings.coat) return false
        val b = frame.catBounds
        val interval = if (frame.presentationTimeNanos == 0L) 1f / displayHz else
            (nanos - frame.presentationTimeNanos).coerceIn(0L, 50_000_000L) / 1e9f
        var changed = false
        if (frame.info[14].toInt() !in 11..12 && drag.place(frame.sample, nanos / 1_000_000,
                settings.size, b.centerX() / density, b.centerY() / density, 3200f * settings.motion.speed * interval,
                nanos % 1_000_000L / 1_000_000f)) {
            val dx = drag.centerX * density - b.centerX()
            val dy = drag.centerY * density - b.centerY()
            if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > .01f) {
                b.offset(dx, dy)
                frame.touchBounds.offset(dx, dy)
                changed = true
            }
        }
        if (drag.active && frame.info[16] == 1f) {
            val half = frame.toyBounds.width() / 2
            val left = drag.x.coerceIn(minOf(width / 2, 6f), maxOf(width / 2, width - 6f)) * density - half
            val top = drag.y.coerceIn(minOf(height / 2, 6f), maxOf(height / 2, height - 6f)) * density - half
            if (left != frame.toyBounds.left || top != frame.toyBounds.top) {
                frame.toyBounds.offsetTo(left, top)
                changed = true
            }
        }
        return changed
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (closed) return
        delayed = false
        // Publish before this vsync's traversal. Leave one full display interval between
        // retiring a bitmap and handing it back to the rasterizer.
        val completed = ready
        completed?.let { frame ->
            ready = null
            busy = false
            back = retired
            retired = front
            front = frame
            if (discardPendingVisitors) {
                discardPendingVisitors = false
                frame.reply = -1
                frame.guestCount = 0
                frame.canSendHome = false
                frame.activeVisit = false
            }
            if (overlay) {
                if (frame.guestCount > 0) {
                    val guests = guestRenderer ?: GuestRenderer(width, height, density, textures).also { guestRenderer = it }
                    guests.present(frame, frameTimeNanos)
                } else {
                    guestRenderer?.close()
                    guestRenderer = null
                }
            }
            showVisitors(frame.canSendHome)
            val cue = frame.info[11].toInt()
            if (settings.sounds && !paused && frame.owner == settings.coat) {
                val voice = settings.volume * settings.voiceVolume / 100
                val volume = if (cue >= 4) voice else settings.volume * settings.actionVolume / 100
                if (frame.reply >= 0 && voice > 0 && settings.visits.mode != VisitMode.OFF) {
                    audio.play(4, frame.reply, voice, respond = true)
                } else if (cue > 0 && volume > 0) audio.play(cue, frame.owner, volume, voiceVolume = voice)
            }
            if (statsStart == 0L) statsStart = frameTimeNanos
            frameCount++
            if (frameTimeNanos - statsStart >= 1_000_000_000L) {
                if (overlay) FrameStats.fps = (frameCount * 1e9 / (frameTimeNanos - statsStart)).roundToInt()
                statsStart = frameTimeNanos
                frameCount = 0
            }
            highRate = requestHighRate(frameCap(frame), settings.matchRefreshRate, settings.frameRateLimit,
                motionTier(frame, frameTimeNanos / 1_000_000L))
            placeLatest(frame, frameTimeNanos)
            frame.presentationTimeNanos = frameTimeNanos
            present(frame)
        }
        if (closed) return
        if (paused && !dirty && !busy) return
        val now = frameTimeNanos / 1_000_000L
        val current = front
        val target = frameCadence(displayHz, frameCap(current), settings.matchRefreshRate, settings.frameRateLimit,
            motionTier(current, now), current?.activeVisit == true, current?.info?.get(14) == 6f)
        if (completed == null && current != null && !paused && target >= displayHz && placeLatest(current, frameTimeNanos)) {
            current.presentationTimeNanos = frameTimeNanos
            present(current)
            if (closed) return
        }
        if (busy) { choreographer.postFrameCallback(this); return }
        if (overlay) FrameStats.targetFps = target.roundToInt()
        if (target < displayHz) {
            val interval = (1_000_000_000L / target).toLong()
            nextSlowFrame = minOf(nextSlowFrame, lastFrame + interval)
            if (frameTimeNanos + 500_000L < nextSlowFrame) {
                val wait = (nextSlowFrame - System.nanoTime()) / 1_000_000L - 1000 / displayHz - 1
                delayed = wait > 0
                if (delayed) choreographer.postFrameCallbackDelayed(this, wait) else choreographer.postFrameCallback(this)
                return
            }
            nextSlowFrame = if (nextSlowFrame == 0L || frameTimeNanos - nextSlowFrame >= interval)
                frameTimeNanos + interval else nextSlowFrame + interval
        } else nextSlowFrame = 0L
        val dt = if (lastFrame == 0L) 1f / 60f else
            (frameTimeNanos - lastFrame).coerceIn(1L, 200_000_000L) / 1_000_000_000f
        lastFrame = frameTimeNanos
        busy = true
        dirty = false
        val spare = back
        back = null
        val value = settings
        // Only one render is in flight. Reading volatile ready above hands the
        // previous sample buffer back to this looper before its next use.
        val samples = inputBuffer
        val sample = drag.revision
        val carryingPet = drag.carryingPet
        inputBuffer = spareInput
        spareInput = samples
        choreographer.postFrameCallback(this)
        queue.post {
            samples.drain(sendInput)
            val frame = spare ?: Sprites(rasterSide)
            frame.sample = sample
            frame.presentationTimeNanos = 0L
            frame.owner = value.coat
            frame.powerLimit = pacing.limit(now)
            if (restricted != (frame.powerLimit <= 30)) {
                restricted = !restricted
                configure(value)
            }
            NativeCat.frame(handle, now, dt, frame.cat, frame.toy, frame.info)
            frame.place(density)
            if (!inStudio) {
                // A wand at the grab point should not pull guests on top of the carried pet.
                val toy = frame.info[4] > .1f && !carryingPet
                visits.tick(now, value.coat, value.visits, value.visitRequest,
                    frame.catBounds.centerX() / density, frame.catBounds.centerY() / density, value.size / 100f,
                    idle = frame.info[5] >= 1f && value.funEnabled, called = value.funEnabled && frame.info[11] == 4f,
                    toyX = if (toy) frame.toyBounds.centerX() / density else null,
                    toyY = if (toy) frame.toyBounds.centerY() / density else null)
                if (visits.hostCalls) NativeCat.call(handle)
                frame.visitors(handle, visits, density, now, guestStyles, value)
            } else {
                frame.reply = -1
                frame.guestCount = 0
                frame.canSendHome = false
                frame.activeVisit = false
            }
            ready = frame
        }
    }

    private fun frameCap(frame: Sprites?) = minOf(frame?.powerLimit ?: 240, if (settings.powerSaving) 30 else 240)

    private fun motionTier(frame: Sprites?, now: Long) =
        if (now < wakeUntil || frame == null) 0 else frame.info[5].toInt()

    override fun close() {
        if (closed) return
        closed = true
        showVisitors(false)
        onVisitorsChanged = null
        displays?.unregisterDisplayListener(displayListener)
        if (overlay) {
            FrameStats.fps = 0
            FrameStats.targetFps = 0
        }
        audio.stop()
        choreographer.removeFrameCallback(this)
        guestRenderer?.close()
        guestRenderer = null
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

    fun play(cue: Int, coat: Int, volume: Int, respond: Boolean = false, voiceVolume: Int = volume) {
        main.post {
            val sound = player ?: CatSounds(context).also { player = it }
            sound.play(cue, coat, volume, respond, voiceVolume)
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
