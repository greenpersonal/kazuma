package mihon.feature.discover

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import androidx.paging.map
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import logcat.LogPriority
import mihon.domain.discover.interactor.FindCreators
import mihon.domain.discover.interactor.GetCatalogueTags
import mihon.domain.discover.interactor.GetDiscoverFeedback
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.GetReadingStatuses
import mihon.domain.discover.interactor.RefreshTrackerLists
import mihon.domain.discover.interactor.SearchCatalogue
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.SavedSearch
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.repository.OfflineCatalogueRepository
import mihon.domain.discover.repository.TrackerListRepository
import mihon.domain.discover.service.DiscoverPreferences
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.random.Random
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverCatalogueViewModel(
    private val searchCatalogue: SearchCatalogue,
    private val getCatalogueTags: GetCatalogueTags,
    private val findCreators: FindCreators,
    getLibraryMatcher: GetLibraryMatcher,
    getReadingStatuses: GetReadingStatuses,
    refreshTrackerLists: RefreshTrackerLists,
    trackerListRepository: TrackerListRepository,
    getDiscoverFeedback: GetDiscoverFeedback,
    private val offlineCatalogueRepository: OfflineCatalogueRepository,
    private val discoverPreferences: DiscoverPreferences,
) : ViewModel() {

    private val mutableState = MutableStateFlow(
        State(
            query = CatalogueQuery(sort = discoverPreferences.catalogueSort.get()).supported(),
            offlineDate = offlineCatalogueRepository.info.value?.date,
            allowedRatings = discoverPreferences.contentRatings.get(),
            savedSearches = discoverPreferences.savedSearches.get(),
        ),
    )
    val state: StateFlow<State> = mutableState.asStateFlow()

    val entries: Flow<PagingData<Entry>>

    init {
        val requests = state
            .map {
                // These are left out here instead of by the catalogue
                Request(
                    it.query.copy(hideLibrary = false, hideStatuses = emptySet(), hideMarked = false),
                    it.allowedRatings,
                    it.randomSeed,
                    it.offlineDate,
                )
            }
            .distinctUntilChanged()
            // The catalogue only allows a few searches a minute, so it waits until they're done choosing or typing
            .debounce {
                when {
                    !it.query.isFiltered && it.query.text.isEmpty() -> 0.milliseconds
                    // Every other title has a word that starts with any one letter, which takes a while to go through
                    it.offlineDate != null -> if (it.query.text.length == 1) 500.milliseconds else 150.milliseconds
                    else -> 600.milliseconds
                }
            }
            .distinctUntilChanged()
            .flatMapLatest { request ->
                mutableState.update { it.copy(total = null) }
                Pager(PagingConfig(pageSize = 50, prefetchDistance = 10)) {
                    NumberedPagingSource { page ->
                        val result = searchCatalogue.await(request.query, page, request.randomSeed)
                        if (page == 1) mutableState.update { it.copy(total = result.total) }
                        NumberedPagingSource.Page(result.entries, result.hasNext)
                    }
                }.flow
            }
            .cachedIn(viewModelScope)
        val hiding = state.map { it.query }
            // Someone who searches for a title wants to find it, whatever they said about it
            .map { Hiding(it.hideLibrary, it.hideStatuses, marked = it.hideMarked && it.text.isEmpty()) }
            .distinctUntilChanged()
        val libraries = getLibraryMatcher.subscribe().shareIn(viewModelScope, SharingStarted.Lazily, 1)
        val reading = getReadingStatuses.subscribe().shareIn(viewModelScope, SharingStarted.Lazily, 1)
        val feedbacks = getDiscoverFeedback.subscribe().shareIn(viewModelScope, SharingStarted.Lazily, 1)
        val selections = state.map { Triple(it.query, it.allowedRatings, it.offlineDate) }.distinctUntilChanged()
        viewModelScope.launch {
            // Warm the cache without delaying normal browsing or restarting on filter changes.
            var current: Pair<LocalDate, String>? = null
            var matches: kotlinx.coroutines.Deferred<Set<Long>?>? = null
            combine(
                selections.map { (query, _, date) -> Triple(query.hideLibrary, query.hideStatuses, date) }
                    .distinctUntilChanged(),
                libraries,
                reading,
            ) { filters, library, statuses -> Triple(filters, library, statuses) }
                .collectLatest { (filters, library, statuses) ->
                    val (hideLibrary, hideStatuses, date) = filters
                    mutableState.update { it.copy(visibleTotal = null) }
                    if (date == null) return@collectLatest
                    val key = date to library.cacheKey
                    if (current != key) {
                        matches?.cancel()
                        current = key
                        matches = viewModelScope.async {
                            try {
                                offlineCatalogueRepository.hiddenIds(library, statuses, emptySet())
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                logcat(LogPriority.ERROR, e) { "Could not prepare library matches" }
                                null
                            }
                        }
                    }
                    val hidden = try {
                        val cachedIds = if (hideLibrary) matches?.await() ?: return@collectLatest else emptySet()
                        val statusIds = offlineCatalogueRepository.hiddenIds(null, statuses, hideStatuses)
                            ?: return@collectLatest
                        if (hideLibrary) cachedIds + statusIds else statusIds
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "Could not match catalogue exclusions" }
                        null
                    } ?: return@collectLatest
                    combine(selections, feedbacks) { selection, feedback -> selection to feedback.keys }
                        .collectLatest count@{ (selection, marked) ->
                            val (query, allowed, currentDate) = selection
                            mutableState.update { it.copy(visibleTotal = null) }
                            if (!query.hasPersonalFilters || currentDate != date || query.hideLibrary != hideLibrary ||
                                query.hideStatuses != hideStatuses
                            ) {
                                return@count
                            }
                            kotlinx.coroutines.delay(150)
                            val ratings = query.contentRatings.ifEmpty { allowed } intersect allowed
                            val ids = if (query.hideMarked && query.text.isEmpty()) hidden + marked else hidden
                            val total = if (ratings.isEmpty()) {
                                0
                            } else {
                                offlineCatalogueRepository.visibleCount(
                                    query.copy(contentRatings = ratings),
                                    ids,
                                )
                            }
                            mutableState.update { if (it.query == query) it.copy(visibleTotal = total) else it }
                        }
                }
        }
        entries = combine(
            requests,
            libraries,
            reading,
            feedbacks,
            hiding,
        ) { page, library, statuses, feedback, hiding ->
            page.map { Entry(it, isInLibrary = library.has(it)) }
                .filter { (listing, isInLibrary) ->
                    !(hiding.library && isInLibrary) &&
                        !(hiding.marked && listing.series.id in feedback) &&
                        (hiding.statuses.isEmpty() || statuses.of(listing).none { it in hiding.statuses })
                }
        }
            .cachedIn(viewModelScope)

        offlineCatalogueRepository.info
            .map { it?.date }
            .distinctUntilChanged()
            .onEach { date ->
                mutableState.update {
                    // They don't have the same tags
                    val tags = if (it.offlineDate == date) it.tags else Tags.Loading
                    it.copy(offlineDate = date, query = it.query.supported(), tags = tags)
                }
                if (state.value.isFiltering) loadTags()
            }
            .launchIn(viewModelScope)
        discoverPreferences.contentRatings.changes()
            .onEach { ratings ->
                mutableState.update {
                    it.copy(
                        allowedRatings = ratings,
                        query = it.query.copy(contentRatings = it.query.contentRatings intersect ratings),
                    )
                }
            }
            .launchIn(viewModelScope)
        trackerListRepository.getAsFlow()
            .onEach { lists -> mutableState.update { it.copy(listTrackers = lists.map { list -> list.tracker }) } }
            .launchIn(viewModelScope)
        viewModelScope.launch {
            // They're only needed for these, and take a request for each tracker
            state.first { it.query.hideStatuses.isNotEmpty() || it.isFiltering }
            refreshTrackerLists.await(maxAge = 1.days)
        }
        discoverPreferences.savedSearches.changes()
            .onEach { searches -> mutableState.update { it.copy(savedSearches = searches) } }
            .launchIn(viewModelScope)
        viewModelScope.launch {
            state.map { it.query.text }
                .distinctUntilChanged()
                .debounce(600.milliseconds)
                .collectLatest(::suggest)
        }
    }

    private suspend fun suggest(text: String) {
        mutableState.update { it.copy(suggestedCreators = emptyList()) }
        if (text.length < MIN_SUGGESTION_LENGTH) return
        loadTags()
        val creators = try {
            findCreators.await(text).take(MAX_SUGGESTIONS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The titles still show up without them
            logcat(LogPriority.WARN, e) { "Failed to look for authors" }
            return
        }
        mutableState.update { it.copy(suggestedCreators = creators) }
    }

    var initialFilterApplied = false

    val displayMode = discoverPreferences.displayMode.stateIn(viewModelScope)

    fun loadTags() {
        if (state.value.tags is Tags.Loaded) return
        mutableState.update { it.copy(tags = Tags.Loading) }
        viewModelScope.launch {
            val tags = try {
                Tags.Loaded(getCatalogueTags.await())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to get the tags" }
                Tags.Failed
            }
            mutableState.update { it.copy(tags = tags) }
        }
    }

    /** @param text null closes the search bar, which leaves the filters as they are */
    fun search(text: String?) {
        mutableState.update { it.copy(searchText = text, query = it.query.copy(text = text.orEmpty().trim())) }
    }

    fun cycleDisplayMode() = discoverPreferences.cycleDisplayMode()

    fun setQuery(query: CatalogueQuery) {
        if (query.sort != state.value.query.sort) discoverPreferences.catalogueSort.set(query.sort)
        mutableState.update {
            it.copy(
                query = query.copy(
                    contentRatings = query.contentRatings intersect discoverPreferences.contentRatings.get(),
                ),
                searchText = query.text.ifEmpty { null }?.let { text -> it.searchText ?: text },
            )
        }
    }

    private fun CatalogueQuery.supported(): CatalogueQuery {
        return if (offlineCatalogueRepository.info.value != null) this else forOnline()
    }

    /** Gives others in a random order. */
    fun shuffle() = mutableState.update { it.copy(randomSeed = Random.nextFloat()) }

    fun saveSearch(name: String) {
        val saved = SavedSearch(name, state.value.query)
        discoverPreferences.savedSearches.getAndSet { searches -> searches.filter { it.name != name } + saved }
    }

    fun openSearch(search: SavedSearch) {
        mutableState.update {
            it.copy(
                query = search.query.supported().copy(
                    contentRatings = search.query.contentRatings intersect discoverPreferences.contentRatings.get(),
                ),
                searchText = search.query.text.ifEmpty { null },
            )
        }
    }

    fun renameSearch(search: SavedSearch, name: String) {
        discoverPreferences.savedSearches.getAndSet { searches ->
            searches.filter { it.name != name || it == search }.map { if (it == search) it.copy(name = name) else it }
        }
    }

    fun deleteSearch(search: SavedSearch) {
        discoverPreferences.savedSearches.getAndSet { it - search }
    }

    fun showFilters(show: Boolean) {
        if (show) loadTags()
        mutableState.update { it.copy(isFiltering = show) }
    }

    private data class Request(
        val query: CatalogueQuery,
        val allowedRatings: Set<SeriesContentRating>,
        val randomSeed: Float,
        val offlineDate: LocalDate?,
    )

    private data class Hiding(
        val library: Boolean,
        val statuses: Set<ReadingStatus>,
        val marked: Boolean,
    )

    data class Entry(
        val listing: CatalogueListing,
        val isInLibrary: Boolean,
    )

    @Immutable
    data class State(
        val query: CatalogueQuery,
        val allowedRatings: Set<SeriesContentRating>,
        val savedSearches: List<SavedSearch>,
        /** Of the full catalogue on the device. Null when it isn't there. */
        val offlineDate: LocalDate? = null,
        /** Whose lists are known. */
        val listTrackers: List<MangaTracker> = emptyList(),
        /** Null while the search bar is closed. */
        val searchText: String? = null,
        val randomSeed: Float = Random.nextFloat(),
        /** Null until it's known. */
        val total: Int? = null,
        val visibleTotal: Int? = null,
        val tags: Tags = Tags.Loading,
        val suggestedCreators: List<String> = emptyList(),
        val isFiltering: Boolean = false,
    ) {
        val isOffline: Boolean
            get() = offlineDate != null

        /** Those that start with what's searched for come first, and then the most used. */
        val suggestedTags: List<BrowsableTag> by lazy {
            if (query.text.length < MIN_SUGGESTION_LENGTH) return@lazy emptyList()
            findTags(query.text).take(MAX_SUGGESTIONS)
        }

        val allowedTags: List<BrowsableTag> by lazy {
            (tags as? Tags.Loaded)?.tags.orEmpty().filter { it.contentRating in allowedRatings }
        }

        fun findTags(text: String): List<BrowsableTag> {
            return allowedTags.filter { it.name.contains(text, ignoreCase = true) }
                .sortedByDescending { it.name.startsWith(text, ignoreCase = true) }
        }
    }

    sealed interface Tags {
        data object Loading : Tags
        data object Failed : Tags
        data class Loaded(val tags: List<BrowsableTag>) : Tags
    }

    companion object {
        private const val MIN_SUGGESTION_LENGTH = 3
        private const val MAX_SUGGESTIONS = 10
    }
}
