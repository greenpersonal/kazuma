package mihon.domain.discover.model

import tachiyomi.domain.manga.model.MangaTracker

data class SeriesTrackerInfo(
    val tracker: MangaTracker,
    val remoteId: Long,
    val score: Double? = null,
    val ratingCount: Int? = null,
    val readerCount: Int? = null,
    val rank: Int? = null,
    val popularityRank: Int? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val serialization: List<String> = emptyList(),
    val alternateTitles: List<String> = emptyList(),
    val scoreDistribution: Map<Int, Int> = emptyMap(),
    val tags: List<TrackerTag> = emptyList(),
)

data class SeriesReview(
    val id: Long,
    val author: String,
    val summary: String,
    val bodyHtml: String,
    val score: Int?,
    val rating: Int?,
    val ratingCount: Int?,
    val bodyText: String? = null,
    val avatarUrl: String? = null,
    val date: String? = null,
    val tags: List<String> = emptyList(),
    val isSpoiler: Boolean = false,
    val isPreliminary: Boolean = false,
    val chaptersRead: Int? = null,
)

data class SeriesReviewPage(val reviews: List<SeriesReview>, val hasNext: Boolean)

data class OwnSeriesReview(
    val id: Int?,
    val summary: String,
    val body: String,
    val score: Int,
    val isPrivate: Boolean = false,
)

data class MergedTrackerTag(val name: String, val trackers: Set<MangaTracker>, val isSpoiler: Boolean)

fun mergeTrackerTags(trackers: List<SeriesTrackerInfo>): List<MergedTrackerTag> {
    return trackers.flatMap { info -> info.tags.map { info.tracker to it } }
        .filter { (_, tag) -> tag.name.isNotBlank() }
        .groupBy { (_, tag) -> tag.name.trim().lowercase() }
        .values.map { tags ->
            MergedTrackerTag(
                name = tags.first().second.name.trim(),
                trackers = tags.map { it.first }.toSet(),
                isSpoiler = tags.any { it.second.isSpoiler },
            )
        }
}
