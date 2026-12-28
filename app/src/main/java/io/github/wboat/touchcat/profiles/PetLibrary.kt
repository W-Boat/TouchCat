package io.github.wboat.touchcat.profiles

import io.github.wboat.touchcat.COAT_COUNT
import io.github.wboat.touchcat.PetStyle
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.serialization.json.*

internal data class PetLook(val id: String, val name: String, val coat: Int, val style: PetStyle) {
    init {
        require(id.length == 36 && UUID.fromString(id).toString() == id)
        require(name.isNotBlank() && name.length <= 48 && name.none { it.isISOControl() })
        name.encodeToByteArray(throwOnInvalidSequence = true)
        require(coat in 0 until COAT_COUNT)
        require(style.texture.isEmpty() || coat == 2)
    }
}

internal data class PetLibraryData(
    val characters: List<PetLook> = emptyList(),
    val favorites: Set<String> = emptySet(),
) {
    init {
        require(characters.size <= PetLibraryCodec.MAX_CHARACTERS)
        val ids = characters.mapTo(mutableSetOf()) { it.id }
        require(ids.size == characters.size && ids.containsAll(favorites))
    }

    fun save(name: String, coat: Int, style: PetStyle, id: String? = null): PetLibraryData {
        val next = PetLook(id ?: UUID.randomUUID().toString(), name.trim(), coat, style)
        if (id == null) return copy(characters = characters + next)
        require(characters.any { it.id == id })
        return copy(characters = characters.map { if (it.id == id) next else it })
    }

    fun remove(id: String) = copy(characters = characters.filterNot { it.id == id }, favorites = favorites - id)
    fun toggle(id: String) = copy(favorites = if (id in favorites) favorites - id else favorites + id)

    /** Append without overwriting any local character, even when reimporting a previous export. */
    fun append(pack: PetLibraryData): PetLibraryData {
        require(pack.characters.isNotEmpty() && characters.size + pack.characters.size <= PetLibraryCodec.MAX_CHARACTERS)
        val existing = characters.mapTo(mutableSetOf()) { it.id }
        val stars = favorites.toMutableSet()
        val additions = pack.characters.map { look ->
            var id = look.id
            while (!existing.add(id)) id = UUID.randomUUID().toString()
            if (look.id in pack.favorites) stars += id
            look.copy(id = id)
        }
        return PetLibraryData(characters + additions, stars)
    }
}

internal object PetLibraryCodec {
    const val MAX_BYTES = 256 * 1024
    const val MAX_CHARACTERS = 32
    private const val FORMAT = "touchcat.characters/1"
    private const val STYLE = "touchcat.style/1"

    fun read(stream: InputStream): PetLibraryData {
        val bytes = ByteArrayOutputStream()
        val block = ByteArray(4096)
        while (true) {
            val n = stream.read(block)
            if (n < 0) break
            require(n > 0 && bytes.size() + n <= MAX_BYTES)
            bytes.write(block, 0, n)
        }
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        return decode(text)
    }

    private fun parse(text: String, limit: Int): JsonObject {
        require(text.length <= limit && text.encodeToByteArray(throwOnInvalidSequence = true).size <= limit)
        // The deepest valid path is characters / entry / style / gear. Bound the parser stack first.
        var depth = 0
        var quoted = false
        var escaped = false
        for (c in text) when {
            escaped -> escaped = false
            quoted && c == '\\' -> escaped = true
            c == '"' -> quoted = !quoted
            !quoted && (c == '{' || c == '[') -> require(++depth <= 5)
            !quoted && (c == '}' || c == ']') -> require(--depth >= 0)
        }
        require(!quoted && depth == 0)
        return Json.parseToJsonElement(text).jsonObject
    }

    fun style(s: PetStyle) = buildJsonObject {
        put("format", STYLE)
        putJsonArray("gear") { s.gear.forEach { add(it) } }
        putJsonArray("colors") { s.colors.forEach { add(it) } }
        put("hero", s.hero); put("strength", s.strength); put("cooldownMs", s.cooldownMs)
        put("reduceFlash", s.reduceFlash); put("heroColor", s.heroColor); put("trail", s.trail)
        put("eyeScale", s.eyeScale); put("earScale", s.earScale); put("tailScale", s.tailScale)
        put("headScale", s.headScale); put("eyeColor", s.eyeColor); put("furColor", s.furColor)
        put("accentColor", s.accentColor); put("pattern", s.pattern)
        if (s.texture.isNotEmpty()) put("texture", s.texture)
    }

    private val styleKeys by lazy { style(PetStyle()).keys }
    private fun JsonElement.value(string: Boolean = false) = jsonPrimitive.also { require(it.isString == string) }
    private fun JsonObject.text(key: String) = getValue(key).value(true).content
    private fun JsonObject.number(key: String) = getValue(key).value().int
    private fun JsonObject.real(key: String) = getValue(key).value().float
    private fun JsonObject.slots(key: String) = getValue(key).jsonArray.also { require(it.size == 8) }.map { it.value().int }
    private fun unpack(o: JsonObject): PetStyle {
        require(o.keys - "texture" == styleKeys && o.text("format") == STYLE)
        return PetStyle(o.slots("gear"), o.slots("colors"), o.number("hero"), o.number("strength"),
            o.number("cooldownMs"), o.getValue("reduceFlash").value().boolean, o.number("heroColor"),
            o.real("trail"), o.real("eyeScale"), o.real("earScale"), o.real("tailScale"), o.real("headScale"),
            o.number("eyeColor"), o.number("furColor"), o.number("accentColor"), o.number("pattern"),
            if ("texture" in o) o.text("texture").also { require(it.isNotEmpty()) } else "")
    }
    fun decodeStyle(text: String) = unpack(parse(text, 4096))

    fun encode(data: PetLibraryData): String = buildJsonObject {
        put("format", FORMAT)
        putJsonArray("favorites") { data.favorites.forEach { add(it) } }
        putJsonArray("characters") {
            for (look in data.characters) addJsonObject {
                put("id", look.id); put("name", look.name); put("coat", look.coat); put("style", style(look.style))
            }
        }
    }.toString()

    fun decode(text: String): PetLibraryData {
        val root = parse(text, MAX_BYTES)
        require(root.keys == setOf("format", "favorites", "characters") && root.text("format") == FORMAT)
        val items = root.getValue("characters").jsonArray
        val stars = root.getValue("favorites").jsonArray
        require(items.size <= MAX_CHARACTERS && stars.size <= items.size)
        val entries = items.map {
            val obj = it.jsonObject
            require(obj.keys == setOf("id", "name", "coat", "style"))
            PetLook(obj.text("id"), obj.text("name").trim(), obj.number("coat"), unpack(obj.getValue("style").jsonObject))
        }
        return PetLibraryData(entries, stars.map { it.value(true).content }.toSet())
    }
}
