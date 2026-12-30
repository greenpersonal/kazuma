package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.UpsertTrack
import kotlin.time.Clock

@Inject
class AddTracks(
    private val upsertTrack: UpsertTrack,
    private val syncChapterProgressWithTrack: SyncChapterProgressWithTrack,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val trackerManager: TrackerManager,
    private val getHistory: GetHistory,
) {

    // TODO: update all trackers based on common data
    suspend fun bind(tracker: Tracker, item: Track, mangaId: Long) = withContext(Dispatchers.IO) {
        val allChapters = getChaptersByMangaId.await(mangaId)
        val hasReadChapters = allChapters.any { it.read }
        val bound = tracker.bind(item, hasReadChapters)

        var track = requireNotNull(bound.toDomainTrack(idRequired = false)).copy(mangaId = mangaId)

        upsertTrack.save(track)

        // TODO: merge into [SyncChapterProgressWithTrack]?
        // Update chapter progress if newer chapters marked read locally
        if (hasReadChapters) {
            val latestLocalReadChapterNumber = allChapters
                .filter { it.isRecognizedNumber }
                .sortedBy { it.chapterNumber }
                .takeWhile { it.read }
                .lastOrNull()
                ?.chapterNumber ?: -1.0

            val readDates = getHistory.await(mangaId).mapNotNull { it.readAt }
            val startDate = track.startDate ?: readDates.minOrNull()?.let(tracker::toTrackDate)
            val progress = maxOf(track.lastChapterRead, latestLocalReadChapterNumber)
            val completed = progress > track.lastChapterRead && track.totalChapters > 0 &&
                progress == track.totalChapters.toDouble()
            val finishDate = if (completed && tracker.supportsReadingDates) {
                track.finishDate ?: tracker.toTrackDate(readDates.maxOrNull() ?: Clock.System.now())
            } else {
                track.finishDate
            }
            val synced = track.copy(
                lastChapterRead = progress,
                startDate = if (tracker.supportsReadingDates) startDate else track.startDate,
                finishDate = finishDate,
                status = if (completed) tracker.getCompletionStatus() else track.status,
            )
            if (synced != track) {
                val updated = tracker.update(synced.toDbTrack())
                track = requireNotNull(updated.toDomainTrack(idRequired = false)).copy(mangaId = mangaId)
                upsertTrack.save(track)
            }
        }

        syncChapterProgressWithTrack.await(mangaId, track, tracker)
    }

    suspend fun bindEnhancedTrackers(manga: Manga, source: Source) = withContext(Dispatchers.IO) {
        trackerManager.loggedInTrackers()
            .filterIsInstance<EnhancedTracker>()
            .filter { it.accept(source) }
            .forEach { service ->
                try {
                    service.match(manga)?.let { track ->
                        track.manga_id = manga.id
                        val _ = (service as Tracker).bind(track)
                        upsertTrack.await(track.toDomainTrack(idRequired = false)!!)

                        syncChapterProgressWithTrack.await(
                            manga.id,
                            track.toDomainTrack(idRequired = false)!!,
                            service,
                        )
                    }
                } catch (e: Exception) {
                    logcat(
                        LogPriority.WARN,
                        e,
                    ) { "Could not match manga: ${manga.title} with service $service" }
                }
            }
    }
}
