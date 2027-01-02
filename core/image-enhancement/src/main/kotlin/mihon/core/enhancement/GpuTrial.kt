package mihon.core.enhancement

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.system.OsConstants
import java.io.File

/**
 * Remembers in [file] that the GPU is being tried, so that a driver taking the app down with it is known the next time.
 * The GPU isn't tried again then until the app is updated, which changes [installedAt].
 *
 * [exitSince] tells how the app ended after a time. Ended by the user or the system, the GPU gets another chance.
 */
internal class GpuTrial(
    private val file: File,
    private val installedAt: () -> Long,
    private val exitSince: (Long) -> Exit,
) {

    /** How the app ended. The [strikes] of trials without a success in between add up. */
    enum class Exit(val strikes: Int) {
        CRASHED(MAX_STRIKES),
        UNKNOWN(2),
        ENDED(1),
    }

    constructor(context: Context) : this(
        file = File(context.noBackupFilesDir, "image_enhancement_gpu_trial"),
        installedAt = { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime },
        exitSince = { context.exitSince(it) },
    )

    /**
     * Returns whether to go on with the GPU. If so, [end] has to follow.
     */
    fun start(): Boolean {
        val strikes = strikes()
        file.writeText("${installedAt()} $strikes")
        return strikes < MAX_STRIKES
    }

    fun end() {
        val _ = file.delete()
    }

    private fun strikes(): Int {
        if (!file.exists()) return 0
        val (updatedAt, strikes) = file.readText().split(' ').mapNotNull { it.toLongOrNull() }
            .takeIf { it.size == 2 } ?: return 0
        return when {
            updatedAt != installedAt() -> 0
            strikes >= MAX_STRIKES -> MAX_STRIKES
            else -> strikes.toInt() + exitSince(file.lastModified()).strikes
        }
    }
}

private const val MAX_STRIKES = 3

private fun Context.exitSince(time: Long): GpuTrial.Exit {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return GpuTrial.Exit.UNKNOWN
    val exit = getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(null, 0, 0)
        .lastOrNull { it.processName == packageName && it.timestamp >= time }
        ?: return GpuTrial.Exit.UNKNOWN
    return when (exit.reason) {
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        -> GpuTrial.Exit.CRASHED
        ApplicationExitInfo.REASON_SIGNALED -> {
            if (exit.status == OsConstants.SIGKILL) GpuTrial.Exit.ENDED else GpuTrial.Exit.CRASHED
        }
        else -> GpuTrial.Exit.ENDED
    }
}
