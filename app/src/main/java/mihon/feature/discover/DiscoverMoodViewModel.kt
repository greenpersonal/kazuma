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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.domain.discover.interactor.GetDiscoverFeedback
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.GetReadingStatuses
import mihon.domain.discover.interactor.SearchMoods
import mihon.domain.discover.model.CatalogueQuery.Sort
import mihon.domain.discover.model.Mood
import mihon.domain.discover.model.MoodMatch
import mihon.domain.discover.model.MoodRelationship
import mihon.domain.discover.model.MoodSearch
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.service.DiscoverPreferences

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverMoodViewModel(
    private val searchMoods: SearchMoods,
    private val preferences: DiscoverPreferences,
    library: GetLibraryMatcher,
    reading: GetReadingStatuses,
    feedback: GetDiscoverFeedback,
) : ViewModel() {

    data class State(
        val selected: Set<Mood> = emptySet(),
        val filter: PickFilter = PickFilter(),
        val hiddenRelationships: Set<MoodRelationship> = emptySet(),
        val sort: Sort? = null,
        val allowedRatings: Set<SeriesContentRating> = emptySet(),
        val isFiltering: Boolean = false,
        val results: Boolean = false,
        val matches: List<MoodMatch> = emptyList(),
        val loading: Boolean = false,
        val failed: Boolean = false,
        val more: Boolean = false,
    ) {
        val isFiltered: Boolean
            get() = filter.isActive || hiddenRelationships.isNotEmpty()

        val moods: List<Mood>
            get() = Mood.available(allowedRatings)

        fun canPick(mood: Mood): Boolean = mood in selected || (selected.size < 2 && selected.all { it.canMix(mood) })
    }

    // Starts with what's chosen for the picks, and leaves that alone
    private val session = MutableStateFlow(
        State(
            filter = preferences.pickFilter.get(),
            allowedRatings = preferences.contentRatings.get(),
            hiddenRelationships = preferences.hiddenMoodRelationships.get(),
        ),
    )
    private var shownSearch: MoodSearch? = null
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
            preferences.contentRatings.changes().collect { allowed ->
                session.update {
                    it.copy(
                        allowedRatings = allowed,
                        selected = it.selected intersect Mood.available(allowed).toSet(),
                        filter = it.filter.copy(contentRatings = it.filter.contentRatings intersect allowed),
                    )
                }
                val current = session.value
                if (current.results) {
                    if (current.selected.isEmpty()) edit() else show(current.selected)
                }
            }
        }
    }

    fun setFilter(filter: PickFilter) = session.update { it.copy(filter = filter) }

    fun hideRelationships(hidden: Set<MoodRelationship>) {
        preferences.hiddenMoodRelationships.set(hidden)
        session.update { it.copy(hiddenRelationships = hidden) }
    }

    fun setSort(sort: Sort?) = session.update { it.copy(sort = sort) }

    fun showFilters(isShown: Boolean) {
        session.update { it.copy(isFiltering = isShown) }
        val current = session.value
        if (!isShown && current.results && current.toSearch() != shownSearch) show(current.selected)
    }

    fun toggle(mood: Mood) {
        val current = session.value
        val selected = current.selected
        if (mood in selected) {
            session.value = current.copy(selected = selected - mood)
        } else if (current.canPick(mood)) {
            session.value = current.copy(selected = selected + mood)
        }
    }

    fun edit() {
        pending?.cancel()
        session.value = session.value.copy(results = false, matches = emptyList(), loading = false)
    }

    fun show(selected: Set<Mood>) {
        pending?.cancel()
        next = null
        val moods = selected.ifEmpty {
            val choice = Mood.entries.filter { it != lastSurprise && !it.isMature }.random()
            lastSurprise = choice
            setOf(choice)
        }
        session.update {
            it.copy(
                selected = moods,
                results = true,
                matches = emptyList(),
                loading = false,
                failed = false,
                more = false,
            )
        }
        shownSearch = session.value.toSearch()
        load()
    }

    fun load() {
        val search = shownSearch ?: return
        if (session.value.loading) return
        session.update { it.copy(loading = true, failed = false) }
        pending = viewModelScope.launch {
            try {
                val batch = searchMoods.await(search, next)
                next = batch.next
                session.update { current ->
                    current.copy(
                        matches = (current.matches + batch.matches).distinctBy { it.listing.series.id },
                        loading = false,
                        more = batch.next.isNotEmpty(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                session.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    private fun State.toSearch() = MoodSearch(selected, filter, sort, hiddenRelationships)
}
