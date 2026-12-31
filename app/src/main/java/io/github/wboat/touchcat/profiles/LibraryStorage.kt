package io.github.wboat.touchcat.profiles

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.wboat.touchcat.CatSettings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// Keep the library independent of the high frequency settings updates during a slider drag.
private val Context.libraryStore by preferencesDataStore("characters",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })
private val libraryKey = stringPreferencesKey("looks")
private val previousKey = stringPreferencesKey("previous_looks")

internal suspend fun Context.restoreTexture(value: CatSettings): CatSettings {
    val storage = PhotoTextures(filesDir)
    val active = value.visits.friends.mapNotNullTo(mutableSetOf()) { it?.style?.texture }
    active += value.style.texture
    active.remove("")
    // Do not prune on a failed read. A backup library may still need its original coats.
    if (java.io.File(filesDir, "cattex").exists()) {
        val prefs = libraryStore.data.first()
        val keep = active.toMutableSet()
        for (key in listOf(libraryKey, previousKey)) {
            val text = prefs.asMap()[key] as? String ?: continue
            keep += PetLibraryCodec.decode(text).textures
        }
        storage.prune(keep)
    }
    val missing = active.filter { storage.load(it) == null }
    if (missing.isEmpty()) return value
    val friends = value.visits.friends.map { look ->
        if (look != null && look.style.texture in missing) look.copy(style = look.style.copy(texture = "")) else look
    }
    return value.copy(visits = value.visits.copy(friends = friends),
        style = if (value.style.texture in missing) value.style.copy(texture = "") else value.style)
}

private fun Preferences.savedLooks(): PetLibraryData {
    val values = asMap()
    for (key in listOf(libraryKey, previousKey)) {
        val json = values[key] as? String ?: continue
        try {
            return PetLibraryCodec.decode(json)
        } catch (_: IllegalArgumentException) {
            // One malformed snapshot does not make the library permanently read-only.
        } catch (_: java.nio.charset.CharacterCodingException) {
            // Invalid text may still have a valid previous snapshot.
        }
    }
    return PetLibraryData()
}

internal fun Context.characters() = libraryStore.data.map { prefs ->
    prefs.savedLooks()
}.distinctUntilChanged()

internal suspend fun Context.editCharacters(change: (PetLibraryData) -> PetLibraryData) {
    libraryStore.edit { prefs ->
        val current = prefs.savedLooks()
        val updated = change(current)
        if (updated == current) return@edit
        prefs[previousKey] = PetLibraryCodec.encode(current)
        prefs[libraryKey] = PetLibraryCodec.encode(updated)
    }
}
