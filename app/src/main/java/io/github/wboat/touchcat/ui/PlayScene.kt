package io.github.wboat.touchcat.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class Ripple(val position: Offset, val start: Long)

@Composable
internal fun PlayScene(
    settings: CatSettings,
    onSettingsChange: (CatSettings) -> Unit,
    onExit: () -> Unit,
    preview: @Composable (Modifier) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val panel = if (dark) Color(0xDB193438) else Color(0xD9FFFFF8)
    val ink = if (dark) Color(0xFFEBF7F4) else Color(0xFF254C47)
    val toys = stringArrayResource(R.array.settings_toys)
    val next = (settings.toy + 1) % toys.size
    val switchLabel = stringResource(R.string.play_scene_next_toy, toys[next])

    Box(Modifier.fillMaxSize()) {
        Pond(preview, settings.powerSaving, dark)
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            TextButton(
                text = toys[settings.toy],
                onClick = { onSettingsChange(settings.copy(toy = next)) },
                modifier = Modifier.align(Alignment.TopStart).semantics { contentDescription = switchLabel },
                insideMargin = PaddingValues(horizontal = 15.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColors(color = panel, textColor = ink),
                textStyle = MiuixTheme.textStyles.button.copy(fontSize = 14.sp),
                cornerRadius = 20.dp,
            )
            IconButton(onClick = onExit, modifier = Modifier.align(Alignment.TopEnd), backgroundColor = panel) {
                Icon(
                    painter = painterResource(R.drawable.play_scene_exit),
                    contentDescription = stringResource(R.string.exit_play),
                    modifier = Modifier.size(18.dp),
                    tint = ink,
                )
            }
        }
    }
}

