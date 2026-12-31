package io.github.wboat.touchcat

import io.github.wboat.touchcat.profiles.PetLibraryCodec

// Stable native IDs, ordered from head to tail. Zero means use the animal's own color or no gear.
internal val gearBySlot = listOf(
    (100..109) + (180..187), (110..116).toList(), (120..122).toList(), (130..132).toList(),
    (140..144).toList(), (150..158).toList(), (160..164).toList(), (170..172).toList(),
)

internal data class PetStyle(
    val gear: List<Int> = List(8) { 0 },
    val colors: List<Int> = List(8) { 0 },
    val hero: Int = 0,
    val strength: Int = 70,
    val cooldownMs: Int = 800,
    val reduceFlash: Boolean = false,
    val heroColor: Int = 0,
    val trail: Float = 1f,
    val eyeScale: Float = 1f,
    val earScale: Float = 1f,
    val tailScale: Float = 1f,
    val headScale: Float = 1f,
    val eyeColor: Int = 0,
    val furColor: Int = 0,
    val accentColor: Int = 0,
    val pattern: Int = 0,
    val texture: String = "",
) {
    init {
        require(texture.isEmpty() || (texture.length == 64 && texture.all { it in 'a'..'f' || it in '0'..'9' }))
        require(gear.size == gearBySlot.size && colors.size == gear.size)
        require(gear.indices.all { gear[it] == 0 || gear[it] in gearBySlot[it] })
        require(colors.all { it in 0..0xffffff } && heroColor in 0..0xffffff && eyeColor in 0..0xffffff &&
            furColor in 0..0xffffff && accentColor in 0..0xffffff)
        require(hero in 0..12 && strength in 0..100 && cooldownMs in 350..5000 && pattern in 0..3)
        require(listOf(trail, eyeScale, earScale, tailScale, headScale).all { it in .6f..1.6f })
    }

    fun wear(slot: Int, piece: Int): PetStyle = if (gear[slot] == piece) this else copy(
        gear = gear.toMutableList().also { it[slot] = piece },
        colors = colors.toMutableList().also { it[slot] = 0 },
    )

    // The atlas supplies fur and both irises. Keep the animal's proportions and outfit.
    fun withPhoto(id: String) = copy(texture = id, pattern = 0, eyeColor = 0, furColor = 0, accentColor = 0)

    fun encode(): String = PetLibraryCodec.style(this).toString()

    companion object {
        // A bad local preference must not prevent the rest of the settings from loading.
        fun decode(text: String): PetStyle = if (text.isBlank()) PetStyle() else try {
            PetLibraryCodec.decodeStyle(text)
        } catch (_: IllegalArgumentException) {
            PetStyle()
        } catch (_: java.nio.charset.CharacterCodingException) {
            PetStyle()
        }
    }
}
