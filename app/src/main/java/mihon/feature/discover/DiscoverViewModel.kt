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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.discover.interactor.ExpandDiscoverFeed
import mihon.domain.discover.interactor.GetCatalogueSeries
import mihon.domain.discover.interactor.GetDiscoverFeed
import mihon.domain.discover.interactor.GetDiscoverFeedback
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.RefreshDiscoverFeed
import mihon.domain.discover.interactor.RefreshTrackerLists
import mihon.domain.discover.interactor.SetDiscoverFeedback
import mihon.domain.discover.interactor.SetPicksSeen
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.service.DiscoverPreferences
import mihon.domain.discover.service.LibraryMatcher
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverViewModel(
    private val getDiscoverFeed: GetDiscoverFeed,
    private val expansion: ExpandDiscoverFeed,
    private val getCatalogueSeries: GetCatalogueSeries,
    private val setDiscoverFeedback: SetDiscoverFeedback,
    getDiscoverFeedback: GetDiscoverFeedback,
    getLibraryMatcher: GetLibraryMatcher,
    private val refreshDiscoverFeed: RefreshDiscoverFeed,
    private val refreshTrackerLists: RefreshTrackerLists,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val setPicksSeen: SetPicksSeen,
    private val discoverPreferences: DiscoverPreferences,
) : ViewModel() {

    private val refresh = MutableStateFlow<Refresh>(Refresh.Idle)
    private var refreshJob: Job? = null
    private val unsavedSeen = mutableSetOf<Long>()
    private var saveSeenJob: Job? = null

    val state: StateFlow<State> = combine(
        getDiscoverFeed.subscribe(),
        getDiscoverFeedback.subscribe(),
        discoverPreferences.contentRatings.changes(),
        discoverPreferences.pickFilter.changes(),
        expansion.results,
    ) { feed, feedback, contentRatings, filter, results ->
        val effective = filter.copy(contentRatings = filter.contentRatings intersect contentRatings)
        val base = feed?.rows?.map { row ->
            row.copy(
                picks = row.picks.filter {
                    it.series.id !in feedback && effective.accepts(it.series, contentRatings)
                },
            )
        }?.filter { it.picks.isNotEmpty() }
        val count = base.orEmpty().sumOf { it.picks.size }
        val request = ExpandDiscoverFeed.request(feed, effective, contentRatings, count)
        val result = request?.let { results[it.key] }
        val extra = result?.picks.orEmpty().filter {
            it.series.id !in feedback && effective.accepts(it.series, contentRatings)
        }.take(request?.needed ?: 0)
        State(
            isLoading = false,
            rows = if (extra.isEmpty()) base else base.orEmpty() + DiscoverRow(DiscoverRow.Type.MoreForYou, extra),
            filter = effective,
            allowedRatings = contentRatings,
            request = request,
            expanding = request != null && result?.finished != true,
            expansionFailed = result?.failed == true,
        )
    }
        .combine(refresh) { state, refresh -> state.copy(refresh = refresh) }
        // The picks don't have to wait for it
        .combine(getLibraryMatcher.subscribe().onStart<LibraryMatcher?> { emit(null) }) { state, library ->
            if (library == null) return@combine state
            val series = state.rows.orEmpty().flatMap { it.picks }.map { it.series }
            val libraryIds = series
                .filter { library.has(CatalogueListing(it, rating = null, trackerIds = emptyMap())) }
                .mapTo(HashSet()) { it.id }
            state.copy(
                libraryIds = libraryIds,
                rows = if (state.request == null || libraryIds.isEmpty()) {
                    state.rows
                } else {
                    state.rows?.mapNotNull { row ->
                        if (row.type != DiscoverRow.Type.MoreForYou) return@mapNotNull row
                        val picks = row.picks.filterNot { it.series.id in libraryIds }
                        if (picks.isEmpty()) null else row.copy(picks = picks)
                    }
                },
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, State())

    /** Makes new picks once a day, or when what they're made from or limited to changes, once the reader looks at them. */
    fun refreshIfOld() {
        viewModelScope.launch {
            val feed = getDiscoverFeed.await()
            val isOld = feed == null ||
                feed.rows.isEmpty() ||
                // Made before the type was kept, which leaves nothing to filter by
                feed.rows.all { row -> row.picks.all { it.series.type == null } } ||
                feed.contentRatings != discoverPreferences.contentRatings.get() ||
                feed.trackers != refreshTrackerLists.getTrackers().keys ||
                Clock.System.now() - feed.createdAt > MAX_FEED_AGE
            if (isOld) refresh()
        }
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            refresh.value = Refresh.Running(progress = null)
            refresh.value = try {
                refreshDiscoverFeed.await { done, total ->
                    refresh.value = Refresh.Running(done.toFloat() / total.coerceAtLeast(1))
                }
                Refresh.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to make new picks" }
                Refresh.Failed(e)
            }
        }
    }

    /** @return the series, which is null when the catalogue doesn't have it */
    suspend fun getSeries(tracker: MangaTracker, remoteId: Long): Result<CatalogueSeries?> {
        return try {
            Result.success(getCatalogueSeries.await(tracker, remoteId)?.series)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to get the details of $remoteId on $tracker" }
            Result.failure(e)
        }
    }

    suspend fun expand(request: ExpandDiscoverFeed.Request, retry: Boolean) = expansion.await(request, retry)

    fun setFilter(filter: PickFilter) = discoverPreferences.pickFilter.set(
        filter.copy(contentRatings = filter.contentRatings intersect discoverPreferences.contentRatings.get()),
    )

    fun setFeedback(seriesId: Long, feedback: DiscoverFeedback) {
        viewModelScope.launch { setDiscoverFeedback.await(seriesId, feedback) }
    }

    fun undoFeedback(seriesId: Long) {
        viewModelScope.launch { setDiscoverFeedback.await(seriesId, null) }
    }

    /** Picks the reader has seen a few times make room for others. */
    fun onPickSeen(seriesId: Long) {
        val last = state.value.rows?.lastOrNull()
        if (last?.type == DiscoverRow.Type.MoreForYou && last.picks.any { it.series.id == seriesId }) return
        unsavedSeen += seriesId
        if (saveSeenJob?.isActive == true) return
        saveSeenJob = appScope.launch(Dispatchers.Main.immediate) {
            var failures = 0
            while (unsavedSeen.isNotEmpty()) {
                delay(1.seconds)
                val seen = unsavedSeen.toSet()
                unsavedSeen.clear()
                try {
                    setPicksSeen.await(seen)
                    failures = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    unsavedSeen.addAll(seen)
                    logcat(LogPriority.WARN, e) { "Could not save seen picks" }
                    if (++failures >= 3) break
                }
            }
        }
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val request: ExpandDiscoverFeed.Request? = null,
        val expanding: Boolean = false,
        val expansionFailed: Boolean = false,
        /** Null until the first picks are made. */
        val rows: List<DiscoverRow>? = null,
        val refresh: Refresh = Refresh.Idle,
        val filter: PickFilter = PickFilter(),
        val allowedRatings: Set<SeriesContentRating> = emptySet(),
        /** The picks that were added to the library since they were made. */
        val libraryIds: Set<Long> = emptySet(),
    )

    sealed interface Refresh {
        data object Idle : Refresh
        data class Running(val progress: Float?) : Refresh
        data class Failed(val error: Exception) : Refresh
    }

    companion object {
        private val MAX_FEED_AGE = 24.hours
    }
}
