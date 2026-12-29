package mihon.domain.discover.model

import tachiyomi.domain.manga.model.MangaTracker

/**
 * A list of series a tracker keeps, such as what's popular on it.
 */
data class Chart(
    val tracker: MangaTracker,
    val type: ChartType,
    /** Null for all of them. */
    val seriesType: SeriesType?,
    /** Between 0 and 1. The same one gives the same order on every page of [ChartType.Random]. */
    val randomSeed: Float,
    val contentRatings: Set<SeriesContentRating>,
)

enum class ChartType {
    Trending,
    Popular,
    TopRated,
    New,
    Random,
}

enum class SeriesType {
    Manga,
    Manhwa,
    Manhua,
}

data class ChartPage(
    val entries: List<ChartEntry>,
    val hasNext: Boolean,
)

data class ChartEntry(
    /** Its ID on the tracker the chart is from. */
    val remoteId: Long,
    val title: String,
    val coverUrl: String?,
    /** What else it's called, for finding it in the library. */
    val altTitles: List<String> = emptyList(),
    /** Its authors and artists, empty when the chart doesn't say. */
    val authors: List<String> = emptyList(),
    /** Its IDs on other trackers. */
    val trackerIds: Map<MangaTracker, Long> = emptyMap(),
)
