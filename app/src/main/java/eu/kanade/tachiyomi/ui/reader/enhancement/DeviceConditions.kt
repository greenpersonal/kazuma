package eu.kanade.tachiyomi.ui.reader.enhancement

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.core.content.getSystemService
import dev.zacsweers.metro.Inject

/**
 * Whether the device can spare the work of enhancing pages.
 */
@Inject
class DeviceConditions(context: Context) {

    private val powerManager = context.getSystemService<PowerManager>()

    private val activityManager = context.getSystemService<ActivityManager>()

    val isSavingPowerOrHot: Boolean
        get() {
            val manager = powerManager ?: return false
            val isHot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                manager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
            return isHot || manager.isPowerSaveMode
        }

    /**
     * Whether there's memory for [bitmapBytes] and the models' own, without the system having to close other apps.
     */
    fun hasMemoryFor(bitmapBytes: Long): Boolean {
        val memory = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memory) ?: return true
        return !memory.lowMemory && memory.availMem - memory.threshold > bitmapBytes + MODEL_BYTES
    }
}

private const val MODEL_BYTES = 300L * 1024 * 1024
