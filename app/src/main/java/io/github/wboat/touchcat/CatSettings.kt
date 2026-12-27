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

internal data class CatSettings(
    val coat: Int = 2,
    val size: Int = 1,
    val toy: Int = 0,
    val yarn: Boolean = true,
    val funEnabled: Boolean = true,
    val powerSaving: Boolean = false,
    val hideFromRecents: Boolean = false,
    val follow: FollowMode = FollowMode.WINDOW,
    val windowOpacity: Int = 100,
    val scrollOpacity: Int = 100,
    val wallpaperUri: String = "",
    val wallpaperVideo: Boolean = false,
    val cropX: Float = .5f,
    val cropY: Float = .5f,
    val cropZoom: Float = 1f,
    val apps: Set<String>? = null,
) {
    val yarnToy get() = toy == 3
    val opacity get() = when (follow) {
        FollowMode.WINDOW -> windowOpacity
        FollowMode.SCROLL -> scrollOpacity
        else -> 100
    }
}

private val Context.store by preferencesDataStore(
    name = "touchcat",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class TouchCatApp : Application() {
    private val coat = intPreferencesKey("coat")
    private val size = intPreferencesKey("size")
    private val toy = intPreferencesKey("toy")
    private val yarn = booleanPreferencesKey("yarn")
    private val funEnabled = booleanPreferencesKey("fun")
    private val powerSaving = booleanPreferencesKey("power_saving")
    private val hideFromRecents = booleanPreferencesKey("hide_from_recents")
    private val follow = intPreferencesKey("follow_mode")
    private val windowOpacity = intPreferencesKey("window_opacity")
    private val scrollOpacity = intPreferencesKey("scroll_opacity")
    private val wallpaperUri = stringPreferencesKey("wallpaper_uri")
    private val wallpaperVideo = booleanPreferencesKey("wallpaper_video")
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
                coat = p[coat]?.takeIf { it in 0..3 } ?: defaults.coat,
                size = p[size]?.takeIf { it in 0..2 } ?: defaults.size,
                toy = p[toy]?.takeIf { it in 0..3 } ?: defaults.toy,
                yarn = p[yarn] ?: defaults.yarn,
                funEnabled = p[funEnabled] ?: defaults.funEnabled,
                powerSaving = p[powerSaving] ?: defaults.powerSaving,
                hideFromRecents = p[hideFromRecents] ?: defaults.hideFromRecents,
                follow = FollowMode.entries.getOrNull(p[follow] ?: 0) ?: FollowMode.WINDOW,
                windowOpacity = (p[windowOpacity] ?: 100).coerceIn(10, 100),
                scrollOpacity = (p[scrollOpacity] ?: 100).coerceIn(10, 100),
                wallpaperUri = p[wallpaperUri].orEmpty(),
                wallpaperVideo = p[wallpaperVideo] ?: false,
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
                        it[toy] = value.toy
                        it[yarn] = value.yarn
                        it[funEnabled] = value.funEnabled
                        it[powerSaving] = value.powerSaving
                        it[hideFromRecents] = value.hideFromRecents
                        it[follow] = value.follow.ordinal
                        it[windowOpacity] = value.windowOpacity
                        it[scrollOpacity] = value.scrollOpacity
                        it[wallpaperUri] = value.wallpaperUri
                        it[wallpaperVideo] = value.wallpaperVideo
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
