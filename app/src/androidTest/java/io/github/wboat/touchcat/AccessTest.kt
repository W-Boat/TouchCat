package io.github.wboat.touchcat

import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.wboat.touchcat.access.Connection
import io.github.wboat.touchcat.access.ShizukuAccess
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val app = context.applicationContext as TouchCatApp
    private val device = UiDevice.getInstance(inst)
    private val output = File(context.getExternalFilesDir(null), "test-output").apply { mkdirs() }

    private fun requireTestDevice() {
        check(InstrumentationRegistry.getArguments().getString("touchcatTestAvd") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
    }

    private fun selector(id: Int) = when (id) {
        R.string.access_grant_overlay, R.string.access_grant_notifications, R.string.access_check,
        android.R.string.cancel -> By.desc(context.getString(id))
        else -> By.text(context.getString(id))
    }

    private fun click(id: Int) {
        val text = context.getString(id)
        requireNotNull(device.wait(Until.findObject(selector(id)), 10_000)) { "Missing control $text" }.click()
    }

    private fun see(id: Int) {
        val text = context.getString(id)
        assertTrue("Missing status $text", device.wait(Until.hasObject(selector(id)), 15_000))
    }

    private fun capture(name: String) {
        device.waitForIdle(1200)
        SystemClock.sleep(350)
        assertTrue(device.takeScreenshot(File(output, "$name.png")))
    }

    @Test fun optionalAccessOnStockDevice() {
        requireTestDevice()
        assertFalse(Settings.canDrawOverlays(context))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            click(R.string.nav_settings)
            click(R.string.access_title)
            see(R.string.access_shizuku_offline)
            capture("permissions")
            click(R.string.access_root)
            see(R.string.access_grant_overlay)
            capture("root-options")
            click(R.string.access_check)
            val deadline = SystemClock.elapsedRealtime() + 12_000
            while (!device.hasObject(By.text(context.getString(R.string.access_no_su))) &&
                !device.hasObject(By.text(context.getString(R.string.access_denied)))) {
                check(SystemClock.elapsedRealtime() < deadline) { "Expected unprivileged AVD" }
                SystemClock.sleep(200)
            }
            scenario.recreate()
            see(R.string.access_shizuku_offline)
            click(R.string.access_shizuku)
            click(android.R.string.cancel)
            assertTrue(device.wait(Until.gone(selector(android.R.string.cancel)), 8_000))
            see(R.string.access_root)
            see(R.string.access_shizuku_offline)
            assertFalse(Settings.canDrawOverlays(context))
            assertFalse(app.serviceActive.value)
        }
    }

    /** The CI script installs the official manager on a disposable Android 15 AVD. */
    @Test fun shizukuGrantsOnlyTheChosenPermission() {
        requireTestDevice()
        val notificationManager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        assertFalse(notificationManager.areNotificationsEnabled())
        assertFalse(Settings.canDrawOverlays(context))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            click(R.string.nav_settings)
            click(R.string.access_title)
            see(R.string.access_shizuku_ask)
            click(R.string.access_shizuku)
            click(R.string.access_grant_overlay)
            respondToManager("button3")
            see(R.string.access_denied)
            assertFalse(Settings.canDrawOverlays(context))
            click(R.string.access_shizuku)
            click(R.string.access_grant_overlay)
            respondToManager("button1")
            see(R.string.access_applied)
            assertEquals(Connection.ADB, ShizukuAccess.connection())
            assertTrue(Settings.canDrawOverlays(context))
            assertFalse(notificationManager.areNotificationsEnabled())
            click(R.string.access_shizuku)
            see(R.string.access_grant_notifications)
            assertFalse(device.hasObject(selector(R.string.access_grant_overlay)))
            click(R.string.access_grant_notifications)
            see(R.string.access_applied)
            assertTrue(notificationManager.areNotificationsEnabled())
            assertFalse(app.serviceActive.value)
            capture("shizuku-allowed")
            device.executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW ignore")
            scenario.recreate()
            see(R.string.access_off)
            assertFalse(Settings.canDrawOverlays(context))
            assertTrue(notificationManager.areNotificationsEnabled())
        }
    }

    private fun respondToManager(button: String) {
        val manager = "moe.shizuku.privileged.api"
        val control = By.pkg(manager).res("android", button)
        val action = requireNotNull(device.wait(Until.findObject(control), 12_000)) { "No Shizuku confirmation" }
        assertTrue(device.hasObject(By.pkg(manager).textContains(context.getString(R.string.app_name))))
        action.click()
    }
}
