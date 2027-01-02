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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration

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

    /**
     * How a [run] ended, in the native code's order.
     */
    enum class Result {
        DONE,

        /** Nothing was made, as the page has see-through pixels, which the models can't keep. */
        TRANSPARENT,

        /** Nothing was made, as the page has colour and the step isn't for it. */
        COLOUR,
    }

    private enum class Processor { GPU, CPU }

    // Both only on the engine's thread
    private var loaded: Processor? = null
    private var preferred = Processor.GPU

    private val gpuTrial = GpuTrial(context)
    private var isGpuProven = false

    /**
     * Writes [input], as [step] leaves it and at the size of [output], to [output]. Both are ARGB_8888.
     *
     * Cancelling stops it within a fraction of a second, and it only returns once the bitmaps are no longer in use.
     */
    suspend fun run(input: Bitmap, output: Bitmap, step: Step): Result = coroutineScope {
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
     * How much of the last [run] is done, from 0 to 1.
     */
    val progress: Float get() = if (isLibraryLoaded) NativeEngine.progress() else 0f

    /**
     * Rests for [duration] once the tile at hand is done, to leave the GPU to whatever is drawn meanwhile. Then goes on
     * from there. Holds don't add up: the one that ends last counts.
     */
    fun hold(duration: Duration) {
        if (isLibraryLoaded) NativeEngine.hold(duration.inWholeMilliseconds.toInt())
    }

    /**
     * Frees the models, until the next [run].
     */
    suspend fun unload() = withContext(engineThread) {
        if (loaded != null) NativeEngine.unload()
        loaded = null
    }

    private fun runOnPreferred(run: Int, input: Bitmap, output: Bitmap, step: Step): Result {
        if (preferred == Processor.CPU || isGpuProven) return loadAndRun(run, input, output, step)

        if (!gpuTrial.start()) {
            preferred = Processor.CPU
            return loadAndRun(run, input, output, step)
        }
        return try {
            loadAndRun(run, input, output, step).also { isGpuProven = it == Result.DONE }
        } finally {
            gpuTrial.end()
        }
    }

    private fun loadAndRun(run: Int, input: Bitmap, output: Bitmap, step: Step): Result {
        if (loaded != preferred) {
            loaded = null
            NativeEngine.load(context.assets, gpu = preferred == Processor.GPU)
            isLibraryLoaded = true
            loaded = preferred
        }
        return Result.entries[NativeEngine.run(run, input, output, step.ordinal)]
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
