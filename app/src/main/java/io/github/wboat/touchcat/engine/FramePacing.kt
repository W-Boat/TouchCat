package io.github.wboat.touchcat.engine

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

internal object FrameStats {
    @Volatile var fps = 0
    @Volatile var targetFps = 0
}

/** Read the OS power signals infrequently, off the UI thread. No polling when the surface is closed. */
internal class FramePacing(context: Context) {
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var checkAt = 0L
    private var cap = 240

    fun limit(now: Long): Int {
        if (now < checkAt) return cap
        checkAt = now + 5000
        cap = runCatching {
            val thermal = if (Build.VERSION.SDK_INT >= 29) power?.currentThermalStatus ?: 0 else 0
            val level = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            when {
                thermal >= 4 -> 10
                thermal >= 3 -> 20
                thermal >= 2 || power?.isPowerSaveMode == true || (level in 0..15 && battery?.isCharging == false) -> 30
                else -> 240
            }
        }.getOrDefault(60)
        return cap
    }
}
