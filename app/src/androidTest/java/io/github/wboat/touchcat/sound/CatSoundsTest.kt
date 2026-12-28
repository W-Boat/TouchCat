package io.github.wboat.touchcat.sound

import android.app.NotificationManager
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatSoundsTest {
    @Test fun previewActuallyStartsThroughTheAppMixer() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        assertEquals("Preview blocked by the device audio policy", null, context.soundBlock())
        val completed = LinkedBlockingQueue<SoundResult>()
        lateinit var sounds: CatSounds
        inst.runOnMainSync { sounds = CatSounds(context) }
        try {
            for (coat in listOf(0, 4, 5, 5)) {
                inst.runOnMainSync { sounds.preview(coat, 62) { completed.offer(it) } }
                assertEquals("Preview for coat $coat", SoundResult.Started, completed.poll(7, TimeUnit.SECONDS))
                SystemClock.sleep(220)
            }
        } finally { inst.runOnMainSync { sounds.close() } }
    }

    @Test fun mutedAndBusyDevicesGetAnExplanation() {
        fun policy(ringer: Int = AudioManager.RINGER_MODE_NORMAL, mode: Int = AudioManager.MODE_NORMAL,
                   filter: Int = NotificationManager.INTERRUPTION_FILTER_ALL, volume: Int = 8) =
            soundBlock(ringer, mode, filter, false, volume)
        assertEquals(SoundResult.Vibrate, policy(ringer = AudioManager.RINGER_MODE_VIBRATE))
        assertEquals(SoundResult.Silent, policy(ringer = AudioManager.RINGER_MODE_SILENT))
        assertEquals(SoundResult.DoNotDisturb, policy(filter = NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertEquals(SoundResult.MediaMuted, policy(volume = 0))
        assertEquals(SoundResult.InCall, policy(mode = AudioManager.MODE_IN_CALL))
    }

    @Test fun packagedEffectsDecodeAndStartOnSoundPool() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val completed = LinkedBlockingQueue<Pair<Int, Int>>()
        // Bind the listener to the main looper while the test thread waits for each decode.
        lateinit var pool: CatSamplePool
        instrumentation.runOnMainSync {
            pool = CatSamplePool { _, id, status -> completed.offer(id to status) }
        }
        try {
            assertEquals(23, Effect.entries.size)
            for (effect in Effect.entries) {
                val sample = pool.load(context, effect)
                assertTrue("Failed to load $effect", sample > 0)
                assertEquals("Decode $effect", sample to 0, completed.poll(5, TimeUnit.SECONDS))
                val stream = pool.play(sample, .45f, effect.vocal)
                assertTrue("Failed to start $effect", stream > 0)
                SystemClock.sleep(110)
                pool.stop(stream)
            }
        } finally {
            pool.close()
        }
    }
}
