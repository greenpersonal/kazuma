package mihon.domain.discover.repository

import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.service.LibraryMatcher
import mihon.domain.discover.service.ReadingStatuses

/** The whole catalogue on the device, for whoever downloads it. */
interface OfflineCatalogueRepository {

    /** Null when it isn't there. */
    val info: StateFlow<Info?>

    /** @return null when it isn't in there, or there's no catalogue */
    suspend fun getSeries(id: Long): CatalogueListing?

    /** Mean global tracker ratings out of 100, for entries present offline. */
    suspend fun getRatings(ids: Set<Long>): Map<Long, Double>

    suspend fun hiddenIds(
        library: LibraryMatcher?,
        statuses: ReadingStatuses,
        hidden: Set<ReadingStatus>,
    ): Set<Long>?

    suspend fun visibleCount(query: CatalogueQuery, excluded: Set<Long>): Int?

    /**
     * Gets the latest one, which replaces the one that's there once it's ready. Goes on where an earlier try stopped.
     *
     * @param onProgress goes from 0 to 1 for each step
     */
    suspend fun download(onProgress: suspend (Step, Float) -> Unit)

    suspend fun delete()

    enum class Step { Download, Prepare }

    data class Info(
        val date: LocalDate,
        val seriesCount: Int,
        val size: Long,
    )

    class NotEnoughSpaceException(val needed: Long) : Exception("Needs $needed bytes of free space")

    companion object {
        /** About how much there's to download, to say before it starts. */
        const val DOWNLOAD_SIZE = 200L * 1000 * 1000
    }
}
