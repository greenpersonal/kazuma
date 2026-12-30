package mihon.domain.discover.repository

import kotlinx.coroutines.flow.Flow
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeed
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.LibraryTitle
import mihon.domain.discover.model.ReadingSummary

interface DiscoverRepository {

    fun getFeedAsFlow(): Flow<DiscoverFeed?>

    suspend fun setFeed(feed: DiscoverFeed)

    suspend fun addSeen(seriesIds: Set<Long>)

    suspend fun getReadingSummaries(): List<ReadingSummary>

    fun getLibraryTitlesAsFlow(): Flow<List<LibraryTitle>>

    fun getFeedbackAsFlow(): Flow<Map<Long, DiscoverFeedback>>

    suspend fun setFeedback(seriesId: Long, feedback: DiscoverFeedback)

    suspend fun restoreFeedback(entries: Map<Long, DiscoverFeedback>)

    suspend fun removeFeedback(seriesId: Long)

    fun getLinkedSeriesAsFlow(mangaId: Long): Flow<CatalogueSeries?>

    suspend fun getLinkedSeries(mangaIds: List<Long>): Map<Long, CatalogueSeries>

    suspend fun getLinkedMangaId(seriesId: Long): Long?

    suspend fun linkSeries(mangaId: Long, series: CatalogueSeries, previousMangaId: Long? = null)

    suspend fun unlinkSeries(mangaId: Long)
}
