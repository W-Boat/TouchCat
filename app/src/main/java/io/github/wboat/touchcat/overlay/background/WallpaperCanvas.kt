package io.github.wboat.touchcat.overlay.background

import android.graphics.Bitmap
import android.graphics.RectF
import android.opengl.EGL14 as EGL
import android.opengl.EGLConfig
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES20 as GL
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.wboat.touchcat.ui.WorldDetails
import io.github.wboat.touchcat.engine.Sprites
import io.github.wboat.touchcat.engine.TouchPointer
import io.github.wboat.touchcat.CatSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One EGL context per Engine. Every call, including teardown, runs on its render looper. */
internal class WallpaperCanvas(surface: Surface) : AutoCloseable {
    private val display = EGL.eglGetDisplay(EGL.EGL_DEFAULT_DISPLAY)
    private var context = EGL.EGL_NO_CONTEXT
    private var window = EGL.EGL_NO_SURFACE
    private val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)); rewind() }
    private val identity = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private var width = 0
    private var height = 0
    private val picture = Texture(GL.GL_TEXTURE_2D)
    private val accents = Texture(GL.GL_TEXTURE_2D)
    private var world: WorldLayer? = null
    private val movie = Texture(GL_TEXTURE_EXTERNAL_OES)
    private val cat = Texture(GL.GL_TEXTURE_2D)
    private val toy = Texture(GL.GL_TEXTURE_2D)
    private val guests = Array(4) { Texture(GL.GL_TEXTURE_2D) }
    private val arrow = Texture(GL.GL_TEXTURE_2D)
    private var arrowBitmap: Bitmap? = null
    private val sprites: Program
    private val video by lazy { Program(external = true) }
    private var movieReady = false
    val backgroundReady get() = picture.width > 0 || movieReady
    val videoMatrix = FloatArray(16)
    val maxTextureSide: Int

    init {
        try {
            val version = IntArray(2)
            check(display != EGL.EGL_NO_DISPLAY && EGL.eglInitialize(display, version, 0, version, 1))
            val attrs = intArrayOf(
                EGL.EGL_SURFACE_TYPE, EGL.EGL_WINDOW_BIT,
                EGL.EGL_RENDERABLE_TYPE, EGL.EGL_OPENGL_ES2_BIT,
                EGL.EGL_RED_SIZE, 8, EGL.EGL_GREEN_SIZE, 8, EGL.EGL_BLUE_SIZE, 8, EGL.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0)
            val selected = checkNotNull(configs[0])
            context = EGL.eglCreateContext(display, selected, EGL.EGL_NO_CONTEXT,
                intArrayOf(EGL.EGL_CONTEXT_CLIENT_VERSION, 2, EGL.EGL_NONE), 0)
            check(context != EGL.EGL_NO_CONTEXT)
            window = EGL.eglCreateWindowSurface(display, selected, surface, intArrayOf(EGL.EGL_NONE), 0)
            check(window != EGL.EGL_NO_SURFACE && EGL.eglMakeCurrent(display, window, window, context))
            GL.glGetIntegerv(GL.GL_MAX_TEXTURE_SIZE, count, 0)
            maxTextureSide = count[0]
            GL.glClearColor(213f / 255, 228f / 255, 218f / 255, 1f)
            GL.glEnable(GL.GL_BLEND)
            GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA)
            sprites = Program(external = false)
        } catch (error: RuntimeException) {
            close()
            throw error
        }
    }

    fun setImage(bitmap: Bitmap) {
        picture.upload(bitmap)
        check(GL.glGetError() == GL.GL_NO_ERROR)
    }

    fun startVideo(): Int {
        video // Compile the optional external texture shader before opening the decoder.
        return movie.bind()
    }

    fun videoSize(w: Int, h: Int) {
        movie.width = w
        movie.height = h
    }

    fun videoFrame() { movieReady = true }

    fun resetBackground() {
        picture.delete()
        accents.delete()
        world?.bitmap?.recycle()
        world = null
        movie.delete()
        movieReady = false
    }

    fun draw(w: Int, h: Int, x: Int, y: Int, frame: Sprites?, changed: Boolean,
        viewportWidth: Int, viewportHeight: Int, settings: CatSettings?, pointer: TouchPointer?,
        page: Float, now: Long, reduced: Boolean) {
        width = w
        height = h
        GL.glViewport(0, 0, w, h)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT)
        val background = if (movieReady) movie else picture
        if (background.width > 0 && background.height > 0) {
            val scale = maxOf(viewportWidth.toFloat() / background.width, viewportHeight.toFloat() / background.height) * (settings?.cropZoom ?: 1f)
            val sw = background.width * scale
            val sh = background.height * scale
            val shader = if (movieReady) video else sprites
            val crop = wallpaperPosition(settings?.cropX ?: .5f, page, settings?.wallpaperScroll == true)
            val bx = x + (viewportWidth - sw) * crop
            val by = y + (viewportHeight - sh) * (settings?.cropY ?: .5f)
            shader.blit(background, bx, by, sw, sh, 1f)
            val scene = settings?.wallpaperScene ?: -1
            if (scene >= 0) {
                val layer = world ?: WorldLayer().also { world = it }
                if (layer.update(scene, now, reduced)) accents.upload(layer.bitmap)
                sprites.blit(accents, bx, by, sw, sh, 1f)
            }
        }
        if (frame != null) {
            val alpha = frame.info[4].coerceIn(0f, 1f)
            if (changed) {
                cat.upload(frame.cat)
                if (alpha > 0f) toy.upload(frame.toy)
            }
            fun drawSprite(texture: Texture, rect: RectF, opacity: Float) {
                sprites.blit(texture, x + rect.left, y + rect.top, rect.width(), rect.height(), opacity)
            }
            val opacity = (settings?.wallpaperOpacity ?: 100) / 100f
            for (i in 0 until frame.guestCount) {
                val guest = frame.friends[i] ?: continue
                if (changed) guests[i].upload(guest.bitmap)
                drawSprite(guests[i], guest.bounds, guest.alpha * opacity)
            }
            if (alpha > 0f && frame.info[6] == 0f) drawSprite(toy, frame.toyBounds, alpha)
            drawSprite(cat, frame.catBounds, opacity)
            if (alpha > 0f && frame.info[6] != 0f) drawSprite(toy, frame.toyBounds, alpha)
        }
        if (pointer != null && pointer.visible) {
            val image = pointer.image
            if (arrowBitmap !== image) {
                arrow.upload(image)
                arrowBitmap = image
            }
            sprites.blit(arrow, x + pointer.left, y + pointer.top, arrow.width.toFloat(), arrow.height.toFloat(), 1f)
        }
        check(EGL.eglSwapBuffers(display, window))
    }

    // Keep the high-resolution artwork on the GPU. Only the transparent scene
    // details change, and only when the pet renderer is already presenting a frame.
    private class WorldLayer {
        val bitmap = Bitmap.createBitmap(432, 864, Bitmap.Config.ARGB_8888)
        private val surface = Canvas(android.graphics.Canvas(bitmap))
        private val scope = CanvasDrawScope()
        private val density = Density(1f)
        private val details = WorldDetails()
        private var last = -1L
        private var elapsed = 0f

        fun update(scene: Int, now: Long, reduced: Boolean): Boolean {
            if (last >= 0) {
                if (reduced || now - last < (if (scene == 0) 100L else 50L)) return false
                elapsed += (now - last).coerceAtMost(150L) * .001f
            }
            last = now
            bitmap.eraseColor(0)
            scope.draw(density, LayoutDirection.Ltr, surface, Size(432f, 864f)) {
                withTransform({ scale(.3f, .3f, Offset.Zero) }) { details.draw(this, scene, elapsed) }
            }
            return true
        }
    }

    private class Texture(val target: Int) {
        private val name = IntArray(1)
        var width = 0
        var height = 0

        fun bind(): Int {
            if (name[0] == 0) {
                GL.glGenTextures(1, name, 0)
                GL.glBindTexture(target, name[0])
                GL.glTexParameteri(target, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
                GL.glTexParameteri(target, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
                GL.glTexParameteri(target, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
                GL.glTexParameteri(target, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
            } else GL.glBindTexture(target, name[0])
            return name[0]
        }

        fun upload(bitmap: Bitmap) {
            bind()
            if (width != bitmap.width || height != bitmap.height) {
                GLUtils.texImage2D(target, 0, bitmap, 0)
                width = bitmap.width
                height = bitmap.height
            } else GLUtils.texSubImage2D(target, 0, 0, 0, bitmap)
        }

        fun delete() {
            if (name[0] != 0) GL.glDeleteTextures(1, name, 0)
            name[0] = 0
            width = 0
            height = 0
        }
    }

    private inner class Program(private val external: Boolean) {
        private val id = GL.glCreateProgram()
        private val vertex: Int
        private val bounds: Int
        private val matrix: Int
        private val opacity: Int

        init {
            val ext = if (external) "#extension GL_OES_EGL_image_external : require\n" else ""
            val sampler = if (external) "samplerExternalOES" else "sampler2D"
            // Bitmap rows start at the top. SurfaceTexture's producer transform expects GL UVs.
            val uv = if (external) "vec2(p.x, 1.0 - p.y)" else "p"
            attach(GL.GL_VERTEX_SHADER, """
                attribute vec2 p;
                uniform vec4 rect;
                uniform mat4 transform;
                varying mediump vec2 uv;
                void main() {
                    gl_Position = vec4(rect.xy + p * rect.zw, 0.0, 1.0);
                    uv = (transform * vec4($uv, 0.0, 1.0)).xy;
                }
            """)
            attach(GL.GL_FRAGMENT_SHADER, ext + """
                precision mediump float;
                uniform $sampler tex;
                uniform float alpha;
                varying mediump vec2 uv;
                void main() { gl_FragColor = texture2D(tex, uv) * alpha; }
            """)
            GL.glLinkProgram(id)
            val result = IntArray(1)
            GL.glGetProgramiv(id, GL.GL_LINK_STATUS, result, 0)
            check(result[0] == GL.GL_TRUE)
            vertex = GL.glGetAttribLocation(id, "p")
            bounds = GL.glGetUniformLocation(id, "rect")
            matrix = GL.glGetUniformLocation(id, "transform")
            opacity = GL.glGetUniformLocation(id, "alpha")
        }

        private fun attach(type: Int, source: String) {
            val shader = GL.glCreateShader(type)
            GL.glShaderSource(shader, source)
            GL.glCompileShader(shader)
            GL.glAttachShader(id, shader)
            GL.glDeleteShader(shader)
        }

        fun blit(texture: Texture, x: Float, y: Float, w: Float, h: Float, alpha: Float) {
            GL.glUseProgram(id)
            texture.bind()
            GL.glEnableVertexAttribArray(vertex)
            GL.glVertexAttribPointer(vertex, 2, GL.GL_FLOAT, false, 0, quad)
            GL.glUniform4f(bounds, 2 * x / width - 1, 1 - 2 * y / height, 2 * w / width, -2 * h / height)
            GL.glUniformMatrix4fv(matrix, 1, false, if (external) videoMatrix else identity, 0)
            GL.glUniform1f(opacity, alpha)
            GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        }
    }

    override fun close() {
        if (display == EGL.EGL_NO_DISPLAY) return
        EGL.eglMakeCurrent(display, EGL.EGL_NO_SURFACE, EGL.EGL_NO_SURFACE, EGL.EGL_NO_CONTEXT)
        if (window != EGL.EGL_NO_SURFACE) EGL.eglDestroySurface(display, window)
        if (context != EGL.EGL_NO_CONTEXT) EGL.eglDestroyContext(display, context)
        EGL.eglTerminate(display)
        EGL.eglReleaseThread()
    }
}
