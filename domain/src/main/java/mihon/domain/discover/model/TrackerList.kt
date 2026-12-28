package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Instant

/**
 * What the reader has on a tracker. It only has what Discover needs, as trackers don't want their data kept elsewhere.
 */
@Serializable
data class TrackerList(
    val tracker: MangaTracker,
    val entries: List<TrackerListEntry>,
    val updatedAt: Instant,
)

@Serializable
data class TrackerListEntry(
    val remoteId: Long,
    val status: ReadingStatus,
    /** Out of 10, or null when it isn't scored. */
    val score: Double? = null,
    val isReread: Boolean = false,
    val chaptersRead: Long = 0,
)

enum class ReadingStatus {
    Reading,
    Completed,
    Paused,
    Dropped,
    Planned,
}
