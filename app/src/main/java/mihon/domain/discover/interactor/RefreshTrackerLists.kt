package mihon.domain.discover.interactor

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.track.ListTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import mihon.domain.discover.model.TrackerList
import mihon.domain.discover.repository.TrackerListRepository
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * Gets everything on the lists of the trackers the reader is logged in to. It never changes them.
 */
@Inject
@SingleIn(AppScope::class)
class RefreshTrackerLists(
    private val trackerListRepository: TrackerListRepository,
    private val trackerManager: TrackerManager,
) {
    private val lock = Mutex()

    /** Leaves lists alone that are newer than [maxAge], and drops those of trackers the reader has logged out of. */
    suspend fun await(maxAge: Duration): Unit = lock.withLock {
        val known = trackerListRepository.getAsFlow().first().associateBy { it.tracker }
        val lists = coroutineScope {
            getTrackers().map { (id, tracker) ->
                async {
                    val old = known[id]
                    if (old != null && Clock.System.now() - old.updatedAt < maxAge) {
                        old
                    } else {
                        // One that's down shouldn't make its manga come up as new
                        getList(id, tracker) ?: old
                    }
                }
            }
                .awaitAll()
                .filterNotNull()
        }
        if (lists != known.values.toList()) trackerListRepository.set(lists)
    }

    private suspend fun getList(id: MangaTracker, tracker: ListTracker): TrackerList? {
        return try {
            TrackerList(id, tracker.getList(), updatedAt = Clock.System.now())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to get the list on ${tracker.name}" }
            null
        }
    }

    /** Those whose lists can be used now. */
    fun getTrackers(): Map<MangaTracker, ListTracker> = trackerManager.loggedInTrackers()
        .filterIsInstance<ListTracker>()
        .mapNotNull { tracker -> trackerManager.catalogueTracker(tracker.id)?.let { it to tracker } }
        .toMap()
}
