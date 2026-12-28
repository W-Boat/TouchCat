package io.github.wboat.touchcat.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.overlay.background.decodeWallpaper
import io.github.wboat.touchcat.overlay.background.wallpaperPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private data class CropPreview(val image: ImageBitmap, val video: Boolean)

@Composable
internal fun WallpaperCrop(settings: CatSettings, draft: String?, initialScene: Int,
    save: (CatSettings) -> Unit, close: () -> Unit) {
    var scene by rememberSaveable { mutableIntStateOf(initialScene) }
    val worlds = stringArrayResource(R.array.play_worlds)
    DetailPage(stringResource(R.string.crop_title), close) {
        if (scene >= 0) TabRowWithContour(tabs = worlds.toList(), selectedTabIndex = scene,
            onTabSelected = { scene = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        key(scene) { CropContent(settings, draft, scene, save) }
    }
}

@Composable
private fun ColumnScope.CropContent(settings: CatSettings, draft: String?, scene: Int, save: (CatSettings) -> Unit) {
    val context = LocalContext.current
    val source = if (scene >= 0) "" else draft ?: settings.wallpaperUri
    val uri = remember(source) { source.toUri() }
    val metrics = androidx.compose.ui.platform.LocalResources.current.displayMetrics
    val ratio = metrics.widthPixels.coerceAtLeast(1).toFloat() / metrics.heightPixels.coerceAtLeast(1)
    val existing = scene == settings.wallpaperScene && source == settings.wallpaperUri
    var x by rememberSaveable(source) { mutableFloatStateOf(if (existing) settings.cropX else .5f) }
    var y by rememberSaveable(source) { mutableFloatStateOf(if (existing) settings.cropY else .5f) }
    var zoom by rememberSaveable(source) { mutableFloatStateOf(if (existing) settings.cropZoom else 1f) }
    var scroll by rememberSaveable(source) { mutableStateOf(existing && settings.wallpaperScroll) }
    var page by remember(source, scroll) { mutableFloatStateOf(.5f) }
    var failed by remember(uri) { mutableStateOf(false) }
    val clock = worldClock(scene, settings.powerSaving)
    val details = remember(scene) { if (scene >= 0) WorldDetails() else null }
    val preview by produceState<CropPreview?>(null, uri, scene) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (scene >= 0) {
                    val options = BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2 }
                    val art = requireNotNull(BitmapFactory.decodeResource(context.resources, worldResource(scene), options))
                    return@runCatching CropPreview(art.asImageBitmap(), false)
                }
                require(uri.scheme == "content")
                val video = if (draft == null) settings.wallpaperVideo else {
                    val mime = requireNotNull(context.contentResolver.getType(uri))
                    require(mime.startsWith("image/") || mime.startsWith("video/"))
                    mime.startsWith("video/")
                }
                val image = if (!video) decodeWallpaper(context, uri, 1080, 1080, 2048).asImageBitmap()
                else {
                    val decoder = MediaMetadataRetriever()
                    try {
                        decoder.setDataSource(context, uri)
                        val w = decoder.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
                        val h = decoder.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
                        val scale = minOf(1f, 1600f / maxOf(w, h))
                        val frameWidth = (w * scale).roundToInt().coerceAtLeast(1)
                        val frameHeight = (h * scale).roundToInt().coerceAtLeast(1)
                        val previewFrame = if (Build.VERSION.SDK_INT >= 27) {
                            decoder.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                frameWidth, frameHeight)
                        } else {
                            decoder.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frame ->
                                Bitmap.createScaledBitmap(frame, frameWidth, frameHeight, true).also {
                                    if (it !== frame) frame.recycle()
                                }
                            }
                        }
                        previewFrame?.asImageBitmap()
                    } finally { decoder.release() }
                }
                image?.let { CropPreview(it, video) }
            }.getOrNull()
        }
        failed = value == null
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!failed) TabRowWithContour(
            tabs = listOf(stringResource(R.string.crop_fixed), stringResource(R.string.crop_scroll)),
            selectedTabIndex = if (scroll) 1 else 0, onTabSelected = { scroll = it == 1 },
            modifier = Modifier.weight(1f),
        )
        val media = preview
        if (media != null) {
            IconAction(MiuixIcons.Reset, R.string.crop_reset) {
                x = .5f
                y = .5f
                zoom = 1f
                page = .5f
            }
            IconAction(MiuixIcons.Basic.Check, R.string.crop_apply, primary = true) {
                if (draft != null) {
                    try {
                        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: RuntimeException) {
                        Toast.makeText(context, R.string.wallpaper_media_error, Toast.LENGTH_LONG).show()
                        return@IconAction
                    }
                }
                save(settings.copy(wallpaperUri = source, wallpaperVideo = media.video, wallpaperScroll = scroll,
                    wallpaperScene = scene, cropX = x, cropY = y, cropZoom = zoom))
            }
        }
    }
    val image = preview?.image
    Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            if (failed) Text(stringResource(R.string.wallpaper_media_error))
            if (image != null) Canvas(Modifier.aspectRatio(ratio).clipToBounds().pointerInput(image, ratio) {
                detectTransformGestures { center, pan, change, _ ->
                    val base = maxOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                    val next = (zoom * change).coerceIn(1f, 5f)
                    fun adjust(p: Float, frame: Int, media: Int, focus: Float, delta: Float): Float {
                        val extra = media * base * next - frame
                        if (extra < 1f) return .5f
                        val old = (media * base * zoom - frame) * p
                        return (((old + focus) * next / zoom - focus - delta) / extra).coerceIn(0f, 1f)
                    }
                    x = adjust(x, size.width, image.width, center.x, pan.x)
                    y = adjust(y, size.height, image.height, center.y, pan.y)
                    zoom = next
                }
            }) {
                val scale = maxOf(size.width / image.width, size.height / image.height) * zoom
                val w = image.width * scale
                val h = image.height * scale
                val position = wallpaperPosition(x, page, scroll)
                val left = (size.width - w) * position
                val top = (size.height - h) * y
                drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
                if (details != null) withTransform({
                    translate(left, top)
                    scale(w / 1440f, h / 2880f, Offset.Zero)
                }) { details.draw(this, scene, clock.floatValue) }
            }
        }
        if (image != null) {
            val hasRange = maxOf(1f, image.width.toFloat() / image.height / ratio) * zoom > 1.002f
            if (scroll && hasRange) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.crop_preview), style = MiuixTheme.textStyles.body2)
                Slider(value = page, onValueChange = { page = it }, valueRange = 0f..1f,
                    onValueChangeFinished = { page = .5f }, modifier = Modifier.weight(1f))
            }
            Text(stringResource(if (scroll && !hasRange) R.string.crop_no_range else R.string.crop_hint),
                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(bottom = 16.dp))
        }
    }
}
