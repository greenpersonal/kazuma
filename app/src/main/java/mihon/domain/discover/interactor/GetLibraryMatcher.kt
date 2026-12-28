package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.service.LibraryMatcher
import tachiyomi.domain.track.interactor.GetTracksPerManga

@Inject
class GetLibraryMatcher(
    private val discoverRepository: DiscoverRepository,
    private val getTracksPerManga: GetTracksPerManga,
    private val trackerManager: TrackerManager,
) {

    fun subscribe(): Flow<LibraryMatcher> = combine(
        discoverRepository.getLibraryTitlesAsFlow(),
        getTracksPerManga.subscribe(),
    ) { titles, tracks ->
        LibraryMatcher(
            entries = titles,
            trackerIds = titles.flatMap { tracks[it.mangaId].orEmpty() }
                .mapNotNull { track ->
                    trackerManager.catalogueTracker(track.trackerId)?.let { (it to track.remoteId) to track.mangaId }
                }
                .toMap(),
        )
    }
}
