package io.github.wboat.touchcat.ui

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.engine.Sprites
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Image
import top.yukonga.miuix.kmp.icon.extended.AddCircle
import top.yukonga.miuix.kmp.icon.extended.Playlist
import top.yukonga.miuix.kmp.icon.extended.RotateLeft
import top.yukonga.miuix.kmp.icon.extended.VolumeOff
import top.yukonga.miuix.kmp.icon.extended.VolumeUp
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayScene(settings: CatSettings, onSettingsChange: (CatSettings) -> Unit, onExit: () -> Unit) {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = bars?.systemBarsBehavior
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars?.show(WindowInsetsCompat.Type.systemBars())
            if (previous != null) bars.systemBarsBehavior = previous
        }
    }
    var automatic by rememberSaveable { mutableStateOf(false) }
    var visitors by remember { mutableStateOf<Animation?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }
    var choice by rememberSaveable { mutableIntStateOf(0) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var angle by rememberSaveable { mutableIntStateOf(0) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val sequence = remember { intArrayOf(14, 21, 22, 23, 10, 16, 15, 17, 19, 20, 12, 18, 11, 8, 9, 13, 1, 2, 4, 3, 5, 6, 7, 0) }
    val names = actionNames(settings.coat)
    val actions = listOf(stringResource(R.string.play_free), stringResource(R.string.play_all)) + names
    val clip = when (choice) { 0 -> -1; 1 -> sequence[index]; else -> choice - 2 }
    LaunchedEffect(choice, paused, open, settings.coat) {
        if (choice == 1 && !paused && !open) while (true) {
            // Sit, idle, sleep and the dizzy fall have longer native cycles.
            delay(when (sequence[index]) {
                0, 3, 6, 11 -> 4150L
                else -> 3250L
            })
            index = (index + 1) % sequence.size
        }
    }
    fun takeOver() {
        open = false
        automatic = false
        paused = false
        choice = 0
    }
    BackHandler(open) { open = false }
    val descriptions = stringArrayResource(R.array.settings_toys)
    val toyLabels = stringArrayResource(R.array.toy_labels)
    val gestures = stringArrayResource(R.array.toy_gestures)
    val icons = remember { intArrayOf(R.drawable.play_scene_toy, R.drawable.play_wand, R.drawable.play_laser, R.drawable.play_yarn) }
    val cream = Color(0xF9FFF4D9)
    val ink = Color(0xFF163F49)
    val playing = if (clip >= 0) !paused else automatic
    val start = stringResource(when {
        clip >= 0 -> if (paused) R.string.studio_play else R.string.studio_pause
        automatic -> R.string.play_scene_stop
        else -> R.string.play_scene_start
    })
    val rooms = stringArrayResource(R.array.play_worlds)
    val scene = stringResource(R.string.play_change_scene, rooms[settings.scene])
    val menu = stringResource(R.string.play_action_menu)
    val sound = stringResource(if (settings.sounds) R.string.play_mute else R.string.play_unmute)
    val previewSound = rememberSoundPreview(settings)
    Box(Modifier.fillMaxSize().background(ink)) {
        PlayWorld(settings.scene, settings.powerSaving)
        AndroidView(
            factory = { context -> PlayField(context, { visitors = it }) { takeOver() } },
            modifier = Modifier.fillMaxSize(),
            update = { it.configure(settings, automatic, clip, angle, paused) },
        )
        BoxWithConstraints(Modifier.fillMaxSize().displayCutoutPadding().padding(horizontal = 12.dp, vertical = 16.dp)) {
            val spacing = if (maxWidth < 340.dp) 3.dp else 9.dp
            val maxPanel = (maxHeight * .43f).coerceAtMost(300.dp)
            val topSpacing = ((maxWidth - 48.dp * 6) / 5).coerceIn(0.dp, spacing)
            FlowRow(Modifier.align(Alignment.TopStart).padding(end = 48.dp + topSpacing),
                horizontalArrangement = Arrangement.spacedBy(topSpacing), verticalArrangement = Arrangement.spacedBy(spacing)) {
                TooltipBox(text = start) {
                    IconButton(onClick = {
                        if (clip >= 0) paused = !paused else automatic = !automatic
                    }, modifier = Modifier.size(48.dp), backgroundColor = cream) {
                        Icon(if (playing) MiuixIcons.Pause else MiuixIcons.Play, contentDescription = start,
                            modifier = Modifier.size(24.dp), tint = ink)
                    }
                }
                TooltipBox(text = scene) {
                    IconButton(onClick = { onSettingsChange(settings.copy(scene = (settings.scene + 1) % rooms.size)) },
                        modifier = Modifier.size(48.dp), backgroundColor = cream) {
                        Icon(MiuixIcons.Image, scene, Modifier.size(24.dp), tint = ink)
                    }
                }
                TooltipBox(text = sound) {
                    IconButton(onClick = {
                        val enabled = !settings.sounds
                        onSettingsChange(settings.copy(sounds = enabled))
                        if (enabled) previewSound()
                    },
                        modifier = Modifier.size(48.dp), backgroundColor = cream) {
                        Icon(if (settings.sounds) MiuixIcons.VolumeUp else MiuixIcons.VolumeOff, sound,
                            Modifier.size(24.dp), tint = ink)
                    }
                }
                if (clip < 0 && settings.visits.mode != VisitMode.OFF) Row(horizontalArrangement = Arrangement.spacedBy(topSpacing)) {
                    TooltipBox(text = stringResource(R.string.invite_now)) {
                        IconButton(onClick = { onSettingsChange(settings.copy(visitRequest = SystemClock.uptimeMillis())) },
                            modifier = Modifier.size(48.dp), backgroundColor = cream) {
                            Icon(MiuixIcons.AddCircle, stringResource(R.string.invite_now), Modifier.size(23.dp), tint = ink)
                        }
                    }
                    visitors?.let { surface ->
                        val label = stringResource(R.string.visitor_leave_one)
                        TooltipBox(text = label) {
                            IconButton(onClick = surface::sendOneHome, modifier = Modifier.size(48.dp), backgroundColor = cream) {
                                Icon(painterResource(R.drawable.visit_remove_circle), label, Modifier.size(23.dp), tint = ink)
                            }
                        }
                    }
                }
                if (clip >= 0) TooltipBox(text = stringResource(R.string.studio_rotate)) {
                    IconButton(onClick = { angle = (angle + 45) % 360 }, modifier = Modifier.size(48.dp), backgroundColor = cream) {
                        Icon(MiuixIcons.RotateLeft, stringResource(R.string.studio_rotate), Modifier.size(23.dp), tint = ink)
                    }
                }
            }
            IconButton(onClick = onExit, modifier = Modifier.align(Alignment.TopEnd).size(48.dp), backgroundColor = cream) {
                Icon(painterResource(R.drawable.play_scene_exit), stringResource(R.string.exit_play),
                    modifier = Modifier.size(19.dp), tint = ink)
            }
            AnimatedVisibility(visible = open, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp)) {
                Card(modifier = Modifier.widthIn(max = 390.dp).heightIn(max = maxPanel)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        CoatPreference(settings, onSettingsChange)
                        OverlayDropdownPreference(title = stringResource(R.string.settings_toy), items = descriptions.toList(),
                            selectedIndex = settings.toy, onSelectedIndexChange = {
                                takeOver()
                                onSettingsChange(settings.copy(toy = it))
                            })
                        OverlayDropdownPreference(title = stringResource(R.string.studio_clip), items = actions,
                            selectedIndex = choice, onSelectedIndexChange = {
                                index = 0
                                choice = it
                                paused = false
                                automatic = false
                                open = false
                            })
                        SizePreference(settings, onSettingsChange)
                    }
                }
            }
            val itemWidth = ((maxWidth - spacing * 4) / 5).coerceAtMost(66.dp)
            val labelStyle = MiuixTheme.textStyles.body2.copy(fontSize = 11.sp, lineHeight = 14.sp)
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                icons.forEachIndexed { index, resource ->
                    val active = index == settings.toy && clip < 0
                    TooltipBox(text = gestures[index]) {
                        IconButton(onClick = {
                            if (clip >= 0) takeOver() else open = false
                            onSettingsChange(settings.copy(toy = index))
                        },
                            modifier = Modifier.size(itemWidth, 62.dp).semantics { selected = active },
                            backgroundColor = if (active) ink else cream) {
                            val tint = if (active) cream else ink
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(painterResource(resource), descriptions[index], Modifier.size(23.dp), tint = tint)
                                Text(toyLabels[index], style = labelStyle, color = tint, maxLines = 1)
                            }
                        }
                    }
                }
                TooltipBox(text = menu) {
                    IconButton(onClick = { open = !open }, modifier = Modifier.size(itemWidth, 62.dp).semantics { selected = open },
                        backgroundColor = if (open || clip >= 0) ink else cream) {
                        val tint = if (open || clip >= 0) cream else ink
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(MiuixIcons.Playlist, menu, Modifier.size(23.dp), tint = tint)
                            Text(if (settings.toy >= 4 && clip < 0) toyLabels[settings.toy] else stringResource(R.string.toy_actions),
                                style = labelStyle, color = tint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The lure uses the same animation clock and native physics as a finger. */
private class PlayField(context: Context, onVisitorsChanged: (Animation?) -> Unit,
    private val takeOver: () -> Unit) : PreviewView(context, 1.5f, onVisitorsChanged) {
    private var automatic = false
    private var driver: Animation? = null
    private var started = 0L
    private var carrying = false

    private var clip = -1
    private var angle = 0
    private var paused = false

    fun configure(value: CatSettings, play: Boolean, next: Int, direction: Int, freeze: Boolean) {
        if ((automatic && !play) || settings.toy != value.toy || settings.size != value.size) stopLure()
        settings = value
        automatic = play
        if (next != clip || direction != angle || freeze != paused) {
            clip = next
            angle = direction
            paused = freeze
            renderer?.let(::ready)
        }
    }

    override fun ready(animation: Animation) {
        animation.preview(clip, angle.toFloat(), !paused, -1f)
    }

    private fun stopLure() {
        driver?.input(Gesture.RELEASE, 0f, 0f, SystemClock.uptimeMillis())
        driver = null
        carrying = false
    }

    private fun interactive() {
        if (clip >= 0) {
            clip = -1
            paused = false
            renderer?.let(::ready)
        }
        automatic = false
        stopLure()
        takeOver()
    }

    override fun performClick(): Boolean {
        if (automatic || clip >= 0) interactive()
        return super.performClick()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) interactive()
        return super.onTouchEvent(event)
    }

    override fun displayFrame(frame: Sprites) {
        super.displayFrame(frame)
        if (!automatic) return
        val animation = renderer ?: return
        val now = SystemClock.uptimeMillis()
        if (driver !== animation) {
            driver = animation
            started = now
            carrying = false
        }
        val elapsed = now - started
        val t = elapsed / 1000f
        val phase = t * 2.15f + .63f * sin(t * 2.8f)
        val x = (.5f + .32f * sin(phase) + .042f * sin(4.4f * t)) * width / density
        val y = (.48f + .21f * sin(t * 1.41f) - .064f * cos(phase * 2)) * height / density
        if (settings.toy >= 3 && elapsed % 3300 >= 2370) {
            if (carrying) animation.input(Gesture.RELEASE, x, y, now)
            carrying = false
            return
        }
        val begin = settings.yarnToy && !carrying
        carrying = settings.toy >= 3
        animation.input(if (begin) Gesture.YARN else Gesture.MOVE, x, y, now)
    }
}
