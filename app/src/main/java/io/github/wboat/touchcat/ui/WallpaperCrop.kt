package io.github.wboat.touchcat.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.overlay.background.decodeWallpaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.Reset
import kotlin.math.roundToInt

@Composable
internal fun WallpaperCrop(settings: CatSettings, save: (CatSettings) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val uri = remember(settings.wallpaperUri) { settings.wallpaperUri.toUri() }
    val metrics = androidx.compose.ui.platform.LocalResources.current.displayMetrics
    val ratio = metrics.widthPixels.toFloat() / metrics.heightPixels
    var x by rememberSaveable(uri) { mutableFloatStateOf(settings.cropX) }
    var y by rememberSaveable(uri) { mutableFloatStateOf(settings.cropY) }
    var zoom by rememberSaveable(uri) { mutableFloatStateOf(settings.cropZoom) }
    var failed by remember(uri) { mutableStateOf(false) }
    val preview by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (!settings.wallpaperVideo) decodeWallpaper(context, uri, 1080, 1080, 2048).asImageBitmap()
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
            }.getOrNull()
        }
        failed = value == null
    }
    DetailPage(stringResource(R.string.crop_title), close, actions = {
        if (preview != null) {
            IconAction(MiuixIcons.Reset, R.string.crop_reset) {
                x = .5f
                y = .5f
                zoom = 1f
            }
            IconAction(MiuixIcons.Basic.Check, R.string.crop_apply, primary = true) {
                save(settings.copy(cropX = x, cropY = y, cropZoom = zoom))
            }
        }
    }) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            val image = preview
            if (failed) Text(stringResource(R.string.wallpaper_media_error))
            if (image != null) Canvas(Modifier.aspectRatio(ratio).clipToBounds().pointerInput(image) {
                val base = maxOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                detectTransformGestures { center, pan, change, _ ->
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
                drawImage(image, dstOffset = IntOffset(((size.width - w) * x).roundToInt(), ((size.height - h) * y).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()))
            }
        }
        if (preview != null) {
            Text(stringResource(R.string.crop_hint), modifier = Modifier.padding(bottom = 16.dp))
        }
    }
}
