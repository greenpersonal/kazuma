package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.ChartPage
import mihon.domain.discover.repository.ChartRepository

@Inject
class SearchCatalogue(
    private val chartRepository: ChartRepository,
) {

    /** @param page starts at 1 */
    suspend fun await(query: CatalogueQuery, page: Int): ChartPage = chartRepository.search(query, page)
}
