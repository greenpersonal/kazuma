package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.track.interactor.GetTracks
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@Inject
@SingleIn(AppScope::class)
class ImportTrackerProgress(
    private val preferences: TrackPreferences,
    private val base: BasePreferences,
    private val tracks: GetTracks,
    private val manager: TrackerManager,
    private val chapters: ChapterRepository,
) {
    private val locks = Array(64) { Mutex() }
    private val checks = mutableMapOf<Long, TimeMark>()

    data class Change(
        val mangaId: Long,
        val service: String,
        val number: Double,
        val ids: Set<Long>,
        val after: List<Chapter>,
    )

    private fun enabled(id: Long) = preferences.importProgress.get() &&
        !base.incognitoMode.get() && !preferences.progressPaused(id).get()

    private fun lock(id: Long) = locks[(id and 63L).toInt()]

    suspend fun await(id: Long, manual: Boolean): Change? = withContext(Dispatchers.IO) {
        lock(id).withLock {
            if (!enabled(id)) return@withLock null
            synchronized(checks) {
                checks.entries.removeAll { it.value.elapsedNow() >= 5.minutes }
                if (!manual && id in checks) return@withLock null
            }
            val linked = tracks.requireTracks(id)
            val services = linked.mapNotNull { track ->
                val tracker = manager.get(track.trackerId) ?: return@mapNotNull null
                if (track.status == tracker.getRereadingStatus()) return@withLock null
                if (tracker.isLoggedIn) track to tracker else null
            }
            if (services.isEmpty()) return@withLock null
            val before = chapters.getChapterByMangaId(id)
            if (before.isEmpty()) return@withLock null

            // Resolve every linked service before changing anything. An unavailable service
            // could be rereading, so a partial result must not advance this title.
            var highest = 0.0
            var name = ""
            for ((track, tracker) in services.sortedBy { it.first.trackerId }) {
                currentCoroutineContext().ensureActive()
                if (!enabled(id)) return@withLock null
                val remote = tracker.readProgress(track.toDbTrack()) ?: return@withLock null
                if (remote.status == tracker.getRereadingStatus()) return@withLock null
                if (remote.status != tracker.getReadingStatus() &&
                    remote.status != tracker.getCompletionStatus()
                ) {
                    continue
                }
                val progress = remote.last_chapter_read
                if (progress.isFinite() && progress > highest) {
                    highest = progress
                    name = tracker.name
                }
            }
            currentCoroutineContext().ensureActive()
            if (linked != tracks.requireTracks(id) || services.any { !it.second.isLoggedIn }) return@withLock null
            if (!enabled(id)) return@withLock null
            synchronized(checks) { checks[id] = TimeSource.Monotonic.markNow() }
            val pending = chaptersToImport(before, highest)
            val number = pending.maxOfOrNull { requireNotNull(it.number).value } ?: return@withLock null
            val ids = pending.mapTo(mutableSetOf()) { it.id }
            if (!chapters.updateReadIfUnchanged(id, before, ids, true)) return@withLock null
            Change(id, name, number, ids, before.map { if (it.id in ids) it.copy(read = true) else it })
        }
    }

    suspend fun undo(change: Change): Boolean = withContext(Dispatchers.IO) {
        lock(change.mangaId).withLock {
            val restored = chapters.updateReadIfUnchanged(change.mangaId, change.after, change.ids, false)
            if (restored) preferences.progressPaused(change.mangaId).set(true)
            restored
        }
    }
}

internal fun chaptersToImport(chapters: List<Chapter>, progress: Double): List<Chapter> {
    if (!progress.isFinite() || progress <= 0) return emptyList()
    val ordered = chapters.filter { it.number?.value?.isFinite() == true }
        .sortedByDescending { it.sourceOrder }
    val local = ordered.filter { it.read }.maxOfOrNull { requireNotNull(it.number).value } ?: 0.0
    if (progress <= local) return emptyList()
    // Volume resets make tracker numbers ambiguous. Never skip over an in-progress chapter.
    if (ordered.zipWithNext().any { (a, b) -> requireNotNull(b.number).value < requireNotNull(a.number).value }) {
        return emptyList()
    }
    val pending = ordered.filter {
        !it.read && requireNotNull(it.number).value > local &&
            requireNotNull(it.number).value <= progress
    }
    return if (pending.any { it.lastPageRead > 0 }) emptyList() else pending
}
