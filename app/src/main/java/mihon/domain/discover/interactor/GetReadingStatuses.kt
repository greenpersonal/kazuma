package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.repository.TrackerListRepository
import mihon.domain.discover.service.ReadingStatuses
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.interactor.GetTracksPerManga

@Inject
class GetReadingStatuses(
    private val trackerListRepository: TrackerListRepository,
    private val getTracksPerManga: GetTracksPerManga,
    private val trackerManager: TrackerManager,
) {

    fun subscribe(): Flow<ReadingStatuses> = combine(
        trackerListRepository.getAsFlow(),
        getTracksPerManga.subscribe(),
    ) { lists, tracks ->
        val statuses = HashMap<Pair<MangaTracker, Long>, ReadingStatus>()
        lists.forEach { list -> list.entries.forEach { statuses[list.tracker to it.remoteId] = it.status } }
        // These change as the reader goes on, while the lists are only fetched now and then
        tracks.values.flatten().forEach { track ->
            val tracker = trackerManager.catalogueTracker(track.trackerId) ?: return@forEach
            val status = trackerManager.get(track.trackerId)?.toReadingStatus(track.status) ?: return@forEach
            statuses[tracker to track.remoteId] = status
        }
        ReadingStatuses(statuses)
    }
}
