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
     * @param remoteIds at most 25 IDs on [tracker], which has to be one of [VOTING_TRACKERS]
     * @return for each of them, the IDs of what readers recommend on that tracker with their votes
     */
    suspend fun getVotedRecommendations(
        tracker: MangaTracker,
        remoteIds: List<Long>,
    ): Map<Long, List<Pair<Long, Int>>>

    companion object {
        val VOTING_TRACKERS = listOf(MangaTracker.AniList, MangaTracker.MyAnimeList, MangaTracker.MangaUpdates)
    }
}
