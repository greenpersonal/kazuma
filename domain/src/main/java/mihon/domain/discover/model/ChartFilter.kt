package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import tachiyomi.domain.manga.model.MangaTracker

/** Which charts to show, and what of them. */
@Serializable
data class ChartFilter(
    val tracker: MangaTracker = MangaTracker.MangaBaka,
    /** Null for all of them. */
    val seriesType: SeriesType? = null,
    /** Only narrows what [mihon.domain.discover.service.DiscoverPreferences.contentRatings] allows. */
    val contentRatings: Set<SeriesContentRating> = emptySet(),
) {

    val isActive: Boolean
        get() = this != ChartFilter()

    /** @param allowedRatings what may show up at all */
    fun toChart(type: ChartType, randomSeed: Float, allowedRatings: Set<SeriesContentRating>) = Chart(
        tracker = tracker,
        type = type,
        seriesType = seriesType,
        // The others stay the same, so they don't need loading again
        randomSeed = if (type == ChartType.Random) randomSeed else 0f,
        // What was chosen may not be allowed anymore
        contentRatings = (contentRatings intersect allowedRatings).ifEmpty { allowedRatings },
    )
}
