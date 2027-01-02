package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import eu.kanade.tachiyomi.util.view.isVisibleOnScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import mihon.app.di.appGraph
import okio.BufferedSource
import okio.ByteString
import kotlin.math.roundToInt
import kotlin.time.Duration

/**
 * The [PageEnhancer] as a viewer uses it: with the mode set now, pages nearest to [currentPage] first and images to
 * suit the width [displayWidth] says the viewer shows them at, null being their own.
 */
class ViewerEnhancement(
    private val activity: ReaderActivity,
    private val currentPage: () -> ReaderPage?,
    private val displayWidth: (width: Int, height: Int) -> Int?,
) {

    private val enhancer = activity.appGraph.pageEnhancer

    val isOn: Boolean
        get() = mode != ImageEnhancement.OFF

    private val mode: ImageEnhancement
        get() = activity.settingsViewModel.general.value.imageEnhancement

    /**
     * What the reader requested. The page status tracks the actual image.
     */
    val originalRequested = MutableStateFlow(false)

    suspend fun candidate(image: BufferedSource, page: ReaderPage): PageEnhancer.Candidate? {
        page.enhancementStatus.value = EnhancementStatus.Waiting
        page.enhancementZoom.value = 1f
        return enhancer.candidate(image, mode, page.enhancementStatus, displayWidth)
    }

    suspend fun prefetch(image: BufferedSource, page: ReaderPage) {
        val candidate = enhancer.candidate(image, mode, displayWidth = displayWidth) ?: return
        val _ = enhancer.enhance(candidate) { priority(page) }
    }

    suspend fun copyForDisplay(
        page: ReaderPage,
        initial: PageEnhancer.Candidate?,
        cached: ByteString?,
        reload: suspend () -> BufferedSource?,
    ): Pair<PageEnhancer.Candidate, ByteString>? {
        var candidate = initial
        var zoom = 1f
        while (isOn) {
            if (candidate != null) {
                val copy = cached ?: enhance(candidate, page)
                if (copy != null) return candidate to copy
            }
            val skipped = page.enhancementStatus.value as? EnhancementStatus.Skipped ?: return null
            if (!skipped.canOverride) return null
            zoom = page.enhancementZoom.first { it > zoom }
            page.enhancementZoom.value = 1f
            try {
                val source = reload() ?: return null
                candidate = enhancer.candidate(source, mode, page.enhancementStatus) { width, height ->
                    if (zoom == Float.POSITIVE_INFINITY) {
                        width * 2
                    } else {
                        ((displayWidth(width, height) ?: width) * zoom).roundToInt()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                page.enhancementStatus.value = EnhancementStatus.Failed
                return null
            }
        }
        return null
    }

    suspend fun cached(candidate: PageEnhancer.Candidate): ByteString? = enhancer.cached(candidate)

    /**
     * Says that [page] is shown as the copy made of [candidate].
     */
    fun onShown(candidate: PageEnhancer.Candidate, page: ReaderPage) {
        page.enhancementStatus.value = EnhancementStatus.Enhanced(candidate.mode, candidate.plan.step)
    }

    /**
     * Forgets the copy made of [candidate], which couldn't be shown for [page].
     */
    fun discard(candidate: PageEnhancer.Candidate, page: ReaderPage) {
        page.enhancementStatus.value = EnhancementStatus.Failed
        enhancer.discard(candidate)
    }

    /**
     * Shows the [copy] made of [candidate] with [show], and then the page as it was for as long as the reader wants to
     * compare the two. Doesn't return.
     */
    suspend fun showIn(
        view: ReaderPageImageView,
        candidate: PageEnhancer.Candidate,
        copy: ByteString,
        page: ReaderPage,
        config: ReaderPageImageView.Config,
        show: suspend (ReaderPageImageView.Enhanced) -> Unit,
    ) {
        val enhanced = page.awaitReplacement(candidate, copy, show) { enhancer.discard(candidate) } ?: return
        originalRequested.collectLatest { wanted ->
            if (wanted && view.isVisibleOnScreen()) {
                page.compareOriginal(originalRequested) { onShown ->
                    view.showOriginal(enhanced, config, onShown)
                }
            }
        }
    }

    /**
     * To be called for every step of a scroll, page turn or zoom, and ahead of one that starts after [delay].
     */
    fun onMovement(delay: Duration = Duration.ZERO) = enhancer.holdForMovement(delay)

    private suspend fun enhance(candidate: PageEnhancer.Candidate, page: ReaderPage): ByteString? {
        return enhancer.enhance(candidate, page.enhancementStatus) { priority(page) }
    }

    private fun priority(page: ReaderPage): Int {
        val chapters = activity.viewModel.state.value.viewerChapters
        return chapters?.readingOrder(page, currentPage()) ?: 0
    }
}

internal fun ReaderPage.compared(original: Boolean) {
    enhancementStatus.update { status ->
        if (status is EnhancementStatus.Enhanced) status.copy(original = original) else status
    }
}

internal suspend fun ReaderPage.awaitReplacement(
    candidate: PageEnhancer.Candidate,
    copy: ByteString,
    show: suspend (ReaderPageImageView.Enhanced) -> Unit,
    discard: () -> Unit,
): ReaderPageImageView.Enhanced? {
    enhancementStatus.value = EnhancementStatus.Working
    val ready = CompletableDeferred<Boolean>()
    val enhanced = ReaderPageImageView.Enhanced(copy, candidate.image, { ready.complete(true) }) {
        enhancementStatus.value = EnhancementStatus.Failed
        ready.complete(false)
        discard()
    }
    show(enhanced)
    if (!ready.await()) return null
    val displayed = EnhancementStatus.Enhanced(candidate.mode, candidate.plan.step)
    return enhanced.takeIf { enhancementStatus.compareAndSet(EnhancementStatus.Working, displayed) }
}

internal suspend fun ReaderPage.compareOriginal(
    requested: MutableStateFlow<Boolean>,
    show: suspend (onShown: () -> Unit) -> Unit,
) {
    if (enhancementStatus.value !is EnhancementStatus.Enhanced) return
    try {
        show { compared(true) }
        requested.value = false
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        requested.value = false
    } catch (_: OutOfMemoryError) {
        requested.value = false
    } finally {
        compared(false)
    }
}
