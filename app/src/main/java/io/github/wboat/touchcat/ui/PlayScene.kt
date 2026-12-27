package io.github.wboat.touchcat.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.engine.Sprites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Play
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    var automatic by remember { mutableStateOf(false) }
    val descriptions = stringArrayResource(R.array.settings_toys)
    val icons = remember { intArrayOf(R.drawable.play_scene_toy, R.drawable.play_wand, R.drawable.play_laser, R.drawable.play_yarn) }
    val cream = Color(0xF9FFF4D9)
    val ink = Color(0xFF163F49)
    val start = stringResource(if (automatic) R.string.play_scene_stop else R.string.play_scene_start)
    Box(Modifier.fillMaxSize().background(ink)) {
        PlayMat()
        AndroidView(
            factory = { context -> PlayField(context) { automatic = false } },
            modifier = Modifier.fillMaxSize(),
            update = { it.configure(settings, automatic) },
        )
        Box(Modifier.fillMaxSize().displayCutoutPadding().padding(horizontal = 18.dp, vertical = 20.dp)) {
            TooltipBox(text = start, modifier = Modifier.align(Alignment.TopStart)) {
                IconButton(onClick = { automatic = !automatic }, modifier = Modifier.size(48.dp), backgroundColor = cream) {
                    Icon(if (automatic) MiuixIcons.Pause else MiuixIcons.Play, contentDescription = start,
                        modifier = Modifier.size(24.dp), tint = ink)
                }
            }
            IconButton(onClick = onExit, modifier = Modifier.align(Alignment.TopEnd).size(48.dp), backgroundColor = cream) {
                Icon(painterResource(R.drawable.play_scene_exit), stringResource(R.string.exit_play),
                    modifier = Modifier.size(19.dp), tint = ink)
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                icons.forEachIndexed { index, resource ->
                    val active = index == settings.toy
                    TooltipBox(text = descriptions[index]) {
                        IconButton(onClick = { onSettingsChange(settings.copy(toy = index)) },
                            modifier = Modifier.size(48.dp).semantics { selected = active },
                            backgroundColor = if (active) ink else cream) {
                            Icon(painterResource(resource), descriptions[index], modifier = Modifier.size(25.dp),
                                tint = if (active) cream else ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayMat() {
    val context = LocalContext.current
    val mat by produceState<ImageBitmap?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val metrics = context.resources.displayMetrics
            val options = BitmapFactory.Options().apply {
                inSampleSize = if (maxOf(metrics.widthPixels, metrics.heightPixels) <= 1440) 2 else 1
            }
            BitmapFactory.decodeResource(context.resources, R.drawable.play_mat, options)?.asImageBitmap()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val bitmap = mat ?: return@Canvas
        val factor = maxOf(size.minDimension / bitmap.width, size.maxDimension / bitmap.height)
        val w = (bitmap.width * factor).roundToInt()
        val h = (bitmap.height * factor).roundToInt()
        rotate(if (size.width > size.height) 90f else 0f) {
            drawImage(bitmap, dstOffset = IntOffset((center.x - w / 2f).roundToInt(), (center.y - h / 2f).roundToInt()),
                dstSize = IntSize(w, h), filterQuality = FilterQuality.Medium)
        }
    }
}

/** The lure uses the same animation clock and native physics as a finger. */
private class PlayField(context: Context, private val takeOver: () -> Unit) : PreviewView(context, 1.5f) {
    private var automatic = false
    private var driver: Animation? = null
    private var started = 0L
    private var carrying = false

    fun configure(value: CatSettings, play: Boolean) {
        if ((automatic && !play) || settings.toy != value.toy || settings.size != value.size) stopLure()
        settings = value
        automatic = play
    }

    private fun stopLure() {
        driver?.input(Gesture.RELEASE, 0f, 0f, SystemClock.uptimeMillis())
        driver = null
        carrying = false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && automatic) {
            automatic = false
            stopLure()
            takeOver()
        }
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
        if (settings.yarnToy && elapsed % 3300 >= 2370) {
            if (carrying) animation.input(Gesture.RELEASE, x, y, now)
            carrying = false
            return
        }
        val begin = settings.yarnToy && !carrying
        carrying = settings.yarnToy
        animation.input(if (begin) Gesture.YARN else Gesture.MOVE, x, y, now)
    }
}
