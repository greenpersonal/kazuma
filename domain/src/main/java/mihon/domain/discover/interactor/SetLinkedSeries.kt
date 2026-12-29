package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.repository.DiscoverRepository

@Inject
class SetLinkedSeries(
    private val discoverRepository: DiscoverRepository,
) {

    /** @param series null to show the source's own details again */
    suspend fun await(mangaId: Long, series: CatalogueSeries?, previousMangaId: Long? = null) {
        if (series != null) {
            discoverRepository.linkSeries(mangaId, series, previousMangaId)
        } else {
            discoverRepository.unlinkSeries(mangaId)
        }
    }
}
