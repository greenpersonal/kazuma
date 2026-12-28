package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.repository.DiscoverRepository

@Inject
class GetLinkedSeries(
    private val discoverRepository: DiscoverRepository,
) {

    suspend fun awaitMangaId(seriesId: Long): Long? = discoverRepository.getLinkedMangaId(seriesId)

    fun subscribe(mangaId: Long): Flow<CatalogueSeries?> = discoverRepository.getLinkedSeriesAsFlow(mangaId)
}
