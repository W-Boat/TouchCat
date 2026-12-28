package io.github.wboat.touchcat.ui

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.wboat.touchcat.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal fun worldResource(scene: Int) = when (scene) {
    1 -> R.drawable.play_world_garden
    2 -> R.drawable.play_world_pond
    else -> R.drawable.play_mat
}

private class Artwork(val scene: Int, val image: ImageBitmap)

@Composable
internal fun PlayWorld(scene: Int, saving: Boolean) {
    val resources = LocalResources.current
    val decoder = remember { Mutex() }
    // Retain the last complete scene until its replacement is ready. Rapid switches
    // can cancel the wait without starting several full-resolution decodes at once.
    val loaded by produceState<Artwork?>(null, resources, scene) {
        val id = worldResource(scene)
        val metrics = resources.displayMetrics
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inSampleSize = if (maxOf(metrics.widthPixels, metrics.heightPixels) <= 1440) 2 else 1
        }
        value = withContext(Dispatchers.IO) {
            decoder.withLock {
                BitmapFactory.decodeResource(resources, id, options)?.let {
                    it.prepareToDraw()
                    Artwork(scene, it.asImageBitmap())
                }
            }
        } ?: value
    }
    val art = loaded ?: return
    val elapsed = worldClock(art.scene, saving)
    val details = remember { WorldDetails() }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            inWorld(art.scene) { drawImage(art.image, dstSize = IntSize(1440, 2880)) }
        }
        // Only this display list depends on time. No recomposition or texture upload per tick.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            inWorld(art.scene) { details.draw(this, art.scene, elapsed.floatValue) }
        }
    }
}

@Composable
internal fun worldClock(scene: Int, saving: Boolean): androidx.compose.runtime.FloatState {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val elapsed = remember(scene) { mutableFloatStateOf(0f) }
    LaunchedEffect(scene, lifecycle, saving) {
        if (saving || scene < 0) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val interval = when (scene) {
                1 -> 40L
                2 -> 50L
                else -> 100L
            }
            var previous = SystemClock.uptimeMillis()
            while (isActive) {
                delay(interval)
                val now = SystemClock.uptimeMillis()
                elapsed.floatValue += (now - previous).coerceAtMost(150L) * .001f
                previous = now
            }
        }
    }
    return elapsed
}

// Both passes share the illustrated coordinate system. Turn the whole top-down world
// in landscape and keep both banks in view on short, almost square displays.
private inline fun DrawScope.inWorld(scene: Int, draw: DrawScope.() -> Unit) {
    val across = maxOf(size.minDimension / 1440f, size.maxDimension / 2880f)
    val along = if (scene == 0) across else minOf(across, size.maxDimension / 2040f)
    if (along == 0f) return
    // On 16:10 screens favor the moon while keeping the lower fish in the frame.
    val trim = 1440f - size.maxDimension / (2f * along)
    val lift = if (scene == 2) minOf(trim - 130f, 418f - trim).coerceAtLeast(0f) else 0f
    withTransform({
        translate(center.x, center.y)
        if (size.width > size.height) rotate(90f, Offset.Zero)
        scale(across, along, Offset.Zero)
        translate(-720f, -1440f + lift)
    }, draw)
}

internal class WorldDetails {
    fun draw(scope: DrawScope, scene: Int, time: Float) = with(scope) {
        when (scene) {
            1 -> garden(time)
            2 -> pond(time)
            else -> starlight(time)
        }
    }

    private val star = Path().apply {
        moveTo(0f, -1f)
        lineTo(.16f, -.16f)
        lineTo(.75f, 0f)
        lineTo(.16f, .16f)
        lineTo(0f, 1f)
        lineTo(-.16f, .16f)
        lineTo(-.75f, 0f)
        lineTo(-.16f, -.16f)
        close()
    }
    private val petals = Path().apply {
        moveTo(-15f, 0f)
        cubicTo(-3f, -14f, 20f, -13f, 12f, 0f)
        cubicTo(16f, 10f, 1f, 13f, -15f, 0f)
        close()
    }
    private val wing = Path().apply {
        moveTo(0f, 7f)
        cubicTo(7f, -24f, 44f, -45f, 47f, -31f)
        cubicTo(51f, -10f, 43f, -3f, 30f, 2f)
        cubicTo(50f, 25f, 19f, 49f, 3f, 17f)
        close()
    }
    private val ink = Color(0xFF31334A)
    private val cream = Color(0xFFFFF8D2)
    private val starPoints = arrayOf(Offset(532f, 852f), Offset(1098f, 1076f), Offset(360f, 1670f))

