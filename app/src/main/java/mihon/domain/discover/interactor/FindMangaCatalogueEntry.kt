package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.getByTitle
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.interactor.GetTracks

/** Resolves a local manga without changing how it is linked or tracked. */
@Inject
class FindMangaCatalogueEntry(
    private val catalogueRepository: CatalogueRepository,
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
) {
    private suspend fun trackerLinks(manga: Manga): List<Pair<MangaTracker, Long>> {
        val tracked = getTracks.await(manga.id).mapNotNull { track ->
            trackerManager.catalogueTracker(track.trackerId)?.let { it to track.remoteId }
        }
        val fromSource = manga.trackers
            .filterKeys { it != MangaTracker.MangaUpdates }
            .mapNotNull { (tracker, id) -> id.toLongOrNull()?.let { tracker to it } }
        return (tracked + fromSource).distinct()
    }

    suspend fun trackerIds(manga: Manga): Map<MangaTracker, Long> =
        trackerLinks(manga).distinctBy { it.first }.toMap()

    suspend fun await(manga: Manga, seriesId: Long?): CatalogueEntry? {
        if (seriesId != null) return catalogueRepository.getById(seriesId)
        trackerLinks(manga).forEach { (tracker, id) ->
            catalogueRepository.getByTracker(tracker, id)?.let { return it }
        }
        return catalogueRepository.getByTitle(manga.title, manga.author)
    }
}
