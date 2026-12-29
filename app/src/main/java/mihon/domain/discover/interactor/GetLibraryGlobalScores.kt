package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.repository.OfflineCatalogueRepository

@Inject
class GetLibraryGlobalScores(
    private val discoverRepository: DiscoverRepository,
    private val offlineCatalogue: OfflineCatalogueRepository,
) {
    fun subscribe(): Flow<Map<Long, Double>> = combine(
        discoverRepository.getLibraryTitlesAsFlow(),
        offlineCatalogue.info,
    ) { titles, info -> titles to info }.mapLatest { (titles, info) ->
        if (info == null) return@mapLatest emptyMap()
        val linked = titles.mapNotNull { title -> title.seriesId?.let { title.mangaId to it } }
        val ratings = offlineCatalogue.getRatings(linked.mapTo(mutableSetOf()) { it.second })
        linked.mapNotNull { (mangaId, seriesId) -> ratings[seriesId]?.let { mangaId to it } }.toMap()
    }
}
