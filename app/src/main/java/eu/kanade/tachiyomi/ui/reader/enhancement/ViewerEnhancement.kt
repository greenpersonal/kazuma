package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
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

    suspend fun candidate(image: BufferedSource): PageEnhancer.Candidate? = enhancer.candidate(
        image,
        mode,
        displayWidth,
    )

    suspend fun cached(candidate: PageEnhancer.Candidate): ByteString? = enhancer.cached(candidate)

    fun discard(candidate: PageEnhancer.Candidate) = enhancer.discard(candidate)

    /**
     * The [copy] made of [candidate], for showing in a [ReaderPageImageView].
     */
    fun forView(candidate: PageEnhancer.Candidate, copy: ByteString) =
        ReaderPageImageView.Enhanced(copy, candidate.image) { discard(candidate) }

    suspend fun enhance(candidate: PageEnhancer.Candidate, page: ReaderPage): ByteString? {
        return enhancer.enhance(candidate) {
            val chapters = activity.viewModel.state.value.viewerChapters
            chapters?.readingOrder(page, currentPage()) ?: 0
        }
    }
}
