package mihon.domain.discover.model

import kotlin.time.Instant

/**
 * What the library and the history tell about an entry, whether or not it's still in the library.
 */
data class ReadingSummary(
    val mangaId: Long,
    val title: String,
    val author: String?,
    val readCount: Long,
    val lastRead: Instant?,
    /** Set when the entry was opened from Discover. */
    val seriesId: Long?,
)
