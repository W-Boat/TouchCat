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
