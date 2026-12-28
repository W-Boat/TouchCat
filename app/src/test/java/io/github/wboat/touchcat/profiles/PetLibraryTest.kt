package io.github.wboat.touchcat.profiles

import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.gearBySlot
import io.github.wboat.touchcat.petPresets
import org.junit.Assert.*
import org.junit.Test

class PetLibraryTest {
    private val style = PetStyle(gear = listOf(100,111,122,132,143,150,160,172), colors = List(8) { it*0x30301 },
        hero = 6, strength = 62, cooldownMs = 910, reduceFlash = true, heroColor = 0xffd384, trail = 1.24f,
        eyeScale = .74f, earScale = 1.23f, tailScale = .8f, headScale = 1.2f,
        eyeColor = 0x123456, furColor = 0x022060, accentColor = 0xffffff, pattern = 2)
    private val saved = PetLibraryData().save("  玄月 \" [🐱]  ", 16, style)
    private val id = saved.characters.single().id

    @Test fun validGearAndStyleUseTheSameWireFormatOnDiskAndInAPack() {
        assertEquals(53, gearBySlot.flatten().toSet().size)
        for ((slot, choices) in gearBySlot.withIndex()) for (piece in choices) {
            val worn = style.wear(slot, piece)
            assertEquals(worn, PetStyle.decode(worn.encode()))
            assertEquals(0, worn.wear(slot, 0).colors[slot])
        }
        assertEquals(style, PetStyle.decode(style.encode()))
        val text = PetLibraryCodec.encode(saved)
        assertTrue(text.contains("\"style\":" + style.encode()))
        assertEquals(saved, PetLibraryCodec.read(text.byteInputStream()))
        assertEquals("玄月 \" [🐱]", saved.characters.single().name)
    }

    @Test fun damagedLocalAppearanceUsesKnownDefaults() {
        val good = style.encode()
        for (bad in listOf("", "{}", "[]", good + "[]", good.replace("[100,", "[111,"),
            good.replace("0.74", "1e999"), good.replace("\"hero\":6", "\"hero\":\"6\""))) {
            assertEquals(PetStyle(), PetStyle.decode(bad))
        }
    }

    @Test fun invalidPacksAreRejectedBeforeAnyLocalChange() {
        val good = PetLibraryCodec.encode(saved)
        for (bad in listOf("[".repeat(10000), "x".repeat(PetLibraryCodec.MAX_BYTES+1),
            good.replace("\"coat\":16", "\"coat\":18"), good.replace("\"hero\":6", "\"hero\":13"),
            good.replace("[100,", "[110,"),
            good.replace("\"gear\":", "\"extra\":true,\"gear\":"), good.replace("touchcat.characters/1", "other"),
            good.replace("0.74", "false"), good.replace(id, "invalid"))) {
            assertTrue(runCatching { PetLibraryCodec.read(bad.byteInputStream()) }.isFailure)
        }
        assertEquals(good, PetLibraryCodec.encode(saved))
    }

    @Test fun renameFavoriteDuplicateImportAndRemovalPreserveTheOriginal() {
        val next = saved.toggle(id).save("小雪", 14, style, id)
        val merged = next.append(PetLibraryCodec.decode(PetLibraryCodec.encode(next)))
        assertEquals(2, merged.characters.size)
        assertNotEquals(id, merged.characters.last().id)
        assertEquals(2, merged.favorites.size)
        assertEquals(next, merged.remove(merged.characters.last().id))
        assertEquals(PetLibraryData(), next.remove(id))
    }

    @Test fun capacityAndUnknownIdsAreAtomic() {
        val pack = PetLibraryData(petPresets)
        assertTrue(runCatching { pack.append(pack) }.isFailure)
        var lib = pack
        repeat(PetLibraryCodec.MAX_CHARACTERS - lib.characters.size) {
            lib = lib.save("Pet $it", 0, style)
        }
        assertTrue(runCatching { lib.append(saved) }.isFailure)
        assertTrue(runCatching { lib.save("X", 0, style, id) }.isFailure)
        assertTrue(runCatching { lib.save("X", 0, style) }.isFailure)
        assertEquals(32, lib.characters.size)
    }
}
