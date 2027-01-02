package eu.kanade.tachiyomi.ui.reader.enhancement

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.ui.reader.enhancement.PageRenderer.Rendering
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.enhancement.ImageEnhancementEngine
import mihon.core.enhancement.ImageEnhancementEngine.Step
import mihon.core.metro.AppCoroutineScope
import mihon.data.cache.ChapterCache
import okio.BufferedSource
import okio.ByteString
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Makes sharper copies of pages for the readers to show in place of the originals, which stay as they are on disk.
 *
 * Works on one page at a time. A page it can't or shouldn't enhance gives null, and the reader keeps the original.
 */
@Inject
@SingleIn(AppScope::class)
class PageEnhancer(
    private val renderer: PageRenderer,
    private val conditions: DeviceConditions,
    private val chapterCache: ChapterCache,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    /**
     * A page worth enhancing. The [key] has what its copy depends on: the image, the mode's step and the width.
     */
    class Candidate internal constructor(internal val image: ByteString, internal val plan: EnhancementPlan) {
        internal val key = "${image.sha256().hex()} ${plan.step} ${plan.width} $RENDER_VERSION"
    }

    private val turns = PriorityTurns()

    // Until the reader closes
    private val failures = ConcurrentHashMap<String, Int>()
    private val skippedKeys = ConcurrentHashMap.newKeySet<String>()

    /**
     * Looks at [image], without consuming it, and returns what [cached] and [enhance] take, or null when [mode]
     * leaves it as it is. [displayWidth] gives the width an image of the given width and height is shown at, or null
     * for its own.
     */
    suspend fun candidate(
        image: BufferedSource,
        mode: ImageEnhancement,
        displayWidth: (width: Int, height: Int) -> Int?,
    ): Candidate? {
        if (mode == ImageEnhancement.OFF || !ImageEnhancementEngine.isSupported) return null
        return withContext(Dispatchers.Default) {
            orNull("measure") {
                val bytes = image.peek().readByteString()
                val size = renderer.measure(bytes) ?: return@orNull null
                val shownWidth = displayWidth(size.width, size.height)
                val plan = mode.plan(size.width, size.height, shownWidth)
                this@PageEnhancer.logcat(LogPriority.INFO) {
                    "${size.width}x${size.height} page shown ${shownWidth ?: size.width} wide with $mode: ${plan?.step ?: "left as it is"}"
                }
                plan?.let { Candidate(bytes, it) }
            }
        }
    }

    /**
     * The sharper copy of [page] if there's one already.
     */
    suspend fun cached(page: Candidate): ByteString? = orNull("read") {
        val image = chapterCache.getEnhancedImage(page.key) ?: return@orNull null
        val size = orNull("measure") { renderer.measure(image) }
        if (size?.width == page.plan.width && size.height == page.plan.height) {
            image
        } else {
            chapterCache.removeEnhancedImage(page.key)
            null
        }
    }

    /**
     * Forgets the sharper copy of [page], which couldn't be shown.
     */
    fun discard(page: Candidate) {
        failures.merge(page.key, 1, Int::plus)
        scope.launch { chapterCache.removeEnhancedImage(page.key) }
    }

    /**
     * The sharper copy of [page], made when it's its turn by [order], the lowest first. Waits while the device is hot
     * or saves power, and tries again after a failure. Cancelling stops the work.
     */
    suspend fun enhance(page: Candidate, order: () -> Int): ByteString? {
        while (true) {
            cached(page)?.let { return it }
            if (page.key in skippedKeys || failures.getOrDefault(page.key, 0) >= MAX_FAILURES) return null

            val asked = TimeSource.Monotonic.markNow()
            val outcome = turns.withTurn(order, { renderer.isNearlyDone }) { make(page, asked) }
            when (outcome) {
                is Outcome.Made -> return outcome.image
                Outcome.Skipped -> skippedKeys += page.key
                Outcome.Failed -> failures.merge(page.key, 1, Int::plus)
                Outcome.NoMemory -> Unit
            }
            if (outcome != Outcome.Skipped) delay(RETRY_INTERVAL)
        }
    }

    /**
     * Frees the models once the work at hand is done. The next page loads them again.
     */
    fun release() {
        failures.clear()
        skippedKeys.clear()
        scope.launch {
            turns.withTurn(priority = { Int.MAX_VALUE }) {
                val _ = orNull("release") { renderer.release() }
            }
        }
    }

    private sealed interface Outcome {
        class Made(val image: ByteString) : Outcome
        data object Skipped : Outcome
        data object Failed : Outcome
        data object NoMemory : Outcome
    }

    private suspend fun make(page: Candidate, asked: TimeMark): Outcome {
        while (true) {
            while (conditions.isSavingPowerOrHot) delay(RECHECK_INTERVAL)
            // Made for another caller in the meantime
            cached(page)?.let { return Outcome.Made(it) }

            val waited = asked.elapsedNow()
            val shouldStop = { conditions.isSavingPowerOrHot && !renderer.isNearlyDone }
            val outcome = runUntil(CONDITIONS_INTERVAL, shouldStop) { render(page) } ?: continue
            logcat(LogPriority.INFO) {
                val result = if (outcome is Outcome.Made) "made" else "not made: $outcome"
                "${page.plan.width}x${page.plan.height} copy $result in ${asked.elapsedNow() - waited} after waiting $waited"
            }
            return outcome
        }
    }

    private suspend fun render(page: Candidate): Outcome {
        val bitmapBytes = BITMAPS * page.plan.width.toLong() * page.plan.height * BYTES_PER_PIXEL
        val isRedrawn = page.plan.step == Step.REDRAW || page.plan.step == Step.REDRAW_BLACK_AND_WHITE
        val redrawBytes = if (isRedrawn) REDRAW_BYTES else 0
        val workBytes = WORK_BYTES_PER_PIXEL * page.plan.width * min(page.plan.height, WORK_ROWS)
        if (!conditions.hasMemoryFor(bitmapBytes + redrawBytes + workBytes)) return Outcome.NoMemory

        return when (val rendering = orNull("enhance") { renderer.render(page.image, page.plan) }) {
            is Rendering.Done -> {
                val _ = orNull("store") { chapterCache.putEnhancedImage(page.key, rendering.image) }
                Outcome.Made(rendering.image)
            }
            is Rendering.Skipped -> Outcome.Skipped
            null -> Outcome.Failed
        }
    }

    private suspend inline fun <T> orNull(action: String, block: suspend () -> T): T? {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't $action page" }
            null
        } catch (e: OutOfMemoryError) {
            logcat(LogPriority.WARN, e) { "No memory to $action page" }
            null
        } catch (e: LinkageError) {
            logcat(LogPriority.WARN, e) { "No engine to $action page" }
            null
        }
    }
}

// Part of the key, so pages made by an older engine aren't used
private const val RENDER_VERSION = 2

private const val BITMAPS = 2
private const val BYTES_PER_PIXEL = 4

// The engine works on this many rows of the copy at a time, in about ten planes of floats
private const val WORK_ROWS = 3600
private const val WORK_BYTES_PER_PIXEL = 40L

// What the redrawing models take on top of the others
private const val REDRAW_BYTES = 200L * 1024 * 1024

private val RECHECK_INTERVAL = 10.seconds

private val CONDITIONS_INTERVAL = 2.seconds

private val RETRY_INTERVAL = 30.seconds

private const val MAX_FAILURES = 3
