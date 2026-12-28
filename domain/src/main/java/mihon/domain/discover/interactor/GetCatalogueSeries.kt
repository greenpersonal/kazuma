package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.repository.CatalogueRepository

@Inject
class GetCatalogueSeries(
    private val catalogueRepository: CatalogueRepository,
) {

    suspend fun await(id: Long): CatalogueSeries? = catalogueRepository.getById(id)?.series
}
