package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import mihon.domain.discover.model.DiscoverFeed
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.repository.DiscoverRepository

@Inject
class GetDiscoverFeed(
    private val discoverRepository: DiscoverRepository,
) {

    suspend fun await(): DiscoverFeed? = discoverRepository.getFeedAsFlow().first()

    suspend fun awaitPick(seriesId: Long): DiscoverPick? {
        return await()?.rows.orEmpty()
            .flatMap { it.picks }
            .find { it.series.id == seriesId }
    }

    fun subscribe(): Flow<DiscoverFeed?> = discoverRepository.getFeedAsFlow()
}
