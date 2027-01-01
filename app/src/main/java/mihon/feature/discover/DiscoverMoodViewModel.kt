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
import mihon.domain.discover.model.Mood
import mihon.domain.discover.model.MoodMatch
import mihon.domain.discover.model.MoodOptions
import mihon.domain.discover.model.MoodSearch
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
        val options: MoodOptions = MoodOptions(),
        val surprise: Boolean = false,
        val allowedRatings: Set<SeriesContentRating> = emptySet(),
        val isFiltering: Boolean = false,
        val results: Boolean = false,
        val matches: List<MoodMatch> = emptyList(),
        val loading: Boolean = false,
        val failed: Boolean = false,
        val more: Boolean = false,
    ) {
        val isFiltered: Boolean
            get() = options != MoodOptions()

        val ratings: Set<SeriesContentRating>
            get() = options.ratings(selected, allowedRatings, surprise)

        val moods: List<Mood>
            get() = Mood.available(allowedRatings)

        fun canPick(mood: Mood): Boolean = mood in selected || selected.any { it.canMix(mood) } || selected.isEmpty()
    }

    // Starts with what's chosen for the picks, and leaves that alone
    private val session = MutableStateFlow(
        State(
            options = MoodOptions(
                filter = preferences.pickFilter.get(),
                hidden = preferences.hiddenMoodRelationships.get(),
                fewer = preferences.fewerMoodRelationships.get(),
                adultRegular = preferences.adultRegularMoods.get(),
                adultSurprise = preferences.adultMoodSurprises.get(),
            ),
            allowedRatings = preferences.contentRatings.get(),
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
                        options = it.options.copy(
                            filter = it.options.filter.copy(
                                contentRatings =
                                it.options.filter.contentRatings intersect allowed,
                            ),
                        ),
                    )
                }
                val current = session.value
                if (current.results) {
                    if (current.selected.isEmpty()) edit() else show(current.selected, current.surprise)
                }
            }
        }
    }

    fun applyOptions(options: MoodOptions) {
        val current = session.value
        preferences.hiddenMoodRelationships.set(options.hidden)
        preferences.fewerMoodRelationships.set(options.fewer)
        preferences.adultRegularMoods.set(options.adultRegular)
        preferences.adultMoodSurprises.set(options.adultSurprise)
        session.update { it.copy(options = options, isFiltering = false) }
        if (current.results && current.options != options) show(current.selected, current.surprise)
    }

    fun showFilters(isShown: Boolean) = session.update { it.copy(isFiltering = isShown) }

    fun toggle(mood: Mood) {
        val current = session.value
        val selected = current.selected
        if (mood in selected) {
            session.value = current.copy(selected = selected - mood)
        } else if (selected.size < 2 && current.canPick(mood)) {
            session.value = current.copy(selected = selected + mood)
        }
    }

    fun replace(previous: Mood, replacement: Mood) {
        session.update { current ->
            val remaining = current.selected - previous
            if (previous in current.selected && replacement in current.moods &&
                remaining.all { it.canMix(replacement) }
            ) {
                current.copy(selected = remaining + replacement)
            } else {
                current
            }
        }
    }

    fun edit() {
        pending?.cancel()
        session.value = session.value.copy(results = false, surprise = false, matches = emptyList(), loading = false)
    }

    fun show(selected: Set<Mood>, surprise: Boolean = selected.isEmpty()) {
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
                surprise = surprise,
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

    private fun State.toSearch(): MoodSearch? {
        val effective = ratings
        if (effective.isEmpty()) return null
        return MoodSearch(
            selected,
            options.filter.copy(contentRatings = effective),
            options.sort,
            options.hidden,
            options.fewer,
        )
    }
}
