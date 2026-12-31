package io.github.wboat.touchcat.engine

import android.os.Handler
import android.os.HandlerThread
import io.github.wboat.touchcat.MAX_FRIENDS
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.profiles.PhotoTextures
import kotlin.math.roundToInt

internal fun guestSide(density: Float) = (140 * density).roundToInt().coerceIn(96, 320)

/** One cache per native handle, owned by the queue that draws the visitors. */
internal class GuestStyles(private val textures: PhotoTextures) {
    private val applied = arrayOfNulls<PetStyle>(MAX_FRIENDS)

    fun apply(handle: Long, index: Int, style: PetStyle?) {
        if (applied[index] == style) return
        NativeCat.applyGuest(handle, index, style, style?.let { textures.load(it.texture) })
        applied[index] = style
    }
}

/** Overlay only. Position, opacity and cues stay on the host clock even if a pose takes two vsyncs. */
internal class GuestRenderer(width: Float, height: Float, density: Float, textures: PhotoTextures) : AutoCloseable {
    private class Batch {
        val images = Array(MAX_FRIENDS) { Sprites.Friend() }
        var count = 0

        fun snapshot(frame: Sprites) {
            count = frame.guestCount
            for (i in 0 until count) {
                val guest = requireNotNull(frame.friends[i])
                val image = images[i]
                image.coat = guest.coat
                image.style = guest.style
                image.lowPower = guest.lowPower
                image.indirect = guest.indirect
                image.x = guest.x
                image.y = guest.y
                image.arrival = guest.arrival
                image.clip = guest.clip
                image.phase = guest.phase
                image.yaw = guest.yaw
            }
        }
    }

    private val side = guestSide(density)
    private val styles = GuestStyles(textures)
    private val worker = HandlerThread("TouchCat guests").apply { start() }
    private val queue = Handler(worker.looper)
    private var handle = 0L
    private var front = Batch()
    private var retired = Batch()
    private var back = Batch()
    private var busy = false
    private var closed = false
    private var submitted = 0L
    @Volatile private var ready = false

    init {
        // An engine owns mutable raster scratch. Never call the host's JNI handle from this queue.
        queue.post { handle = NativeCat.create(width, height) }
    }

    fun present(frame: Sprites, now: Long) {
        check(!closed)
        if (ready) {
            ready = false
            busy = false
            val spare = retired
            retired = front
            front = back
            back = spare
        }
        // One in flight, no backlog. At 120/144 Hz redraw poses every other tick at most.
        if (!busy && (submitted == 0L || now - submitted >= 13_000_000L)) {
            submitted = now
            busy = true
            val batch = back
            batch.snapshot(frame)
            queue.post {
                for (i in 0 until batch.count) batch.images[i].render(handle, styles, side, i, now / 1_000_000L)
                ready = true
            }
        }
        // The visitor list is an ordered prefix. Never display the previous visitor in a new slot.
        frame.guestCount = minOf(frame.guestCount, front.count)
        for (i in 0 until frame.guestCount) {
            val guest = requireNotNull(frame.friends[i])
            val image = front.images[i]
            if (image.arrival != guest.arrival || image.coat != guest.coat) {
                frame.guestCount = i
                break
            }
            guest.bitmap = image.bitmap
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        queue.post {
            NativeCat.destroy(handle)
            worker.quitSafely()
        }
    }
}
