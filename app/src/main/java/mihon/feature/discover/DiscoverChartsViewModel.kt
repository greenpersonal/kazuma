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
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.discover.interactor.GetChart
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.service.DiscoverPreferences
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.random.Random

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverChartsViewModel(
    private val getChart: GetChart,
    discoverPreferences: DiscoverPreferences,
) : ViewModel() {

    private val mutableState = MutableStateFlow(
        State(
            trackers = getChart.available(null).keys.toList(),
            contentRatings = discoverPreferences.contentRatings.get(),
        ).withCharts(),
    )
    val state: StateFlow<State> = mutableState.asStateFlow()

    private val jobs = HashMap<Chart, Job>()

    init {
        discoverPreferences.contentRatings.changes()
            .onEach { ratings -> if (ratings != state.value.contentRatings) show { it.copy(contentRatings = ratings) } }
            .launchIn(viewModelScope)
    }

    fun setTracker(tracker: MangaTracker) = show { it.copy(tracker = tracker) }

    fun setSeriesType(seriesType: SeriesType?) = show { it.copy(seriesType = seriesType) }

    /** Tries what failed again, and picks other random series. */
    fun refresh() = show { it.copy(randomSeed = Random.nextFloat()) }

    private fun show(change: (State) -> State) {
        // Nobody waits for the charts that go out of view
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        mutableState.update { state ->
            change(state).withCharts().copy(results = state.results.filterValues { it is Result.Success })
        }
    }

    private fun State.withCharts(): State = copy(
        charts = getChart.available(seriesType).getValue(tracker)
            .map { Chart(tracker, it, seriesType, randomSeed, contentRatings) },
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
        val trackers: List<MangaTracker>,
        val contentRatings: Set<SeriesContentRating>,
        val tracker: MangaTracker = MangaTracker.MangaBaka,
        val seriesType: SeriesType? = null,
        val randomSeed: Float = Random.nextFloat(),
        val charts: List<Chart> = emptyList(),
        val results: Map<Chart, Result> = emptyMap(),
    )

    sealed interface Result {
        data class Success(val entries: List<ChartEntry>) : Result
        data class Failed(val error: Exception) : Result
    }
}
