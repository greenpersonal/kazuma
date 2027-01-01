package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker

/**
 * What to look for in the catalogue. Everything that isn't set lets all series through.
 */
@Serializable
data class CatalogueQuery(
    val text: String = "",
    /** An author or artist. */
    val creator: String? = null,
    val seriesTypes: Set<SeriesType> = emptySet(),
    val includedTags: List<Tag> = emptyList(),
    val excludedTags: List<Tag> = emptyList(),
    /** Whether one of the [includedTags] is enough, instead of all of them. */
    val matchAnyTag: Boolean = false,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val statuses: Set<MangaStatus> = emptySet(),
    val chaptersFrom: Int? = null,
    val chaptersTo: Int? = null,
    /** Out of 10. */
    val minRating: Int? = null,
    /** Out of 10, by what readers on each of [RATING_TRACKERS] gave. Needs the offline catalogue. */
    val minTrackerRatings: Map<MangaTracker, Int> = emptyMap(),
    /** Needs the offline catalogue. */
    val minRatingCount: Int? = null,
    /** Where 1 is the most popular. Needs the offline catalogue. */
    val rankFrom: Int? = null,
    val rankTo: Int? = null,
    /** Only narrows what [mihon.domain.discover.service.DiscoverPreferences.contentRatings] allows. */
    val contentRatings: Set<SeriesContentRating> = emptySet(),
    val hideLibrary: Boolean = false,
    /** By what the reader's trackers say. */
    val hideStatuses: Set<ReadingStatus> = emptySet(),
    /** Those marked as not for the reader or already read. */
    val hideMarked: Boolean = true,
    /** Null for the best match when there's a [text], and otherwise the most popular. */
    val sort: Sort? = null,
) {

    @Serializable
    data class Tag(
        val id: Long,
        val name: String,
    )

    @Serializable
    data class Sort(
        val by: By,
        val isDescending: Boolean = by != By.Title,
    ) {
        /** Puts listings of several searches in this order, for what the listings tell. */
        fun comparator(): Comparator<CatalogueListing> = when (by) {
            // The most popular is the lowest rank
            By.Popularity -> compareBy(isDescending = !isDescending) { it.popularityRank }
            By.Rating -> compareBy(isDescending) { it.rating }
            By.StartDate -> compareBy(isDescending) { it.startDate }
            By.Chapters -> compareBy(isDescending) { it.chapters }
            By.Title -> compareBy(isDescending) { it.series.title.lowercase() }
            else -> throw IllegalArgumentException("Listings don't tell $by")
        }

        /** Those where it isn't known come last either way, like in the catalogue. */
        private fun <T : Comparable<T>> compareBy(
            isDescending: Boolean,
            selector: (CatalogueListing) -> T?,
        ): Comparator<CatalogueListing> {
            val order = if (isDescending) reverseOrder<T>() else naturalOrder<T>()
            return compareBy(nullsLast(order), selector).thenBy { it.series.id }
        }

        enum class By {
            Popularity,
            Rating,
            AniListRating,
            MyAnimeListRating,
            MangaUpdatesRating,
            KitsuRating,
            RatingCount,
            StartDate,
            EndDate,
            Chapters,
            Volumes,
            Title,
            Random,
            ;

            /** Whether only the offline catalogue can do it. */
            val isOfflineOnly: Boolean
                get() = this in OFFLINE_ONLY
        }

        companion object {
            private val OFFLINE_ONLY = setOf(
                By.AniListRating,
                By.MyAnimeListRating,
                By.MangaUpdatesRating,
                By.KitsuRating,
                By.RatingCount,
            )
        }
    }

    /** Whether anything but the [text] and the [sort] narrows it down. */
    val isFiltered: Boolean
        get() = withoutFilters() != this

    fun withoutFilters(): CatalogueQuery = CatalogueQuery(text = text, sort = sort)

    /** What's left of it for the online catalogue, which can't do everything. */
    fun forOnline(): CatalogueQuery = copy(
        minTrackerRatings = emptyMap(),
        minRatingCount = null,
        rankFrom = null,
        rankTo = null,
        sort = sort?.takeIf { !it.by.isOfflineOnly },
    )

    /** Goes from included to excluded to neither. */
    fun toggleTag(tag: Tag): CatalogueQuery = when (tag.id) {
        in includedTags.map { it.id } -> withoutTag(tag).copy(excludedTags = excludedTags + tag)
        in excludedTags.map { it.id } -> withoutTag(tag)
        else -> copy(includedTags = includedTags + tag)
    }

    fun withoutTag(tag: Tag): CatalogueQuery = copy(
        includedTags = includedTags.filter { it.id != tag.id },
        excludedTags = excludedTags.filter { it.id != tag.id },
    )

    companion object {
        val RATING_TRACKERS = listOf(
            MangaTracker.AniList,
            MangaTracker.MyAnimeList,
            MangaTracker.MangaUpdates,
            MangaTracker.Kitsu,
        )
    }
}

@Serializable
data class SavedSearch(
    val name: String,
    val query: CatalogueQuery,
)

data class CataloguePage(
    val entries: List<CatalogueListing>,
    val total: Int,
    val hasNext: Boolean,
)

/** A series as search results show it, without its tags. */
data class CatalogueListing(
    val series: CatalogueSeries,
    /** Out of 100. */
    val rating: Double?,
    val trackerIds: Map<MangaTracker, Long>,
    /** Where 1 is the most popular. */
    val popularityRank: Int? = null,
    val startDate: String? = null,
    val chapters: Int? = null,
)

/** A tag to browse by. */
data class BrowsableTag(
    val id: Long,
    val name: String,
    /** The broadest tag it belongs to. */
    val group: String,
    val isGenre: Boolean,
    val seriesCount: Int,
    val contentRating: SeriesContentRating,
)
