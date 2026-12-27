package io.github.wboat.touchcat.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class Glint(val position: Offset, val start: Long)

@Composable
internal fun PlayScene(
    settings: CatSettings,
    onSettingsChange: (CatSettings) -> Unit,
    onExit: () -> Unit,
    preview: @Composable (Modifier) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val panel = if (dark) Color(0xCF382F30) else Color(0xDBFFF9EB)
    val ink = if (dark) Color(0xFFFFEBD2) else Color(0xFF664A34)
    val toys = stringArrayResource(R.array.settings_toys)
    val next = (settings.toy + 1) % toys.size
    val glints = remember { mutableStateListOf<Glint>() }
    val time = remember { mutableLongStateOf(0L) }
    val saving = settings.powerSaving
    LaunchedEffect(saving) {
        while (true) {
            if (saving && glints.isEmpty()) snapshotFlow { glints.isNotEmpty() }.first { it }
            withFrameMillis { now ->
                if (glints.isNotEmpty() || now - time.longValue >= 32) time.longValue = now
                while (glints.isNotEmpty() && now - glints.first().start > 480) glints.removeAt(0)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().graphicsLayer { clip = true }.sunroom(dark))
        Box(Modifier.fillMaxSize().safeDrawingPadding().pointerInput(Unit) {
            val spacing = 28.dp.toPx()
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val touch = event.changes.firstOrNull { it.pressed } ?: continue
                    val last = glints.lastOrNull()
                    if (!touch.previousPressed || last == null || (touch.uptimeMillis - last.start > 85 &&
                        (touch.position - last.position).getDistance() > spacing)) {
                        if (glints.size >= 6) glints.removeAt(0)
                        glints.add(Glint(touch.position, touch.uptimeMillis))
                    }
                }
            }
        }) {
            Canvas(Modifier.matchParentSize()) {
                val now = time.longValue
                val u = size.minDimension / 360f
                if (!saving) repeat(22) { i ->
                    val a = (now % 36000L) / 36000f * (2 * PI).toFloat() + i * 2.41f
                    val y = .06f + (i * .173f % .62f) + .026f * sin(a * 2)
                    val x = .03f + y * .63f + i * .21f % .42f + .04f * cos(a)
                    drawCircle(Color(0xFFFFFADE), u * (.6f + i % 4 * .26f), Offset(x * size.width, y * size.height),
                        alpha = .34f + .31f * sin(a * 3))
                }
                for (spark in glints) {
                    val t = ((now - spark.start) / 480f).coerceIn(0f, 1f)
                    repeat(6) { i ->
                        val a = i * 1.0472f + .38f + t * .3f
                        val d = Offset(cos(a), sin(a)) * u
                        val p = spark.position + d * (8f + t * (2 - t) * (13 + i % 3 * 5))
                        drawLine(if (i % 2 == 0) Color.White else Color(0xFFE99852), p, p + d * (6 * (1 - t)),
                            2 * u, alpha = 1 - t)
                    }
                }
            }
            preview(Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            IconButton(onClick = { onSettingsChange(settings.copy(toy = next)) },
                modifier = Modifier.align(Alignment.TopStart).size(44.dp), backgroundColor = panel) {
                Icon(painterResource(R.drawable.play_scene_toy), stringResource(R.string.play_scene_next_toy, toys[next]),
                    modifier = Modifier.size(23.dp), tint = ink)
            }
            IconButton(onClick = onExit, modifier = Modifier.align(Alignment.TopEnd).size(44.dp), backgroundColor = panel) {
                Icon(painterResource(R.drawable.play_scene_exit), stringResource(R.string.exit_play),
                    modifier = Modifier.size(18.dp), tint = ink)
            }
        }
    }
}