    fun DrawScope.starlight(t: Float) {
        starPoints.forEachIndexed { i, point ->
            val pulse = (.5f + .5f * cos(t * 1.77f + i * 2.09f)).let { it * it * it }
            val r = (if (i == 0) 37f else 22f) * (1f + pulse * .58f)
            withTransform({
                translate(point.x, point.y)
                scale(r, r, Offset.Zero)
            }) { drawPath(star, cream, alpha = pulse * .64f) }
        }
    }

    fun DrawScope.garden(t: Float) {
        repeat(7) { i ->
            val phase = t * (.76f + .06f * i) + 5.7f * i
            val y = ((t * (69f + 3f * i) + i * 461f) % 3020f) - 70f
            val x = 74f + (i * 793 % 1310) + 97f * sin(phase) + 35f * cos(phase * .46f)
            withTransform({
                translate(x, y)
                rotate(phase * 63f, Offset.Zero)
                scale(1.1f, .63f + .41f * cos(phase * 2f), Offset.Zero)
            }) { drawPath(petals, if (i % 3 == 1) cream else Color(0xFFFFBEBF), alpha = .9f) }
        }
        butterfly(t, 378f, 815f, 1f, Color(0xFFFFBD45))
        butterfly(t * .84f + 6f, 1044f, 2066f, .8f, Color(0xFF95E7F7))
    }

    private fun DrawScope.butterfly(t: Float, cx: Float, cy: Float, k: Float, color: Color) {
        val p = .54f * t + .38f * sin(1.12f * t)
        val x = cx + 235f * cos(p) + 56f * sin(2.4f * p)
        val y = cy + 267f * sin(p) + 26f * cos(3.6f * p)
        val spread = .61f + .39f * sin(17.4f * t + sin(2.2f * t))
        drawOval(Color(0x36204B3D), Offset(x - 13f, y + 32f), Size(54f * k, 23f * k))
        withTransform({
            translate(x, y)
            rotate(180f + p * 57.296f + 25f * sin(2.4f * p), Offset.Zero)
            scale(k, k, Offset.Zero)
        }) {
            repeat(2) { i ->
                val side = if (i == 0) -1f else 1f
                withTransform({ scale(side * spread, 1f, Offset.Zero) }) {
                    drawPath(wing, ink)
                    withTransform({ scale(.84f, .85f, Offset.Zero) }) { drawPath(wing, color) }
                    drawLine(ink, Offset(1f, 3f), Offset(32f, 0f), 2f)
                    drawCircle(cream, 3.7f, Offset(37f, -25f))
                    drawCircle(cream, 2.8f, Offset(43f, -16f))
                    drawCircle(ink, 5.8f, Offset(24f, 19f))
                    drawCircle(cream, 3.1f, Offset(24f, 19f))
                }
                drawLine(ink, Offset(0f, -10f), Offset(side * 9f, -24f), 1.8f)
            }
            drawOval(ink, Offset(-4f, -14f), Size(8f, 37f))
            drawCircle(ink, 5f, Offset(0f, -11f))
        }
    }

    private val ripple = Stroke(2.2f)
    private val body = Path()
    private val tail = Path()
    private val fin = Path().apply {
        moveTo(31f, 20f)
        cubicTo(29f, 41f, 4f, 59f, -14f, 50f)
        cubicTo(-7f, 40f, -7f, 34f, -1f, 21f)
        close()
    }
    private val markings = Path().apply {
        moveTo(-8f, -26f)
        cubicTo(18f, -26f, 32f, -9f, 14f, -4f)
        cubicTo(2f, 7f, 26f, 12f, 5f, 23f)
        cubicTo(-19f, 29f, -35f, 15f, -18f, 2f)
        cubicTo(-26f, -4f, -28f, -21f, -8f, -26f)
    }

