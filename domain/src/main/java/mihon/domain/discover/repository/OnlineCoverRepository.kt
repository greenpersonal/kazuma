package mihon.domain.discover.repository

import mihon.domain.discover.model.CoverProvider
import mihon.domain.discover.model.OnlineCover
import tachiyomi.domain.manga.model.MangaTracker

interface OnlineCoverRepository {
    suspend fun getCovers(provider: CoverProvider, id: String): List<OnlineCover>

    suspend fun findMangaDexId(titles: List<String>, trackerIds: Map<MangaTracker, Long>): String?
}
