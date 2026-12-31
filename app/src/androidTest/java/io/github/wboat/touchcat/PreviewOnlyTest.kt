package io.github.wboat.touchcat

import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a clean CI device before granting SYSTEM_ALERT_WINDOW. */
@RunWith(AndroidJUnit4::class)
class PreviewOnlyTest {
    @Test fun previewWorksWithoutSpecialAccess() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val output = File(context.getExternalFilesDir(null), "test-output").apply { mkdirs() }
        val app = context.applicationContext as TouchCatApp
        assertFalse(Settings.canDrawOverlays(context))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val label = By.text(context.getString(R.string.settings_overlay))
            assertTrue(device.wait(Until.hasObject(label), 10000))
            assertFalse(app.serviceActive.value)
            fun text(id: Int) = By.text(context.getString(id))
            fun capture(name: String) {
                device.waitForIdle(1200)
                SystemClock.sleep(350)
                assertTrue(device.takeScreenshot(File(output, "$name.png")))
            }
            requireNotNull(device.findObject(label)).click()
            assertTrue(device.wait(Until.hasObject(text(R.string.setup_start)), 8000))
            capture("overlay-setup")
            assertTrue(device.hasObject(text(R.string.setup_overlay_needed)))
            assertTrue(device.hasObject(text(R.string.setup_notifications)))
            assertTrue(device.hasObject(text(R.string.battery_settings)))
            assertFalse(device.hasObject(text(R.string.setup_accessibility)))
            requireNotNull(device.findObject(text(R.string.setup_start))).click()
            val lock = text(R.string.setup_lock)
            if (!device.hasObject(lock)) {
                val x = device.displayWidth / 2
                device.swipe(x, device.displayHeight * 3 / 4, x, device.displayHeight / 3, 24)
            }
            requireNotNull(device.wait(Until.findObject(lock), 6000)).click()
            val recents = text(R.string.setup_show_recents)
            assertTrue(device.wait(Until.hasObject(recents), 8000))
            capture("lock-help")
            device.pressBack()
            assertTrue(device.wait(Until.gone(recents), 6000))
            assertTrue(device.wait(Until.hasObject(text(R.string.setup_start)), 6000))
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(label), 8000))
            assertFalse(app.serviceActive.value)
            assertFalse(Settings.canDrawOverlays(context))
            scenario.onActivity { app.change(savedSettings) }
            try {
                device.setOrientationLeft()
                assertTrue(device.wait(Until.hasObject(label), 8000))
                SystemClock.sleep(900)
                assertTrue(device.displayWidth > device.displayHeight)
                assertTrue(device.takeScreenshot(File(output, "landscape.png")))
                if (Build.VERSION.SDK_INT >= 30) {
                    device.executeShellCommand("cmd uimode night yes")
                    SystemClock.sleep(1100)
                    scenario.onActivity {
                        val mask = it.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                        assertTrue(mask == Configuration.UI_MODE_NIGHT_YES)
                    }
                    assertTrue(device.takeScreenshot(File(output, "night.png")))
                }
            } finally {
                if (Build.VERSION.SDK_INT >= 30) device.executeShellCommand("cmd uimode night no")
                device.setOrientationNatural()
                device.unfreezeRotation()
            }
            assertFalse(app.serviceActive.value)
        }
    }
}

private val savedSettings = CatSettings(coat = 16, size = 132.75f, toy = 11, yarn = false, funEnabled = false,
    visits = VisitSettings(mode = VisitMode.MANUAL, limit = 3, relay = false, stay = true)
        .withFriend(0, FriendLook(13)).withFriend(2, FriendLook(17, PetStyle().wear(0, 105)))
        .withFriend(3, FriendLook(13, PetStyle(eyeScale = 1.2f))),
    style = PetStyle(gear = listOf(101, 0, 0, 130, 0, 0, 0, 0), hero = 6, eyeColor = 0x0046cb,
        earScale = 1.16f, headScale = 1.1f, pattern = 3), voiceVolume = 40, actionVolume = 56,
    sounds = true, volume = 27, blankTap = true, powerSaving = true, scene = 2, followDebug = true, reactions = 7,
    showCursor = true, drawWhenCovered = true, windowOpacity = 40, scrollOpacity = 58, wallpaperOpacity = 78, playOpacity = 91)

/** CI force-stops the process between PreviewOnlyTest and this check. */
@RunWith(AndroidJUnit4::class)
class ColdStartTest {
    @Test fun preferencesSurviveButServiceStaysOff() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TouchCatApp
        val restored = runBlocking { withTimeout(8000) { app.settings.filterNotNull().first() } }
        assertEquals(savedSettings, restored)
        assertFalse(app.serviceActive.value)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { app.change(CatSettings()) }
        }
    }
}
