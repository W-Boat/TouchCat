package io.github.wboat.touchcat.sound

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
            assertEquals(7, Effect.entries.size)
            for (effect in Effect.entries) {
                val sample = pool.load(context, effect)
                assertTrue("Failed to load $effect", sample > 0)
                assertEquals("Decode $effect", sample to 0, completed.poll(5, TimeUnit.SECONDS))
                // Exercise the real playback path silently, without changing device settings.
                val stream = pool.play(sample, 0f, effect.vocal)
                assertTrue("Failed to start $effect", stream > 0)
                pool.stop(stream)
            }
        } finally {
            pool.close()
        }
    }
}
