package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import tachiyomi.domain.manga.model.MangaStatus

/** Which picks to show. Everything that isn't set lets all of them through. */
@Serializable
data class PickFilter(
    val seriesTypes: Set<SeriesType> = emptySet(),
    val statuses: Set<MangaStatus> = emptySet(),
    /** Only narrows what [mihon.domain.discover.service.DiscoverPreferences.contentRatings] allows. */
    val contentRatings: Set<SeriesContentRating> = emptySet(),
) {

    val isActive: Boolean
        get() = this != PickFilter()

    /** @param allowedRatings what may show up at all */
    fun accepts(series: CatalogueSeries, allowedRatings: Set<SeriesContentRating>): Boolean {
        // What was chosen may not be allowed anymore
        val ratings = (contentRatings intersect allowedRatings).ifEmpty { allowedRatings }
        return (series.contentRating ?: SeriesContentRating.Suggestive) in ratings &&
            (seriesTypes.isEmpty() || series.type in seriesTypes) &&
            (statuses.isEmpty() || series.status in statuses)
    }
}
