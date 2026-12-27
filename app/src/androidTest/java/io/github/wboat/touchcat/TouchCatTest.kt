package io.github.wboat.touchcat

import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.FrameMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.NativeCat
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.overlay.CatService
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TouchCatTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = context.applicationContext as TouchCatApp
    private val device = UiDevice.getInstance(instrumentation)
    private val output = File(context.getExternalFilesDir(null), "test-output").apply { mkdirs() }

    @Test fun nativeFramesHaveAlphaAndReleaseTheToy() {
        val handle = NativeCat.create(360f, 640f)
        val cat = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
        val toy = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
        val values = FloatArray(12)
        val timings = mutableListOf<Long>()
        try {
            var time = 1000L
            fun frame() {
                val before = System.nanoTime()
                NativeCat.frame(handle, time, 0.016f, cat, toy, values)
                timings.add(System.nanoTime() - before)
                assertTrue(values.all { it.isFinite() })
                assertTrue(values[9] > values[7] && values[10] > values[8])
                time += 16
            }
            for (coat in 0..3) {
                NativeCat.configure(handle, coat, 1, coat % 3, true)
                frame()
                assertEquals(0, cat.getPixel(0, 0))
                File(output, "coat-$coat.png").outputStream().use { cat.compress(Bitmap.CompressFormat.PNG, 100, it) }
                NativeCat.input(handle, Gesture.MOVE, 260f, 400f, time)
                frame()
                assertTrue(values[4] > 0f)
                NativeCat.input(handle, Gesture.CANCEL, 0f, 0f, time)
                frame()
                assertEquals(0f, values[4], 0f)
            }
            NativeCat.input(handle, Gesture.YARN, 20f, 90f, time)
            repeat(12) {
                NativeCat.input(handle, Gesture.MOVE, 20f + it * 15f, 100f, time)
                frame()
            }
            assertTrue(values[4] > 0f)
            NativeCat.input(handle, Gesture.RELEASE, 0f, 0f, time)
            repeat(80) { frame() }
            assertEquals(0f, values[4], 0f)
            timings.sort()
            File(output, "native-time.txt").writeText(
                "frames=${timings.size} median_us=${timings[timings.size / 2] / 1000} " +
                    "p95_us=${timings[timings.size * 95 / 100] / 1000}\n",
            )
        } finally {
            NativeCat.destroy(handle)
        }
    }

    @Test fun previewRespondsAndSettingsPersist() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val area = Rect()
            waitFor("preview frame") {
                var ready = false
                scenario.onActivity {
                    val view = findPreview(it.window.decorView)
                    ready = view?.sprites != null && view.getGlobalVisibleRect(area)
                }
                ready
            }
            capture("settings")
            val viewX = area.centerX()
            val viewY = area.centerY()
            device.click(viewX, viewY)
            measureDrag(scenario, area, false)
            waitFor("cat follows preview gesture") {
                var moved = false
                scenario.onActivity {
                    val frame = findPreview(it.window.decorView)?.sprites
                    moved = frame != null && frame.touchBounds.centerX() > area.width() * 0.55f
                }
                moved
            }
            measureDrag(scenario, area, true)
            scenario.onActivity { app.change(CatSettings()) }
            val coat = By.text(context.getString(R.string.settings_coat))
            val item = requireNotNull(device.wait(Until.findObject(coat), 6000))
            item.click()
            val choice = By.text(context.resources.getStringArray(R.array.settings_coats)[1])
            requireNotNull(device.wait(Until.findObject(choice), 5000)).click()
            waitFor("coat applied") { app.settings.value?.coat == 1 }
            scenario.recreate()
            waitFor("recreated settings") { device.hasObject(coat) }
            assertEquals(1, app.settings.value?.coat)
            val about = By.text(context.getString(R.string.about_title))
            val bottom = device.displayHeight - (56 * context.resources.displayMetrics.density).toInt()
            // LazyColumn may expose the last row while it is still moving or
            // clipped by the navigation bar. Check its actual screen bounds.
            for (step in 1..3) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5,
                    device.displayWidth / 2, device.displayHeight / 3, 45)
                device.waitForIdle(1800)
                val box = device.findObject(about)?.visibleBounds ?: continue
                if (!box.isEmpty && box.bottom < bottom) break
            }
            capture("about-entry")
            var prior = Rect()
            waitFor("About row visible and stationary") {
                val box = device.findObject(about)?.visibleBounds ?: return@waitFor false
                val ready = !box.isEmpty && box.bottom < bottom && box == prior
                prior = box
                ready
            }
            assertTrue(device.click(prior.centerX(), prior.centerY()))
            val licenses = By.text(context.getString(R.string.settings_licenses))
            val opened = device.wait(Until.hasObject(licenses), 6000)
            capture("about")
            assertTrue("No licenses row after tapping About at $prior", opened)
            requireNotNull(device.findObject(licenses)).click()
            assertTrue(device.wait(Until.hasObject(By.textContains("MIT License")), 6000))
            capture("license")
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(licenses), 6000))
            scenario.onActivity { app.change(CatSettings()) }
        }
    }

    @Test fun overlayStartsFromSettingsFollowsDragAndStops() {
        assertTrue("Overlay permission missing in test image", Settings.canDrawOverlays(context))
        val selector = By.desc(context.getString(R.string.pet_description))
        val service = Intent(context, CatService::class.java)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                val label = By.text(context.getString(R.string.settings_overlay))
                requireNotNull(device.wait(Until.findObject(label), 8000)).click()
                waitFor("foreground service") { app.serviceActive.value }
                assertFalse(device.hasObject(selector))
                device.pressHome()
                val cat = requireNotNull(device.wait(Until.findObject(selector), 9000))
                val box = cat.visibleBounds
                assertTrue(box.width() in 1..(device.displayWidth * 0.55).toInt())
                capture("overlay")
                device.swipe(box.centerX(), box.centerY(), device.displayWidth * 4 / 5,
                    device.displayHeight / 4, 60)
                waitFor("cat follows outside its initial window") {
                    val newBox = device.findObject(selector)?.visibleBounds
                    newBox != null && newBox.centerY() < box.centerY() - 30
                }
                capture("after-drag")
                File(output, "memory.txt").writeText("overlay_test_pss_kib=${Debug.getPss()}\n")
                device.sleep()
                waitFor("rendering stops with the screen off") {
                    Thread.getAllStackTraces().keys.none { it.name == "TouchCat rendering" && it.isAlive }
                }
                device.wakeUp()
                device.executeShellCommand("wm dismiss-keyguard")
                assertTrue(device.wait(Until.hasObject(selector), 10000))
                val notifications = requireNotNull(context.getSystemService(NotificationManager::class.java))
                waitFor("foreground notification") { notifications.activeNotifications.any { it.id == 1 } }
                val notification = notifications.activeNotifications.first { it.id == 1 }.notification
                val stop = requireNotNull(notification.actions).single()
                assertEquals(context.getString(R.string.overlay_stop), stop.title.toString())
                requireNotNull(stop.actionIntent).send()
                waitFor("overlay removed") { !app.serviceActive.value && !device.hasObject(selector) }
            }
        } finally {
            context.stopService(service)
        }
    }

    // Report Android window frame timings while dragging on a shared CI runner. No device FPS guarantee.
    private fun measureDrag(scenario: ActivityScenario<MainActivity>, area: Rect, saving: Boolean) {
        val durations = mutableListOf<Long>()
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            durations.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION))
        }
        scenario.onActivity { app.change(CatSettings(powerSaving = saving)) }
        SystemClock.sleep(250)
        scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper())) }
        val start = SystemClock.elapsedRealtime()
        try {
            val endX = if (saving) area.left + 50 else area.right - 50
            assertTrue(device.swipe(area.centerX(), area.centerY(), endX, area.centerY(), 150))
            SystemClock.sleep(300)
        } finally {
            scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        val samples = durations.sorted()
        if (samples.isNotEmpty()) {
            File(output, "window-frames.txt").appendText(
                "power_saving=$saving frames=${samples.size} elapsed_ms=$elapsed " +
                    "median_us=${samples[samples.size / 2] / 1000} p95_us=${samples[samples.size * 95 / 100] / 1000}\n",
            )
        }
    }

    private fun findPreview(v: View): PreviewView? {
        if (v is PreviewView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            findPreview(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun capture(name: String) {
        SystemClock.sleep(350)
        assertTrue(device.takeScreenshot(File(output, "$name.png")))
    }

    private fun waitFor(name: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8000L
        do {
            if (condition()) return
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Timed out waiting for $name")
    }
}
