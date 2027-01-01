package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.DiscoverFeed
import mihon.domain.discover.model.TasteEntry
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.service.DiscoverPreferences
import mihon.domain.discover.service.DiscoverRanker
import mihon.domain.discover.service.Suggestions
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * Makes new picks from what the reader likes. Without anything they have read or scored, the feed has no rows.
 */
@Inject
class RefreshDiscoverFeed(
    private val getTaste: GetTaste,
    private val expandDiscoverFeed: ExpandDiscoverFeed,
    private val refreshTrackerLists: RefreshTrackerLists,
    private val catalogueRepository: CatalogueRepository,
    private val discoverRepository: DiscoverRepository,
    private val discoverPreferences: DiscoverPreferences,
) {

    suspend fun await(onProgress: (done: Int, total: Int) -> Unit) = withContext(Dispatchers.Default) {
        val lookups = CatalogueLookups(onProgress)
        val trackers = refreshTrackerLists.getTrackers().keys
        refreshTrackerLists.await(maxAge = 1.hours)
        val taste = getTaste.await(lookups)
        val contentRatings = discoverPreferences.contentRatings.get()
        val seeds = taste.entries
            .filter { it.weight != null && it.weight!! > DiscoverRanker.MIN_SEED_WEIGHT }
            .sortedWith(compareByDescending<TasteEntry> { it.weight }.thenByDescending { it.lastRead })
            .take(MAX_SEEDS)

        val similar = lookups.map(seeds) { catalogueRepository.getSimilar(it.entry.id) }
        val coRead = lookups.map(seeds) { catalogueRepository.getReadersAlsoLike(it.entry.id) }
        val bestRated = lookups.map(
            DiscoverRanker.likedTags(taste.entries).take(MAX_TAGS).flatMap {
                listOf(it.id to true, it.id to false)
            },
        ) { (tagId, publishedBefore2000) ->
            catalogueRepository.getBestRated(tagId, publishedBefore2000)
        }

        val candidates = HashMap<Long, CatalogueEntry>()
        (similar + coRead).forEach { related -> related.orEmpty().forEach { candidates[it.entry.id] = it.entry } }
        bestRated.forEach { entries -> entries.orEmpty().forEach { candidates.putIfAbsent(it.id, it) } }

        val votes = getVotes(lookups, seeds, taste.entries, candidates)
        val suggestions = seeds.mapIndexed { index, seed ->
            seed.entry.id to Suggestions(
                coRead = coRead[index].orEmpty().map { it.entry.id to it.score },
                voted = votes[seed.entry.id].orEmpty(),
            )
        }
            .toMap()

        val lastFeed = discoverRepository.getFeedAsFlow().first()
        val timesShown = lastFeed?.countShown().orEmpty()
        val pastSubjects = lastFeed?.addSubjects().orEmpty()
        val rows = DiscoverRanker(
            taste = taste.entries,
            suggestions = suggestions,
            candidates = candidates.values,
            libraryTitles = taste.libraryTitles,
            timesShown = timesShown,
            rejectedIds = discoverRepository.getFeedbackAsFlow().first().keys,
            listedIds = taste.listedIds,
            pastSubjects = pastSubjects,
        )
            .rank()
        val feed = DiscoverFeed(
            rows = rows,
            createdAt = Clock.System.now(),
            timesShown = timesShown,
            contentRatings = contentRatings,
            trackers = trackers,
            pastSubjects = pastSubjects,
        )
        discoverRepository.setFeed(feed)
        expandDiscoverFeed.remember(feed, taste, suggestions, candidates.values)
    }

    private suspend fun getVotes(
        lookups: CatalogueLookups,
        seeds: List<TasteEntry>,
        taste: List<TasteEntry>,
        candidates: MutableMap<Long, CatalogueEntry>,
    ): Map<Long, List<Pair<Long, Int>>> {
        val requests = CatalogueRepository.VOTING_TRACKERS.flatMap { tracker ->
            val remoteIds = seeds.mapNotNull { it.entry.trackerIds[tracker] }
            // AniList answers for many at once
            remoteIds.chunked(if (tracker == MangaTracker.AniList) 25 else 1).map { tracker to it }
        }
        val votes = lookups.map(requests, isOptional = true) { (tracker, remoteIds) ->
            catalogueRepository.getVotedRecommendations(tracker, remoteIds)
                .map { (seedId, recommended) -> TrackerId(tracker, seedId) to recommended }
        }
            .filterNotNull()
            .flatten()
            .toMap()

        val seriesIds = HashMap<TrackerId, Long>()
        (candidates.values + taste.map { it.entry }).forEach { entry ->
            entry.trackerIds.forEach { (tracker, id) -> seriesIds[TrackerId(tracker, id)] = entry.id }
        }
        val unknownIds = votes.flatMap { (seed, recommended) ->
            recommended.map { (id, voteCount) -> TrackerId(seed.tracker, id) to voteCount }
        }
            .filter { (id, _) -> id !in seriesIds }
            .groupBy({ it.first }, { it.second })
            .entries
            .sortedByDescending { it.value.sum() }
            .take(MAX_VOTED_LOOKUPS)
            .map { it.key }
        lookups.map(unknownIds) { it to catalogueRepository.getByTracker(it.tracker, it.id) }
            .forEach { found ->
                val (id, entry) = found ?: return@forEach
                if (entry == null) return@forEach
                seriesIds[id] = entry.id
                candidates.putIfAbsent(entry.id, entry)
            }

        return seeds.associate { seed ->
            seed.entry.id to seed.entry.trackerIds.flatMap { (tracker, seedId) ->
                votes[TrackerId(tracker, seedId)].orEmpty().mapNotNull { (id, voteCount) ->
                    seriesIds[TrackerId(tracker, id)]?.let { it to voteCount }
                }
            }
        }
    }

    private data class TrackerId(val tracker: MangaTracker, val id: Long)

    companion object {
        private const val MAX_SEEDS = 30
        private const val MAX_TAGS = 8
        private const val MAX_VOTED_LOOKUPS = 90
    }
}
