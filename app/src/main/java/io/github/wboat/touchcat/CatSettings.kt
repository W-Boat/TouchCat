package io.github.wboat.touchcat

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.core.net.toUri
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import io.github.wboat.touchcat.overlay.CatSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal enum class FollowMode { WINDOW, SCROLL, WALLPAPER, FULLSCREEN }

internal const val COAT_COUNT = 10
internal const val MIN_CAT_SIZE = 50f
internal const val MAX_CAT_SIZE = 180f

// Old presets were scales 0.55, 0.78 and 1.16. Preserve the physical size on upgrade.
internal fun savedCatSize(percent: Float?, preset: Int?): Float =
    percent?.takeIf { it.isFinite() }?.coerceIn(MIN_CAT_SIZE, MAX_CAT_SIZE) ?: when (preset) {
        0 -> 100f * .55f / .78f
        2 -> 100f * 1.16f / .78f
        else -> 100f
    }

internal data class CatSettings(
    val coat: Int = 2,
    val size: Float = 100f,
    val toy: Int = 0,
    val yarn: Boolean = true,
    val funEnabled: Boolean = true,
    val reactions: Int = 15,
    val sounds: Boolean = false,
    val volume: Int = 45,
    val blankTap: Boolean = false,
    val followDebug: Boolean = false,
    val showCursor: Boolean = false,
    val scene: Int = 1,
    val powerSaving: Boolean = false,
    val hideFromRecents: Boolean = false,
    val follow: FollowMode = FollowMode.WINDOW,
    val windowOpacity: Int = 100,
    val scrollOpacity: Int = 100,
    val playOpacity: Int = 100,
    val wallpaperOpacity: Int = 100,
    val wallpaperUri: String = "",
    val wallpaperVideo: Boolean = false,
    val drawWhenCovered: Boolean = false,
    val cropX: Float = .5f,
    val cropY: Float = .5f,
    val cropZoom: Float = 1f,
    val apps: Set<String>? = null,
) {
    val yarnToy get() = toy == 3

    // Project the current settings onto this surface without changing the saved mode.
    fun forWallpaper(visible: Boolean, width: Int, height: Int, screenOn: Boolean, preview: Boolean): CatSettings? = when {
        !screenOn || width <= 0 || height <= 0 -> null
        !visible && (preview || !drawWhenCovered) -> null
        !visible -> copy(follow = FollowMode.WALLPAPER, sounds = false, showCursor = false)
        follow == FollowMode.WALLPAPER -> this
        else -> copy(follow = FollowMode.WALLPAPER)
    }

    val opacity get() = when (follow) {
        FollowMode.WINDOW -> windowOpacity
        FollowMode.SCROLL -> scrollOpacity
        FollowMode.FULLSCREEN -> playOpacity
        FollowMode.WALLPAPER -> wallpaperOpacity
    }

    fun withOpacity(percent: Int): CatSettings {
        val value = percent.coerceIn(10, 100)
        return when (follow) {
            FollowMode.WINDOW -> copy(windowOpacity = value)
            FollowMode.SCROLL -> copy(scrollOpacity = value)
            FollowMode.FULLSCREEN -> copy(playOpacity = value)
            FollowMode.WALLPAPER -> copy(wallpaperOpacity = value)
        }
    }
}

