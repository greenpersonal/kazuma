package mihon.feature.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import mihon.domain.discover.interactor.GetChart
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.ChartFilter
import mihon.domain.discover.model.ChartType
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.service.DiscoverPreferences
import tachiyomi.domain.manga.model.MangaTracker

@AssistedInject
class DiscoverChartViewModel(
    @Assisted private val type: ChartType,
    @Assisted private val randomSeed: Float,
    getLibraryMatcher: GetLibraryMatcher,
    private val getChart: GetChart,
    private val discoverPreferences: DiscoverPreferences,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(type: ChartType, randomSeed: Float): DiscoverChartViewModel
    }

    val library = getLibraryMatcher.subscribe()
    val displayMode = discoverPreferences.displayMode.stateIn(viewModelScope)
    val filter = discoverPreferences.chartFilter.stateIn(viewModelScope)
    val allowedRatings = discoverPreferences.contentRatings.stateIn(viewModelScope)

    /** Each with the tracker it's from, as they stay on screen until those of another one are there. */
    val entries: Flow<PagingData<Pair<MangaTracker, ChartEntry>>> = combine(filter, allowedRatings) { filter, allowed ->
        filter.toChart(type, randomSeed, allowed)
    }
        .distinctUntilChanged()
        .flatMapLatest { chart ->
            Pager(PagingConfig(pageSize = 50, prefetchDistance = 10)) {
                NumberedPagingSource { page ->
                    val result = getChart.await(chart, page)
                    NumberedPagingSource.Page(result.entries.map { chart.tracker to it }, result.hasNext)
                }
            }.flow
        }
        .cachedIn(viewModelScope)

    /** Those that have this chart for the [seriesType]. */
    fun trackers(seriesType: SeriesType?): List<MangaTracker> =
        getChart.available(seriesType).filterValues { type in it }.keys.toList()

    /** Those that the [tracker] has this chart for, with null for all of them. */
    fun seriesTypes(tracker: MangaTracker): List<SeriesType?> =
        (listOf(null) + SeriesType.entries).filter { tracker in trackers(it) }

    fun setFilter(filter: ChartFilter) = discoverPreferences.chartFilter.set(
        filter.copy(contentRatings = filter.contentRatings intersect discoverPreferences.contentRatings.get()),
    )

    fun cycleDisplayMode() = discoverPreferences.cycleDisplayMode()
}
