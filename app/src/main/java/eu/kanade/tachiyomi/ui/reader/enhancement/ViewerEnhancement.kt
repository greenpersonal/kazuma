package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import eu.kanade.tachiyomi.util.view.isVisibleOnScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import mihon.app.di.appGraph
import okio.BufferedSource
import okio.ByteString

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
     * Whether the pages on screen are shown as they were, to compare them with their sharper copies.
     */
    val showsOriginal = MutableStateFlow(false)

    suspend fun candidate(image: BufferedSource, page: ReaderPage): PageEnhancer.Candidate? = enhancer.candidate(
        image,
        mode,
        page.enhancementStatus,
        displayWidth,
    )

    suspend fun cached(candidate: PageEnhancer.Candidate): ByteString? = enhancer.cached(candidate)

    /**
     * Says that [page] is shown as the copy made of [candidate].
     */
    fun onShown(candidate: PageEnhancer.Candidate, page: ReaderPage) {
        page.enhancementStatus.value = EnhancementStatus.Enhanced(candidate.mode)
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
        onShown(candidate, page)
        val enhanced = ReaderPageImageView.Enhanced(copy, candidate.image) { discard(candidate, page) }
        show(enhanced)
        showsOriginal.collectLatest {
            if (it && view.isVisibleOnScreen()) view.showOriginal(enhanced, config)
        }
    }

    suspend fun enhance(candidate: PageEnhancer.Candidate, page: ReaderPage): ByteString? {
        return enhancer.enhance(candidate, page.enhancementStatus) {
            val chapters = activity.viewModel.state.value.viewerChapters
            chapters?.readingOrder(page, currentPage()) ?: 0
        }
    }
}
