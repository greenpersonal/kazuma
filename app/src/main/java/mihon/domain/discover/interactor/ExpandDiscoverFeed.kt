package mihon.domain.discover.interactor

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.DiscoverFeed
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.service.DiscoverPreferences
import mihon.domain.discover.service.DiscoverRanker
import mihon.domain.discover.service.Suggestions
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Instant

@Inject
@SingleIn(AppScope::class)
class ExpandDiscoverFeed(
    private val catalogue: CatalogueRepository,
    private val getFeed: GetDiscoverFeed,
    private val getTaste: GetTaste,
    private val feedback: GetDiscoverFeedback,
    private val library: GetLibraryMatcher,
    private val preferences: DiscoverPreferences,
    private val trackers: RefreshTrackerLists,
) {
    // Marking picks seen changes the feed but leaves its creation time and ranking inputs intact.
    data class Key(
        val createdAt: Instant,
        val trackers: Set<MangaTracker>,
        val allowed: Set<SeriesContentRating>,
        val filter: PickFilter,
    )

    data class Request(val key: Key, val needed: Int)

    data class Result(
        val picks: List<DiscoverPick>,
        val finished: Boolean,
        val failed: Boolean = false,
    )

    private data class Inputs(
        val createdAt: Instant,
        val taste: Taste,
        val suggestions: Map<Long, Suggestions>,
        val candidates: Collection<CatalogueEntry>,
    )

    private val lock = Mutex()
    private val cache = MutableStateFlow<Map<Key, Result>>(emptyMap())
    val results = cache.asStateFlow()

    @Volatile
    private var inputs: Inputs? = null

    fun remember(
        feed: DiscoverFeed,
        taste: Taste,
        suggestions: Map<Long, Suggestions>,
        candidates: Collection<CatalogueEntry>,
    ) {
        inputs = Inputs(feed.createdAt, taste, suggestions, candidates)
        cache.value = emptyMap()
    }

    suspend fun findPick(id: Long): DiscoverPick? {
        val filter = preferences.pickFilter.get()
        if (!filter.isActive) return null
        val feed = getFeed.await() ?: return null
        val key = Key(feed.createdAt, trackers.getTrackers().keys, preferences.contentRatings.get(), filter)
        return cache.value[key]?.picks?.find { it.series.id == id && filter.accepts(it.series, key.allowed) }
    }

    suspend fun await(request: Request, retry: Boolean = false) = withContext(Dispatchers.Default) {
        lock.withLock {
            val key = request.key
            val feed = getFeed.await() ?: return@withLock
            if (feed.createdAt != key.createdAt || key.allowed != preferences.contentRatings.get()) return@withLock
            if (feed.trackers != trackers.getTrackers().keys) {
                inputs = null
                cache.value = mapOf(key to Result(emptyList(), finished = true))
                return@withLock
            }
            if (cache.value[key]?.finished == true && !retry) return@withLock
            val previous = cache.value[key]?.picks.orEmpty()
            try {
                if (retry) publish(key, Result(previous, finished = false))
                val source = inputs?.takeIf { it.createdAt == key.createdAt } ?: run {
                    val lookups = CatalogueLookups { _, _ -> }
                    val taste = getTaste.await(lookups)
                    currentCoroutineContext().ensureActive()
                    if (getFeed.await()?.createdAt != key.createdAt) return@withLock
                    if (lookups.hadFailures && taste.entries.none { (it.weight ?: 0.0) > 0 }) {
                        publish(key, Result(previous, finished = true, failed = true))
                        return@withLock
                    }
                    Inputs(key.createdAt, taste, emptyMap(), emptyList()).also { inputs = it }
                }
                expand(feed, request, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to expand filtered picks" }
                publish(key, Result(cache.value[key]?.picks ?: previous, finished = true, failed = true))
            }
        }
    }

    private suspend fun publish(key: Key, result: Result) {
        currentCoroutineContext().ensureActive()
        if (inputs?.let { it.createdAt != key.createdAt } == true) return
        cache.update { current ->
            val updated = (current - key) + (key to result)
            if (updated.size > 8) updated - updated.keys.first() else updated
        }
    }

    private suspend fun expand(feed: DiscoverFeed, request: Request, source: Inputs) {
        val key = request.key
        val filter = key.filter
        val taste = source.taste
        val excluded = feed.rows.flatMapTo(hashSetOf()) { row -> row.picks.map { it.series.id } }
        val related = source.candidates.filter { it.id in excluded }.flatMapTo(hashSetOf()) { it.relatedIds }
        val rejected = feedback.subscribe().first().keys
        val matcher = library.subscribe().first()
        val candidates = linkedMapOf<Long, CatalogueEntry>()
        fun include(entries: Collection<CatalogueEntry>) {
            for (entry in entries) {
                if (entry.id !in excluded && entry.id !in related && entry.relatedIds.none { it in excluded } &&
                    filter.accepts(entry.series, key.allowed) &&
                    !matcher.has(entry.toListing())
                ) {
                    candidates.putIfAbsent(entry.id, entry)
                }
            }
        }

        fun rank() = DiscoverRanker(
            taste = taste.entries,
            suggestions = source.suggestions,
            candidates = candidates.values,
            libraryTitles = taste.libraryTitles,
            timesShown = feed.timesShown,
            rejectedIds = rejected,
            listedIds = taste.listedIds,
        ).rankAdditional(excluded, TARGET)

        include(source.candidates)
        var picks = rank()
        if (picks.size >= request.needed || taste.entries.none { (it.weight ?: 0.0) > 0 }) {
            publish(key, Result(picks, finished = true))
            return
        }
        val topics = DiscoverRanker.likedTags(taste.entries).filter { it.isTopic }.take(4)
        var failed = false
        for (batch in topics.chunked(2)) {
            if (picks.size >= request.needed) break
            val visible = cache.value[key]?.picks.orEmpty().ifEmpty { picks }
            publish(key, Result(visible, finished = false))
            val responses = coroutineScope {
                batch.map { tag ->
                    async {
                        val query = CatalogueQuery(
                            includedTags = listOf(CatalogueQuery.Tag(tag.id, tag.name)),
                            seriesTypes = filter.seriesTypes,
                            statuses = filter.statuses,
                            contentRatings = filter.contentRatings.ifEmpty { key.allowed },
                        )
                        try {
                            catalogue.getRecommendationCandidates(query)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logcat(LogPriority.ERROR, e) { "Failed to look up filtered recommendations" }
                            null
                        }
                    }
                }.awaitAll()
            }
            if (responses.any { it == null }) failed = true
            responses.filterNotNull().forEach(::include)
            picks = rank()
        }
        if (failed) {
            val retained = cache.value[key]?.picks.orEmpty()
            picks = (retained + picks).distinctBy { it.series.id }.take(TARGET)
        }
        publish(key, Result(picks, finished = true, failed = failed && picks.size < request.needed))
    }

    companion object {
        const val TARGET = 20

        fun request(feed: DiscoverFeed?, filter: PickFilter, allowed: Set<SeriesContentRating>, count: Int): Request? {
            if (!filter.isActive || count >= TARGET || feed == null || feed.rows.isEmpty() ||
                feed.contentRatings != allowed
            ) {
                return null
            }
            return Request(Key(feed.createdAt, feed.trackers, allowed, filter), TARGET - count)
        }
    }
}
