package io.github.wboat.touchcat.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.MAX_CAT_SIZE
import io.github.wboat.touchcat.MIN_CAT_SIZE
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.sound.CatSounds
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.icon.extended.RotateLeft
import top.yukonga.miuix.kmp.icon.extended.VolumeUp
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CoatPreference(settings: CatSettings, change: (CatSettings) -> Unit) {
    var gallery by rememberSaveable { mutableStateOf(false) }
    if (gallery) PetGallery(settings, change) { gallery = false }
    val animal = stringArrayResource(R.array.settings_coats)[settings.coat]
    ArrowPreference(title = stringResource(R.string.settings_coat),
        summary = if (settings.style.texture.isNotEmpty()) stringResource(R.string.pet_photo, animal) else animal,
        onClick = { gallery = true })
}

@Composable
internal fun SizePreference(settings: CatSettings, change: (CatSettings) -> Unit) {
    val label = stringResource(R.string.settings_size, settings.size.roundToInt())
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body1)
            IconAction(MiuixIcons.Reset, R.string.size_reset) { change(settings.copy(size = 100f)) }
        }
        Slider(value = settings.size, valueRange = MIN_CAT_SIZE..MAX_CAT_SIZE,
            modifier = Modifier.semantics { contentDescription = label },
            onValueChange = { change(settings.copy(size = it)) })
    }
}

@Composable
internal fun rememberSoundPreview(settings: CatSettings, volume: () -> Int = { settings.volume }): () -> Unit {
    val context = LocalContext.current.applicationContext
    var sample by remember(context) { mutableStateOf<CatSounds?>(null) }
    DisposableEffect(context) { onDispose { sample?.close() } }
    LaunchedEffect(settings.sounds, settings.voiceVolume == 0) {
        if (!settings.sounds || settings.voiceVolume == 0) {
            sample?.close()
            sample = null
        }
    }
    return {
        val voice = volume() * settings.voiceVolume / 100
        if (voice > 0) {
            val sound = sample ?: CatSounds(context).also { sample = it }
            sound.preview(settings.coat, voice)
        }
    }
}

@Composable
internal fun SoundPreferences(settings: CatSettings, change: (CatSettings) -> Unit) {
    // A drag may finish before Compose has applied the final settings change.
    var volume by remember(settings.volume) { mutableIntStateOf(settings.volume) }
    val listen = rememberSoundPreview(settings) { volume }
    SwitchPreference(title = stringResource(R.string.settings_sounds), checked = settings.sounds,
        onCheckedChange = { enabled ->
            change(settings.copy(sounds = enabled))
            if (enabled) listen()
        })
    AnimatedVisibility(visible = settings.sounds) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            val label = stringResource(R.string.sound_volume, volume)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body1)
                if (settings.voiceVolume > 0) IconAction(MiuixIcons.VolumeUp, R.string.audio_preview) {
                    if (settings.sounds) listen()
                }
            }
            Slider(value = volume.toFloat(), valueRange = 1f..100f,
                modifier = Modifier.semantics { contentDescription = label },
                onValueChange = {
                    volume = it.roundToInt()
                    change(settings.copy(volume = volume))
                },
                onValueChangeFinished = { if (settings.sounds) listen() })
        }
    }
}

private const val VOICE = 14

@Composable
internal fun actionNames(coat: Int): List<String> {
    val names = stringArrayResource(R.array.studio_clips).toMutableList()
    if (coat == 4) names[VOICE] = stringResource(R.string.studio_hiss)
    if (coat == 5) names[VOICE] = stringResource(R.string.studio_blep)
    if (coat >= 10) names[VOICE] = stringResource(R.string.studio_call)
    return names
}

internal data class Playback(val clip: Int, val angle: Int, val playing: Boolean, val seek: Float)

/** A dedicated engine instance, so previewing a clip never changes the overlay's pose. */
internal class StudioView(context: Context, scale: Float) : PreviewView(context, scale) {
    private var playback: Playback? = null
    private var draft: ByteArray? = null

    fun show(value: Playback, photo: ByteArray? = null) {
        if (photo != null && photo !== draft) {
            draft = photo
            renderer?.previewPhoto(photo)
        }
        if (value == playback) return
        playback = value
        renderer?.preview(value.clip, value.angle.toFloat(), value.playing, value.seek)
    }

    override fun ready(animation: Animation) {
        draft?.let(animation::previewPhoto)
        playback?.let { animation.preview(it.clip, it.angle.toFloat(), it.playing, it.seek) }
    }
}

@Composable
internal fun CatStudio(settings: CatSettings, change: (CatSettings) -> Unit, close: () -> Unit) {
    var clip by rememberSaveable { mutableIntStateOf(VOICE) }
    var angle by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var position by rememberSaveable { mutableFloatStateOf(.4f) }
    var view by remember { mutableStateOf<StudioView?>(null) }
    val toggle = {
        if (playing) position = view?.sprites?.info?.get(13) ?: .4f
        playing = !playing
    }
    val action = if (playing) R.string.studio_pause else R.string.studio_play
    val names = actionNames(settings.coat)
    DetailPage(stringResource(R.string.cat_studio), close, actions = {
        IconAction(MiuixIcons.RotateLeft, R.string.studio_rotate) { angle = (angle + 45) % 360 }
        IconAction(if (playing) MiuixIcons.Pause else MiuixIcons.Play, action, primary = true, onClick = toggle)
    }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight * 1.12f
            val stageWidth = if (wide) maxWidth * .46f else maxWidth
            val stageHeight = if (wide) maxHeight else minOf(300.dp, maxHeight * .4f)
            val zoom = minOf(2f, stageWidth / 172.dp, stageHeight / 152.dp).coerceAtLeast(.5f)
            val controls: @Composable () -> Unit = {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card {
                        CoatPreference(settings, change)
                        OverlayDropdownPreference(title = stringResource(R.string.studio_clip), items = names,
                            selectedIndex = clip, onSelectedIndexChange = {
                                clip = it
                                playing = true
                            })
                        SizePreference(settings, change)
                    }
                    Card { SoundPreferences(settings, change) }
                    Card {
                        SwitchPreference(title = stringResource(R.string.settings_fun), checked = settings.funEnabled,
                            onCheckedChange = { change(settings.copy(funEnabled = it)) })
                        AnimatedVisibility(visible = settings.funEnabled) {
                            Column {
                                stringArrayResource(R.array.auto_reactions).forEachIndexed { i, label ->
                                    val flag = 1 shl i
                                    SwitchPreference(title = label, checked = settings.reactions and flag != 0,
                                        onCheckedChange = { active ->
                                            change(settings.copy(reactions = if (active) settings.reactions or flag
                                                else settings.reactions and flag.inv()))
                                        })
                                }
                            }
                        }
                    }
                }
            }
            val stage: @Composable () -> Unit = {
                val label = stringResource(action)
                val progress = stringResource(R.string.studio_position)
                Box(Modifier.size(stageWidth, stageHeight)) {
                    key(zoom) {
                        AndroidView(factory = { context -> StudioView(context, zoom).also { view = it } },
                            modifier = Modifier.fillMaxSize(), update = {
                                it.settings = settings
                                it.contentDescription = label
                                it.setOnClickListener { toggle() }
                                it.show(Playback(clip, angle, playing, if (playing) -1f else position))
                            })
                    }
                    if (!playing) Slider(value = position, onValueChange = { position = it },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 8.dp)
                            .semantics { contentDescription = progress })
                }
            }
            if (wide) Row(Modifier.fillMaxSize()) { stage(); controls() }
            else Column(Modifier.fillMaxSize()) { stage(); controls() }
        }
    }
}
