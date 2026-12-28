package io.github.wboat.touchcat.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SoundMixerTest : SoundMixer.Output {
    private val mixer = SoundMixer(this)
    private val pet = SoundOwner()
    private val loaded = mutableListOf<Effect>()
    private val played = mutableListOf<Pair<Effect, Float>>()
    private val stopped = mutableListOf<Int>()
    private var time = 1000L
    private var muted = false

    override fun now() = time
    private val unloaded = mutableListOf<Int>()
    override fun blockedBy() = if (muted) SoundResult.MediaMuted else null
    override fun unload(id: Int) { unloaded.add(id) }
    override fun load(effect: Effect): Int {
        loaded.add(effect)
        return loaded.size
    }

    override fun play(sampleId: Int, gain: Float, vocal: Boolean): Int {
        val effect = loaded[sampleId - 1]
        assertEquals(effect.vocal, vocal)
        played.add(effect to gain)
        return played.size
    }

    override fun stop(streamId: Int) {
        stopped.add(streamId)
    }

    private fun request(cue: Int, coat: Int = 0, volume: Int = 50, owner: SoundOwner = pet) {
        mixer.request(SoundRequest(owner, cue, coat, volume, time))
    }

    @Test fun firstTapWaitsForDecodeAndRepeatedTapsReuseTheSample() {
        request(1, volume = 35)
        assertTrue(played.isEmpty())
        time += 65
        mixer.loaded(1, true)
        mixer.loaded(1, true)
        assertEquals(listOf(Effect.Paw to .35f), played)
        time += 225
        request(1, volume = 100)
        assertEquals(listOf(Effect.Paw), loaded)
        assertEquals(Effect.Paw to 1f, played.last())
    }

    @Test fun manualListenTakesPriorityAndCanBeReplayedDuringCooldown() {
        val replies = mutableListOf<SoundResult>()
        fun preview() = mixer.request(SoundRequest(pet, 4, 4, 73, time) { replies.add(it) })
        preview()
        time += 860
        request(1)
        mixer.loaded(1, true)
        preview()
        assertEquals(listOf(Effect.Hiss), loaded)
        assertEquals(listOf(Effect.Hiss to .73f, Effect.Hiss to .73f), played)
        assertEquals(listOf(1), stopped)
        assertEquals(listOf(SoundResult.Started, SoundResult.Started), replies)
    }

    @Test fun manualListenReportsBlockAndDecodeFailuresAndRecovers() {
        val replies = mutableListOf<SoundResult>()
        fun preview() = mixer.request(SoundRequest(pet, 4, 0, 80, time) { replies.add(it) })
        preview()
        muted = true
        mixer.loaded(1, true)
        preview()
        muted = false
        mixer.request(SoundRequest(pet, 4, 5, 80, time) { replies.add(it) })
        mixer.loaded(2, false)
        mixer.loaded(2, true)
        preview()
        assertEquals(listOf(2), unloaded)
        assertEquals(listOf(SoundResult.MediaMuted, SoundResult.MediaMuted, SoundResult.Failed, SoundResult.Started), replies)
        assertEquals(listOf(Effect.Meow to .8f), played)
    }

    @Test fun previewExpiresAndClosedClientsCannotLeakAudio() {
        val replies = mutableListOf<SoundResult>()
        mixer.request(SoundRequest(pet, 4, 0, 80, time) { replies.add(it) })
        time += SoundMixer.LOAD_TIMEOUT_MS + 1
        mixer.loaded(1, true)
        mixer.request(SoundRequest(pet, 4, 5, 80, time) { replies.add(it) })
        pet.closed = true
        mixer.stop(pet)
        mixer.loaded(2, true)
        assertEquals(listOf(SoundResult.Failed), replies)
        assertTrue(played.isEmpty())
    }

    @Test fun onlyTheNewestRequestSurvivesOutOfOrderLoading() {
        request(2)
        request(3)
        request(3, volume = 1)
        mixer.loaded(2, true)
        mixer.loaded(1, true)
        assertEquals(listOf(Effect.Roll, Effect.Yarn), loaded)
        assertEquals(listOf(Effect.Yarn to .01f), played)
    }

    @Test fun staleLoadsNeverReplayAndFailuresCanRetry() {
        request(5)
        time += 800
        mixer.loaded(1, true)
        request(4)
        mixer.loaded(2, false)
        assertTrue(played.isEmpty())
        request(4)
        mixer.loaded(3, true)
        assertEquals(listOf(Effect.Meow to .5f), played)
    }

    @Test fun mutedRequestsNeitherLoadNorEscapeThroughAnAsyncCallback() {
        request(1, volume = 0)
        muted = true
        request(6)
        assertTrue(loaded.isEmpty())
        muted = false
        time += 200
        request(6)
        muted = true
        mixer.loaded(1, true)
        assertEquals(listOf(Effect.Hiss), loaded)
        assertTrue(played.isEmpty())
    }

    @Test fun throttledTapsDoNotCancelAnAcceptedCallWaitingForDecode() {
        request(2)
        mixer.loaded(1, true)
        time += 180
        request(4)
        request(1)
        mixer.loaded(2, true)
        assertEquals(listOf(Effect.Roll, Effect.Meow), played.map { it.first })
    }

    @Test fun tapAndMeowUseTheCoatsOwnCallWithAQuieterFallbackDuringCooldown() {
        for (cue in listOf(1, 4)) {
            request(cue, coat = 4)
            if (cue == 1) mixer.loaded(1, true)
            time += 240
            request(1, coat = 4)
            if (cue == 1) mixer.loaded(2, true)
            time += 2500
            request(cue, coat = 5)
            if (cue == 1) mixer.loaded(3, true)
            time += 2500
        }
        val group = listOf(Effect.Hiss to .5f, Effect.Paw to .225f, Effect.Chirp to .5f)
        assertEquals(group + group, played)
    }

    @Test fun eachAnimalUsesItsOwnVoiceAndContactWithoutACatPurr() {
        for (coat in 10..17) {
            request(4, coat)
            mixer.loaded(loaded.size, true)
            time += 2500
            request(1, coat)
            mixer.loaded(loaded.size, true)
            time += 2500
            request(5, coat)
        }
        assertEquals(16, played.size)
        assertEquals(16, played.map { it.first }.distinct().size)
        assertTrue(played.none { it.first in Effect.entries.take(7) })
    }

    @Test fun guestRepliesDuringHostCooldownButCannotFloodTheMixer() {
        request(4, 16)
        mixer.loaded(1, true)
        time += 1200
        mixer.request(SoundRequest(pet, 4, 14, 50, time, respond = true))
        mixer.loaded(2, true)
        time += 170
        mixer.request(SoundRequest(pet, 4, 15, 50, time, respond = true))
        assertEquals(listOf(Effect.Fox, Effect.Rabbit), loaded)
        assertEquals(.385f, played.last().second, .001f)
    }

    @Test fun voiceMutedLeavesOnlyTheQuietPawOnSpecialCoats() {
        mixer.request(SoundRequest(pet, 1, 4, 37, time, voiceVolume = 0))
        mixer.loaded(1, true)
        assertEquals(listOf(Effect.Paw to .37f), played)
    }

    @Test fun surfacesShareRateLimitsAndClosingOneOnlyStopsItsStreams() {
        val other = SoundOwner()
        request(7)
        mixer.loaded(1, true)
        for (i in 1..100) {
            time += 10
            request(7, owner = other)
        }
        request(2, owner = other)
        mixer.loaded(2, true)
        pet.closed = true
        mixer.stop(pet)
        assertEquals(listOf(1), stopped)
        assertEquals(listOf(Effect.Chirp, Effect.Roll), played.map { it.first })
        time += 1000
        request(5, owner = other)
        other.closed = true
        mixer.loaded(3, true)
        mixer.stop(other)
        assertEquals(2, played.size)
        assertEquals(listOf(1, 2), stopped)
    }
}
