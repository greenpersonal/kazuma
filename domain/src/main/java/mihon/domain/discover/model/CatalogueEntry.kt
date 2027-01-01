package mihon.domain.discover.model

import tachiyomi.domain.manga.model.MangaTracker

/**
 * A [series] with everything the ranking needs to know about it.
 */
data class CatalogueEntry(
    val series: CatalogueSeries,
    val tags: List<WeightedTag>,
    val rating: Double?,
    val popularityRank: Int?,
    val relatedIds: Set<Long>,
    val isFollowUp: Boolean,
    val isRecommendable: Boolean,
    /** The IDs it has on the trackers that the catalogue links to. */
    val trackerIds: Map<MangaTracker, Long>,
    val publication: CataloguePublication = CataloguePublication(),
) {
    val id: Long
        get() = series.id

    /** The [trackerIds] along with the one it has in the catalogue, which is a tracker itself. */
    fun allTrackerIds(): List<Pair<MangaTracker, Long>> {
        return trackerIds.map { it.toPair() } + (MangaTracker.MangaBaka to id)
    }

    fun toListing() = CatalogueListing(
        series = series,
        rating = rating,
        trackerIds = trackerIds,
        popularityRank = popularityRank,
        startDate = publication.startDate,
        chapters = publication.chapters,
    )
}

data class CataloguePublication(
    val startDate: String? = null,
    val endDate: String? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val publishers: List<String> = emptyList(),
    val links: List<CatalogueExternalLink> = emptyList(),
)

data class CatalogueExternalLink(val name: String, val url: String)

data class CatalogueTag(
    val id: Long,
    val name: String,
    val seriesCount: Int,
    /** Whether it's what a series is about, rather than who's in it or how it was published. */
    val isTopic: Boolean,
)

data class WeightedTag(
    val tag: CatalogueTag,
    val weight: Double,
    val isSpoiler: Boolean,
)

/**
 * A series the catalogue suggests for another one, with how strongly it does.
 */
data class RelatedEntry(
    val entry: CatalogueEntry,
    val score: Double,
)
