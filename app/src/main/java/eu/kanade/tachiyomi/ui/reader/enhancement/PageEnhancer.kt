package eu.kanade.tachiyomi.ui.reader.enhancement

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.ui.reader.enhancement.PageRenderer.Rendering
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.enhancement.ImageEnhancementEngine
import mihon.core.enhancement.ImageEnhancementEngine.Step
import mihon.core.metro.AppCoroutineScope
import mihon.data.cache.ChapterCache
import okio.Buffer
import okio.BufferedSource
import okio.ByteString
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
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
    class Candidate internal constructor(
        internal val image: ByteString,
        internal val plan: EnhancementPlan,
        internal val mode: ImageEnhancement,
        internal val sourceWidth: Int,
    ) {
        internal val key = "${image.sha256().hex()} ${plan.step} ${plan.width} $RENDER_VERSION"
    }

    private val turns = PriorityTurns()

    private class Request {
        val orders = mutableListOf<() -> Int>()
        val status = MutableStateFlow<EnhancementStatus?>(EnhancementStatus.Waiting)
        lateinit var result: Deferred<ByteString?>
    }

    private val requests = mutableMapOf<String, Request>()

    // Until the reader closes
    private val failures = ConcurrentHashMap<String, Int>()
    private val skipped = ConcurrentHashMap<String, SkipReason>()

    /**
     * Looks at [image], without consuming it, and returns what [cached] and [enhance] take, or null when [mode]
     * leaves it as it is, which [status] then says why. [displayWidth] gives the width an image of the given width and
     * height is shown at, or null for its own.
     */
    suspend fun candidate(
        image: BufferedSource,
        mode: ImageEnhancement,
        status: MutableStateFlow<EnhancementStatus?> = MutableStateFlow(null),
        displayWidth: (width: Int, height: Int) -> Int?,
    ): Candidate? {
        if (mode == ImageEnhancement.OFF || !ImageEnhancementEngine.isSupported) {
            status.value = null
            return null
        }
        var skipReason = SkipReason.UNSUPPORTED
        val candidate = withContext(Dispatchers.Default) {
            orNull("measure") {
                val bytes = image.peek().readByteString()
                val size = renderer.measure(bytes) ?: return@orNull null
                val shownWidth = displayWidth(size.width, size.height)
                val plan = mode.plan(size.width, size.height, shownWidth)
                this@PageEnhancer.logcat(LogPriority.INFO) {
                    "${size.width}x${size.height} page shown ${shownWidth ?: size.width} wide with $mode: ${plan?.step ?: "left as it is"}"
                }
                skipReason = when {
                    plan != null -> SkipReason.TOO_LARGE
                    shownWidth == null -> SkipReason.ORIGINAL_SIZE
                    else -> SkipReason.WIDE_ENOUGH
                }
                plan?.takeUnless { it.isTooLarge }?.let { Candidate(bytes, it, mode, size.width) }
            }
        }
        if (candidate == null) status.value = EnhancementStatus.Skipped(skipReason)
        return candidate
    }

    /**
     * The sharper copy of [page] if there's one already.
     */
    suspend fun cached(page: Candidate): ByteString? = orNull("read") {
        val stored = chapterCache.getEnhancedImage(page.key) ?: return@orNull null
        val image = withContext(Dispatchers.Default) { stored.withoutChecksum() }
        if (image == null) chapterCache.removeEnhancedImage(page.key)
        image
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
     * or saves power, and tries again after a failure. Cancelling stops the work. [status] follows
     * along until the copy is made.
     */
    suspend fun enhance(
        page: Candidate,
        status: MutableStateFlow<EnhancementStatus?> = MutableStateFlow(null),
        order: () -> Int,
    ): ByteString? = coroutineScope {
        val request = synchronized(requests) {
            requests.getOrPut(page.key) {
                Request().also { shared ->
                    shared.result = scope.async(start = CoroutineStart.LAZY) {
                        process(page, shared.status) {
                            val orders = synchronized(requests) { shared.orders.toList() }
                            orders.minOfOrNull { it() } ?: Int.MAX_VALUE
                        }
                    }
                }
            }.also { it.orders.add(order) }
        }
        val observer = launch { request.status.collect { status.value = it } }
        try {
            request.result.await()
        } finally {
            observer.cancel()
            status.value = request.status.value
            val last = synchronized(requests) {
                request.orders.remove(order)
                if (request.orders.isEmpty()) requests.remove(page.key) else null
            }
            if (last != null && !last.result.isCompleted) {
                last.result.cancel()
                status.value = EnhancementStatus.Waiting
            }
        }
    }

    private suspend fun process(
        page: Candidate,
        status: MutableStateFlow<EnhancementStatus?>,
        order: () -> Int,
    ): ByteString? {
        while (true) {
            cached(page)?.let { return it }
            skipped[page.key]?.let {
                status.value = EnhancementStatus.Skipped(it)
                return null
            }
            if (failures.getOrDefault(page.key, 0) >= MAX_FAILURES) {
                status.value = EnhancementStatus.Failed
                return null
            }
            status.value = EnhancementStatus.Waiting

            val asked = TimeSource.Monotonic.markNow()
            val outcome = turns.withTurn(order, { renderer.isNearlyDone }) { make(page, asked, status) }
            when (outcome) {
                is Outcome.Made -> return outcome.image
                is Outcome.Skipped -> skipped[page.key] = outcome.reason
                Outcome.Failed -> {
                    val count = failures.merge(page.key, 1, Int::plus) ?: 1
                    if (count < MAX_FAILURES) status.value = EnhancementStatus.Retrying
                }
                Outcome.NoMemory -> status.value = EnhancementStatus.Paused(PauseReason.SHORT_MEMORY)
            }
            val isFinal = outcome is Outcome.Skipped || failures.getOrDefault(page.key, 0) >= MAX_FAILURES
            if (!isFinal) delay(RETRY_INTERVAL)
        }
    }

    /**
     * Rests while the reader moves, which would stutter otherwise. To be called all along the movement: the work goes on
     * shortly after the last call. One that starts only after [delay] can be told ahead.
     */
    fun holdForMovement(delay: Duration = Duration.ZERO) = renderer.hold(delay + MOVEMENT_HOLD)

    /**
     * Rests after a touch, as it may start a movement. A tap turns the page only once no second tap can follow.
     */
    fun holdForTouch() = renderer.hold(TOUCH_HOLD)

    /**
     * Frees the models once the work at hand is done. The next page loads them again.
     */
    fun release() {
        failures.clear()
        skipped.clear()
        scope.launch {
            turns.withTurn(priority = { Int.MAX_VALUE }) {
                val _ = orNull("release") { renderer.release() }
            }
        }
    }

    private sealed interface Outcome {
        class Made(val image: ByteString) : Outcome
        data class Skipped(val reason: SkipReason) : Outcome
        data object Failed : Outcome
        data object NoMemory : Outcome
    }

    private suspend fun make(
        page: Candidate,
        asked: TimeMark,
        status: MutableStateFlow<EnhancementStatus?>,
    ): Outcome {
        val started = TimeSource.Monotonic.markNow()
        try {
            return makeOnceSpared(page, asked, status)
        } catch (e: CancellationException) {
            logcat(LogPriority.INFO) { "Enhancement cancelled after ${started.elapsedNow()} at ${status.value}" }
            status.value = EnhancementStatus.Waiting
            throw e
        }
    }

    private suspend fun makeOnceSpared(
        page: Candidate,
        asked: TimeMark,
        status: MutableStateFlow<EnhancementStatus?>,
    ): Outcome {
        while (true) {
            while (true) {
                val reason = conditions.pauseReason ?: break
                status.value = EnhancementStatus.Paused(reason)
                delay(RECHECK_INTERVAL)
            }

            status.value = EnhancementStatus.Working
            val waited = asked.elapsedNow()
            val shouldStop = { conditions.pauseReason != null && !renderer.isNearlyDone }
            val outcome = runUntil(CONDITIONS_INTERVAL, shouldStop) {
                coroutineScope {
                    val monitor = launch {
                        delay(2.seconds)
                        while (true) {
                            val fraction = renderer.progress
                            if (fraction > 0f) status.value = EnhancementStatus.Progress(fraction.coerceAtMost(1f))
                            delay(250)
                        }
                    }
                    try {
                        render(page)
                    } finally {
                        monitor.cancel()
                    }
                }
            } ?: continue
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
                val _ = orNull("store") {
                    val stored = withContext(Dispatchers.Default) { rendering.image.withChecksum() }
                    chapterCache.putEnhancedImage(page.key, stored)
                }
                Outcome.Made(rendering.image)
            }
            is Rendering.Skipped -> Outcome.Skipped(rendering.reason)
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
private const val RENDER_VERSION = 4

private const val BITMAPS = 2
private const val BYTES_PER_PIXEL = 4

// The engine works on this many rows of the copy at a time, in about ten planes of floats
private const val WORK_ROWS = 3600
private const val WORK_BYTES_PER_PIXEL = 40L

// What the redrawing models take on top of the others
private const val REDRAW_BYTES = 200L * 1024 * 1024

private val RECHECK_INTERVAL = 10.seconds

private val CONDITIONS_INTERVAL = 2.seconds

// Bridges the frames of a movement
private val MOVEMENT_HOLD = 150.milliseconds

// Longer than the system waits for a second tap
private val TOUCH_HOLD = 400.milliseconds

private val RETRY_INTERVAL = 30.seconds

private const val MAX_FAILURES = 3

// A damaged image can still decode, into a garbled page
internal fun ByteString.withChecksum(): ByteString = Buffer().write(sha256()).write(this).readByteString()

private fun ByteString.withoutChecksum(): ByteString? {
    if (size < CHECKSUM_BYTES) return null
    return substring(CHECKSUM_BYTES).takeIf { it.sha256() == substring(0, CHECKSUM_BYTES) }
}

private const val CHECKSUM_BYTES = 32
