package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.OfflineCatalogueRepository
import tachiyomi.domain.manga.model.MangaTracker

@Inject
class GetCatalogueSeries(
    private val catalogueRepository: CatalogueRepository,
    private val offlineCatalogueRepository: OfflineCatalogueRepository,
) {

    suspend fun await(tracker: MangaTracker, remoteId: Long): CatalogueListing? {
        if (tracker == MangaTracker.MangaBaka) offlineCatalogueRepository.getSeries(remoteId)?.let { return it }
        return catalogueRepository.getByTracker(tracker, remoteId)?.toListing()
    }
}
