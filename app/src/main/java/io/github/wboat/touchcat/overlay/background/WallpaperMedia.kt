package io.github.wboat.touchcat.overlay.background

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.ExifInterface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import io.github.wboat.touchcat.ui.worldResource
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A single media selection. Provider access and player work never run on the UI or GL thread. */
internal class WallpaperMedia(
    private val context: Context,
    private val render: Handler,
    private val gl: WallpaperCanvas,
    private val invalidate: () -> Unit,
    private val error: (String) -> Unit,
) : AutoCloseable {
    private val worker = HandlerThread("TouchCat wallpaper media").apply { start() }
    private val io = Handler(worker.looper)
    @Volatile private var closed = false
    private var source = ""
    private var player: MediaPlayer? = null // media looper only
    private var video: SurfaceTexture? = null // render looper only
    private var pending = false
    private val timeout = Runnable { fail() }

    fun open(value: String, movie: Boolean, width: Int, height: Int, scene: Int) {
        source = value
        val uri = Uri.parse(value)
        if (scene < 0 && uri.scheme != ContentResolver.SCHEME_CONTENT) return fail()
        render.postDelayed(timeout, 20_000L)
        if (movie && scene < 0) {
            try {
                val texture = SurfaceTexture(gl.startVideo())
                video = texture
                texture.setOnFrameAvailableListener({
                    if (!closed) {
                        pending = true
                        invalidate()
                    }
                }, render)
                io.post { startPlayer(uri, texture) }
            } catch (_: RuntimeException) { fail() }
        } else {
            val maxSide = gl.maxTextureSide.coerceAtMost(8192)
            io.post {
                try {
                    val bitmap = if (scene < 0) decodeWallpaper(context, uri, width, height, maxSide) else {
                        val options = BitmapFactory.Options().apply {
                            inScaled = false
                            inSampleSize = if (maxOf(width, height) <= 1440 || maxSide < 2880) 2 else 1
                        }
                        requireNotNull(BitmapFactory.decodeResource(context.resources, worldResource(scene), options))
                    }
                    if (closed || !render.post { show(bitmap) }) bitmap.recycle()
                } catch (_: Exception) {
                    render.post { fail() }
                } catch (_: OutOfMemoryError) {
                    render.post { fail() }
                } finally {
                    worker.quitSafely()
                }
            }
        }
    }

    private fun show(bitmap: Bitmap) {
        try {
            if (closed) return
            gl.setImage(bitmap)
            render.removeCallbacks(timeout)
            invalidate()
        } catch (_: RuntimeException) {
            fail()
        } finally {
            bitmap.recycle()
        }
    }

    private fun startPlayer(uri: Uri, texture: SurfaceTexture) {
        if (closed) return
        try {
            val decoder = MediaPlayer()
            player = decoder
            decoder.setOnErrorListener { _, _, _ ->
                render.post { fail() }
                true
            }
            decoder.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) render.post {
                    if (!closed) {
                        gl.videoSize(w, h)
                        invalidate()
                    }
                }
            }
            decoder.setOnPreparedListener { ready ->
                if (closed) return@setOnPreparedListener
                try {
                    val w = ready.videoWidth
                    val h = ready.videoHeight
                    if (w <= 0 || h <= 0) {
                        render.post { fail() }
                        return@setOnPreparedListener
                    }
                    render.post { if (!closed) gl.videoSize(w, h) }
                    ready.setVolume(0f, 0f)
                    ready.isLooping = true
                    ready.start()
                } catch (_: RuntimeException) { render.post { fail() } }
            }
            val output = Surface(texture)
            try {
                decoder.setSurface(output)
            } finally {
                output.release()
            }
            decoder.setDataSource(context, uri)
            if (!closed) decoder.prepareAsync()
        } catch (_: Exception) { render.post { fail() } }
    }

    fun latchVideoFrame() {
        val texture = video ?: return
        if (!pending || closed) return
        pending = false
        try {
            texture.updateTexImage()
            texture.getTransformMatrix(gl.videoMatrix)
            gl.videoFrame()
            render.removeCallbacks(timeout)
        } catch (_: RuntimeException) { fail() }
    }

    private fun fail() {
        if (closed) return
        close()
        error(source)
        invalidate()
    }

    override fun close() {
        if (closed) return
        closed = true
        render.removeCallbacks(timeout)
        video?.setOnFrameAvailableListener(null)
        video?.release()
        video = null
        gl.resetBackground()
        if (worker.isAlive) io.postAtFrontOfQueue {
            try { player?.release() } finally {
                player = null
                worker.quit()
            }
        }
    }

}

internal fun decodeWallpaper(context: Context, uri: Uri, width: Int, height: Int, limit: Int): Bitmap {
        val resolver = context.contentResolver
        // Bound both a long panorama and total RGBA memory, independently of the source file size.
        fun scale(w: Int, h: Int): Double {
            require(w > 0 && h > 0)
            val fill = maxOf(width.toDouble() / w, height.toDouble() / h)
            return minOf(1.0, fill, limit.toDouble() / maxOf(w, h), sqrt(6_000_000.0 / w / h))
        }
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val size = info.size
                val factor = scale(size.width, size.height)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                decoder.setTargetSize((size.width * factor).roundToInt().coerceAtLeast(1),
                    (size.height * factor).roundToInt().coerceAtLeast(1))
            }
        }
        // Android 8 does not have ImageDecoder. Downsample before allocating and honor EXIF.
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull()
        val angle = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSVERSE -> 90
            ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSPOSE -> 270
            else -> 0
        }
        val w = options.outWidth
        val h = options.outHeight
        val factor = if (angle % 180 == 0) scale(w, h) else scale(h, w)
        var sample = 1
        while (sample < (1 shl 29) && sample * 2 * factor <= 1) sample *= 2
        while (sample < (1 shl 29) && (maxOf(w, h) / sample > limit ||
                w.toLong() / sample * (h / sample) > 6_000_000L)) sample *= 2
        options.inSampleSize = sample
        options.inJustDecodeBounds = false
        val decoded = requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) })
        val flip = when (orientation) {
            ExifInterface.ORIENTATION_FLIP_VERTICAL, ExifInterface.ORIENTATION_FLIP_HORIZONTAL,
            ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> true
            else -> false
        }
        if (angle == 0 && !flip) return decoded
        val transform = Matrix().apply {
            if (flip) postScale(-1f, 1f)
            postRotate(angle.toFloat())
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
}
