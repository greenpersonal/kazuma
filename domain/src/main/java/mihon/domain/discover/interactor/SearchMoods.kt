package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.MoodMatch
import mihon.domain.discover.model.MoodSearch
import mihon.domain.discover.model.rankMoodMatches

@Inject
class SearchMoods(
    private val tags: GetCatalogueTags,
    private val search: SearchCatalogue,
    private val feed: GetDiscoverFeed,
) {
    data class Batch(
        val matches: List<MoodMatch>,
        val next: List<Source>,
    )

    /**
     * @property page the one to load next, or null when there are no more
     * @property held loaded already, but something from another source could still come before it
     */
    data class Source(
        val query: CatalogueQuery,
        val strength: Int,
        val page: Int? = 1,
        val held: List<MoodMatch> = emptyList(),
    )

    suspend fun await(selection: MoodSearch, remaining: List<Source>?): Batch = withContext(Dispatchers.Default) {
        val sources = remaining ?: selection.queries(tags.await()).mapIndexed { index, query ->
            val strength = if (selection.moods.size == 2 && index > 0) 2 else 3 - index
            Source(query, strength)
        }
        val permits = Semaphore(2)
        val loaded = sources.map { source ->
            async {
                permits.withPermit { source.load() }
            }
        }.awaitAll()
        val sort = selection.sort
        if (sort == null) {
            val personal = feed.await()?.rows.orEmpty().flatMap { row -> row.picks.map { it.series.id } }.toSet()
            Batch(
                matches = rankMoodMatches(
                    loaded.flatMap { it.held },
                    personal,
                    mature = selection.moods.any { it.isMature },
                ),
                next = loaded.filter { it.page != null }.map { it.copy(held = emptyList()) },
            )
        } else {
            merge(loaded, sort.comparator())
        }
    }

    private suspend fun Source.load(): Source {
        if (page == null || held.isNotEmpty()) return this
        val result = search.await(query, page, 0f)
        val evidence = query.includedTags.mapTo(linkedSetOf()) { it.name }
        return copy(
            page = if (result.hasNext) page + 1 else null,
            held = result.entries
                .filter { query.contentRatings.isEmpty() || it.series.contentRating in query.contentRatings }
                .map { MoodMatch(it, evidence, strength) },
        )
    }

    /** Takes from the sources in order, until one runs out that has more pages and so may have what comes next. */
    private fun merge(sources: List<Source>, order: Comparator<CatalogueListing>): Batch {
        val queues = sources.map { it to ArrayDeque(it.held) }
        val merged = mutableListOf<MoodMatch>()
        while (queues.none { (source, queue) -> queue.isEmpty() && source.page != null }) {
            val (_, first) = queues.filter { (_, queue) -> queue.isNotEmpty() }
                .minWithOrNull(compareBy(order) { (_, queue) -> queue.first().listing })
                ?: break
            merged += first.removeFirst()
        }
        val matches = merged.groupBy { it.listing.series.id }.values.map { group ->
            group.first().copy(evidence = group.flatMapTo(linkedSetOf()) { it.evidence })
        }
        return Batch(
            matches = matches,
            next = queues.map { (source, queue) -> source.copy(held = queue.toList()) }
                .filter { it.page != null || it.held.isNotEmpty() },
        )
    }
}
