package mihon.domain.discover.service

import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.ReadingStatus
import tachiyomi.domain.manga.model.MangaTracker

/** What the reader's trackers say about series. */
class ReadingStatuses(
    private val byTracker: Map<Pair<MangaTracker, Long>, ReadingStatus>,
) {

    fun matches(tracker: MangaTracker, id: Long, hidden: Set<ReadingStatus>): Boolean =
        byTracker[tracker to id] in hidden

    /** Has several when the trackers don't agree. */
    fun of(listing: CatalogueListing): Set<ReadingStatus> {
        val ids = listing.trackerIds.map { it.toPair() } + (MangaTracker.MangaBaka to listing.series.id)
        return ids.mapNotNullTo(HashSet()) { byTracker[it] }
    }
}
