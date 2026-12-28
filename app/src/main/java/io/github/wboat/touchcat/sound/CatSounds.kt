package io.github.wboat.touchcat.sound

import android.app.NotificationManager
import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import io.github.wboat.touchcat.R
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/** Main-thread handle. The last cat to close releases the shared SoundPool. */
internal class CatSounds(context: Context) : AutoCloseable {
    private val owner = SoundOwner()
    private val bank = shared ?: SoundBank(context.applicationContext as Application).also { shared = it }

    init {
        bank.users++
    }

    fun play(cue: Int, coat: Int, volume: Int) {
        if (owner.closed || cue !in 1..7) return
        bank.enqueue(SoundRequest(owner, cue, coat, volume, SystemClock.elapsedRealtime()))
    }

    override fun close() {
        if (owner.closed) return
        owner.closed = true
        val last = --bank.users == 0
        if (last) shared = null
        bank.close(owner, last)
    }

    private companion object {
        var shared: SoundBank? = null
    }
}

private class SoundBank(private val context: Application) : SoundMixer.Output {
    var users = 0 // Main thread only.
    private val latest = AtomicReference<SoundRequest?>()
    private val mixer = SoundMixer(this)
    private var pool: CatSamplePool? = null

    // No media service calls, sample loading or thread-start waits on the UI thread.
    // A callback already in flight after shutdown is safe to discard.
    private val queue = ThreadPoolExecutor(
        0, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue(),
        ThreadFactory { Thread(it, "TouchCat sounds") }, ThreadPoolExecutor.DiscardPolicy(),
    )

    fun enqueue(event: SoundRequest) {
        if (latest.getAndSet(event) == null) {
            queue.execute { latest.getAndSet(null)?.let(mixer::request) }
        }
    }

    override fun now() = SystemClock.elapsedRealtime()

    override fun audible(): Boolean = try {
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        audio != null && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            audio.mode == AudioManager.MODE_NORMAL && !audio.isStreamMute(AudioManager.STREAM_MUSIC) &&
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 0 &&
            notifications?.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    } catch (_: RuntimeException) {
        false
    }

    override fun load(effect: Effect): Int = try {
        val sounds = pool ?: CatSamplePool { _, id, status ->
            queue.execute { mixer.loaded(id, status == 0) }
        }.also { pool = it }
        sounds.load(context, effect)
    } catch (_: RuntimeException) {
        0
    }

    override fun play(sampleId: Int, gain: Float, vocal: Boolean): Int = try {
        pool?.play(sampleId, gain, vocal) ?: 0
    } catch (_: RuntimeException) {
        0
    }

    override fun stop(streamId: Int) {
        pool?.stop(streamId)
    }

    fun close(owner: SoundOwner, last: Boolean) {
        queue.execute {
            if (last) {
                pool?.close()
                pool = null
            } else mixer.stop(owner)
        }
        if (last) queue.shutdown()
    }
}

internal class CatSamplePool(listener: SoundPool.OnLoadCompleteListener) : AutoCloseable {
    private val sounds = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
    ).build().apply { setOnLoadCompleteListener(listener) }

    fun load(context: Context, effect: Effect): Int {
        val resource = when (effect) {
            Effect.Paw -> R.raw.cat_paw
            Effect.Roll -> R.raw.cat_roll
            Effect.Yarn -> R.raw.cat_yarn
            Effect.Meow -> R.raw.cat_meow
            Effect.Purr -> R.raw.cat_purr
            Effect.Hiss -> R.raw.cat_hiss
            Effect.Chirp -> R.raw.cat_chirp
        }
        return sounds.load(context, resource, 1)
    }

    fun play(sampleId: Int, gain: Float, vocal: Boolean): Int {
        val rate = Random.nextDouble(.966, 1.034).toFloat()
        return sounds.play(sampleId, gain, gain, if (vocal) 2 else 1, 0, rate)
    }

    fun stop(streamId: Int) = sounds.stop(streamId)

    override fun close() {
        sounds.setOnLoadCompleteListener(null)
        sounds.release()
    }
}
