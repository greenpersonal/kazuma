package mihon.domain.discover.model

import kotlin.time.Instant

/**
 * What the reader did with a series, in the library and on trackers.
 */
data class ReadingSignals(
    /** Out of 10, or null when it isn't scored. */
    val score: Double? = null,
    val isReread: Boolean = false,
    val isDropped: Boolean = false,
    val readCount: Long = 0,
    val lastRead: Instant? = null,
    val feedback: DiscoverFeedback? = null,
)
