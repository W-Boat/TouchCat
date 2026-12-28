package io.github.wboat.touchcat

import io.github.wboat.touchcat.profiles.PetLibraryCodec
import io.github.wboat.touchcat.profiles.PetLibraryData
import org.junit.Assert.assertEquals
import org.junit.Test

class PetPresetsTest {
    @Test fun presetLibraryRoundTripsWithoutDroppingStyleOrGear() {
        assertEquals(12, petPresets.size)
        assertEquals((0..6).toSet(), petPresets.map { it.style.hero }.toSet())
        val data = PetLibraryData(characters = petPresets)
        assertEquals(data, PetLibraryCodec.decode(PetLibraryCodec.encode(data)))
    }
}
