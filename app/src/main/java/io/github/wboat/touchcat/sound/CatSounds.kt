package io.github.wboat.touchcat.sound

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import io.github.wboat.touchcat.R
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/** Main-thread handle. The last cat to close releases the shared SoundPool. */
internal class CatSounds(context: Context) : AutoCloseable {
    private val owner = SoundOwner()
    private val app = context.applicationContext
    private val bank = shared ?: SoundBank(app).also { shared = it }
    private var previewId = 0
    private var notice: Toast? = null

    init {
        bank.users++
    }

    fun play(cue: Int, coat: Int, volume: Int, respond: Boolean = false, voiceVolume: Int = volume) {
        if (owner.closed || cue !in 1..7) return
        bank.enqueue(SoundRequest(owner, cue, coat, volume, SystemClock.elapsedRealtime(), respond, voiceVolume))
    }

    /** A deliberate listen/replay takes priority over animation cues. Report on the main looper. */
    fun preview(coat: Int, volume: Int, report: (SoundResult) -> Unit = ::feedback) {
        if (owner.closed) return
        notice?.cancel()
        val id = ++previewId
        bank.enqueue(SoundRequest(owner, 4, coat, volume, SystemClock.elapsedRealtime()) { result ->
            main.post { if (!owner.closed && id == previewId) report(result) }
        })
    }

    private fun feedback(result: SoundResult) {
        val message = when (result) {
            SoundResult.Started -> return
            SoundResult.Silent -> R.string.audio_silent
            SoundResult.Vibrate -> R.string.audio_vibrate
            SoundResult.DoNotDisturb -> R.string.audio_dnd
            SoundResult.InCall -> R.string.audio_call
            SoundResult.MediaMuted -> R.string.audio_media_muted
            SoundResult.Unavailable -> R.string.audio_unavailable
            SoundResult.Failed -> R.string.audio_failed
        }
        notice = Toast.makeText(app, message, Toast.LENGTH_SHORT).apply { show() }
    }

    override fun close() {
        if (owner.closed) return
        owner.closed = true
        notice?.cancel()
        val last = --bank.users == 0
        if (last) shared = null
        bank.close(owner, last)
    }

    private companion object {
        val main = Handler(Looper.getMainLooper())
        var shared: SoundBank? = null
    }
}

internal fun Context.soundBlock(): SoundResult? {
    return try {
        val audio = getSystemService(AudioManager::class.java) ?: return SoundResult.Unavailable
        val notifications = getSystemService(NotificationManager::class.java)
        soundBlock(audio.ringerMode, audio.mode, notifications?.currentInterruptionFilter,
            audio.isStreamMute(AudioManager.STREAM_MUSIC), audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    } catch (_: RuntimeException) {
        SoundResult.Unavailable
    }
}

internal fun soundBlock(ringer: Int, mode: Int, filter: Int?, muted: Boolean, mediaVolume: Int): SoundResult? = when {
    mode != AudioManager.MODE_NORMAL -> SoundResult.InCall
    filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
        filter == NotificationManager.INTERRUPTION_FILTER_ALARMS ||
        filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY -> SoundResult.DoNotDisturb
    ringer == AudioManager.RINGER_MODE_SILENT -> SoundResult.Silent
    ringer == AudioManager.RINGER_MODE_VIBRATE -> SoundResult.Vibrate
    muted || mediaVolume <= 0 -> SoundResult.MediaMuted
    filter != NotificationManager.INTERRUPTION_FILTER_ALL || ringer != AudioManager.RINGER_MODE_NORMAL ->
        SoundResult.Unavailable
    else -> null
}

private class SoundBank(private val context: Context) : SoundMixer.Output {
    var users = 0 // Main thread only.
    private val latest = AtomicReference<SoundRequest?>()
    private val mixer = SoundMixer(this)
    private var pool: CatSamplePool? = null

    // Give SoundPool a real listener looper. Buffer initial work without waiting for
    // HandlerThread.getLooper() on the UI thread, including an immediate close().
    private val startup = mutableListOf<Runnable>()
    private var queue: Handler? = null
    private val worker = object : HandlerThread("TouchCat sounds") {
        override fun onLooperPrepared() {
            val target = Handler(looper)
            Handler(Looper.getMainLooper()).post {
                queue = target
                startup.forEach { target.post(it) }
                startup.clear()
            }
        }
    }.apply { start() }

    private fun dispatch(task: Runnable) {
        queue?.post(task) ?: startup.add(task)
    }

    fun enqueue(event: SoundRequest) {
        if (event.preview != null) {
            dispatch { mixer.request(event) }
        } else if (latest.getAndSet(event) == null) {
            dispatch { latest.getAndSet(null)?.let(mixer::request) }
        }
    }

    override fun now() = SystemClock.elapsedRealtime()

    override fun blockedBy() = context.soundBlock()

    override fun load(effect: Effect): Int = try {
        val sounds = pool ?: CatSamplePool { _, id, status ->
            mixer.loaded(id, status == 0)
        }.also { pool = it }
        val id = sounds.load(context, effect)
        // Some audio servers never acknowledge a failed decode. A late callback
        // cannot invalidate a ready sample or a retry with a different id.
        if (id > 0) queue?.postDelayed({ mixer.loaded(id, false) }, SoundMixer.LOAD_TIMEOUT_MS)
        id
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

    override fun unload(id: Int) {
        pool?.unload(id)
    }

    fun close(owner: SoundOwner, last: Boolean) {
        dispatch {
            if (last) {
                pool?.close()
                pool = null
                worker.quitSafely()
            } else mixer.stop(owner)
        }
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
            Effect.Puppy -> R.raw.cat_puppy
            Effect.Pug -> R.raw.cat_pug
            Effect.Dachshund -> R.raw.cat_dachshund
            Effect.Retriever -> R.raw.cat_retriever
            Effect.Rabbit -> R.raw.cat_rabbit
            Effect.Hamster -> R.raw.cat_hamster
            Effect.Fox -> R.raw.cat_fox
            Effect.Bear -> R.raw.cat_bear
            Effect.PuppyStep -> R.raw.cat_puppy_step
            Effect.PugStep -> R.raw.cat_pug_step
            Effect.DachshundStep -> R.raw.cat_dachshund_step
            Effect.RetrieverStep -> R.raw.cat_retriever_step
            Effect.RabbitStep -> R.raw.cat_rabbit_step
            Effect.HamsterStep -> R.raw.cat_hamster_step
            Effect.FoxStep -> R.raw.cat_fox_step
            Effect.BearStep -> R.raw.cat_bear_step
        }
        return sounds.load(context, resource, 1)
    }

    fun play(sampleId: Int, gain: Float, vocal: Boolean): Int {
        val rate = Random.nextDouble(.966, 1.034).toFloat()
        return sounds.play(sampleId, gain, gain, if (vocal) 2 else 1, 0, rate)
    }

    fun stop(streamId: Int) = sounds.stop(streamId)

    fun unload(id: Int) = sounds.unload(id)

    override fun close() {
        sounds.setOnLoadCompleteListener(null)
        sounds.release()
    }
}
