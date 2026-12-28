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
    /** The title a [Type.BecauseOf] row comes from, or the tag of a [Type.TopIn] row. */
    val subject: String? = null,
) {
    enum class Type {
        ForYou,
        BecauseOf,
        TopIn,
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
