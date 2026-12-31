package mihon.domain.discover.repository

import mihon.domain.discover.model.SeriesReviewPage
import mihon.domain.discover.model.SeriesTrackerInfo
import tachiyomi.domain.manga.model.MangaTracker

interface SeriesCommunityRepository {
    suspend fun getInfo(tracker: MangaTracker, remoteId: Long): SeriesTrackerInfo?

    suspend fun getHikkaInfo(slug: String, remoteId: Long): SeriesTrackerInfo?

    suspend fun getReviews(tracker: MangaTracker, remoteId: Long, page: Int): SeriesReviewPage
}
