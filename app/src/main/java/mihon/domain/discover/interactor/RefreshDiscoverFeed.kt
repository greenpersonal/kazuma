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
import mihon.domain.discover.service.DiscoverRanker
import mihon.domain.discover.service.Suggestions
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Clock

/**
 * Makes new picks from what the reader likes. Without anything they have read or scored, the feed has no rows.
 */
@Inject
class RefreshDiscoverFeed(
    private val getTaste: GetTaste,
    private val catalogueRepository: CatalogueRepository,
    private val discoverRepository: DiscoverRepository,
) {

    suspend fun await(onProgress: (done: Int, total: Int) -> Unit) = withContext(Dispatchers.Default) {
        val lookups = CatalogueLookups(onProgress)
        val taste = getTaste.await(lookups)
        val seeds = taste.entries
            .filter { it.weight != null && it.weight!! > DiscoverRanker.MIN_SEED_WEIGHT }
            .sortedWith(compareByDescending<TasteEntry> { it.weight }.thenByDescending { it.lastRead })
            .take(MAX_SEEDS)

        val similar = lookups.map(seeds) { catalogueRepository.getSimilar(it.entry.id) }
        val coRead = lookups.map(seeds) { catalogueRepository.getReadersAlsoLike(it.entry.id) }
        val bestRated = lookups.map(
            likedTags(taste.entries).flatMap {
                listOf(it to true, it to false)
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

        val previous = discoverRepository.getFeedAsFlow().first()
        val rows = DiscoverRanker(
            taste = taste.entries,
            suggestions = suggestions,
            candidates = candidates.values,
            libraryTitles = taste.libraryTitles,
            timesShown = previous?.timesShown.orEmpty(),
        )
            .rank()
        discoverRepository.setFeed(
            DiscoverFeed(
                rows = rows,
                createdAt = Clock.System.now(),
                timesShown = countShown(previous?.timesShown.orEmpty(), rows.flatMap { it.picks }.map { it.series.id }),
            ),
        )
    }

    private fun countShown(previous: Map<Long, Int>, shown: List<Long>): Map<Long, Int> {
        // One that was left out for a while may come back
        val faded = previous.mapValues { (_, times) -> times - 1 }.filterValues { it > 0 }
        return faded + shown.associateWith { ((previous[it] ?: 0) + 2).coerceAtMost(MAX_TIMES_SHOWN) }
    }

    /** The tags that set apart what the reader likes, to find series nobody has connected to it yet. */
    private fun likedTags(taste: List<TasteEntry>): List<Long> {
        val scores = HashMap<Long, Double>()
        taste.forEach { entry ->
            val weight = entry.weight ?: return@forEach
            DiscoverRanker.tagVector(entry.entry).forEach { (tag, value) ->
                scores.merge(tag, weight * value, Double::plus)
            }
        }
        val commonTags = taste.flatMap { it.entry.tags }
            .filter { it.tag.seriesCount > MIN_TAG_SERIES }
            .mapTo(HashSet()) { it.tag.id }
        return scores.entries
            .filter { it.key in commonTags && it.value > 0 }
            .sortedByDescending { it.value }
            .take(MAX_TAGS)
            .map { it.key }
    }

    private suspend fun getVotes(
        lookups: CatalogueLookups,
        seeds: List<TasteEntry>,
        taste: List<TasteEntry>,
        candidates: MutableMap<Long, CatalogueEntry>,
    ): Map<Long, List<Pair<Long, Int>>> {
        val seedByAniListId = seeds.filter { it.entry.aniListId != null }.associateBy { it.entry.aniListId!! }
        val votes = lookups.map(seedByAniListId.keys.chunked(25)) { catalogueRepository.getVotedRecommendations(it) }
            .filterNotNull()
            .fold(emptyMap<Long, List<Pair<Long, Int>>>()) { all, some -> all + some }

        val seriesIds = (candidates.values + taste.map { it.entry })
            .filter { it.aniListId != null }
            .associateTo(HashMap()) { it.aniListId!! to it.id }
        val unknownIds = votes.values.flatten()
            .filter { (aniListId, _) -> aniListId !in seriesIds }
            .groupBy({ it.first }, { it.second })
            .entries
            .sortedByDescending { it.value.sum() }
            .take(MAX_VOTED_LOOKUPS)
            .map { it.key }
        lookups.map(unknownIds) { aniListId ->
            aniListId to catalogueRepository.getByTracker(MangaTracker.AniList, aniListId)
        }
            .forEach { found ->
                val (aniListId, entry) = found ?: return@forEach
                if (entry == null) return@forEach
                seriesIds[aniListId] = entry.id
                candidates.putIfAbsent(entry.id, entry)
            }

        return votes.entries.associate { (aniListId, recommended) ->
            seedByAniListId.getValue(aniListId).entry.id to recommended.mapNotNull { (id, voteCount) ->
                seriesIds[id]?.let { it to voteCount }
            }
        }
    }

    companion object {
        private const val MAX_SEEDS = 30
        private const val MAX_TAGS = 8
        private const val MIN_TAG_SERIES = 150
        private const val MAX_VOTED_LOOKUPS = 60
        private const val MAX_TIMES_SHOWN = 6
    }
}
