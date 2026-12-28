package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class DiscoverFeed(
    val rows: List<DiscoverRow>,
    val createdAt: Instant,
    /** How many feeds in a row each series was in, so that those left unopened make room for others. */
    val timesShown: Map<Long, Int>,
)

@Serializable
data class DiscoverRow(
    val type: Type,
    val picks: List<DiscoverPick>,
    /** The title that led to every pick of a [Type.BecauseOf] row. */
    val seedTitle: String? = null,
) {
    enum class Type {
        ForYou,
        BecauseOf,
        HiddenGems,
        Older,
        DeepCuts,
    }
}

@Serializable
data class DiscoverPick(
    val series: CatalogueSeries,
    val seedTitle: String,
    val sharedTags: List<String>,
)

enum class DiscoverFeedback {
    NotForMe,
    AlreadyRead,
}
