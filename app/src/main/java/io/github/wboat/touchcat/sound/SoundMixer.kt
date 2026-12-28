package io.github.wboat.touchcat.sound

// The order matches the one-based cue numbers in the native frame.
internal enum class Effect(val spacingMs: Long, val vocal: Boolean = false) {
    Paw(190), Roll(470), Yarn(370), Meow(1450, true), Purr(1950, true),
    Hiss(2300, true), Chirp(1150, true),
}

internal class SoundOwner {
    @Volatile var closed = false
    var contact = 0
    var voice = 0
}

internal enum class SoundResult {
    Started, Silent, Vibrate, DoNotDisturb, InCall, MediaMuted, Unavailable, Failed,
}

internal class SoundRequest(
    val owner: SoundOwner, val cue: Int, val coat: Int, val volume: Int, val at: Long,
    val preview: ((SoundResult) -> Unit)? = null,
)

/** Serial, process-wide scheduling for the overlay, wallpaper and in-app cat. */
internal class SoundMixer(private val output: Output) {
    interface Output {
        fun now(): Long
        fun blockedBy(): SoundResult?
        fun load(effect: Effect): Int
        fun unload(id: Int)
        fun play(sampleId: Int, gain: Float, vocal: Boolean): Int
        fun stop(streamId: Int)
    }

    private class Sample(val effect: Effect) {
        var id = 0
        var ready = false
    }

    private val samples = Effect.entries.map(::Sample)
    private var pending: Pair<Sample, SoundRequest>? = null
    private var nextAny = 0L
    private var nextContact = 0L
    private var nextVoice = 0L

    fun request(event: SoundRequest) {
        val now = output.now()
        if (event.owner.closed) return
        val manual = event.preview != null
        if (!manual && (now < nextAny || pending?.second?.preview != null)) return
        if (expired(event)) return
        if (event.volume <= 0) {
            pending = null
            event.preview?.invoke(SoundResult.Failed)
            return
        }
        var effect = Effect.entries.getOrNull(event.cue - 1) ?: return
        // Between characteristic calls, repeated taps still get a quiet paw sound.
        if (effect == Effect.Meow || (effect == Effect.Paw && now >= nextVoice)) {
            effect = when (event.coat) {
                4 -> Effect.Hiss
                5 -> Effect.Chirp
                else -> effect
            }
        }
        if (!manual && now < (if (effect.vocal) nextVoice else nextContact)) return
        pending = null
        if (manual && event.owner.voice != 0) {
            output.stop(event.owner.voice)
            event.owner.voice = 0
        }
        if (blocked(event)) {
            nextAny = now + 120
            return
        }
        val sample = samples[effect.ordinal]
        if (sample.id == 0) sample.id = output.load(effect)
        when {
            sample.id == 0 -> event.preview?.invoke(SoundResult.Failed)
            sample.ready -> start(sample, event)
            else -> pending = sample to event
        }
    }

    fun loaded(id: Int, success: Boolean) {
        if (id == 0) return
        val sample = samples.firstOrNull { it.id == id && !it.ready } ?: return
        sample.ready = success
        if (!success) {
            output.unload(id)
            sample.id = 0 // A later gesture can retry the load.
        }
        val event = pending?.takeIf { it.first === sample }?.second ?: return
        pending = null
        if (event.owner.closed) return
        if (!success) event.preview?.invoke(SoundResult.Failed)
        else if (!blocked(event)) start(sample, event)
    }

    private fun blocked(event: SoundRequest): Boolean {
        val reason = output.blockedBy() ?: return false
        event.preview?.invoke(reason)
        return true
    }

    private fun expired(event: SoundRequest): Boolean {
        val limit = if (event.preview == null) 650L else LOAD_TIMEOUT_MS
        if (output.now() - event.at in 0..limit) return false
        event.preview?.invoke(SoundResult.Failed)
        return true
    }

    private fun start(sample: Sample, event: SoundRequest) {
        // A decode or an audio-service call may have outlived the interaction.
        if (event.owner.closed || expired(event)) return
        val now = output.now()
        val effect = sample.effect
        val gain = event.volume.coerceAtMost(100) / 100f
        val underVoice = !effect.vocal && now < nextVoice
        val stream = output.play(sample.id, if (underVoice) .45f * gain else gain, effect.vocal)
        if (stream == 0) {
            event.preview?.invoke(SoundResult.Failed)
            return
        }
        nextAny = now + 130
        if (effect.vocal) {
            event.owner.voice = stream
            nextVoice = now + effect.spacingMs
        } else {
            event.owner.contact = stream
            nextContact = now + effect.spacingMs
        }
        event.preview?.invoke(SoundResult.Started)
    }

    fun stop(owner: SoundOwner) {
        if (pending?.second?.owner === owner) pending = null
        if (owner.contact != 0) output.stop(owner.contact)
        if (owner.voice != 0) output.stop(owner.voice)
    }

    companion object {
        const val LOAD_TIMEOUT_MS = 5_000L
    }
}
