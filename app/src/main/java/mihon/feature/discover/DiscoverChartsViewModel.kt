package mihon.feature.discover

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.discover.interactor.GetChart
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.ChartFilter
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.service.DiscoverPreferences
import tachiyomi.core.common.util.system.logcat
import kotlin.random.Random

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverChartsViewModel(
    getLibraryMatcher: mihon.domain.discover.interactor.GetLibraryMatcher,
    private val getChart: GetChart,
    private val discoverPreferences: DiscoverPreferences,
) : ViewModel() {
    val library = getLibraryMatcher.subscribe()

    private val mutableState = MutableStateFlow(
        State(
            filter = discoverPreferences.chartFilter.get(),
            allowedRatings = discoverPreferences.contentRatings.get(),
        ).withCharts(),
    )
    val state: StateFlow<State> = mutableState.asStateFlow()

    val trackers = getChart.available(null).keys.toList()

    private val jobs = HashMap<Chart, Job>()

    init {
        combine(
            discoverPreferences.chartFilter.changes(),
            discoverPreferences.contentRatings.changes(),
        ) { filter, allowedRatings ->
            val allowedFilter = filter.copy(contentRatings = filter.contentRatings intersect allowedRatings)
            if (allowedFilter != state.value.filter || allowedRatings != state.value.allowedRatings) {
                show { it.copy(filter = allowedFilter, allowedRatings = allowedRatings) }
            }
        }
            .launchIn(viewModelScope)
    }

    fun setFilter(filter: ChartFilter) = discoverPreferences.chartFilter.set(
        filter.copy(contentRatings = filter.contentRatings intersect discoverPreferences.contentRatings.get()),
    )

    /** Gets all of them again, as far as they aren't too new for that, and picks other random series. */
    fun refresh() = show { it.copy(randomSeed = Random.nextFloat(), results = emptyMap()) }

    fun shuffle() = show { it.copy(randomSeed = Random.nextFloat()) }

    private fun show(change: (State) -> State) {
        // Nobody waits for the charts that go out of view
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        mutableState.update { state ->
            val changed = change(state)
            changed.withCharts().copy(results = changed.results.filterValues { it is Result.Success })
        }
    }

    private fun State.withCharts(): State = copy(
        charts = getChart.available(filter.seriesType).getValue(filter.tracker)
            .map { type -> filter.toChart(type, randomSeed, allowedRatings) },
    )

    /** Called for the charts that come into view, so that the others aren't asked for. */
    fun load(chart: Chart) {
        if (chart in state.value.results || jobs[chart]?.isActive == true) return
        jobs[chart] = viewModelScope.launch {
            val result = try {
                Result.Success(getChart.await(chart, page = 1).entries)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to get $chart" }
                Result.Failed(e)
            }
            mutableState.update { it.copy(results = it.results + (chart to result)) }
        }
    }

    @Immutable
    data class State(
        val filter: ChartFilter,
        val allowedRatings: Set<SeriesContentRating>,
        val randomSeed: Float = Random.nextFloat(),
        val charts: List<Chart> = emptyList(),
        val results: Map<Chart, Result> = emptyMap(),
    )

    sealed interface Result {
        data class Success(val entries: List<ChartEntry>) : Result
        data class Failed(val error: Exception) : Result
    }
}
