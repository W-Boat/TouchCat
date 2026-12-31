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
import io.github.wboat.touchcat.engine.GuestRenderer
import io.github.wboat.touchcat.engine.NativeCat
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.engine.Sprites
import io.github.wboat.touchcat.overlay.CatService
import io.github.wboat.touchcat.profiles.PetLibraryCodec
import io.github.wboat.touchcat.profiles.PetLibraryData
import io.github.wboat.touchcat.profiles.PhotoTextures
import io.github.wboat.touchcat.profiles.characters
import io.github.wboat.touchcat.profiles.editCharacters
import io.github.wboat.touchcat.runtime.Session
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
        val toy = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        val values = FloatArray(NativeCat.FRAME_FLOATS)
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
            assertEquals(COAT_COUNT, context.resources.getStringArray(R.array.settings_coats).size)
            assertEquals(12, context.resources.getStringArray(R.array.settings_toys).size)
            assertEquals(24, context.resources.getStringArray(R.array.studio_clips).size)
            NativeCat.configure(handle, 4, 110f, 0, true, 15)
            for (clip in 21..23) {
                NativeCat.preview(handle, clip, 0f, false, .48f)
                frame()
                assertEquals(clip.toFloat(), values[14], 0f)
                File(output, "action-$clip.png").outputStream().use { cat.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            for (coat in 0 until COAT_COUNT) {
                NativeCat.configure(handle, coat, 100f, coat % 3, true, 15)
                NativeCat.preview(handle, 14, 0f, false, .4f)
                frame()
                assertEquals(.4f, values[13], .001f)
                assertEquals(14f, values[14], 0f)
                assertEquals(0, cat.getPixel(0, 0))
                File(output, "coat-$coat.png").outputStream().use { cat.compress(Bitmap.CompressFormat.PNG, 100, it) }
                NativeCat.preview(handle, -1, 0f, false, -1f)
                NativeCat.input(handle, Gesture.MOVE, 260f, 400f, time)
                frame()
                assertTrue(values[4] > 0f)
                assertEquals(260f, values[2] + values[15] * .5f, .01f)
                assertEquals(400f, values[3] + values[15] * .5f, .01f)
                assertEquals(1f, values[16], 0f)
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
            assertEquals(0f, values[16], 0f)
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

    @Test fun characterStorePersistsAndAbortsFailedEdits() = runBlocking {
        val before = context.characters().first()
        try {
            val imported = PetLibraryData(petPresets)
            context.editCharacters { imported }
            val first = petPresets.first()
            context.editCharacters { it.toggle(first.id).save("Moon", first.coat, first.style, first.id) }
            val saved = context.characters().first()
            assertEquals("Moon", saved.characters.first().name)
            assertTrue(first.id in saved.favorites)
            assertEquals(saved, PetLibraryCodec.read(PetLibraryCodec.encode(saved).byteInputStream()))
            val failed = runCatching { context.editCharacters { throw java.io.IOException("aborted write") } }
            assertTrue(failed.exceptionOrNull() is java.io.IOException)
            assertEquals(saved, context.characters().first())
            context.editCharacters { it.remove(first.id) }
            assertEquals(saved.remove(first.id), context.characters().first())
        } finally {
            context.editCharacters { before }
        }
    }

    @Test fun overlayVisitorNeverBorrowsThePreviousArrivalsPose() {
        val frame = Sprites(128)
        val guest = Sprites.Friend().apply { coat = 1; arrival = 100L; clip = 3; alpha = .8f }
        frame.friends[0] = guest
        GuestRenderer(360f, 720f, 1f, PhotoTextures(context.filesDir)).use { renderer ->
            fun present(): Boolean {
                frame.guestCount = 1
                renderer.present(frame, System.nanoTime())
                return frame.guestCount == 1
            }
            assertFalse(present())
            waitFor("first visitor pose") { present() }
            val first = guest.bitmap
            assertEquals(140, first.width)
            guest.arrival++ // Same coat, different visitor, with an old render possibly in flight.
            guest.clip = 2
            guest.bounds.set(40f, 10f, 180f, 150f)
            assertFalse(present())
            waitFor("replacement visitor pose") { present() }
            assertTrue(first !== guest.bitmap)
            assertEquals(110f, guest.bounds.centerX(), .001f)
            assertEquals(.8f, guest.alpha, .001f)
            guest.coat = 14
            assertFalse(present())
        }
    }

    @Test fun twoRabbitsKeepIndependentPhotosWhenOneIsReset() {
        val store = PhotoTextures(File(context.cacheDir, "visitor-test"))
        fun photo(channel: Int): PetStyle {
            val bytes = ByteArray(32 + 384 * 256 * 3)
            "CATUV101".toByteArray().copyInto(bytes)
            byteArrayOf(-128, 1, 0, 1).copyInto(bytes, 8)
            for (i in 32 + channel until bytes.size step 3) bytes[i] = -1
            return PetStyle(texture = store.importAtlas(bytes.inputStream()))
        }
        val frame = Sprites(128)
        val first = Sprites.Friend().apply { coat = 14; clip = 3; arrival = 1L; style = photo(0) }
        val second = Sprites.Friend().apply { coat = 14; clip = 3; arrival = 2L; style = photo(2) }
        frame.friends[0] = first
        frame.friends[1] = second
        try {
            GuestRenderer(360f, 720f, 1f, store).use { renderer ->
                fun present(): Boolean {
                    frame.guestCount = 2
                    renderer.present(frame, System.nanoTime())
                    return frame.guestCount == 2
                }
                waitFor("two photo rabbits") { present() }
                val red = requireNotNull(first.bitmap.copy(Bitmap.Config.ARGB_8888, false))
                val blue = requireNotNull(second.bitmap.copy(Bitmap.Config.ARGB_8888, false))
                assertFalse(red.sameAs(blue))
                first.style = second.style
                waitFor("two matching rabbits") { present() && first.bitmap.sameAs(blue) }
                assertTrue(second.bitmap.sameAs(blue))
                first.style = null
                waitFor("first rabbit back to normal") { present() && !first.bitmap.sameAs(blue) }
                assertFalse(first.bitmap.sameAs(red))
                assertTrue(second.bitmap.sameAs(blue))
            }
        } finally { store.prune(emptySet()) }
    }

    @Test fun callFromPreviewBringsAGuestWhoCanCallAnother() {
        val friends = VisitSettings(VisitMode.MANUAL)
            .withFriend(0, FriendLook(14, PetStyle().wear(3, 131)))
            .withFriend(1, FriendLook(12, PetStyle().wear(0, 104)))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                app.change(CatSettings(coat = 16, visits = friends,
                    style = PetStyle(gear = listOf(100, 0, 0, 130, 0, 0, 0, 0), hero = 1)))
            }
            try {
                val invite = By.desc(context.getString(R.string.invite_now))
                requireNotNull(device.wait(Until.findObject(invite), 6000)).click()
                fun visible(count: Int): Boolean {
                    var ready = false
                    scenario.onActivity { activity ->
                        val frame = findPreview(activity.window.decorView)?.sprites ?: return@onActivity
                        ready = frame.guestCount == count && (0 until count).all { i ->
                            val guest = frame.friends[i] ?: return@all false
                            val expected = requireNotNull(friends.friends[i])
                            guest.coat == expected.coat && guest.style == expected.style &&
                                guest.alpha > .95f && guest.bounds.centerX() > 0f
                        }
                    }
                    return ready
                }
                waitFor("rabbit arrives") { visible(1) }
                waitFor("rabbit calls another visitor") { visible(2) }
                capture("visitor-relay")
                scenario.onActivity { app.change(requireNotNull(app.settings.value).copy(visitRequest = -SystemClock.uptimeMillis())) }
                waitFor("friends leave") { visible(0) }
            } finally {
                scenario.onActivity { app.change(CatSettings()) }
            }
        }
    }

    private fun openTab(id: Int, expected: Int) {
        val tab = By.text(context.getString(id))
        requireNotNull(device.wait(Until.findObject(tab), 6000)).click()
        assertTrue(device.wait(Until.hasObject(By.text(context.getString(expected))), 6000))
    }

    @Test fun rapidTabChangesLeaveOnlyTheLastPageInteractive() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val targets = listOf(R.string.settings_appearance, R.string.settings_play, R.string.nav_settings)
                .map { id -> requireNotNull(device.wait(Until.findObject(By.text(context.getString(id))), 6000)).visibleCenter }
            for (index in listOf(0, 1, 2, 1, 0, 2)) {
                val p = targets[index]
                assertTrue(device.click(p.x, p.y))
            }
            val permissions = By.text(context.getString(R.string.access_title))
            assertTrue(device.wait(Until.hasObject(permissions), 6000))
            assertTrue(device.wait(Until.gone(By.desc(context.getString(R.string.preview_description))), 6000))
            assertFalse(device.hasObject(By.text(context.getString(R.string.settings_toy))))
            assertFalse(device.hasObject(By.text(context.getString(R.string.settings_coat))))
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.follow_mode))), 6000))
            assertTrue(device.wait(Until.gone(permissions), 6000))
        }
    }

    @Test fun navigationReturnsToHomeAndKeepsTheSelectedSection() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openTab(R.string.settings_play, R.string.settings_toy)
            capture("interaction")
            scenario.recreate()
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.settings_toy))), 6000))
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.follow_mode))), 6000))
            openTab(R.string.nav_settings, R.string.access_title)
            capture("preferences")
            requireNotNull(device.findObject(By.text(context.getString(R.string.access_title)))).click()
            assertTrue(device.wait(Until.gone(By.text(context.getString(R.string.nav_home))), 6000))
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.show_cursor))), 6000))
            openTab(R.string.nav_home, R.string.follow_mode)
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
            openTab(R.string.settings_appearance, R.string.settings_coat)
            val coat = By.text(context.getString(R.string.settings_coat))
            val item = requireNotNull(device.wait(Until.findObject(coat), 6000))
            item.click()
            val choice = By.text(context.resources.getStringArray(R.array.settings_coats)[1])
            requireNotNull(device.wait(Until.findObject(choice), 5000)).click()
            waitFor("coat applied") { app.settings.value?.coat == 1 }
            scenario.recreate()
            waitFor("recreated settings") { device.hasObject(coat) }
            assertEquals(1, app.settings.value?.coat)
            val studio = By.text(context.getString(R.string.cat_studio))
            if (!device.hasObject(studio)) device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5,
                device.displayWidth / 2, device.displayHeight / 2, 65)
            device.waitForIdle(1800)
            capture("appearance")
            requireNotNull(device.wait(Until.findObject(studio), 5000)).click()
            val rotate = By.desc(context.getString(R.string.studio_rotate))
            assertTrue(device.wait(Until.hasObject(rotate), 6000))
            scenario.onActivity { app.change(CatSettings(coat = 4, size = 146.5f)) }
            capture("studio-maodie")
            val stage = Rect()
            waitFor("playing studio preview") {
                var visible = false
                scenario.onActivity {
                    val v = findPreview(it.window.decorView)
                    visible = v != null && (v.sprites?.info?.get(13) ?: 0f) > 0f && v.getGlobalVisibleRect(stage)
                }
                visible
            }
            device.click(stage.centerX(), stage.centerY())
            assertTrue(device.wait(Until.hasObject(By.desc(context.getString(R.string.studio_play))), 5000))
            scenario.onActivity { app.change(CatSettings(coat = 5, size = 132.25f)) }
            requireNotNull(device.findObject(rotate)).click()
            capture("studio-melon")
            requireNotNull(device.findObject(By.desc(context.getString(R.string.size_reset)))).click()
            waitFor("size reset") { app.settings.value?.size == 100f }
            device.pressBack()
            assertTrue(device.wait(Until.gone(rotate), 5000))
            scenario.onActivity { app.change(CatSettings()) }
            openTab(R.string.nav_settings, R.string.access_title)
            val about = By.text(context.getString(R.string.about_title))
            val bottom = device.displayHeight - (56 * context.resources.displayMetrics.density).toInt()
            // LazyColumn may expose the last row while it is still moving or
            // clipped by the navigation bar. Check its actual screen bounds.
            for (step in 1..9) {
                val row = device.findObject(about)?.visibleBounds
                if (row != null && !row.isEmpty && row.bottom < bottom) break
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
                val start = By.text(context.getString(R.string.setup_start))
                assertTrue(device.wait(Until.hasObject(start), 8000))
                capture("overlay-setup-ready")
                assertFalse(app.serviceActive.value)
                requireNotNull(device.findObject(start)).click()
                waitFor("foreground service") { app.serviceActive.value }
                assertTrue(device.wait(Until.hasObject(label), 8000))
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
                fun lockAndUnlock() {
                    try {
                        device.sleep()
                        waitFor("rendering stops with the screen off") {
                            Thread.getAllStackTraces().keys.none { it.name == "TouchCat rendering" && it.isAlive }
                        }
                    } finally {
                        device.wakeUp()
                        device.executeShellCommand("wm dismiss-keyguard")
                    }
                }
                lockAndUnlock()
                assertTrue(device.wait(Until.hasObject(selector), 10000))
                assertTrue(app.serviceActive.value)
                capture("overlay-unlocked")
                val notifications = requireNotNull(context.getSystemService(NotificationManager::class.java))
                waitFor("foreground notification") { notifications.activeNotifications.any { it.id == 1 } }
                fun sendAction(title: Int) {
                    fun action() = notifications.activeNotifications.firstOrNull { it.id == 1 }?.notification?.actions
                        ?.singleOrNull { it.title.toString() == context.getString(title) }
                    waitFor("notification action") { action() != null }
                    requireNotNull(action()?.actionIntent).send()
                }
                val previousCommand = app.settings.value?.visitRequest
                sendAction(R.string.invite_now)
                waitFor("notification invitation") { app.settings.value?.visitRequest != previousCommand }
                capture("overlay-invitation")
                sendAction(R.string.overlay_pause)
                waitFor("paused without stopping") { app.serviceActive.value && !device.hasObject(selector) }
                lockAndUnlock()
                assertTrue(Session.status.value.paused && app.serviceActive.value)
                assertFalse(device.wait(Until.hasObject(selector), 1200))
                sendAction(R.string.overlay_resume)
                assertTrue(device.wait(Until.hasObject(selector), 9000))
                sendAction(R.string.overlay_stop)
                waitFor("overlay removed") { !app.serviceActive.value && !device.hasObject(selector) }
                lockAndUnlock()
                assertFalse(device.wait(Until.hasObject(selector), 1200))
                assertFalse(app.serviceActive.value)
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
