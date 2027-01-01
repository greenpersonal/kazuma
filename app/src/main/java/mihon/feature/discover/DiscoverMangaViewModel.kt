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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.discover.interactor.ExpandDiscoverFeed
import mihon.domain.discover.interactor.FindSeriesOnSources
import mihon.domain.discover.interactor.GetCatalogueSeries
import mihon.domain.discover.interactor.GetDiscoverFeed
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.GetLinkedSeries
import mihon.domain.discover.interactor.SetLinkedSeries
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverPick
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.MangaTracker

@AssistedInject
class DiscoverMangaViewModel(
    @Assisted private val tracker: MangaTracker,
    @Assisted private val remoteId: Long,
    private val getDiscoverFeed: GetDiscoverFeed,
    private val expansion: ExpandDiscoverFeed,
    private val getCatalogueSeries: GetCatalogueSeries,
    private val getLinkedSeries: GetLinkedSeries,
    private val getLibraryMatcher: GetLibraryMatcher,
    private val setLinkedSeries: SetLinkedSeries,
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
        load()
    }

    fun load() {
        mutableState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val knownId = remoteId.takeIf { tracker == MangaTracker.MangaBaka }
            val listing = try {
                knownId?.let { getDiscoverFeed.awaitPick(it) ?: expansion.findPick(it) }
                    ?.series?.let { CatalogueListing(it, null, emptyMap()) }
                    ?: getCatalogueSeries.await(tracker, remoteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to get the details of $remoteId on $tracker" }
                null
            }
            val series = listing?.series
            val seriesId = series?.id ?: knownId
            val pick = seriesId?.let { getDiscoverFeed.awaitPick(it) ?: expansion.findPick(it) }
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
            if (linkedMangaId == null && ownMangaId == null) findSource()
        }
    }

    private fun findSource() {
        val series = state.value.series ?: return
        searchJob?.cancel()
        mutableState.update { it.copy(isSearching = true, sourcePickerRequested = false) }
        searchJob = viewModelScope.launch {
            val (pinned, others) = findSeriesOnSources.getSourceGroups()
            val match = findSeriesOnSources.byTitles(series, pinned.ifEmpty { others })
                .firstOrNull { matches -> matches.any { it.isCertain } }
                ?.firstOrNull { it.isCertain }
            if (match != null) {
                val manga = networkToLocalManga(match.manga)
                link(manga.id)
            } else {
                mutableState.update { it.copy(isSearching = false, sourcePickerRequested = true) }
            }
        }
    }

    fun sourcePickerOpened() {
        mutableState.update { it.copy(sourcePickerRequested = false) }
    }

    fun prepareRematch(series: CatalogueSeries) {
        mutableState.update { it.copy(series = series) }
    }

    fun choose(mangaId: Long) {
        searchJob?.cancel()
        mutableState.update { it.copy(sourcePickerRequested = false) }
        viewModelScope.launch {
            state.first { !it.isLoading }
            searchJob?.cancel()
            link(mangaId)
        }
    }

    private suspend fun link(mangaId: Long) {
        val current = state.value
        val series = current.series ?: current.mangaId?.let { getLinkedSeries.subscribe(it).first() } ?: return
        setLinkedSeries.await(mangaId, series, previousMangaId = current.mangaId)
        mutableState.update { it.copy(mangaId = mangaId, isSearching = false, sourcePickerRequested = false) }
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val pick: DiscoverPick? = null,
        val series: CatalogueSeries? = null,
        /** The manga it was found as on a source. */
        val mangaId: Long? = null,
        val isSearching: Boolean = false,
        val sourcePickerRequested: Boolean = false,
    )
}
