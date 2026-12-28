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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.discover.interactor.GetCatalogueSeries
import mihon.domain.discover.interactor.GetDiscoverFeed
import mihon.domain.discover.interactor.GetDiscoverFeedback
import mihon.domain.discover.interactor.RefreshDiscoverFeed
import mihon.domain.discover.interactor.RefreshTrackerLists
import mihon.domain.discover.interactor.SetDiscoverFeedback
import mihon.domain.discover.interactor.SetPicksSeen
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.service.DiscoverPreferences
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
    private val getCatalogueSeries: GetCatalogueSeries,
    private val setDiscoverFeedback: SetDiscoverFeedback,
    getDiscoverFeedback: GetDiscoverFeedback,
    private val refreshDiscoverFeed: RefreshDiscoverFeed,
    private val refreshTrackerLists: RefreshTrackerLists,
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
        refresh,
    ) { feed, feedback, contentRatings, refresh ->
        State(
            isLoading = false,
            rows = feed?.rows
                ?.map { row ->
                    row.copy(
                        picks = row.picks.filter {
                            it.series.id !in feedback &&
                                (it.series.contentRating ?: SeriesContentRating.Suggestive) in contentRatings
                        },
                    )
                }
                ?.filter { it.picks.isNotEmpty() },
            refresh = refresh,
        )
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, State())

    /** Makes new picks once a day, or when what they're made from or limited to changes, once the reader looks at them. */
    fun refreshIfOld() {
        viewModelScope.launch {
            val feed = getDiscoverFeed.await()
            val isOld = feed == null ||
                feed.rows.isEmpty() ||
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

    fun setFeedback(seriesId: Long, feedback: DiscoverFeedback) {
        viewModelScope.launch { setDiscoverFeedback.await(seriesId, feedback) }
    }

    fun undoFeedback(seriesId: Long) {
        viewModelScope.launch { setDiscoverFeedback.await(seriesId, null) }
    }

    /** Picks the reader has seen a few times make room for others. */
    fun onPickSeen(seriesId: Long) {
        unsavedSeen += seriesId
        if (saveSeenJob?.isActive == true) return
        saveSeenJob = viewModelScope.launch {
            // Several come on screen together
            delay(1.seconds)
            val seen = unsavedSeen.toSet()
            unsavedSeen.clear()
            setPicksSeen.await(seen)
        }
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        /** Null until the first picks are made. */
        val rows: List<DiscoverRow>? = null,
        val refresh: Refresh = Refresh.Idle,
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
