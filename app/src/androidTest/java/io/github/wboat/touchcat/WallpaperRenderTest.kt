package io.github.wboat.touchcat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.wboat.touchcat.overlay.background.WallpaperRenderer
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WallpaperRenderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val output = File(context.getExternalFilesDir(null), "test-output").apply { mkdirs() }

    private fun save(name: String, bitmap: Bitmap) {
        File(output, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun launcherRendersWithTheDeviceMask() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val bitmap = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 360, 360)
        icon.draw(Canvas(bitmap))
        save("launcher", bitmap)
        assertTrue(Color.alpha(bitmap.getPixel(180, 180)) == 255)
        val pixels = IntArray(360 * 360)
        bitmap.getPixels(pixels, 0, 360, 0, 0, 360, 360)
        assertTrue(pixels.count { Color.red(it) > 215 && Color.green(it) in 110..204 && Color.blue(it) < 150 } > 1000)
        assertTrue(pixels.count { Color.red(it) > 235 && Color.green(it) > 220 && Color.blue(it) > 205 } > 3000)
    }

    // Read the wallpaper surface itself through PixelCopy, including while an opaque
    // sibling obscures it. This test never changes the device's wallpaper selection.
    @Test fun coveredWallpaperPublishesFramesAndResumesWithItsOwnOpacity() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var surface: SurfaceView
            lateinit var cover: View
            scenario.onActivity { activity ->
                val layers = FrameLayout(activity)
                surface = SurfaceView(activity)
                cover = View(activity).apply { setBackgroundColor(Color.BLACK) }
                layers.addView(surface)
                layers.addView(cover)
                activity.addContentView(layers, FrameLayout.LayoutParams(480, 720, Gravity.CENTER))
            }
            val until = SystemClock.uptimeMillis() + 8000
            while (!surface.holder.surface.isValid && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
            assertTrue(surface.holder.surface.isValid)
            val renderer = WallpaperRenderer(context, surface.holder) { error("Unexpected media failure") }
            val selected = CatSettings(follow = FollowMode.FULLSCREEN, playOpacity = 10, wallpaperOpacity = 100,
                drawWhenCovered = true, powerSaving = true)
            fun configure(value: CatSettings?, resized: Boolean = false) {
                renderer.configure(480, 720, 480, 720, 2f, 0, 0, value, resized)
            }
            fun readFrame(name: String, previous: Bitmap? = null): Bitmap {
                val deadline = SystemClock.uptimeMillis() + 9000
                val handler = Handler(Looper.getMainLooper())
                do {
                    SystemClock.sleep(175)
                    val image = Bitmap.createBitmap(480, 720, Bitmap.Config.ARGB_8888)
                    val result = LinkedBlockingQueue<Int>()
                    PixelCopy.request(surface, image, { result.offer(it) }, handler)
                    if (result.poll(2, TimeUnit.SECONDS) != PixelCopy.SUCCESS) continue
                    val pixels = IntArray(480 * 720)
                    image.getPixels(pixels, 0, 480, 0, 0, 480, 720)
                    val orange = pixels.count { Color.red(it) - Color.green(it) > 55 && Color.green(it) in 90..190 }
                    if (orange > 120 && previous?.sameAs(image) != true) {
                        save(name, image)
                        return image
                    }
                } while (SystemClock.uptimeMillis() < deadline)
                error("No new calico frame in $name")
            }
            try {
                configure(selected.forWallpaper(false, 480, 720, true, false), resized = true)
                val first = readFrame("wallpaper-covered")
                readFrame("wallpaper-moving", first)
                configure(selected.forWallpaper(false, 480, 720, false, false))
                SystemClock.sleep(450)
                scenario.onActivity { cover.visibility = View.GONE }
                val other = selected.copy(follow = FollowMode.SCROLL, scrollOpacity = 10, drawWhenCovered = false)
                configure(other.forWallpaper(true, 480, 720, true, false))
                readFrame("wallpaper-resumed")
            } finally {
                renderer.close()
            }
        }
    }
}
