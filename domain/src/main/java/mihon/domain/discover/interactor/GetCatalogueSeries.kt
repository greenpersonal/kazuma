package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.repository.CatalogueRepository
import tachiyomi.domain.manga.model.MangaTracker

@Inject
class GetCatalogueSeries(
    private val catalogueRepository: CatalogueRepository,
) {

    suspend fun await(tracker: MangaTracker, remoteId: Long): CatalogueSeries? {
        return catalogueRepository.getByTracker(tracker, remoteId)?.series
    }
}
