package mihon.data.discover

import android.content.Context
import android.system.Os
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.squareup.zstd.okio.zstdDecompress
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import logcat.LogPriority
import mihon.data.discover.model.NetworkBrowsableTag
import mihon.data.discover.model.NetworkSeries
import mihon.data.discover.model.toTrackerIds
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.repository.OfflineCatalogueRepository
import mihon.domain.discover.repository.OfflineCatalogueRepository.Info
import mihon.domain.discover.repository.OfflineCatalogueRepository.NotEnoughSpaceException
import mihon.domain.discover.repository.OfflineCatalogueRepository.Step
import mihon.domain.discover.service.LibraryMatcher
import mihon.domain.discover.service.ReadingStatuses
import okio.BufferedSource
import okio.HashingSource
import okio.IOException
import okio.appendingSink
import okio.blackholeSink
import okio.buffer
import okio.sink
import okio.source
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration
import kotlin.time.TimeSource

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class OfflineCatalogueRepositoryImpl(
    context: Context,
    network: NetworkHelper,
    private val json: Json,
) : OfflineCatalogueRepository {

    private val directory = File(context.noBackupFilesDir, "catalogue")
    private var database = File(directory, "catalogue.db")
    private val matchesFile = File(directory, "library-matches.json")

    @Serializable
    private data class Matches(val key: String, val ids: Set<Long>)

    private val infoFile = File(directory, "catalogue.json")
    private val temporaryDirectory = context.cacheDir

    // It can take a while, and has nothing to do in the cache
    private val client by lazy {
        network.client.newBuilder()
            .callTimeout(Duration.ZERO)
            .cache(null)
            .build()
    }

    private val lock = Mutex()
    private var connection: SQLiteConnection? = null

    private val mutableInfo = MutableStateFlow(readInfo()?.toInfo())
    override val info: StateFlow<Info?> = mutableInfo.asStateFlow()

    private fun readInfo(): StoredInfo? {
        if (!infoFile.exists()) return null
        return try {
            json.decodeFromString<StoredInfo>(infoFile.readText()).takeIf {
                it.version == OfflineCatalogueSchema.VERSION && it.file().exists()
            }?.also { database = it.file() }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read what's in the downloaded catalogue" }
            null
        }
    }

    private fun StoredInfo.file() = File(directory, if (alternate) "catalogue-alt.db" else "catalogue.db")

    private fun StoredInfo.toInfo() = Info(date, seriesCount, size = database.length())

    /** @return null when there's no database, or it doesn't work */
    private suspend fun <T> read(block: (SQLiteConnection) -> T): T? {
        if (info.value == null) return null
        return withContext(Dispatchers.IO) {
            lock.withLock {
                if (info.value == null) return@withLock null
                try {
                    val open = connection ?: BundledSQLiteDriver().open(database.path).also {
                        it.execSQL("PRAGMA query_only = 1")
                        it.execSQL("PRAGMA cache_size = -8000")
                        connection = it
                    }
                    block(open)
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Failed to use the downloaded catalogue" }
                    null
                }
            }
        }
    }

    suspend fun search(query: CatalogueQuery, page: Int, randomSeed: Float): CataloguePage? = read { connection ->
        val start = TimeSource.Monotonic.markNow()
        val request = OfflineCatalogueQuery(query, randomSeed)
        val total = connection.query(request.countSql(), request.countArguments) { it.getLong(0).toInt() }.single()
        val offset = (page - 1) * CatalogueClient.SEARCH_PAGE_SIZE
        val found = connection.query(
            request.pageSql(limit = CatalogueClient.SEARCH_PAGE_SIZE, offset = offset),
            request.arguments,
        ) { it.getLong(0) }
        CataloguePage(
            entries = connection.getListings(found, request.ratingColumn ?: "rating"),
            total = total,
            hasNext = offset + found.size < total && found.isNotEmpty(),
        )
            .also { logcat { "Found $total offline in ${start.elapsedNow()}" } }
    }

    override suspend fun visibleCount(query: CatalogueQuery, excluded: Set<Long>): Int? = read { connection ->
        val request = OfflineCatalogueQuery(query, 0f)
        connection.query(request.countSql(excluded), request.countArguments) { it.getLong(0).toInt() }.single()
    }

    // Keep the title scan off the paging connection. Only possible title matches need author verification.
    override suspend fun hiddenIds(
        library: LibraryMatcher?,
        statuses: ReadingStatuses,
        hidden: Set<ReadingStatus>,
    ): Set<Long>? = withContext(Dispatchers.IO) {
        if (library == null && hidden.isEmpty()) return@withContext emptySet()
        val snapshot = info.value ?: return@withContext null
        val key = if (library != null && hidden.isEmpty()) {
            "1:" + snapshot.date + ":" + library.cacheKey
        } else {
            null
        }
        if (key != null && matchesFile.exists()) {
            val cached = runCatching { json.decodeFromString<Matches>(matchesFile.readText()) }.getOrNull()
            if (cached?.key == key) return@withContext cached.ids
        }
        val context = coroutineContext
        val db = lock.withLock {
            if (info.value == null) return@withContext null
            BundledSQLiteDriver().open(database.path)
        }
        db.use { connection ->
            connection.execSQL("PRAGMA query_only = 1")
            val ids = mutableSetOf<Long>()
            fun matches(tracker: MangaTracker, id: Long): Boolean =
                library?.has(tracker, id) == true || statuses.matches(tracker, id, hidden)
            val sql = "SELECT id, anilist_id, my_anime_list_id, manga_updates_id, kitsu_id FROM detail"
            connection.prepare(sql).use { row ->
                val sites = listOf(
                    MangaTracker.AniList,
                    MangaTracker.MyAnimeList,
                    MangaTracker.MangaUpdates,
                    MangaTracker.Kitsu,
                )
                while (row.step()) {
                    context.ensureActive()
                    val id = row.getLong(0)
                    if (matches(MangaTracker.MangaBaka, id) || sites.indices.any { index ->
                            val column = index + 1
                            val radix = if (sites[index] == MangaTracker.MangaUpdates) 36 else 10
                            !row.isNull(column) && row.getText(column).toLongOrNull(radix)
                                ?.let { matches(sites[index], it) } == true
                        }
                    ) {
                        ids.add(id)
                    }
                }
            }
            if (library != null) {
                val candidates = mutableSetOf<Long>()
                connection.prepare("SELECT entry_id, title FROM title").use { row ->
                    while (row.step()) {
                        context.ensureActive()
                        val id = row.getLong(0)
                        if (id !in ids && id !in candidates && library.mayMatchTitle(row.getText(1))) candidates.add(id)
                    }
                }
                candidates.chunked(100).forEach { chunk ->
                    context.ensureActive()
                    connection.getListings(chunk).filter { library.has(it) }.forEach { ids.add(it.series.id) }
                }
            }
            if (key != null) {
                lock.withLock {
                    if (info.value === snapshot) {
                        try {
                            val temp = File(directory, "library-matches.tmp")
                            temp.writeText(json.encodeToString(Matches(key, ids)))
                            temp.renameTo(matchesFile)
                        } catch (e: IOException) {
                            logcat(LogPriority.WARN, e) { "Could not cache library matches" }
                        }
                    }
                }
            }
            ids
        }
    }

    override suspend fun getSeries(id: Long): CatalogueListing? = read { connection ->
        val genres = connection.query(
            "SELECT name FROM entry_tag JOIN tag ON tag.id = tag_id WHERE entry_id = ? AND is_genre ORDER BY name",
            listOf(id),
        ) { it.getText(0) }
        connection.getListings(listOf(id)).firstOrNull()?.let { it.copy(series = it.series.copy(genres = genres)) }
    }

    suspend fun getTags(): List<BrowsableTag>? = read { connection ->
        val sql = "SELECT id, name, path, is_genre, series_count, content_rating FROM tag ORDER BY series_count DESC"
        connection.query(sql) {
            NetworkBrowsableTag(
                id = it.getLong(0),
                name = it.getText(1),
                path = it.getText(2),
                isGenre = it.getLong(3) != 0L,
                seriesCount = it.getLong(4).toInt(),
                contentRating = it.getText(5),
            )
                .toBrowsableTag()
        }
    }

    suspend fun getCreators(name: String): List<String>? = read { connection ->
        val text = OfflineCatalogueQuery.searchText(name) ?: return@read emptyList()
        // The ones with the most readers first
        val sql = """
            SELECT creator.name FROM creator
            JOIN entry_creator ON creator_id = creator.id
            JOIN entry ON entry.id = entry_id
            WHERE creator.id IN (SELECT rowid FROM creator_search WHERE creator_search MATCH ?)
            GROUP BY creator.id
            ORDER BY min(rank)
            LIMIT 50
        """
        connection.query(sql, listOf(text)) { it.getText(0) }
    }

    private fun SQLiteConnection.getListings(
        ids: List<Long>,
        ratingColumn: String = "rating",
    ): List<CatalogueListing> {
        val list = ids.joinToString()
        val titles = query("SELECT entry_id, title FROM title WHERE entry_id IN ($list) ORDER BY id") {
            it.getLong(0) to it.getText(1)
        }
            .groupBy({ it.first }, { it.second })
        return query("SELECT $LISTING_COLUMNS, $ratingColumn FROM entry JOIN detail USING (id) WHERE id IN ($list)") {
            readListing(it, titles[it.getLong(0)].orEmpty())
        }
            .sortedBy { ids.indexOf(it.series.id) }
    }

    private fun readListing(row: SQLiteStatement, titles: List<String>): CatalogueListing {
        fun text(index: Int) = if (row.isNull(index)) null else row.getText(index)
        fun names(index: Int) = text(index)?.let { json.decodeFromString<List<String>>(it) }.orEmpty()
        val title = row.getText(1)
        return CatalogueListing(
            series = CatalogueSeries(
                id = row.getLong(0),
                title = title,
                altTitles = titles - title,
                authors = names(2),
                artists = names(3),
                description = text(8),
                genres = emptyList(),
                status = NetworkSeries.STATUSES[row.getText(4)] ?: MangaStatus.Unknown,
                coverUrl = text(7),
                year = text(6)?.take(4)?.toIntOrNull(),
                contentRating = NetworkSeries.CONTENT_RATINGS[row.getText(5)],
            ),
            rating = if (row.isNull(RATING_INDEX)) null else row.getDouble(RATING_INDEX),
            trackerIds = SITES.mapIndexed { index, site -> site to NetworkSeries.SourceEntry(text(9 + index)) }
                .toMap()
                .toTrackerIds(),
            popularityRank = if (row.isNull(13)) null else row.getLong(13).toInt(),
            startDate = text(6),
            chapters = if (row.isNull(14)) null else row.getDouble(14).toInt(),
        )
    }

    private fun <T> SQLiteConnection.query(
        sql: String,
        arguments: List<Any> = emptyList(),
        read: (SQLiteStatement) -> T,
    ): List<T> = prepare(sql).use { statement ->
        arguments.forEachIndexed { index, argument ->
            when (argument) {
                is Long -> statement.bindLong(index + 1, argument)
                else -> statement.bindText(index + 1, argument.toString())
            }
        }
        buildList { while (statement.step()) add(read(statement)) }
    }

    override suspend fun download(onProgress: suspend (Step, Float) -> Unit): Unit = withContext(Dispatchers.IO) {
        val (day, file) = getLatest()
        if (info.value?.date == day.date) return@withContext

        directory.mkdirs()
        val archive = File(directory, file.name)
        directory.listFiles().orEmpty()
            // What's left of earlier ones that were never finished
            .filter { it !in setOf(archive, database, infoFile, matchesFile) }
            .forEach { it.delete() }

        val needed = file.size * NEEDED_SPACE_RATIO - archive.length()
        if (directory.usableSpace < needed) throw NotEnoughSpaceException(needed)

        fetch(file, archive) { onProgress(Step.Download, it) }
        if (!archive.hasHash(file.sha256)) {
            archive.delete()
            throw IOException("${file.name} didn't arrive in one piece")
        }

        val raw = File(directory, "raw.sqlite")
        val new = File(directory, "new.db")
        try {
            unpack(archive, raw) { onProgress(Step.Prepare, it * UNPACK_SHARE) }
            archive.delete()
            import(raw, new) { onProgress(Step.Prepare, UNPACK_SHARE + it * (1 - UNPACK_SHARE)) }
            replace(new, StoredInfo(OfflineCatalogueSchema.VERSION, day.date, countEntries(new)))
        } finally {
            raw.delete()
            new.delete()
        }
    }

    private suspend fun getLatest(): Pair<Manifest.Day, Manifest.File> {
        val manifest = client.newCall(GET("$DATABASE_URL/manifest.json", CatalogueClient.userAgent))
            .awaitSuccess()
            .use { json.decodeFromBufferedSource<Manifest>(it.body.source()) }
        val day = manifest.days.maxBy { it.date }
        return day to day.files.first { it.format == "tar.zst" }
    }

    private suspend fun fetch(file: Manifest.File, archive: File, onProgress: suspend (Float) -> Unit) {
        if (archive.length() >= file.size) return
        val headers = CatalogueClient.userAgent.newBuilder()
            .apply { if (archive.length() > 0) add("Range", "bytes=${archive.length()}-") }
            .build()
        client.newCall(GET("$DATABASE_URL/${file.name}", headers)).awaitSuccess().use { response ->
            val sink = if (response.code == HTTP_PARTIAL) archive.appendingSink() else archive.sink()
            var done = if (response.code == HTTP_PARTIAL) archive.length() else 0
            sink.buffer().use { output ->
                val input = response.body.source()
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(output.buffer, CHUNK_SIZE)
                    if (read == -1L) break
                    output.emitCompleteSegments()
                    done += read
                    onProgress(done.toFloat() / file.size)
                }
            }
        }
    }

    private fun File.hasHash(expected: String): Boolean {
        return HashingSource.sha256(source()).use { source ->
            source.buffer().readAll(blackholeSink())
            source.hash.hex() == expected
        }
    }

    /** The archive is a tar with the database and some texts, which are in the database as well. */
    private suspend fun unpack(archive: File, target: File, onProgress: suspend (Float) -> Unit) {
        archive.source().zstdDecompress().buffer().use { source ->
            while (source.request(TAR_BLOCK)) {
                val header = source.readByteArray(TAR_BLOCK)
                val name = header.decodeToString(0, 100).substringBefore('\u0000')
                if (name.isEmpty()) break
                val size = header.decodeToString(124, 136).trim('\u0000', ' ').toLong(8)
                if (name.endsWith(".sqlite")) {
                    source.copyTo(target, size, onProgress)
                    return
                }
                source.skip((size + TAR_BLOCK - 1) / TAR_BLOCK * TAR_BLOCK)
            }
        }
        throw IOException("There's no database in ${archive.name}")
    }

    private suspend fun BufferedSource.copyTo(target: File, size: Long, onProgress: suspend (Float) -> Unit) {
        target.sink().buffer().use { output ->
            var left = size
            while (left > 0) {
                coroutineContext.ensureActive()
                val read = read(output.buffer, minOf(left, CHUNK_SIZE))
                if (read == -1L) throw IOException("The database ends too soon")
                output.emitCompleteSegments()
                left -= read
                onProgress(1 - left.toFloat() / size)
            }
        }
    }

    private suspend fun import(raw: File, target: File, onProgress: suspend (Float) -> Unit) {
        // Sorting this much takes files, for which it wouldn't find a place by itself
        Os.setenv("SQLITE_TMPDIR", temporaryDirectory.path, true)
        BundledSQLiteDriver().open(target.path).use { connection ->
            // Nothing is lost when this is interrupted, as it then starts over
            connection.execSQL("PRAGMA journal_mode = OFF")
            connection.execSQL("PRAGMA synchronous = OFF")
            connection.execSQL("PRAGMA cache_size = -64000")
            connection.execSQL("ATTACH DATABASE '${raw.path.replace("'", "''")}' AS raw")
            connection.execSQL("BEGIN")
            OfflineCatalogueSchema.IMPORT.forEachIndexed { index, statement ->
                coroutineContext.ensureActive()
                onProgress(index.toFloat() / OfflineCatalogueSchema.IMPORT.size)
                connection.execSQL(statement)
            }
            connection.execSQL("COMMIT")
            connection.execSQL("DETACH DATABASE raw")
            connection.execSQL("ANALYZE")
        }
        onProgress(1f)
    }

    private fun countEntries(file: File): Int = BundledSQLiteDriver().open(file.path).use { connection ->
        connection.query("SELECT count(*) FROM entry") { it.getLong(0).toInt() }.single()
    }

    private suspend fun replace(new: File, stored: StoredInfo) = lock.withLock {
        if (stored.seriesCount <= 0) throw IOException("Empty catalogue")
        val previous = database
        val next = stored.copy(alternate = previous.name == "catalogue.db")
        val target = next.file()
        val metadata = File(directory, "catalogue.json.new")
        metadata.writeText(json.encodeToString(next))
        if (!new.renameTo(target)) throw IOException("Could not stage catalogue")
        // Until the metadata swap, readers and a restarted process still use the previous database.
        if (!metadata.renameTo(infoFile)) {
            target.delete()
            throw IOException("Could not publish catalogue")
        }
        connection?.close()
        connection = null
        database = target
        matchesFile.delete()
        mutableInfo.value = next.toInfo()
        previous.delete()
    }

    override suspend fun delete(): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            close()
            directory.deleteRecursively()
        }
    }

    private fun close() {
        mutableInfo.value = null
        connection?.close()
        connection = null
    }

    @Serializable
    private data class StoredInfo(
        val version: Int,
        val date: LocalDate,
        val seriesCount: Int,
        val alternate: Boolean = false,
    )

    @Serializable
    private data class Manifest(val days: List<Day>) {
        @Serializable
        data class Day(val date: LocalDate, val files: List<File>)

        @Serializable
        data class File(
            val format: String,
            @SerialName("file")
            val name: String,
            val size: Long,
            val sha256: String,
        )
    }

    companion object {
        private const val DATABASE_URL = "https://api.mangabaka.org/v2/database"
        private const val HTTP_PARTIAL = 206
        private const val CHUNK_SIZE = 64L * 1024
        private const val TAR_BLOCK = 512L

        /** It's there packed, unpacked and as what's made of it, although never all at once. */
        private const val NEEDED_SPACE_RATIO = 5
        private const val UNPACK_SHARE = 0.2f

        private val SITES = listOf("anilist", "my_anime_list", "manga_updates", "kitsu")
        private const val RATING_INDEX = 15
        private const val LISTING_COLUMNS =
            "id, title, authors, artists, status, content_rating, start_date, cover, description, " +
                "anilist_id, my_anime_list_id, manga_updates_id, kitsu_id, rank, chapters"
    }
}
