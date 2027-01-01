package mihon.domain.discover.repository

import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.RelatedEntry
import mihon.domain.discover.model.SeriesRelation
import mihon.domain.discover.service.TitleMatcher
import tachiyomi.domain.manga.model.MangaTracker

interface CatalogueRepository {

    suspend fun getById(id: Long): CatalogueEntry?

    /**
     * @return null when the catalogue doesn't know [remoteId] or can't look it up for [tracker]
     */
    suspend fun getByTracker(tracker: MangaTracker, remoteId: Long): CatalogueEntry?

    suspend fun search(title: String): List<CatalogueEntry>

    /**
     * @param page starts at 1
     * @param randomSeed between 0 and 1
     */
    suspend fun search(query: CatalogueQuery, page: Int, randomSeed: Float): CataloguePage

    /** Full entries for ranking by tag, with the reader's filters applied. */
    suspend fun getRecommendationCandidates(query: CatalogueQuery): List<CatalogueEntry>

    suspend fun getTags(): List<BrowsableTag>

    /** Those of the series that fit [name] best, which can have others among them. */
    suspend fun getCreators(name: String): List<String>

    suspend fun getBestRated(tagId: Long, publishedBefore2000: Boolean): List<CatalogueEntry>

    suspend fun getSimilar(id: Long): List<RelatedEntry>

    suspend fun getReadersAlsoLike(id: Long): List<RelatedEntry>

    /** Its sequels, spin-offs and the like that can be read here, which leaves out novels. */
    suspend fun getSameSeries(id: Long): List<Pair<SeriesRelation, CatalogueEntry>>

    /**
     * @param remoteIds at most 25 IDs on [tracker], which has to be one of [VOTING_TRACKERS]
     * @param allPages fetch further pages where the tracker supports pagination
     * @return for each of them, the IDs of what readers recommend on that tracker with their votes
     */
    suspend fun getVotedRecommendations(
        tracker: MangaTracker,
        remoteIds: List<Long>,
        allPages: Boolean = false,
    ): Map<Long, List<Pair<Long, Int>>>

    companion object {
        val VOTING_TRACKERS = listOf(MangaTracker.AniList, MangaTracker.MyAnimeList, MangaTracker.MangaUpdates)
    }
}

/** The one with the same title, unless it's by someone else than [author]. */
suspend fun CatalogueRepository.getByTitle(title: String, author: String?): CatalogueEntry? {
    return search(title)
        .filter { TitleMatcher.hasTitle(it.series, title) }
        .firstOrNull { TitleMatcher.hasAuthor(it.series, author) != false }
}
