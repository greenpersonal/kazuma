package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.service.DiscoverPreferences

@Inject
class SearchCatalogue(
    private val catalogueRepository: CatalogueRepository,
    private val discoverPreferences: DiscoverPreferences,
) {

    /**
     * @param page starts at 1
     * @param randomSeed between 0 and 1. The same one gives the same order on every page of a random query.
     */
    suspend fun await(query: CatalogueQuery, page: Int, randomSeed: Float): CataloguePage {
        val allowed = discoverPreferences.contentRatings.get()
        val contentRatings = if (query.contentRatings.isEmpty()) allowed else allowed intersect query.contentRatings
        // Asking for none of them would give all of them
        if (contentRatings.isEmpty()) return CataloguePage(emptyList(), total = 0, hasNext = false)
        return catalogueRepository.search(query.copy(contentRatings = contentRatings), page, randomSeed)
    }
}
