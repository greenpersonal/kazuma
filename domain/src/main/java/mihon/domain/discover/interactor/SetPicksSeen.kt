package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.repository.DiscoverRepository

@Inject
class SetPicksSeen(
    private val discoverRepository: DiscoverRepository,
) {

    suspend fun await(seriesIds: Set<Long>) = discoverRepository.addSeen(seriesIds)
}
