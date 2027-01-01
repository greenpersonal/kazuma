package mihon.feature.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mihon.domain.discover.interactor.GetDiscoverFeedback
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.GetReadingStatuses
import mihon.domain.discover.interactor.SearchMoods
import mihon.domain.discover.model.Mood
import mihon.domain.discover.model.MoodMatch
import mihon.domain.discover.model.MoodSearch
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.service.DiscoverPreferences

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverMoodViewModel(
    private val search: SearchMoods,
    preferences: DiscoverPreferences,
    library: GetLibraryMatcher,
    reading: GetReadingStatuses,
    feedback: GetDiscoverFeedback,
) : ViewModel() {

    data class State(
        val selected: Set<Mood> = emptySet(),
        val filter: PickFilter = PickFilter(),
        val completed: Boolean = false,
        val results: Boolean = false,
        val matches: List<MoodMatch> = emptyList(),
        val loading: Boolean = false,
        val failed: Boolean = false,
        val more: Boolean = false,
    )

    private val session = MutableStateFlow(State(filter = preferences.pickFilter.get()))
    private var pending: Job? = null
    private var next: List<SearchMoods.Source>? = null
    private var lastSurprise: Mood? = null

    val state = combine(
        session,
        library.subscribe(),
        reading.subscribe(),
        feedback.subscribe(),
        preferences.contentRatings.changes(),
    ) { current, matcher, statuses, marked, allowed ->
        current.copy(
            matches = current.matches.filter { match ->
                val listing = match.listing
                val series = listing.series
                series.id !in marked && series.contentRating in allowed &&
                    !matcher.has(listing) && statuses.of(listing).all { it == ReadingStatus.Planned }
            },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, session.value)

    init {
        viewModelScope.launch {
            combine(preferences.pickFilter.changes(), preferences.contentRatings.changes()) { filter, allowed ->
                filter.copy(contentRatings = filter.contentRatings intersect allowed)
            }.collect { filter ->
                val current = session.value
                session.value = current.copy(filter = filter)
                if (current.results) show(current.selected, current.completed && filter.statuses.isEmpty())
            }
        }
    }

    fun toggle(mood: Mood) {
        val current = session.value
        val selected = current.selected
        if (mood in selected) {
            session.value = current.copy(selected = selected - mood)
        } else if (selected.size < 2) {
            session.value = current.copy(selected = selected + mood)
        }
    }

    fun edit() {
        pending?.cancel()
        session.value = session.value.copy(results = false, matches = emptyList(), loading = false)
    }

    fun show(selected: Set<Mood>, completed: Boolean = session.value.completed) {
        pending?.cancel()
        next = null
        val moods = selected.ifEmpty {
            val choice = Mood.entries.filter { it != lastSurprise }.random()
            lastSurprise = choice
            setOf(choice)
        }
        session.value = State(selected = moods, filter = session.value.filter, results = true, completed = completed)
        load()
    }

    fun load() {
        val current = session.value
        if (current.loading) return
        session.value = current.copy(loading = true, failed = false)
        pending = viewModelScope.launch {
            try {
                val batch = search.await(MoodSearch(current.selected, current.filter, current.completed), next)
                next = batch.next
                session.value = current.copy(
                    matches = (current.matches + batch.matches).distinctBy { it.listing.series.id },
                    more = batch.next.isNotEmpty(),
                    failed = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                session.value = current.copy(failed = true)
            }
        }
    }
}
