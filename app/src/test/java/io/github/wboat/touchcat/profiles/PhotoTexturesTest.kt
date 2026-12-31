package io.github.wboat.touchcat.profiles

import io.github.wboat.touchcat.PetStyle
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PhotoTexturesTest {
    @get:Rule val directory = TemporaryFolder()
    private fun atlas() = ByteArray(294944).apply {
        "CATUV101".toByteArray().copyInto(this)
        this[8] = -128; this[9] = 1; this[11] = 1; this[12] = 41; this[17] = 127
        for (i in 32 until size) this[i] = i.toByte()
    }

    @Test fun badFilesNeverOverwriteOrReplaceTheLastSkin() {
        val store = PhotoTextures(directory.newFolder())
        val good = atlas()
        val id = store.importAtlas(good.inputStream())
        for (bad in listOf(good.copyOf(20), good + 0.toByte(), atlas().apply { this[7] = 0 },
            atlas().apply { this[9] = 2 }, atlas().apply { this[26] = 1 })) {
            assertTrue(runCatching { store.importAtlas(bad.inputStream()) }.isFailure)
        }
        assertArrayEquals(good, store.load(id))
        assertEquals(id, store.importAtlas(good.inputStream()))
        assertNull(store.load("../file"))
        assertTrue(runCatching { PetStyle(texture = "../file") }.isFailure)
        assertTrue(runCatching { PetLibraryData().save("Unknown", 18, PetStyle(texture = id)) }.isFailure)
    }

    @Test fun photoOnlyReplacesTheFurPatternAndEyeColors() {
        val dressed = PetStyle(earScale = 1.2f, headScale = .8f, hero = 6).wear(3, 131)
        val tinted = dressed.copy(eyeColor = 123, furColor = 456, accentColor = 789, pattern = 2)
        val id = PhotoTextures(directory.newFolder()).importAtlas(atlas().inputStream())
        assertEquals(dressed.copy(texture = id), tinted.withPhoto(id))
        assertEquals(dressed, tinted.withPhoto(id).withPhoto(""))
    }

    @Test fun photoPackTransfersExactlyBetweenDevicesWithoutRequiringOriginalDocuments() {
        val source = PhotoTextures(directory.newFolder())
        val destination = PhotoTextures(directory.newFolder())
        val bytes = atlas()
        val id = source.importAtlas(bytes.inputStream())
        val style = PetStyle(texture = id, hero = 6)
        val pack = PetLibraryData().save("Sky", 2, style).save("Dusk", 12, style.copy(eyeColor = 0x8652bd))
        assertEquals(style, PetStyle.decode(style.encode()))
        val out = ByteArrayOutputStream()
        source.writePack(pack, out)
        assertTrue(runCatching { destination.readPack(out.toByteArray().inputStream(), 1) }.isFailure)
        assertNull(destination.load(id))
        assertEquals(pack, destination.readPack(out.toByteArray().inputStream(), 2))
        assertArrayEquals(bytes, destination.load(id))
        destination.prune(pack.textures)
        assertArrayEquals(bytes, destination.load(id))
        destination.prune(emptySet())
        assertNull(destination.load(id))
    }

    @Test fun requireCompleteOriginalAtlasAndRejectUnrelatedEntries() {
        val store = PhotoTextures(directory.newFolder())
        val id = store.importAtlas(atlas().inputStream())
        val manifest = PetLibraryCodec.encode(PetLibraryData().save("Sky", 2, PetStyle(texture = id)))
        val dest = PhotoTextures(directory.newFolder())
        assertTrue(runCatching { dest.readPack(manifest.byteInputStream(), 32) }.isFailure)
        for (bad in listOf("", "../$id.cattex", "$id.cattex", "other.cattex")) {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("TouchCat.json")); zip.write(manifest.toByteArray())
                if (bad.isNotEmpty()) {
                    zip.putNextEntry(ZipEntry(bad)); zip.write(atlas().apply { this[90] = 21 })
                }
            }
            assertTrue(runCatching { dest.readPack(out.toByteArray().inputStream(), 32) }.isFailure)
            assertNull(dest.load(id))
        }
    }
}
