package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.repository.CatalogueRepository

@Inject
class GetCatalogueTags(
    private val catalogueRepository: CatalogueRepository,
) {

    /** The tags that any series has, the most used first. */
    suspend fun await(): List<BrowsableTag> = catalogueRepository.getTags()
}
