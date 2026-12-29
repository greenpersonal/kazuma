package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.chapter.service.MoveProgressPlan
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack

@Inject
class MoveChapterProgress(
    private val chapterRepository: ChapterRepository,
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
) {
    /** Returns whether any tracker could not be updated or progress could not be determined. */
    suspend fun await(mangaId: Long, plan: MoveProgressPlan): Boolean {
        val updates = plan.read.filterNot { it.read }.map { chapter ->
            ChapterUpdate(chapter.id) { read = true }
        } + plan.unread.filter { it.read || it.lastPageRead > 0 }.map { chapter ->
            ChapterUpdate(chapter.id) {
                read = false
                lastPageRead = 0
            }
        }
        if (updates.isNotEmpty()) chapterRepository.updateAll(updates)

        val tracks = getTracks.await(mangaId)
        var failed = false
        for (track in tracks) {
            val tracker = trackerManager.get(track.trackerId)?.takeIf { it.isLoggedIn } ?: continue
            val progress = plan.trackerProgress
            if (progress == null) {
                failed = true
                continue
            }
            if (track.lastChapterRead == progress) continue
            try {
                val status = if (track.status == tracker.getCompletionStatus() && progress < track.lastChapterRead) {
                    tracker.getReadingStatus()
                } else {
                    track.status
                }
                val updated = track.copy(lastChapterRead = progress, status = status).toDbTrack()
                val _ = tracker.update(updated)
                upsertTrack.await(updated.toDomainTrack()!!)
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
