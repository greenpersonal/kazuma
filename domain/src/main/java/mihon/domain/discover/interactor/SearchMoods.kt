package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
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

    data class Source(val query: CatalogueQuery, val strength: Int, val page: Int = 1)

    suspend fun await(selection: MoodSearch, remaining: List<Source>?): Batch = withContext(Dispatchers.Default) {
        val sources = remaining ?: selection.queries(tags.await()).mapIndexed { index, query ->
            val strength = if (selection.moods.size == 2 && index > 0) 2 else 3 - index
            Source(query, strength)
        }
        val permits = Semaphore(2)
        val pages = sources.map { source ->
            async {
                permits.withPermit {
                    source to search.await(source.query, source.page, 0f)
                }
            }
        }.awaitAll()
        val matches = pages.flatMap { (source, page) ->
            val evidence = source.query.includedTags.mapTo(linkedSetOf()) { it.name }
            page.entries.map { MoodMatch(it, evidence, source.strength) }
        }
        val personal = feed.await()?.rows.orEmpty().flatMap { row -> row.picks.map { it.series.id } }.toSet()
        Batch(
            rankMoodMatches(matches, personal),
            pages.mapNotNull { (source, page) -> if (page.hasNext) source.copy(page = source.page + 1) else null },
        )
    }
}
