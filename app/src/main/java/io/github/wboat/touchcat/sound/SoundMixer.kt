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

internal class SoundRequest(val owner: SoundOwner, val cue: Int, val coat: Int, val volume: Int, val at: Long)

/** Serial, process-wide scheduling for the overlay, wallpaper and in-app cat. */
internal class SoundMixer(private val output: Output) {
    interface Output {
        fun now(): Long
        fun audible(): Boolean
        fun load(effect: Effect): Int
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
        if (event.owner.closed || now - event.at !in 0..MAX_AGE || now < nextAny) return
        if (event.volume <= 0) {
            pending = null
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
        if (now < (if (effect.vocal) nextVoice else nextContact)) return
        pending = null
        if (!output.audible()) {
            nextAny = now + 120
            return
        }
        val sample = samples[effect.ordinal]
        if (sample.id == 0) sample.id = output.load(effect)
        if (sample.id == 0) return
        if (sample.ready) start(sample, event) else pending = sample to event
    }

    fun loaded(id: Int, success: Boolean) {
        if (id == 0) return
        val sample = samples.firstOrNull { it.id == id } ?: return
        sample.ready = success
        if (!success) sample.id = 0 // A later gesture can retry the load.
        val event = pending?.takeIf { it.first === sample }?.second ?: return
        pending = null
        if (success && !event.owner.closed && output.now() - event.at <= MAX_AGE && output.audible()) {
            start(sample, event)
        }
    }

    private fun start(sample: Sample, event: SoundRequest) {
        // A decode or an audio-service call may have outlived the interaction.
        val now = output.now()
        if (event.owner.closed || now - event.at !in 0..MAX_AGE) return
        val effect = sample.effect
        val gain = event.volume.coerceAtMost(100) / 100f
        val underVoice = !effect.vocal && now < nextVoice
        val stream = output.play(sample.id, if (underVoice) .45f * gain else gain, effect.vocal)
        if (stream == 0) return
        nextAny = now + 130
        if (effect.vocal) {
            event.owner.voice = stream
            nextVoice = now + effect.spacingMs
        } else {
            event.owner.contact = stream
            nextContact = now + effect.spacingMs
        }
    }

    fun stop(owner: SoundOwner) {
        if (pending?.second?.owner === owner) pending = null
        if (owner.contact != 0) output.stop(owner.contact)
        if (owner.voice != 0) output.stop(owner.voice)
    }

    private companion object {
        const val MAX_AGE = 320L
    }
}
