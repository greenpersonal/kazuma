package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.time.Instant

@Serializable
data class DiscoverFeed(
    val rows: List<DiscoverRow>,
    val createdAt: Instant,
    /** Goes up for each series the reader saw in the feeds before this one, so that others get their turn. */
    val timesShown: Map<Long, Int>,
    /** The series in this feed that the reader has seen, as most rows go on past the edge of the screen. */
    val seen: Set<Long> = emptySet(),
    /** What was allowed when the picks were made. */
    val contentRatings: Set<SeriesContentRating> = SeriesContentRating.DEFAULT,
    /** Whose lists the reader was logged in to. */
    val trackers: Set<MangaTracker> = emptySet(),
    /** Of the rows in the feeds before this one, the latest ones last. */
    val pastSubjects: List<String> = emptyList(),
) {
    /** The [pastSubjects] for the feed after this one. */
    fun addSubjects(): List<String> = (pastSubjects + rows.mapNotNull { it.subject }).takeLast(MAX_PAST_SUBJECTS)

    /** The [timesShown] for the feed after this one. */
    fun countShown(): Map<Long, Int> {
        // One that wasn't seen for a while may come back
        val faded = timesShown.mapValues { (_, times) -> times - 1 }.filterValues { it > 0 }
        return faded + seen.associateWith { ((timesShown[it] ?: 0) + 2).coerceAtMost(MAX_TIMES_SHOWN) }
    }
}

private const val MAX_TIMES_SHOWN = 6
private const val MAX_PAST_SUBJECTS = 16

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
        Different,
        MoreForYou,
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
