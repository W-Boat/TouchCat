package io.github.wboat.touchcat

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.core.net.toUri
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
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
import io.github.wboat.touchcat.profiles.restoreTexture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class FollowMode { WINDOW, SCROLL, WALLPAPER, FULLSCREEN }

internal const val MATCH_DISPLAY = -1
internal val frameRateOptions = listOf(0, 30, 45, 60, 90, 120, 144, 165)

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
    val frameRates: List<Int> = List(FollowMode.entries.size) { 0 },
    val hideFromRecents: Boolean = false,
    val follow: FollowMode = FollowMode.WINDOW,
    val windowOpacity: Int = 100,
    val scrollOpacity: Int = 100,
    val playOpacity: Int = 100,
    val wallpaperOpacity: Int = 100,
    val wallpaperUri: String = "",
    val wallpaperVideo: Boolean = false,
    val wallpaperScroll: Boolean = false,
    val wallpaperScene: Int = -1,
    val drawWhenCovered: Boolean = false,
    val cropX: Float = .5f,
    val cropY: Float = .5f,
    val cropZoom: Float = 1f,
    val apps: Set<String>? = null,
    val style: PetStyle = PetStyle(),
    val motion: MotionSettings = MotionSettings(),
    val play: PlaySettings = PlaySettings(),
    val voiceVolume: Int = 100,
    val actionVolume: Int = 100,
    val visits: VisitSettings = VisitSettings(),
    // A short lived command for currently visible surfaces. Never write it to disk.
    val visitRequest: Long = 0L,
) {
    val yarnToy get() = toy == 3
    val frameRate get() = frameRates[follow.ordinal]
    val matchRefreshRate get() = !powerSaving && frameRate == MATCH_DISPLAY
    val frameRateLimit get() = if (powerSaving) 0 else frameRate.coerceAtLeast(0)

    fun withFrameRate(rate: Int): CatSettings {
        require(rate == MATCH_DISPLAY || rate in frameRateOptions)
        return copy(frameRates = frameRates.toMutableList().also { it[follow.ordinal] = rate }, powerSaving = false)
    }

    fun pendingChange(previous: CatSettings?): CatSettings? {
        val saved = if (visitRequest == 0L) this else copy(visitRequest = 0L)
        return saved.takeUnless { it == previous?.copy(visitRequest = 0L) }
    }

    // Project the current settings onto this surface without changing the saved mode.
    fun forWallpaper(visible: Boolean, width: Int, height: Int, screenOn: Boolean, preview: Boolean): CatSettings? = when {
        !screenOn || width <= 0 || height <= 0 -> null
        !visible && (preview || !drawWhenCovered) -> null
        !visible -> copy(follow = FollowMode.WALLPAPER, sounds = false, showCursor = false,
            powerSaving = true, visitRequest = 0L, visits = visits.copy(mode = VisitMode.OFF))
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

internal object CatPreferences {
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
    private val frameRates = FollowMode.entries.map { intPreferencesKey("frame_rate_${it.name.lowercase()}") }
    private val hideFromRecents = booleanPreferencesKey("hide_from_recents")
    private val follow = intPreferencesKey("follow_mode")
    private val windowOpacity = intPreferencesKey("window_opacity")
    private val scrollOpacity = intPreferencesKey("scroll_opacity")
    private val playOpacity = intPreferencesKey("play_opacity")
    private val wallpaperOpacity = intPreferencesKey("wallpaper_opacity")
    private val wallpaperUri = stringPreferencesKey("wallpaper_uri")
    private val wallpaperVideo = booleanPreferencesKey("wallpaper_video")
    private val wallpaperScroll = booleanPreferencesKey("wallpaper_scroll")
    private val wallpaperScene = intPreferencesKey("wallpaper_scene")
    private val drawWhenCovered = booleanPreferencesKey("wallpaper_draw_when_covered")
    private val cropX = floatPreferencesKey("crop_x")
    private val cropY = floatPreferencesKey("crop_y")
    private val cropZoom = floatPreferencesKey("crop_zoom")
    private val apps = stringSetPreferencesKey("apps")
    private val legacy = stringSetPreferencesKey("touch_apps")
    private val style = stringPreferencesKey("pet_style_v1")
    private val motion = stringPreferencesKey("motion_v1")
    private val play = stringPreferencesKey("play_v1")
    private val voiceVolume = intPreferencesKey("voice_volume")
    private val actionVolume = intPreferencesKey("action_volume")
    private val invitations = intPreferencesKey("visit_mode")
    private val friendCoats = List(MAX_FRIENDS) { intPreferencesKey(if (it == 0) "preferred_visitor" else "visitor_coat_$it") }
    private val friendStyles = List(MAX_FRIENDS) { stringPreferencesKey("visitor_style_$it") }
    private val capacity = intPreferencesKey("visitor_limit")
    private val relay = booleanPreferencesKey("visitor_relay")
    private val stay = booleanPreferencesKey("visitor_stay")

    // Preference keys compare by name alone. Ignore a mistyped field without losing its neighbours.
    private class SavedValues(preferences: Preferences) {
        private val values = preferences.asMap()
        inline operator fun <reified T> get(key: Preferences.Key<T>): T? = values[key] as? T
    }

    fun read(preferences: Preferences): CatSettings {
        val p = SavedValues(preferences)
        val defaults = CatSettings()
        val playValues = p[play]?.split(',', limit = 3).orEmpty()
        val playDefaults = defaults.play.encode()
        return CatSettings(
            coat = p[coat]?.takeIf { it in 0 until COAT_COUNT } ?: defaults.coat,
            size = savedCatSize(p[size], p[legacySize]),
            sounds = p[sounds] ?: defaults.sounds,
            volume = (p[volume] ?: defaults.volume).coerceIn(1, 100),
            blankTap = p[blankTap] ?: defaults.blankTap,
            followDebug = p[followDebug] ?: defaults.followDebug,
            showCursor = p[showCursor] ?: defaults.showCursor,
            scene = p[scene]?.takeIf { it in 0..2 } ?: defaults.scene,
            reactions = (p[reactions] ?: defaults.reactions) and 15,
            toy = p[toy]?.takeIf { it in 0..11 } ?: defaults.toy,
            yarn = p[yarn] ?: defaults.yarn,
            funEnabled = p[funEnabled] ?: defaults.funEnabled,
            powerSaving = p[powerSaving] ?: defaults.powerSaving,
            frameRates = frameRates.map { key -> p[key]?.takeIf { it == MATCH_DISPLAY || it in frameRateOptions } ?: 0 },
            hideFromRecents = p[hideFromRecents] ?: defaults.hideFromRecents,
            follow = FollowMode.entries.getOrNull(p[follow] ?: -1) ?: defaults.follow,
            windowOpacity = (p[windowOpacity] ?: defaults.windowOpacity).coerceIn(10, 100),
            scrollOpacity = (p[scrollOpacity] ?: defaults.scrollOpacity).coerceIn(10, 100),
            playOpacity = (p[playOpacity] ?: defaults.playOpacity).coerceIn(10, 100),
            wallpaperOpacity = (p[wallpaperOpacity] ?: defaults.wallpaperOpacity).coerceIn(10, 100),
            wallpaperUri = p[wallpaperUri].orEmpty(),
            wallpaperVideo = p[wallpaperVideo] ?: defaults.wallpaperVideo,
            wallpaperScroll = p[wallpaperScroll] ?: defaults.wallpaperScroll,
            wallpaperScene = p[wallpaperScene]?.takeIf { it in 0..2 && p[wallpaperUri].isNullOrBlank() } ?: -1,
            drawWhenCovered = p[drawWhenCovered] ?: defaults.drawWhenCovered,
            cropX = p[cropX]?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: defaults.cropX,
            cropY = p[cropY]?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: defaults.cropY,
            cropZoom = p[cropZoom]?.takeIf { it.isFinite() }?.coerceIn(1f, 5f) ?: defaults.cropZoom,
            apps = p[apps] ?: p[legacy]?.takeIf { it.isNotEmpty() },
            style = PetStyle.decode(p[style].orEmpty()),
            motion = MotionSettings.decode(p[motion]?.split(',', limit = 7)?.map { it.toFloatOrNull() ?: Float.NaN }
                ?.toFloatArray() ?: floatArrayOf()),
            play = PlaySettings.decode(IntArray(playDefaults.size) { i -> playValues.getOrNull(i)?.toIntOrNull() ?: playDefaults[i] }),
            voiceVolume = (p[voiceVolume] ?: defaults.voiceVolume).coerceIn(0, 100),
            actionVolume = (p[actionVolume] ?: defaults.actionVolume).coerceIn(0, 100),
            visits = VisitSettings(
                mode = VisitMode.entries.getOrNull(p[invitations] ?: -1) ?: defaults.visits.mode,
                friends = List(MAX_FRIENDS) { i ->
                    p[friendCoats[i]]?.takeIf { it in 0 until COAT_COUNT }?.let {
                        FriendLook(it, PetStyle.decode(p[friendStyles[i]].orEmpty()))
                    }
                },
                limit = (p[capacity] ?: defaults.visits.limit).coerceIn(1, MAX_FRIENDS),
                relay = p[relay] ?: defaults.visits.relay,
                stay = p[stay] ?: defaults.visits.stay,
            ),
        )
    }

    fun write(p: MutablePreferences, value: CatSettings) {
        p[coat] = value.coat
        p[size] = value.size
        p.remove(legacySize)
        p[sounds] = value.sounds
        p[volume] = value.volume
        p[blankTap] = value.blankTap
        p[followDebug] = value.followDebug
        p[showCursor] = value.showCursor
        p[scene] = value.scene
        p[reactions] = value.reactions
        p[toy] = value.toy
        p[yarn] = value.yarn
        p[funEnabled] = value.funEnabled
        p[powerSaving] = value.powerSaving
        frameRates.forEachIndexed { index, key -> p[key] = value.frameRates[index] }
        p[hideFromRecents] = value.hideFromRecents
        p[follow] = value.follow.ordinal
        p[windowOpacity] = value.windowOpacity
        p[scrollOpacity] = value.scrollOpacity
        p[playOpacity] = value.playOpacity
        p[wallpaperOpacity] = value.wallpaperOpacity
        p[wallpaperUri] = value.wallpaperUri
        p[wallpaperVideo] = value.wallpaperVideo
        p[wallpaperScroll] = value.wallpaperScroll
        p[wallpaperScene] = value.wallpaperScene
        p[drawWhenCovered] = value.drawWhenCovered
        p[cropX] = value.cropX
        p[cropY] = value.cropY
        p[cropZoom] = value.cropZoom
        p.remove(legacy)
        if (value.apps == null) p.remove(apps) else p[apps] = value.apps
        p[style] = value.style.encode()
        p[motion] = value.motion.encode().joinToString(",")
        p[play] = value.play.encode().joinToString(",")
        p[voiceVolume] = value.voiceVolume
        p[actionVolume] = value.actionVolume
        p[invitations] = value.visits.mode.ordinal
        value.visits.friends.forEachIndexed { i, look ->
            p[friendCoats[i]] = look?.coat ?: -1
            if (look == null) p.remove(friendStyles[i]) else p[friendStyles[i]] = look.style.encode()
        }
        p[capacity] = value.visits.limit
        p[relay] = value.visits.relay
        p[stay] = value.visits.stay
    }
}

private val Context.store by preferencesDataStore(
    name = "touchcat",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class TouchCatApp : Application() {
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
            val initial = try {
                val saved = CatPreferences.read(store.data.first())
                try { withContext(Dispatchers.IO) { restoreTexture(saved) } }
                catch (_: IllegalArgumentException) { saved }
                catch (_: IOException) { saved }
            } catch (_: IOException) {
                storageError()
                CatSettings()
            }
            liveSettings.value = initial
            var retained = initial.wallpaperUri
            for (value in pending) {
                try {
                    store.edit { CatPreferences.write(it, value) }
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
        val last = liveSettings.value
        liveSettings.value = value
        value.pendingChange(last)?.let { pending.trySend(it) }
    }

    private fun storageError() = Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show()
}
