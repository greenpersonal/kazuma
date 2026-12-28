package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.repository.DiscoverRepository

@Inject
class GetDiscoverFeedback(
    private val discoverRepository: DiscoverRepository,
) {

    /** What the reader said about each series, by its ID. */
    fun subscribe(): Flow<Map<Long, DiscoverFeedback>> = discoverRepository.getFeedbackAsFlow()
}
