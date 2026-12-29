package io.github.wboat.touchcat.overlay

import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.ViewConfiguration
import android.widget.Toast
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.TouchCatApp
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.overlay.background.WallpaperRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CatWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = DesktopEngine()

    // Previews and the installed wallpaper can coexist. Avoid repeating a warning on every unlock.
    private var failedMedia: String? = null

    private inner class DesktopEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var density = resources.displayMetrics.density
        private val handler = Handler(Looper.getMainLooper())
        private val displays = getSystemService(DisplayManager::class.java)
        private var screenId = Display.DEFAULT_DISPLAY
        private var screenOn = false
        private val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = onDisplayChanged(displayId)
            override fun onDisplayRemoved(displayId: Int) = onDisplayChanged(displayId)
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != screenId) return
                val on = displays?.getDisplay(screenId)?.state == Display.STATE_ON
                if (on != screenOn) {
                    screenOn = on
                    refresh()
                }
            }
        }
        private var settings: CatSettings? = null
        private var renderer: WallpaperRenderer? = null
        private var interactive = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var width = 0
        private var height = 0
        private var left = 0
        private var top = 0
        private var page = Float.NaN
        private val holdMs = ViewConfiguration.getLongPressTimeout().toLong()
        private val input = Gesture(3f, holdMs) { action, x, y, time ->
            renderer?.input(if (action == Gesture.TAP) Gesture.CHASE_TAP else action, x, y, time)
        }
        private val hold = Runnable { input.hold(SystemClock.uptimeMillis()) }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            if (Build.VERSION.SDK_INT >= 30) screenId = displayContext?.display?.displayId ?: Display.DEFAULT_DISPLAY
            displays?.registerDisplayListener(displayListener, handler)
            screenOn = displays?.getDisplay(screenId)?.state == Display.STATE_ON
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(true)
            scope.launch {
                (application as TouchCatApp).settings.collect { next ->
                    if (next?.wallpaperUri != failedMedia) failedMedia = null
                    if (next?.size != settings?.size || next?.yarn != settings?.yarn || next?.toy != settings?.toy) cancelInput()
                    settings = next
                    input.allowYarn = next?.yarn == true
                    input.sensitivity = next?.motion?.sensitivity ?: 1f
                    refresh()
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            val metrics = resources.displayMetrics
            val visibleWidth = minOf(w, metrics.widthPixels)
            val visibleHeight = minOf(h, metrics.heightPixels)
            if (width != visibleWidth || height != visibleHeight || density != metrics.density) cancelInput()
            density = metrics.density
            width = visibleWidth
            height = visibleHeight
            surfaceWidth = w
            surfaceHeight = h
            left = left.coerceIn(0, (w - width).coerceAtLeast(0))
            top = top.coerceIn(0, h - height)
            if (renderer == null) {
                renderer = WallpaperRenderer(applicationContext, holder) { uri ->
                    handler.post {
                        if (interactive && uri == settings?.wallpaperUri && failedMedia != uri) {
                            failedMedia = uri
                            Toast.makeText(applicationContext, R.string.wallpaper_media_error, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            refresh(surfaceChanged = true)
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xOffsetStep: Float,
            yOffsetStep: Float, xPixelOffset: Int, yPixelOffset: Int) {
            left = (-xPixelOffset).coerceIn(0, (surfaceWidth - width).coerceAtLeast(0))
            top = (-yPixelOffset).coerceIn(0, surfaceHeight - height)
            renderer?.offset(left, top, xOffset)
            // Some launchers provide only page offsets. Follow a page turn even there.
            if (interactive && page.isFinite() && xOffset.isFinite() && page != xOffset && input.pointer < 0) {
                val x = if (xOffset > page) 0.18f else 0.82f
                renderer?.input(Gesture.TRACK, x * width / density, .64f * height / density,
                    SystemClock.uptimeMillis(), fromTouch = false)
            }
            page = xOffset
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (!interactive) return
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                val x = (event.x - left) / density
                val y = (event.y - top) / density
                val yarnToy = settings?.yarnToy == true
                input.down(event.getPointerId(0), x, y, event.eventTime, yarnToy)
                if (!yarnToy) renderer?.input(Gesture.CONTACT, x, y - Gesture.OFFSET, event.eventTime)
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
                MotionEvent.ACTION_MOVE -> {
                    for (h in (event.historySize - 16).coerceAtLeast(0) until event.historySize) {
                        input.move((event.getHistoricalX(i, h) - left) / density,
                            (event.getHistoricalY(i, h) - top) / density, event.getHistoricalEventTime(h))
                    }
                    input.move(x, y, event.eventTime)
                }
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> if (event.actionIndex == i) {
                    handler.removeCallbacks(hold)
                    input.up(x, y, event.eventTime)
                }
            }
        }

        private fun refresh(visible: Boolean = isVisible, surfaceChanged: Boolean = false) {
            // Android owns the preview and installed engines. The mode picker only
            // selects which controls the activity edits, never the wallpaper's lifetime.
            val value = settings?.forWallpaper(visible, width, height, screenOn, isPreview)
            interactive = visible && renderer != null && value != null
            if (!interactive) cancelInput()
            renderer?.configure(surfaceWidth, surfaceHeight, width, height, density, left, top, value, surfaceChanged, page)
        }

        private fun cancelInput() {
            handler.removeCallbacks(hold)
            input.cancel(SystemClock.uptimeMillis())
        }

        private fun releaseSurface() {
            interactive = false
            cancelInput()
            renderer?.close()
            renderer = null
            page = Float.NaN
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            renderer?.redraw()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            refresh(visible)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            releaseSurface()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            displays?.unregisterDisplayListener(displayListener)
            scope.cancel()
            releaseSurface()
            super.onDestroy()
        }
    }
}
