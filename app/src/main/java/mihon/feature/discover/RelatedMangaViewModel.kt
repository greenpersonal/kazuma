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
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.getNameForMangaInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mihon.domain.discover.interactor.GetLibraryMatcher
import mihon.domain.discover.interactor.GetLinkedSeries
import mihon.domain.discover.interactor.GetRelatedManga
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.RelatedManga
import mihon.domain.discover.model.SeriesRelation
import mihon.domain.discover.service.LibraryMatcher
import mihon.domain.discover.service.TitleMatcher
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

@AssistedInject
class RelatedMangaViewModel(
    @Assisted private val mangaId: Long,
    @Assisted private val isComplete: Boolean,
    private val getManga: GetManga,
    private val getLinkedSeries: GetLinkedSeries,
    private val getRelatedManga: GetRelatedManga,
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
    private val basePreferences: BasePreferences,
    getLibraryMatcher: GetLibraryMatcher,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        /** @param isComplete whether it's for the screen with all of them, rather than the row on the manga's page */
        fun create(mangaId: Long, isComplete: Boolean): RelatedMangaViewModel
    }

    val coverManga = MutableStateFlow<Manga?>(null)
    private val fromCatalogue = MutableStateFlow<RelatedManga?>(null)
    private val fromSource = MutableStateFlow<SourceManga?>(null)
    private val recommendationLoad = MutableStateFlow(RecommendationLoad.Idle)
    private var loadJob: Job? = null
    private var recommendationJob: Job? = null

    val state: StateFlow<State> = combine(
        fromCatalogue,
        fromSource,
        getLibraryMatcher.subscribe(),
        recommendationLoad,
        ::createState,
    )
        .stateIn(viewModelScope, SharingStarted.Eagerly, State())

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        resetRecommendations()
        fromCatalogue.value = null
        fromSource.value = null
        if (!isComplete && basePreferences.downloadedOnly.get()) {
            fromCatalogue.value = RelatedManga()
            fromSource.value = SourceManga()
            return
        }
        loadJob = viewModelScope.launch {
            // One that was just found on a source doesn't say who made it until its page is loaded
            val manga = getManga.subscribe(mangaId).first { it.initialized }
            if (isComplete) coverManga.value = manga
            launch {
                val source = sourceManager.getOrStub(manga.source)
                fromSource.value = SourceManga(
                    sourceName = source.getNameForMangaInfo(sourcePreferences),
                    entries = getRelatedManga.fromSource(manga),
                )
            }
            getLinkedSeries.subscribe(mangaId)
                .map { it?.id }
                .distinctUntilChanged()
                .collectLatest { seriesId ->
                    resetRecommendations()
                    fromCatalogue.value = null
                    fromCatalogue.value = getRelatedManga.fromCatalogue(manga, seriesId, isComplete)
                }
        }
    }

    private fun resetRecommendations() {
        recommendationJob?.cancel()
        recommendationLoad.value = RecommendationLoad.Idle
    }

    fun loadExpandedRecommendations() {
        val related = fromCatalogue.value ?: return
        val seriesId = related.expandableRecommendationsId ?: return
        if (recommendationLoad.value !in listOf(RecommendationLoad.Idle, RecommendationLoad.Failed)) return

        recommendationLoad.value = RecommendationLoad.Loading
        recommendationJob = viewModelScope.launch {
            val result = getRelatedManga.expandedRecommendations(seriesId)
            fromCatalogue.value = related.copy(
                recommended = (related.recommended + result.entries).distinctBy { it.series.id },
            )
            recommendationLoad.value = if (result.hasFailed) RecommendationLoad.Failed else RecommendationLoad.Loaded
        }
    }

    private fun createState(
        related: RelatedManga?,
        source: SourceManga?,
        libraryMatcher: LibraryMatcher,
        recommendationLoad: RecommendationLoad,
    ): State {
        fun CatalogueListing.toItem(relation: SeriesRelation? = null) =
            RelatedItem.InCatalogue(series, relation, rating, isInLibrary = libraryMatcher.has(this))

        return State(
            isLoading = related == null || (isComplete && source == null),
            hasFailed = related?.hasFailed == true,
            sameSeries = related?.sameSeries.orEmpty().map { (relation, listing) -> listing.toItem(relation) },
            recommended = related?.recommended.orEmpty().map { it.toItem() },
            creators = related?.creators.orEmpty(),
            byCreators = related?.byCreators.orEmpty().map { it.toItem() },
            sourceName = source?.sourceName.orEmpty(),
            fromSource = source?.entries.orEmpty().map { RelatedItem.OnSource(it) },
            catalogueRating = related?.catalogueRating,
            canExpandRecommendations = related?.expandableRecommendationsId != null,
            recommendationLoad = recommendationLoad,
        )
    }

    private data class SourceManga(
        val sourceName: String = "",
        val entries: List<Manga> = emptyList(),
    )

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val hasFailed: Boolean = false,
        val sameSeries: List<RelatedItem> = emptyList(),
        val recommended: List<RelatedItem> = emptyList(),
        val creators: List<String> = emptyList(),
        val byCreators: List<RelatedItem> = emptyList(),
        val sourceName: String = "",
        val fromSource: List<RelatedItem> = emptyList(),
        val catalogueRating: Double? = null,
        val canExpandRecommendations: Boolean = false,
        val recommendationLoad: RecommendationLoad = RecommendationLoad.Idle,
    ) {
        val isEmpty: Boolean
            get() = sameSeries.isEmpty() && recommended.isEmpty() && byCreators.isEmpty() && fromSource.isEmpty() &&
                !canExpandRecommendations

        /** Some of each, as a series with dozens of side stories would otherwise leave no room for anything else. */
        val preview: List<RelatedItem> by lazy {
            (sameSeries.take(MAX_SAME_SERIES) + recommended.take(MAX_RECOMMENDED) + fromSource.take(MAX_FROM_SOURCE))
                .distinctBy { item -> TitleMatcher.normalize(item.title).ifEmpty { item.title } }
        }
    }

    enum class RecommendationLoad { Idle, Loading, Loaded, Failed }

    companion object {
        private const val MAX_SAME_SERIES = 6
        private const val MAX_RECOMMENDED = 14
        private const val MAX_FROM_SOURCE = 10
    }
}

@Immutable
sealed interface RelatedItem {
    val title: String
    val isInLibrary: Boolean

    data class InCatalogue(
        val series: CatalogueSeries,
        val relation: SeriesRelation?,
        val rating: Double?,
        override val isInLibrary: Boolean,
    ) : RelatedItem {
        override val title = series.title
    }

    data class OnSource(val manga: Manga) : RelatedItem {
        override val title = manga.title
        override val isInLibrary = manga.favorite
    }
}