@Composable
private fun Pond(preview: @Composable (Modifier) -> Unit, saving: Boolean, dark: Boolean) {
    val waves = remember { mutableStateListOf<Ripple>() }
    val clock = remember { mutableLongStateOf(0L) }
    val drift = remember { mutableLongStateOf(0L) }
    LaunchedEffect(saving) {
        var previous = 0L
        while (true) {
            // Battery saver holds the pond still between touches. The cat has its own clock.
            if (saving && waves.isEmpty()) snapshotFlow { waves.isNotEmpty() }.first { it }
            withFrameMillis { now ->
                if (now - previous >= 32L) {
                    if (!saving && previous != 0L) drift.longValue += (now - previous).coerceAtMost(80L)
                    previous = now
                    clock.longValue = now
                    while (waves.isNotEmpty() && now - waves.first().start >= 920L) waves.removeAt(0)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // A separate draw node keeps the static water and flowers out of the animation loop.
        Box(Modifier.matchParentSize().graphicsLayer {}.pondBed(dark))
        Box(Modifier.fillMaxSize().safeDrawingPadding().pointerInput(Unit) {
            val spacing = 18.dp.toPx()
            awaitPointerEventScope {
                while (true) {
                    // The AndroidView owns the gesture. Observe before dispatch, never consume it.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val touch = event.changes.firstOrNull { it.pressed } ?: continue
                    val last = waves.lastOrNull()
                    if (!touch.previousPressed || last == null ||
                        (touch.uptimeMillis - last.start >= 120L &&
                            (touch.position - last.position).getDistance() >= spacing)) {
                        if (waves.size == 6) waves.removeAt(0)
                        waves.add(Ripple(touch.position, touch.uptimeMillis))
                    }
                }
            }
        }) {
            Canvas(Modifier.matchParentSize()) {
                val phase = (drift.longValue % 24000L) * (2 * PI / 24000).toFloat()
                val unit = minOf(size.minDimension / 360f, 1.5.dp.toPx())
                val light = if (dark) Color(0xFFE5FCFF) else Color.White
                // Short moving reflections follow a single curved band of sunlight.
                repeat(17) { i ->
                    val a = i * 2.41f
                    val y = size.height * (.12f + .045f * i) + unit * 4f * sin(phase * 2 + a)
                    val x = size.width * (.77f + .11f * sin(a) - .23f * i / 17f) + unit * 9f * sin(phase + a)
                    val gleam = .5f + .5f * sin(phase * 3 + a)
                    val radius = unit * (2f + 8f * gleam)
                    drawLine(light, Offset(x - radius, y), Offset(x + radius, y), unit * 1.8f,
                        cap = StrokeCap.Round, alpha = .08f + .31f * gleam)
                }
                repeat(5) { i ->
                    val f = (phase / (2 * PI).toFloat() + i * .2f) % 1f
                    val x = size.width * (.15f + .16f * i) + sin(f * 9f + i) * 18f * unit
                    val y = f * size.height
                    rotate(47f * sin(i + phase * 2) - 30f, Offset(x, y)) {
                        drawOval(Color(0xFFFFD0C0), Offset(x - unit * 2.2f, y - unit * 5f),
                            Size(unit * 4.4f, unit * 10f), alpha = .85f * sin(f * PI.toFloat()).coerceAtLeast(0f))
                    }
                }
                val now = clock.longValue
                for (wave in waves) {
                    val t = ((now - wave.start) / 920f).coerceIn(0f, 1f)
                    val radius = (7f + 53f * t * (2f - t)) * unit
                    drawCircle(light, radius, wave.position, .74f * (1f - t) * (1f - t), Stroke(1.6f * unit))
                    drawCircle(light, radius * .69f, wave.position, .36f * (1f - t), Stroke(.85f * unit))
                }
            }
            preview(Modifier.fillMaxSize())
        }
    }
}

private fun Modifier.pondBed(dark: Boolean) = drawWithCache {
    val w = size.width
    val h = size.height
    val unit = minOf(size.minDimension / 360f, 1.65.dp.toPx())
    val water = Brush.linearGradient(
        if (dark) listOf(Color(0xFF28464D), Color(0xFF628888), Color(0xFF34585C))
        else listOf(Color(0xFFA6D7C9), Color(0xFFECF4DF), Color(0xFFB0DBD8)),
        Offset(0f, 0f), Offset(w, h),
    )
    val leaf = if (dark) Color(0xFF477766) else Color(0xFF85BFA3)
    val newLeaf = if (dark) Color(0xFF619281) else Color(0xFFA4CFA3)
    val petal = Path().apply {
        moveTo(0f, 0f)
        cubicTo(-9f * unit, -8f * unit, -4f * unit, -15f * unit, 0f, -22f * unit)
        cubicTo(6f * unit, -13f * unit, 7f * unit, -5f * unit, 0f, 0f)
        close()
    }
    onDrawBehind {
        drawRect(water)
        pad(w * .04f, h * .24f, 38 * unit, -24f, leaf)
        pad(w * .04f + 40 * unit, h * .24f - 31 * unit, 20 * unit, 31f, newLeaf)
        lotus(w * .04f + 24 * unit, h * .24f - 7 * unit, unit, petal)
        pad(w - 46 * unit, h - 25 * unit, 51 * unit, 211f, leaf)
        pad(w + 2 * unit, h - 84 * unit, 33 * unit, 161f, newLeaf)
        pad(w - 109 * unit, h - 26 * unit, 17 * unit, -46f, newLeaf)
        lotus(w - 53 * unit, h - 63 * unit, unit, petal)
    }
}

private fun DrawScope.pad(x: Float, y: Float, r: Float, angle: Float, color: Color) {
    translate(x, y) {
        rotate(angle, Offset.Zero) {
            val blade = Path().apply {
                moveTo(0f, 0f)
                arcTo(Rect(-r, -r, r, r), 12f, 336f, false)
                close()
            }
            translate(0f, r * .11f) { drawPath(blade, Color(0x1B1C6058)) }
            drawPath(blade, color)
            repeat(8) { i ->
                rotate(26f + 44f * i, Offset.Zero) {
                    drawLine(Color(0x37F2FFE2), Offset.Zero, Offset(.81f * r, 0f), r * .022f, StrokeCap.Round)
                }
            }
            drawCircle(Color(0x85F0F4B3), .055f * r, Offset.Zero)
        }
    }
}

private fun DrawScope.lotus(x: Float, y: Float, unit: Float, petal: Path) {
    translate(x, y) {
        repeat(12) { i ->
            rotate(30f * i + 12f, Offset.Zero) {
                drawPath(petal, if (i % 2 == 0) Color(0xFFFFB9AD) else Color(0xFFFFE3D7))
            }
        }
        drawCircle(Color(0xFFFFF2CA), 6f * unit, Offset.Zero)
        drawCircle(Color(0xFFF1B75F), 3.6f * unit, Offset.Zero)
    }
}