    fun DrawScope.pond(t: Float) {
        val phase = .244f * t + .15f * sin(.53f * t) + .93f
        koi(t, phase, Offset(714f, 630f), 1f, Color(0xFFF56A39))
        koi(t + 1.7f, phase + 2.94f, Offset(714f, 630f), .67f, Color(0xFFEFB339))
        koi(t + 3.4f, .208f * t + 3.88f, Offset(653f, 2270f), 1.1f, Color(0xFFE8573C))
        repeat(3) { i ->
            val f = (t * .25f + i / 3f) % 1f
            drawCircle(Color(0xFFDAF5F5), 109f + f * 141f, Offset(891f, 274f),
                alpha = .37f * sin(f * 3.14159f), style = ripple)
        }
        repeat(13) { i ->
            val drift = i * 7.81f + .73f * t
            val p = Offset(96f + (i * 773 % 1268) + 74f * sin(drift),
                (if (i % 2 == 0) 315f else 2066f) + (i * 197 % 601) + 76f * cos(drift * .77f))
            val glow = .55f + .45f * sin(drift * 2.3f + i)
            drawCircle(Color(0xFFFFDF66), 16f + 6f * glow, p, alpha = .12f * glow)
            drawCircle(Color(0xFFFFEF73), 10f, p, alpha = .28f * glow)
            drawCircle(cream, 4.6f, p, alpha = glow)
        }
    }

    private fun DrawScope.koi(t: Float, phase: Float, origin: Offset, k: Float, color: Color) {
        // Tangent to the swim path. The tail follows the spine with a phase lag.
        val x = origin.x + 294f * cos(phase)
        val y = origin.y + 104f * sin(phase)
        val angle = atan2(104f * cos(phase), -294f * sin(phase)) * 57.296f
        val wave = t * 4.7f + .3f * sin(phase)
        val bend = 13f * sin(wave)
        val flick = 35f * sin(wave - .86f)
        body.reset()
        body.moveTo(83f, 0f)
        body.cubicTo(83f, -30f, 27f, -42f, -14f, -29f)
        body.cubicTo(-44f, -22f, -60f, bend - 10f, -87f, bend - 7f)
        body.lineTo(-87f, bend + 7f)
        body.cubicTo(-60f, bend + 10f, -44f, 22f, -14f, 29f)
        body.cubicTo(27f, 42f, 83f, 30f, 83f, 0f)
        tail.reset()
        tail.moveTo(-73f, bend)
        tail.cubicTo(-94f, bend - 15f, -113f, flick - 33f, -149f, flick - 33f)
        tail.cubicTo(-138f, flick - 18f, -132f, flick - 4f, -117f, flick)
        tail.cubicTo(-132f, flick + 4f, -138f, flick + 18f, -149f, flick + 33f)
        tail.cubicTo(-113f, flick + 33f, -94f, bend + 15f, -73f, bend)
        withTransform({
            translate(x, y)
            rotate(angle, Offset.Zero)
            scale(k, k, Offset.Zero)
        }) {
            withTransform({ translate(0f, 17f) }) { drawPath(body, Color(0x4F021F36)) }
            drawPath(tail, Color(0xD9FFE9C7))
            repeat(2) { i ->
                val side = if (i == 0) -1f else 1f
                withTransform({ scale(1f, side * (.9f + .14f * cos(wave)), Offset.Zero) }) {
                    drawPath(fin, Color(0xC4FFDABB))
                    drawLine(cream, Offset(12f, 26f), Offset(-5f, 48f), 2f, alpha = .62f)
                }
                drawLine(cream, Offset(-85f, bend), Offset(-140f, flick + side * 27f), 2.5f)
            }
            drawPath(body, Color(0xFFE5D5B6))
            withTransform({ scale(.99f, .84f, Offset.Zero) }) { drawPath(body, Color(0xFFFFF7DC)) }
            drawPath(markings, color)
            drawOval(color, Offset(31f, -17f), Size(36f, 33f))
            drawOval(color, Offset(-59f, bend * .54f - 11f), Size(25f, 18f))
            drawLine(Color(0x80FFFCEA), Offset(-47f, bend * .33f), Offset(24f, 0f), 4f)
            repeat(2) { i ->
                val side = if (i == 0) -1f else 1f
                drawCircle(ink, 4.3f, Offset(63f, side * 18.5f))
                drawCircle(cream, 1.6f, Offset(64f, side * 18.5f - 1f))
                drawLine(cream, Offset(74f, side * 10f), Offset(82f, side * 19f), 1.7f)
            }
            drawPath(body, Color(0x1F51A3BB))
        }
    }
}
