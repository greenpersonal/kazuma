package mihon.data.discover

import android.content.Context
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeed
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.LibraryTitle
import mihon.domain.discover.model.ReadingSummary
import mihon.domain.discover.repository.DiscoverRepository
import tachiyomi.core.common.util.system.logcat
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.data.subscribeToOneOrNull
import tachiyomi.domain.manga.model.MangaStatus
import java.io.File
import kotlin.time.Clock

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DiscoverRepositoryImpl(
    private val context: Context,
    private val database: Database,
    private val json: Json,
) : DiscoverRepository {

    private val feedFile by lazy { File(context.filesDir, "discover_feed.json") }
    private val feed = MutableStateFlow<DiscoverFeed?>(null)
    private val feedLock = Mutex()
    private var isFeedLoaded = false

    override fun getFeedAsFlow(): Flow<DiscoverFeed?> = flow {
        feedLock.withLock { loadFeed() }
        emitAll(feed)
    }

    private suspend fun loadFeed() {
        if (isFeedLoaded) return
        feed.value = readFeed()
        isFeedLoaded = true
    }

    private suspend fun readFeed(): DiscoverFeed? = withContext(Dispatchers.IO) {
        if (!feedFile.exists()) return@withContext null
        try {
            json.decodeFromString<DiscoverFeed>(feedFile.readText())
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read the saved picks" }
            null
        }
    }

    override suspend fun setFeed(feed: DiscoverFeed) {
        feedLock.withLock { saveFeed(feed) }
    }

    override suspend fun addSeen(seriesIds: Set<Long>) {
        feedLock.withLock {
            loadFeed()
            val feed = feed.value ?: return
            // New picks may have replaced the ones that were on screen
            val seen = feed.rows.flatMap { it.picks }.map { it.series.id }.filter { it in seriesIds }
            if (!feed.seen.containsAll(seen)) saveFeed(feed.copy(seen = feed.seen + seen))
        }
    }

    private suspend fun saveFeed(feed: DiscoverFeed) {
        withContext(Dispatchers.IO) {
            val newFile = File(feedFile.path + ".new")
            newFile.writeText(json.encodeToString(feed))
            check(newFile.renameTo(feedFile)) { "Failed to save the picks" }
        }
        this.feed.value = feed
        isFeedLoaded = true
    }

    override suspend fun getReadingSummaries(): List<ReadingSummary> {
        return database.discoverQueries.getReadingSummaries(::ReadingSummary).awaitAsList()
    }

    override fun getLibraryTitlesAsFlow(): Flow<List<LibraryTitle>> {
        return database.discoverQueries.getLibraryTitles(::LibraryTitle).subscribeToList()
    }

    override fun getFeedbackAsFlow(): Flow<Map<Long, DiscoverFeedback>> {
        return database.discoverQueries.getFeedback(::Pair).subscribeToList().map { it.toMap() }
    }

    override suspend fun setFeedback(seriesId: Long, feedback: DiscoverFeedback) {
        database.discoverQueries.setFeedback(seriesId, feedback)
    }

    override suspend fun restoreFeedback(entries: Map<Long, DiscoverFeedback>) {
        database.transaction {
            entries.forEach { (id, feedback) -> database.discoverQueries.restoreFeedback(id, feedback) }
        }
    }

    override suspend fun removeFeedback(seriesId: Long) {
        database.discoverQueries.removeFeedback(seriesId)
    }

    override fun getLinkedSeriesAsFlow(mangaId: Long): Flow<CatalogueSeries?> {
        return database.discoverQueries.getLinkedSeries(mangaId, ::mapSeries).subscribeToOneOrNull()
    }

    override suspend fun getLinkedSeries(mangaIds: List<Long>): Map<Long, CatalogueSeries> {
        if (mangaIds.isEmpty()) return emptyMap()
        return database.discoverQueries.getLinkedSeriesForMangas(mangaIds) {
                mangaId,
                seriesId,
                title,
                altTitles,
                authors,
                artists,
                description,
                genres,
                status,
                cover,
                year,
            ->
            mangaId to mapSeries(seriesId, title, altTitles, authors, artists, description, genres, status, cover, year)
        }.awaitAsList().toMap()
    }

    override suspend fun getLinkedMangaId(seriesId: Long): Long? {
        return database.discoverQueries.getLinkedMangaId(seriesId).awaitAsOneOrNull()
    }

    override suspend fun linkSeries(mangaId: Long, series: CatalogueSeries, previousMangaId: Long?) {
        database.transaction {
            database.discoverQueries.linkSeries(
                mangaId = mangaId,
                seriesId = series.id,
                title = series.title,
                altTitles = series.altTitles,
                authors = series.authors,
                artists = series.artists,
                description = series.description,
                genres = series.genres,
                status = series.status,
                cover = series.coverUrl,
                year = series.year?.toLong(),
                linkedAt = Clock.System.now(),
            )
            if (previousMangaId != null && previousMangaId != mangaId) {
                database.discoverQueries.unlinkMatchingSeries(previousMangaId, series.id)
            }
        }
    }

    override suspend fun unlinkSeries(mangaId: Long) {
        database.discoverQueries.unlinkSeries(mangaId)
    }

    private fun mapSeries(
        seriesId: Long,
        title: String,
        altTitles: List<String>,
        authors: List<String>,
        artists: List<String>,
        description: String?,
        genres: List<String>,
        status: MangaStatus,
        cover: String?,
        year: Long?,
    ): CatalogueSeries = CatalogueSeries(
        id = seriesId,
        title = title,
        altTitles = altTitles,
        authors = authors,
        artists = artists,
        description = description,
        genres = genres,
        status = status,
        coverUrl = cover,
        year = year?.toInt(),
    )
}
