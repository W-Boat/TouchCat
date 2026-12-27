package io.github.wboat.touchcat.overlay

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.ViewConfiguration
import androidx.core.graphics.withTranslation
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.TouchCatApp
import io.github.wboat.touchcat.engine.Animation
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.Sprites
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CatWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = DesktopEngine()

    private inner class DesktopEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val density = resources.displayMetrics.density
        private val handler = Handler(Looper.getMainLooper())
        private var settings: CatSettings? = null
        private var animation: Animation? = null
        private var last: Sprites? = null
        private var surfaceReady = false
        private var width = 0
        private var height = 0
        private var left = 0
        private var top = 0
        private var page = Float.NaN
        private val holdMs = ViewConfiguration.getLongPressTimeout().toLong()
        private val input = Gesture(3f, holdMs) { action, x, y, time ->
            animation?.input(action, x, y, time)
        }
        private val hold = Runnable { input.hold(SystemClock.uptimeMillis()) }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(true)
            scope.launch {
                (application as TouchCatApp).settings.collect { next ->
                    settings = next
                    input.allowYarn = next?.yarn == true
                    refresh()
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            val metrics = resources.displayMetrics
            val visibleWidth = minOf(w, metrics.widthPixels)
            val visibleHeight = minOf(h, metrics.heightPixels)
            if (width != visibleWidth || height != visibleHeight) stop()
            width = visibleWidth
            height = visibleHeight
            surfaceReady = true
            refresh()
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xOffsetStep: Float,
            yOffsetStep: Float, xPixelOffset: Int, yPixelOffset: Int) {
            left = (-xPixelOffset).coerceAtLeast(0)
            top = (-yPixelOffset).coerceAtLeast(0)
            // Some launchers provide only page offsets. Follow a page turn even there.
            if (page.isFinite() && page != xOffset && input.pointer < 0) {
                val x = if (xOffset > page) 0.18f else 0.82f
                animation?.input(Gesture.TRACK, x * width / density, .64f * height / density,
                    SystemClock.uptimeMillis())
            }
            page = xOffset
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (animation == null) return
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                val x = (event.x - left) / density
                val y = (event.y - top) / density
                input.down(event.getPointerId(0), x, y, event.eventTime)
                animation?.input(Gesture.TRACK, x, y - Gesture.OFFSET, event.eventTime)
                handler.removeCallbacks(hold)
                if (input.allowYarn) handler.postAtTime(hold, event.eventTime + holdMs)
                return
            }
            val i = event.findPointerIndex(input.pointer)
            if (action == MotionEvent.ACTION_CANCEL || i < 0) {
                handler.removeCallbacks(hold)
                input.cancel(event.eventTime)
                return
            }
            val x = (event.getX(i) - left) / density
            val y = (event.getY(i) - top) / density
            when (action) {
                MotionEvent.ACTION_MOVE -> input.move(x, y, event.eventTime)
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> if (event.actionIndex == i) {
                    handler.removeCallbacks(hold)
                    input.up(x, y, event.eventTime)
                }
            }
        }

        private fun refresh() {
            val value = settings
            if (!surfaceReady || !isVisible || width <= 0 || height <= 0 || value == null ||
                (!isPreview && value.follow != FollowMode.WALLPAPER)) {
                stop()
                if (surfaceReady && isVisible) paint(null)
                return
            }
            val current = animation
            if (current == null) {
                animation = Animation(width, height, density, value) { frame ->
                    last = frame
                    paint(frame)
                }
            } else current.settings = value
        }

        private fun paint(frame: Sprites?) {
            if (!surfaceReady || !surfaceHolder.surface.isValid) return
            val canvas = try { surfaceHolder.lockHardwareCanvas() } catch (_: IllegalStateException) { return }
                ?: return
            try {
                canvas.drawColor(Color.rgb(213, 228, 218))
                if (frame != null) canvas.withTranslation(left.toFloat(), top.toFloat()) { frame.draw(this) }
            } finally {
                surfaceHolder.unlockCanvasAndPost(canvas)
            }
        }

        private fun stop() {
            handler.removeCallbacks(hold)
            input.cancel(SystemClock.uptimeMillis())
            animation?.close()
            animation = null
            last = null
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) = paint(last)

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) refresh() else stop()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false
            stop()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            scope.cancel()
            stop()
            super.onDestroy()
        }
    }
}