private val Context.store by preferencesDataStore(
    name = "touchcat",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class TouchCatApp : Application() {
    private val coat = intPreferencesKey("coat")
    private val legacySize = intPreferencesKey("size")
    private val size = floatPreferencesKey("size_percent")
    private val sounds = booleanPreferencesKey("sounds")
    private val volume = intPreferencesKey("volume")
    private val blankTap = booleanPreferencesKey("blank_tap")
    private val followDebug = booleanPreferencesKey("follow_debug")
    private val showCursor = booleanPreferencesKey("show_cursor")
    private val scene = intPreferencesKey("play_scene")
    private val reactions = intPreferencesKey("reactions")
    private val toy = intPreferencesKey("toy")
    private val yarn = booleanPreferencesKey("yarn")
    private val funEnabled = booleanPreferencesKey("fun")
    private val powerSaving = booleanPreferencesKey("power_saving")
    private val hideFromRecents = booleanPreferencesKey("hide_from_recents")
    private val follow = intPreferencesKey("follow_mode")
    private val windowOpacity = intPreferencesKey("window_opacity")
    private val scrollOpacity = intPreferencesKey("scroll_opacity")
    private val playOpacity = intPreferencesKey("play_opacity")
    private val wallpaperOpacity = intPreferencesKey("wallpaper_opacity")
    private val wallpaperUri = stringPreferencesKey("wallpaper_uri")
    private val wallpaperVideo = booleanPreferencesKey("wallpaper_video")
    private val drawWhenCovered = booleanPreferencesKey("wallpaper_draw_when_covered")
    private val cropX = floatPreferencesKey("crop_x")
    private val cropY = floatPreferencesKey("crop_y")
    private val cropZoom = floatPreferencesKey("crop_zoom")
    private val apps = stringSetPreferencesKey("apps")
    private val legacy = stringSetPreferencesKey("touch_apps")
    private val liveSettings = MutableStateFlow<CatSettings?>(null)
    private val pending = Channel<CatSettings>(Channel.CONFLATED)
    internal val settings = liveSettings.asStateFlow()

    // Runtime state intentionally does not survive process death or force-stop.
    internal val serviceActive = MutableStateFlow(false)
    internal val settingsVisible = MutableStateFlow(false)
    internal val scrollConnected = MutableStateFlow(false)
    internal val scrollTarget = MutableStateFlow<((CatSignal) -> Unit)?>(null)
    internal val eventTest = MutableStateFlow(false)
    internal var onOutsidePress: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            val p = try {
                store.data.first()
            } catch (_: IOException) {
                storageError()
                emptyPreferences()
            }
            val defaults = CatSettings()
            liveSettings.value = CatSettings(
                coat = p[coat]?.takeIf { it in 0 until COAT_COUNT } ?: defaults.coat,
                size = savedCatSize(p[size], p[legacySize]),
                sounds = p[sounds] ?: defaults.sounds,
                volume = (p[volume] ?: defaults.volume).coerceIn(1, 100),
                blankTap = p[blankTap] ?: defaults.blankTap,
                followDebug = p[followDebug] ?: defaults.followDebug,
                showCursor = p[showCursor] ?: defaults.showCursor,
                scene = p[scene]?.takeIf { it in 0..2 } ?: defaults.scene,
                reactions = (p[reactions] ?: defaults.reactions) and 15,
                toy = p[toy]?.takeIf { it in 0..3 } ?: defaults.toy,
                yarn = p[yarn] ?: defaults.yarn,
                funEnabled = p[funEnabled] ?: defaults.funEnabled,
                powerSaving = p[powerSaving] ?: defaults.powerSaving,
                hideFromRecents = p[hideFromRecents] ?: defaults.hideFromRecents,
                follow = FollowMode.entries.getOrNull(p[follow] ?: 0) ?: FollowMode.WINDOW,
                windowOpacity = (p[windowOpacity] ?: 100).coerceIn(10, 100),
                scrollOpacity = (p[scrollOpacity] ?: 100).coerceIn(10, 100),
                playOpacity = (p[playOpacity] ?: 100).coerceIn(10, 100),
                wallpaperOpacity = (p[wallpaperOpacity] ?: 100).coerceIn(10, 100),
                wallpaperUri = p[wallpaperUri].orEmpty(),
                wallpaperVideo = p[wallpaperVideo] ?: false,
                drawWhenCovered = p[drawWhenCovered] ?: false,
                cropX = p[cropX] ?: .5f,
                cropY = p[cropY] ?: .5f,
                cropZoom = p[cropZoom] ?: 1f,
                apps = p[apps] ?: p[legacy]?.takeIf { it.isNotEmpty() },
            )
            var retained = p[wallpaperUri].orEmpty()
            for (value in pending) {
                try {
                    store.edit {
                        it[coat] = value.coat
                        it[size] = value.size
                        it.remove(legacySize)
                        it[sounds] = value.sounds
                        it[volume] = value.volume
                        it[blankTap] = value.blankTap
                        it[followDebug] = value.followDebug
                        it[showCursor] = value.showCursor
                        it[scene] = value.scene
                        it[reactions] = value.reactions
                        it[toy] = value.toy
                        it[yarn] = value.yarn
                        it[funEnabled] = value.funEnabled
                        it[powerSaving] = value.powerSaving
                        it[hideFromRecents] = value.hideFromRecents
                        it[follow] = value.follow.ordinal
                        it[windowOpacity] = value.windowOpacity
                        it[scrollOpacity] = value.scrollOpacity
                        it[playOpacity] = value.playOpacity
                        it[wallpaperOpacity] = value.wallpaperOpacity
                        it[wallpaperUri] = value.wallpaperUri
                        it[wallpaperVideo] = value.wallpaperVideo
                        it[drawWhenCovered] = value.drawWhenCovered
                        it[cropX] = value.cropX
                        it[cropY] = value.cropY
                        it[cropZoom] = value.cropZoom
                        it.remove(legacy)
                        if (value.apps == null) it.remove(apps) else it[apps] = value.apps
                    }
                    val old = retained
                    retained = value.wallpaperUri
                    if (old.isNotEmpty() && old != retained && old != liveSettings.value?.wallpaperUri) {
                        runCatching { contentResolver.releasePersistableUriPermission(old.toUri(),
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    }
                } catch (_: IOException) {
                    storageError()
                }
            }
        }
    }

    internal fun change(value: CatSettings) {
        liveSettings.value = value
        pending.trySend(value)
    }

    private fun storageError() = Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show()
}
