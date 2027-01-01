package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.chapter.service.MoveProgressPlan
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack

@Inject
class MoveChapterProgress(
    private val trackPreferences: TrackPreferences,
    private val chapterRepository: ChapterRepository,
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
) {
    private companion object {
        val locks = Array(64) { Mutex() }
    }

    /** Returns whether any tracker could not be updated or progress could not be determined. */
    suspend fun await(mangaId: Long, plan: MoveProgressPlan): Boolean = locks[(mangaId and 63L).toInt()].withLock {
        applyMove(mangaId, plan)
    }

    private suspend fun applyMove(mangaId: Long, plan: MoveProgressPlan): Boolean {
        trackPreferences.progressPaused(mangaId).set(true)
        val updates = plan.read.map { chapter ->
            ChapterUpdate(chapter.id) { read = true }
        } + plan.unread.map { chapter ->
            ChapterUpdate(chapter.id) {
                read = false
                lastPageRead = 0
            }
        }
        if (updates.isNotEmpty()) chapterRepository.updateAll(updates)

        val tracks = getTracks.requireTracks(mangaId)
        var failed = false
        for (track in tracks) {
            val tracker = trackerManager.get(track.trackerId)?.takeIf { it.isLoggedIn } ?: continue
            val progress = plan.trackerProgress
            if (progress == null) {
                failed = true
                continue
            }
            val volume = if (tracker.supportsVolumes) {
                plan.trackerVolume ?: track.lastReadVolume
            } else {
                track.lastReadVolume
            }
            if (track.lastReadChapter == progress && track.lastReadVolume == volume && progress == 0.0) continue
            try {
                val rewind = progress < track.lastReadChapter || volume < track.lastReadVolume
                val status = when {
                    track.status == tracker.getRereadingStatus() -> track.status
                    track.status == tracker.getCompletionStatus() && !rewind -> track.status
                    progress > 0 || track.status == tracker.getCompletionStatus() -> tracker.getReadingStatus()
                    else -> track.status
                }
                if (track.lastReadChapter == progress && track.lastReadVolume == volume &&
                    track.status == status
                ) {
                    continue
                }
                val updated = track.copy(
                    lastReadChapter = progress,
                    lastReadVolume = volume,
                    status = status,
                    finishDate = track.finishDate.takeUnless {
                        rewind && track.status == tracker.getCompletionStatus()
                    },
                ).toDbTrack()
                val saved = tracker.update(updated)
                upsertTrack.save(
                    requireNotNull(saved.toDomainTrack(idRequired = false)).copy(mangaId = mangaId, id = track.id),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                logcat(LogPriority.WARN, e) { "Failed to move tracker progress" }
            }
        }
        return failed
    }
}
