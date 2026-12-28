package io.github.wboat.touchcat

import io.github.wboat.touchcat.profiles.PetLibraryCodec
import io.github.wboat.touchcat.profiles.PetLibraryData
import org.junit.Assert.assertEquals
import org.junit.Test

class PetPresetsTest {
    @Test fun presetLibraryRoundTripsWithoutDroppingStyleOrGear() {
        assertEquals(18, petPresets.size)
        assertEquals((0..6).toSet(), petPresets.map { it.style.hero }.toSet())
        val data = PetLibraryData(characters = petPresets)
        assertEquals(data, PetLibraryCodec.decode(PetLibraryCodec.encode(data)))
    }

    @Test fun additionsPreserveOriginalIdsAndUseDistinctWardrobePieces() {
        assertEquals(listOf(0, 1, 2, 7, 10, 11, 12, 13, 14, 15, 16, 17), petPresets.take(12).map { it.coat })
        for ((i, look) in petPresets.withIndex()) {
            assertEquals("5ee40210-1a90-42e1-8cda-" + (i + 1).toString().padStart(12, '0'), look.id)
        }
        val added = petPresets.drop(12)
        assertEquals(listOf(0, 4, 6, 8, 0, 1), added.map { it.coat })
        assertEquals(listOf(listOf(106, 140), listOf(107, 110), listOf(108, 151), listOf(109, 160),
            listOf(163), listOf(164)), added.map { look -> look.style.gear.filter { it != 0 } })
        assertEquals(6, added.map { it.style }.distinct().size)
    }
}