// Record the painted room once in its own layer. Only dust, pointer glints and the cat animate.
private fun Modifier.sunroom(dark: Boolean) = drawWithCache {
    val u = size.minDimension / 360f
    val w = size.width / u
    val h = size.height / u
    val wall = minOf(h * .25f, 202f)
    val sill = wall * .77f
    val window = minOf(w * .68f, sill * 3.6f)
    val boards = Brush.verticalGradient(listOf(Color(0xFFD6A575), Color(0xFFFFDEB0), Color(0xFFE3B789)), wall, h)
    val sky = Brush.verticalGradient(listOf(Color(0xFF8AC6DA), Color(0xFFFFF8CF)), 0f, sill)
    val leaf = Path().apply {
        moveTo(0f, 0f); cubicTo(-11f, -10f, -5f, -18f, 2f, -26f)
        cubicTo(2f, -19f, 15f, -8f, 0f, 0f); close()
    }
    onDrawBehind {
        scale(u, u, Offset.Zero) {
            val rnd = Random(134)
            fun wash(c: Color, x: Float, y: Float, width: Float, height: Float) =
                drawRect(c, Offset(x, y), Size(width, height))
            drawRect(Brush.horizontalGradient(listOf(Color(0xFFFFF4CF), Color(0xFFE4CEB0)), 0f, w), size = Size(w, wall))
            drawRect(boards, Offset(0f, wall), Size(w, h - wall))
            var row = wall
            while (row < h) {
                val depth = 17f + (row - wall) * .092f
                wash(if (rnd.nextBoolean()) Color(0x0EAB632F) else Color(0x14FFF8DA), 0f, row, w, depth)
                wash(Color(0x38A96E42), 0f, row, w, .85f)
                wash(Color(0x6CFFF0D2), 0f, row + .85f, w, .7f)
                var seam = rnd.nextFloat() * depth * 6
                while (seam < w) {
                    drawLine(Color(0x38AF764E), Offset(seam, row), Offset(seam + (seam - w / 2) * .045f, row + depth), .8f)
                    seam += depth * (4 + rnd.nextFloat() * 3)
                }
                repeat((w / 30).toInt()) {
                    val x = rnd.nextFloat() * w - 30
                    val y = row + rnd.nextFloat() * (depth - 5) + 3
                    val length = 16 + rnd.nextFloat() * 100
                    val grain = Path().apply {
                        moveTo(x, y); cubicTo(x + length * .32f, y - 3, x + length * .7f, y + 2, x + length, y)
                        quadraticBezierTo(x + length * .52f, y + .6f, x, y)
                    }
                    drawPath(grain, if (rnd.nextBoolean()) Color(0x1FAB7647) else Color(0x37FFFBDE))
                }
                row += depth
            }
            wash(Color(0xFFAE7951), 0f, wall - 9, w, 9f)
            wash(Color(0xFFFFE7BB), 0f, wall - 10, w, 2f)
            drawRect(Brush.verticalGradient(listOf(Color(0x55854D32), Color.Transparent), wall, wall + 16), Offset(0f, wall), Size(w, 16f))
            // Project the four window panes toward the foreground, softening the far edges.
            val reach = minOf(h * .59f, w * 1.04f)
            val shaft = Brush.verticalGradient(listOf(Color(0x5DFFF4B0), Color(0x9BFFFBE0), Color(0x46FFF7C1)), wall, wall + reach)
            for (i in 0..1) for (j in 0..1) {
                val x = (i * .52f - .05f) * window
                val y = wall + (j * .51f + .04f) * reach
                val width = window * .49f
                val dy = reach * .46f
                val dx = dy * .65f
                val left = x + (y - wall) * .65f
                val pane = Path().apply {
                    moveTo(left, y); lineTo(left + width, y); lineTo(left + width + dx, y + dy); lineTo(left + dx, y + dy); close()
                }
                drawPath(pane, shaft)
                repeat(4) { drawPath(pane, Color(0x11FFF9CC), style = Stroke(2f + 2 * it)) }
            }
            clipRect(0f, 0f, window, sill) {
                drawRect(sky, size = Size(window, sill))
                repeat(2) { layer ->
                    val y = sill * (.57f + layer * .22f)
                    val ridge = Path().apply {
                        moveTo(0f, y); cubicTo(window * .29f, y - 42, window * .4f, y + 31, window * .64f, y - 7)
                        quadraticBezierTo(window * .87f, y - 32, window, y - 14); lineTo(window, sill); lineTo(0f, sill); close()
                    }
                    drawPath(ridge, if (layer == 0) Color(0xFF9FC6B8) else Color(0xFF75AA96))
                }
                repeat(110) {
                    val x = rnd.nextFloat() * window
                    val y = sill * (.86f + .09f * sin(x * .05f) + rnd.nextFloat() * .24f)
                    drawCircle(if (rnd.nextBoolean()) Color(0xFF98BE77) else Color(0xFFC1D98B), 2 + rnd.nextFloat() * 8, Offset(x, y))
                }
                repeat(28) {
                    val x = rnd.nextFloat() * window * .35f
                    val y = rnd.nextFloat() * sill * .42f - x * .23f
                    drawCircle(Color(0xB095BF6C), 4 + rnd.nextFloat() * 10, Offset(x, y))
                }
                wash(Color(0xFFFFE9BD), 0f, sill * .43f, window, 4f)
                wash(Color(0xFFFFE9BD), window * .48f, 0f, 6f, sill)
            }
            wash(Color(0xFFBA8050), window, 0f, 9f, sill)
            wash(Color(0xFFFFEAC2), window, 0f, 3f, sill)
            drawRect(Brush.verticalGradient(listOf(Color(0x65895A35), Color.Transparent), sill + 6, sill + 22), Offset(0f, sill + 6), Size(window + 20, 16f))
            wash(Color(0xFFD29B69), 0f, sill, window + 17, 8f)
            wash(Color(0xFFFFE8AD), 0f, sill, window + 17, 3f)
            translate(window * .81f, sill + 1) {
                val s = minOf(1.34f, sill / 72f)
                scale(s, s, Offset.Zero) {
                    drawOval(Color(0x55814C39), Offset(-10f, -3f), Size(42f, 5f))
                    repeat(9) { i ->
                        val angle = -73f + 17f * i
                        rotate(angle, Offset(0f, -18f)) {
                            val length = 9 + rnd.nextFloat() * 16
                            drawLine(Color(0xFF64764D), Offset(0f, -18f), Offset(0f, -18f - length), 1.1f)
                            translate(0f, -18f - length) {
                                drawPath(leaf, if (i % 2 == 0) Color(0xFF4B8062) else Color(0xFF80A35F))
                                drawLine(Color(0x889FD880), Offset.Zero, Offset(1f, -20f), .8f)
                            }
                        }
                    }
                    val pot = Path().apply { moveTo(-15f, -21f); lineTo(15f, -21f); lineTo(10f, 0f); lineTo(-10f, 0f); close() }
                    drawPath(pot, Brush.horizontalGradient(listOf(Color(0xFFFFBE83), Color(0xFFCE7353), Color(0xFF99543D)), -14f, 14f))
                    wash(Color(0xFFE99667), -16f, -23f, 32f, 5f)
                    wash(Color(0xFFFFD098), -16f, -23f, 32f, 1.5f)
                }
            }
            if (dark) wash(Color(0x81312B42), 0f, 0f, w, h)
        }
    }
}
