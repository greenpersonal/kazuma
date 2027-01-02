package mihon.core.enhancement

import android.content.Context
import android.graphics.Bitmap
import android.os.Process
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs the models that clean up, upscale and redraw pages. Each loads for the first [run] that needs it, on the GPU
 * where that works and on the processor elsewhere.
 */
class ImageEnhancementEngine(private val context: Context) {

    /**
     * What a [run] does to a page. The order is the native code's.
     */
    enum class Step {
        /** Upscales the lines. */
        UPSCALE,

        /** Removes compression marks, then upscales the lines. */
        CLEAN_AND_UPSCALE,

        /** Removes compression marks. */
        CLEAN,

        /** Draws the page again, with one model for colour and another for black and white. */
        REDRAW,

        /** Like [REDRAW], for black and white only. */
        REDRAW_BLACK_AND_WHITE,
    }

    private enum class Processor { GPU, CPU }

    // Both only on the engine's thread
    private var loaded: Processor? = null
    private var preferred = Processor.GPU

    // There while the GPU runs for the first time. Left behind, it says a driver took the app down with it, so the
    // GPU isn't tried again until an update.
    private val gpuTrial = File(context.noBackupFilesDir, "image_enhancement_gpu_trial")
    private var isGpuProven = false

    /**
     * Writes [input], as [step] leaves it and at the size of [output], to [output]. Both are ARGB_8888.
     *
     * Returns false when [input] has transparency, which the models can't keep, or has colour and [step] isn't for it.
     * Cancelling stops it within a fraction of a second, and it only returns once the bitmaps are no longer in use.
     */
    suspend fun run(input: Bitmap, output: Bitmap, step: Step): Boolean = coroutineScope {
        val run = runs.incrementAndGet()
        val canceller = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (isLibraryLoaded) NativeEngine.cancel(run)
            }
        }
        try {
            withContext(engineThread) {
                try {
                    runOnPreferred(run, input, output, step)
                } catch (e: IllegalStateException) {
                    currentCoroutineContext().ensureActive()
                    if (loaded == Processor.CPU) throw e
                    preferred = Processor.CPU
                    runOnPreferred(run, input, output, step)
                }
            }
        } finally {
            canceller.cancel()
        }
    }

    /**
     * Frees the models, until the next [run].
     */
    suspend fun unload() = withContext(engineThread) {
        if (loaded != null) NativeEngine.unload()
        loaded = null
    }

    private fun runOnPreferred(run: Int, input: Bitmap, output: Bitmap, step: Step): Boolean {
        if (preferred == Processor.CPU || isGpuProven) return loadAndRun(run, input, output, step)

        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (gpuTrial.exists() && gpuTrial.readText() == installedAt) {
            preferred = Processor.CPU
            return loadAndRun(run, input, output, step)
        }
        gpuTrial.writeText(installedAt)
        return try {
            loadAndRun(run, input, output, step).also { isGpuProven = it }
        } finally {
            gpuTrial.delete()
        }
    }

    private fun loadAndRun(run: Int, input: Bitmap, output: Bitmap, step: Step): Boolean {
        if (loaded != preferred) {
            loaded = null
            NativeEngine.load(context.assets, gpu = preferred == Processor.GPU)
            isLibraryLoaded = true
            loaded = preferred
        }
        return NativeEngine.run(run, input, output, step.ordinal)
    }

    companion object {
        /** Whether the engine is part of the app on this device. */
        val isSupported: Boolean get() = Process.is64Bit()

        private val runs = AtomicInteger()

        // Cancelling must not be what loads the library
        @Volatile
        private var isLibraryLoaded = false

        // One thread that never ends, as OpenMP aborts the process when the thread that started it has
        private val engineThread = Executors
            .newSingleThreadExecutor { Thread(it, "ImageEnhancement").apply { isDaemon = true } }
            .asCoroutineDispatcher()
    }
}
