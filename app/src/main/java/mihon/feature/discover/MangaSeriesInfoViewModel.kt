package mihon.feature.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.discover.interactor.GetMangaSeriesInfo
import mihon.domain.discover.model.OwnSeriesReview
import mihon.domain.discover.model.SeriesReview
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaTracker

@AssistedInject
class MangaSeriesInfoViewModel(
    @Assisted private val mangaId: Long,
    private val getSeriesInfo: GetMangaSeriesInfo,
) : ViewModel() {
    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): MangaSeriesInfoViewModel
    }

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()
    val aniListLoggedIn = getSeriesInfo.aniListLoggedIn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val reviewJobs = mutableMapOf<MangaTracker, Job>()

    init {
        load()
    }

    fun load() {
        if (state.value.isLoading) return
        mutableState.update { it.copy(isLoading = true, infoFailed = false) }
        viewModelScope.launch {
            try {
                val info = getSeriesInfo.await(mangaId)
                val changed = reviewTrackers.filter { state.value.info?.trackerIds?.get(it) != info.trackerIds[it] }
                changed.forEach { reviewJobs.remove(it)?.cancel() }
                mutableState.update { current ->
                    if (MangaTracker.AniList in changed) {
                        State(
                            info = info,
                            infoFailed = info.hasFailed,
                            reviewLists =
                            current.reviewLists - changed.toSet(),
                        )
                    } else {
                        current.copy(
                            info = info,
                            isLoading = false,
                            infoFailed = info.hasFailed,
                            reviewLists = current.reviewLists - changed.toSet(),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to load series info" }
                mutableState.update { it.copy(isLoading = false, infoFailed = true) }
            }
        }
    }

    fun loadReviews(tracker: MangaTracker) {
        if (tracker !in reviewTrackers) return
        val current = state.value
        val id = current.info?.trackerIds?.get(tracker) ?: return
        val list = current.reviews(tracker)
        if (list.isLoading || !list.hasMore) return
        updateReviews(tracker, id) { it.copy(isLoading = true, hasFailed = false) }
        reviewJobs[tracker] = viewModelScope.launch {
            try {
                val page = getSeriesInfo.reviews(tracker, id, list.nextPage)
                updateReviews(tracker, id) {
                    it.copy(
                        entries = (it.entries + page.reviews).distinctBy { review -> review.id },
                        nextPage = list.nextPage + 1,
                        hasMore = page.hasNext,
                        isLoading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to load reviews" }
                updateReviews(tracker, id) { it.copy(isLoading = false, hasFailed = true) }
            }
        }
    }

    private fun updateReviews(tracker: MangaTracker, id: Long, transform: (ReviewsState) -> ReviewsState) {
        mutableState.update {
            if (it.info?.trackerIds?.get(tracker) != id) return@update it
            it.copy(reviewLists = it.reviewLists + (tracker to transform(it.reviews(tracker))))
        }
    }

    fun openReviewEditor() {
        val id = state.value.info?.aniListId ?: return
        if (!aniListLoggedIn.value || state.value.editorLoading || state.value.editor != null) return
        mutableState.update { it.copy(editorLoading = true, editorFailed = false) }
        viewModelScope.launch {
            try {
                val existing = getSeriesInfo.ownReview(id)
                mutableState.update {
                    if (it.info?.aniListId != id) return@update it
                    it.copy(editor = existing ?: OwnSeriesReview(null, "", "", 0), editorLoading = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to open review editor" }
                mutableState.update {
                    if (it.info?.aniListId != id) it else it.copy(editorLoading = false, editorFailed = true)
                }
            }
        }
    }

    fun dismissReviewEditor() {
        if (!state.value.isSaving) mutableState.update { it.copy(editor = null, editorFailed = false) }
    }

    fun saveReview(draft: OwnSeriesReview) {
        val current = state.value
        val id = current.info?.aniListId ?: return
        if (!aniListLoggedIn.value || current.isSaving || current.editor == null) return
        mutableState.update { it.copy(isSaving = true, editorFailed = false) }
        viewModelScope.launch {
            try {
                // Check again before creating a review in case an earlier request reached the server.
                val existing = if (draft.id == null) getSeriesInfo.ownReview(id) else null
                getSeriesInfo.saveReview(id, draft.copy(id = draft.id ?: existing?.id))
                reviewJobs.remove(MangaTracker.AniList)?.cancel()
                mutableState.update {
                    if (it.info?.aniListId != id) return@update it
                    it.copy(
                        editor = null,
                        isSaving = false,
                        reviewSaved = true,
                        reviewLists = it.reviewLists - MangaTracker.AniList,
                    )
                }
                if (state.value.info?.aniListId == id) loadReviews(MangaTracker.AniList)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to save review" }
                mutableState.update {
                    if (it.info?.aniListId != id) it else it.copy(isSaving = false, editorFailed = true)
                }
            }
        }
    }

    fun acknowledgeSaved() = mutableState.update { it.copy(reviewSaved = false) }

    data class State(
        val info: GetMangaSeriesInfo.Info? = null,
        val isLoading: Boolean = false,
        val infoFailed: Boolean = false,
        val reviewLists: Map<MangaTracker, ReviewsState> = emptyMap(),
        val editorLoading: Boolean = false,
        val editor: OwnSeriesReview? = null,
        val editorFailed: Boolean = false,
        val isSaving: Boolean = false,
        val reviewSaved: Boolean = false,
    ) {
        fun reviews(tracker: MangaTracker) = reviewLists[tracker] ?: ReviewsState()
    }

    data class ReviewsState(
        val entries: List<SeriesReview> = emptyList(),
        val nextPage: Int = 1,
        val hasMore: Boolean = true,
        val isLoading: Boolean = false,
        val hasFailed: Boolean = false,
    )

    companion object {
        val reviewTrackers = listOf(MangaTracker.AniList, MangaTracker.MyAnimeList)
    }
}
