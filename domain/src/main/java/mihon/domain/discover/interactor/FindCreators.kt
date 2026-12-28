package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.service.TitleMatcher

@Inject
class FindCreators(
    private val catalogueRepository: CatalogueRepository,
) {

    /** The authors and artists whose names have all the words in [text], in any order. */
    suspend fun await(text: String): List<String> {
        return catalogueRepository.getCreators(text)
            .filter { TitleMatcher.nameHas(it, text) }
            // Sites write the same name in different orders
            .distinctBy { TitleMatcher.nameWords(it) }
    }
}
