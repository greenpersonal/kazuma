package mihon.domain.discover.repository

import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.RelatedEntry
import tachiyomi.domain.manga.model.MangaTracker

interface CatalogueRepository {

    suspend fun getById(id: Long): CatalogueEntry?

    /**
     * @return null when the catalogue doesn't know [remoteId] or can't look it up for [tracker]
     */
    suspend fun getByTracker(tracker: MangaTracker, remoteId: Long): CatalogueEntry?

    suspend fun search(title: String): List<CatalogueEntry>

    suspend fun getBestRated(tagId: Long, publishedBefore2000: Boolean): List<CatalogueEntry>

    suspend fun getSimilar(id: Long): List<RelatedEntry>

    suspend fun getReadersAlsoLike(id: Long): List<RelatedEntry>

    /**
     * @return for each of [aniListIds], the AniList IDs readers recommend with their votes
     */
    suspend fun getVotedRecommendations(aniListIds: List<Long>): Map<Long, List<Pair<Long, Int>>>
}
