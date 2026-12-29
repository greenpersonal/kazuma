package eu.kanade.tachiyomi.data.backup.restore.restorers

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.repository.DiscoverRepository
import tachiyomi.domain.backup.model.RestoredHistory
import tachiyomi.domain.backup.model.RestoredManga
import tachiyomi.domain.backup.repository.RestoreRepository
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.manga.interactor.FetchInterval
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager
import kotlin.time.Clock

@Inject
class MangaRestorer(
    private val restoreRepository: RestoreRepository,
    private val getCategories: GetCategories,
    private val fetchInterval: FetchInterval,
    private val sourceManager: SourceManager,
    private val mangaRepository: MangaRepository,
    private val discoverRepository: DiscoverRepository,
    private val json: Json,
    timeZoneContext: TimeZoneContext,
) {

    private val timeZone = timeZoneContext.currentTimeZone()
    private val now = Clock.System.now().toLocalDateTime(timeZone)
    private val currentFetchWindow = fetchInterval.getWindow(now.date)

    /**
     * Restores [backupMangas] all together, so either every one of them is restored or none is.
     */
    suspend fun restore(
        backupMangas: List<BackupManga>,
        backupCategories: List<BackupCategory>,
    ) {
        val dbCategoriesByName = getCategories.await().associateBy { it.name }
        val backupCategoriesByOrder = backupCategories.associateBy { it.order }

        val entries = backupMangas.map { backupManga ->
            val manga = backupManga.getMangaImpl()
            val language = (manga.language ?: sourceManager.getOrStub(manga.source).language)
                .lowercase()
            RestoredManga(
                manga = manga.copy(language = language),
                chapters = backupManga.chapters.map { backupChapter ->
                    val chapter = backupChapter.toChapterImpl()
                    chapter.copy(language = chapter.language?.lowercase() ?: language)
                },
                categoryIds = backupManga.categories.mapNotNull { backupCategoryOrder ->
                    backupCategoriesByOrder[backupCategoryOrder]?.let { backupCategory ->
                        dbCategoriesByName[backupCategory.name]?.id
                    }
                },
                history = backupManga.history.map {
                    val history = it.getHistoryImpl()
                    RestoredHistory(it.url, history.readAt, history.readDuration)
                },
                tracks = backupManga.tracking.map { it.getTrackImpl(timeZone) },
                excludedScanlators = backupManga.excludedScanlators,
            )
        }

        restoreRepository.restoreManga(entries) { manga ->
            fetchInterval.withFetchInterval(manga, now, timeZone, currentFetchWindow).apply {
                // A next update still ahead was worked out with the chapters the backup came from
                manga.nextUpdate
                    ?.takeIf { it >= currentFetchWindow.start }
                    ?.let { nextUpdate = it }
            }
        }
        backupMangas.forEach { backup ->
            val encoded = backup.kazumaCatalogueSeries ?: return@forEach
            val series = try {
                json.decodeFromString<CatalogueSeries>(encoded)
            } catch (_: SerializationException) {
                return@forEach
            }
            val manga = mangaRepository.getMangaByUrlAndSourceId(backup.url, backup.source) ?: return@forEach
            if (discoverRepository.getLinkedSeries(listOf(manga.id)).isEmpty()) {
                discoverRepository.linkSeries(manga.id, series)
            }
        }
    }
}
