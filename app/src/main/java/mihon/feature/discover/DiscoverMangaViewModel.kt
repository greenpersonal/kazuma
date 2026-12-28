package mihon.feature.discover

import androidx.compose.runtime.Immutable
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.discover.interactor.FindSeriesOnSources
import mihon.domain.discover.interactor.GetCatalogueSeries
import mihon.domain.discover.interactor.GetDiscoverFeed
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.GetLinkedSeries
import mihon.domain.discover.interactor.SetDiscoverFeedback
import mihon.domain.discover.interactor.SetLinkedSeries
import mihon.domain.discover.interactor.SourceMatch
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverPick
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.MangaTracker

@AssistedInject
class DiscoverMangaViewModel(
    @Assisted private val tracker: MangaTracker,
    @Assisted private val remoteId: Long,
    private val getDiscoverFeed: GetDiscoverFeed,
    private val getCatalogueSeries: GetCatalogueSeries,
    private val getLinkedSeries: GetLinkedSeries,
    private val getLibraryMatcher: GetLibraryMatcher,
    private val setLinkedSeries: SetLinkedSeries,
    private val setDiscoverFeedback: SetDiscoverFeedback,
    private val findSeriesOnSources: FindSeriesOnSources,
    private val networkToLocalManga: NetworkToLocalManga,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(tracker: MangaTracker, remoteId: Long): DiscoverMangaViewModel
    }

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val knownId = remoteId.takeIf { tracker == MangaTracker.MangaBaka }
            val listing = try {
                knownId?.let { getDiscoverFeed.awaitPick(it) }?.series?.let { CatalogueListing(it, null, emptyMap()) }
                    ?: getCatalogueSeries.await(tracker, remoteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to get the details of $remoteId on $tracker" }
                null
            }
            val series = listing?.series
            val seriesId = series?.id ?: knownId
            val pick = seriesId?.let { getDiscoverFeed.awaitPick(it) }
            val linkedMangaId = seriesId?.let { getLinkedSeries.awaitMangaId(it) }
            // The one they have needs no searching for
            val ownMangaId = if (linkedMangaId == null && listing != null) {
                getLibraryMatcher.subscribe().first().find(listing)
            } else {
                null
            }
            mutableState.update {
                it.copy(pick = pick, series = series, mangaId = linkedMangaId ?: ownMangaId, isLoading = false)
            }
            if (linkedMangaId != null) {
                showChoicesWhenUnlinked(linkedMangaId)
            } else if (ownMangaId == null) {
                findSource(openCertainMatch = true)
            }
        }
    }

    fun findSource(openCertainMatch: Boolean) {
        val series = state.value.series ?: return
        search(findSeriesOnSources.byTitles(series), openCertainMatch)
    }

    fun findSource(query: String) {
        if (query.isBlank()) return
        search(findSeriesOnSources.byQuery(query.trim()), openCertainMatch = false)
    }

    private fun search(results: Flow<List<SourceMatch>>, openCertainMatch: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            mutableState.update { it.copy(matches = emptyList(), isSearching = true) }
            results
                .takeWhile { state.value.mangaId == null }
                .collect { found ->
                    val certain = found.firstOrNull { it.isCertain }
                    if (openCertainMatch && certain != null) {
                        link(certain)
                    } else {
                        mutableState.update { it.copy(matches = (it.matches + found).sortedWith(bestFirst)) }
                    }
                }
            mutableState.update { it.copy(isSearching = false) }
        }
    }

    fun choose(match: SourceMatch) {
        searchJob?.cancel()
        viewModelScope.launch { link(match) }
    }

    private suspend fun link(match: SourceMatch) {
        val series = state.value.series ?: return
        val manga = networkToLocalManga(match.manga)
        setLinkedSeries.await(manga.id, series)
        mutableState.update { it.copy(mangaId = manga.id, isSearching = false) }
        viewModelScope.launch { showChoicesWhenUnlinked(manga.id) }
    }

    /** When the match turns out to be wrong, opening the same one again would be no help. */
    private suspend fun showChoicesWhenUnlinked(mangaId: Long) {
        getLinkedSeries.subscribe(mangaId).first { it == null }
        mutableState.update { it.copy(mangaId = null) }
        findSource(openCertainMatch = false)
    }

    fun setFeedback(feedback: DiscoverFeedback) {
        val seriesId = state.value.series?.id ?: return
        viewModelScope.launch { setDiscoverFeedback.await(seriesId, feedback) }
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val pick: DiscoverPick? = null,
        val series: CatalogueSeries? = null,
        /** The manga it was found as on a source. */
        val mangaId: Long? = null,
        val isSearching: Boolean = false,
        val matches: List<SourceMatch> = emptyList(),
    )

    companion object {
        private val bestFirst = compareByDescending<SourceMatch> { it.isCertain }.thenByDescending { it.similarity }
    }
}
