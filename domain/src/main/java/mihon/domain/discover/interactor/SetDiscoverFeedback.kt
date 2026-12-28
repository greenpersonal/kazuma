package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.repository.DiscoverRepository

@Inject
class SetDiscoverFeedback(
    private val discoverRepository: DiscoverRepository,
) {

    /** @param feedback null to take back what was said */
    suspend fun await(seriesId: Long, feedback: DiscoverFeedback?) {
        if (feedback != null) {
            discoverRepository.setFeedback(seriesId, feedback)
        } else {
            discoverRepository.removeFeedback(seriesId)
        }
    }
}
