package mihon.data.discover.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueExternalLink
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CataloguePublication
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.CatalogueTag
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesRelation
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.model.WeightedTag
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker

@Serializable
data class NetworkResponse<T>(
    val data: T,
)

@Serializable
data class NetworkTrackerLookup(
    val series: List<NetworkSeries>? = null,
)

@Serializable
data class NetworkRelatedSeries(
    val score: Double,
    val series: NetworkSeries,
)

@Serializable
data class NetworkSeries(
    val id: Long,
    val state: String,
    val title: String,
    @SerialName("native_title")
    val nativeTitle: String? = null,
    @SerialName("romanized_title")
    val romanizedTitle: String? = null,
    val titles: List<Title>? = null,
    val cover: Cover? = null,
    val authors: List<String>? = null,
    val artists: List<String>? = null,
    val description: String? = null,
    val year: Int? = null,
    val published: PublicationDates? = null,
    @SerialName("total_chapters")
    @Serializable(with = LenientStringSerializer::class)
    val totalChapters: String? = null,
    @SerialName("final_volume")
    @Serializable(with = LenientStringSerializer::class)
    val finalVolume: String? = null,
    val publishers: List<Publisher>? = null,
    @SerialName("links_v2")
    val links: List<ExternalLink>? = null,
    val status: String? = null,
    @SerialName("content_rating")
    val contentRating: String? = null,
    val type: String? = null,
    val rating: Double? = null,
    val popularity: Popularity? = null,
    val genres: List<String>? = null,
    @SerialName("tags_v2")
    val tags: List<Tag>? = null,
    val relationships: Map<String, List<Long>>? = null,
    @SerialName("relationships_v2")
    val detailedRelationships: List<Relationship>? = null,
    val source: Map<String, SourceEntry>? = null,
) {

    val isReadable: Boolean
        get() = state == "active" && type != "novel"

    fun toCatalogueEntry(
        contentRatings: Set<SeriesContentRating>,
        shareTag: (CatalogueTag) -> CatalogueTag,
    ): CatalogueEntry {
        val relatedIds = detailedRelationships.orEmpty().map { it.seriesId } + relationships.orEmpty().values.flatten()
        val series = toCatalogueSeries()
        return CatalogueEntry(
            series = series,
            tags = tags.orEmpty().map {
                WeightedTag(
                    tag = shareTag(CatalogueTag(it.id, it.name, it.seriesCount, isTopic = it.isTopic)),
                    weight = TAG_WEIGHTS[it.weight] ?: 0.2,
                    isSpoiler = it.isSpoiler,
                )
            },
            rating = rating,
            popularityRank = popularity?.global?.current,
            relatedIds = relatedIds.toSet(),
            isFollowUp = relationships.orEmpty().keys.any { it in FOLLOW_UP_RELATIONS } ||
                FOLLOW_UP_TITLE.containsMatchIn(title),
            isRecommendable = isReadable && series.contentRating in contentRatings && status != "upcoming",
            trackerIds = source.orEmpty().toTrackerIds(),
            publication = CataloguePublication(
                startDate = published?.startDate,
                endDate = published?.endDate,
                chapters = totalChapters?.toIntOrNull()?.takeIf { it > 0 },
                volumes = finalVolume?.toIntOrNull()?.takeIf { it > 0 },
                publishers = publishers.orEmpty().mapNotNull { it.name }.distinct(),
                links = links.orEmpty().mapNotNull { link ->
                    val url = link.url?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                    if (link.type !in listOf("publisher", "webplatform")) return@mapNotNull null
                    CatalogueExternalLink(link.displayName ?: link.name ?: url, url)
                }.distinctBy { it.url },
            ),
        )
    }

    fun toListing(): CatalogueListing {
        return CatalogueListing(
            series = toCatalogueSeries(),
            rating = rating,
            trackerIds = source.orEmpty().toTrackerIds(),
            popularityRank = popularity?.global?.current,
            startDate = published?.startDate,
            chapters = totalChapters?.toIntOrNull(),
        )
    }

    fun toCatalogueSeries(): CatalogueSeries {
        val displayTitle = titles.orEmpty().english() ?: title
        val definingTags = tags.orEmpty()
            .filter { !it.isSpoiler && it.weight in GENRE_WEIGHTS }
            .sortedByDescending { TAG_WEIGHTS[it.weight] }
            .map { it.name }
        val genreNames = genres.orEmpty().map { genre ->
            genre.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }

        return CatalogueSeries(
            id = id,
            title = displayTitle,
            altTitles = (listOfNotNull(title, romanizedTitle, nativeTitle) + titles.orEmpty().map { it.title })
                .distinct()
                .minus(displayTitle),
            authors = authors.orEmpty(),
            artists = artists.orEmpty(),
            description = description?.trim()?.ifEmpty { null },
            genres = (genreNames + definingTags).distinctBy { it.lowercase() }.take(MAX_GENRES),
            status = STATUSES[status] ?: MangaStatus.Unknown,
            coverUrl = cover?.x350?.x1 ?: cover?.raw?.url,
            year = year,
            contentRating = CONTENT_RATINGS[contentRating],
            type = SeriesType.entries.find { it.name.equals(type, ignoreCase = true) },
        )
    }

    @Serializable
    data class Title(
        val language: String,
        val traits: List<String> = emptyList(),
        val title: String,
        @SerialName("is_primary")
        val isPrimary: Boolean = false,
    )

    @Serializable
    data class PublicationDates(
        @SerialName("start_date") val startDate: String? = null,
        @SerialName("end_date") val endDate: String? = null,
    )

    @Serializable
    data class Publisher(val name: String? = null)

    @Serializable
    data class ExternalLink(
        val url: String? = null,
        val name: String? = null,
        @SerialName("name_display") val displayName: String? = null,
        val type: String? = null,
    )

    @Serializable
    data class Cover(
        val raw: RawCover? = null,
        val x350: ScaledCover? = null,
    )

    @Serializable
    data class RawCover(
        val url: String? = null,
    )

    @Serializable
    data class ScaledCover(
        val x1: String? = null,
    )

    @Serializable
    data class Popularity(
        val global: Rank? = null,
    )

    @Serializable
    data class Rank(
        val current: Int? = null,
    )

    @Serializable
    data class Tag(
        val id: Long,
        val name: String,
        @SerialName("name_path")
        val path: String = "",
        @SerialName("series_count")
        val seriesCount: Int = 0,
        val weight: String? = null,
        @SerialName("is_spoiler")
        val isSpoiler: Boolean = false,
    ) {
        val isTopic: Boolean
            get() = path.substringBefore(" > ") in TOPICS
    }

    @Serializable
    data class Relationship(
        @SerialName("to_series_id")
        val seriesId: Long,
    )

    @Serializable
    data class SourceEntry(
        // A number on some sites and text on others
        @Serializable(with = LenientStringSerializer::class)
        val id: String? = null,
    )

    companion object {
        private val TAG_WEIGHTS = mapOf(
            "core" to 1.0,
            "defining" to 0.7,
            "recurrent" to 0.4,
            "unweighted" to 0.25,
            "incidental" to 0.15,
        )
        private val GENRE_WEIGHTS = setOf("core", "defining")
        private const val MAX_GENRES = 15

        /** The groups the catalogue has its tags in, without the likes of "Character Types" and "Work Info". */
        private val TOPICS = setOf(
            "Activities",
            "Narrative Tropes",
            "Occupations",
            "Settings",
            "Species & Creatures",
            "Themes",
            "Time Period",
            "Tone",
            "World Building",
        )

        val STATUSES = mapOf(
            "releasing" to MangaStatus.Ongoing,
            "completed" to MangaStatus.Completed,
            "hiatus" to MangaStatus.OnHiatus,
            "cancelled" to MangaStatus.Cancelled,
            "upcoming" to MangaStatus.Upcoming,
        )

        val RELATIONS = mapOf(
            "prequel" to SeriesRelation.Prequel,
            "main_story" to SeriesRelation.MainStory,
            "parent" to SeriesRelation.MainStory,
            "sequel" to SeriesRelation.Sequel,
            "side_story" to SeriesRelation.SideStory,
            "spin_off" to SeriesRelation.SpinOff,
            "alternative" to SeriesRelation.Alternative,
            "adaptation" to SeriesRelation.Adaptation,
        )

        val CONTENT_RATINGS = SeriesContentRating.entries.associateBy { it.name.lowercase() }
        private val FOLLOW_UP_RELATIONS = setOf("prequel", "parent", "main_story", "adaptation_of")
        private val FOLLOW_UP_TITLE = Regex("""\b(act|part|season|episode)\s*(\d|i+\b)""", RegexOption.IGNORE_CASE)
    }
}

/** The title the series goes by in English. */
internal fun List<NetworkSeries.Title>.english(): String? {
    return filter { it.language == "en" && ("official" in it.traits || it.isPrimary) }
        .minByOrNull { if (it.isPrimary) 0 else 1 }
        ?.title
}

internal fun Map<String, NetworkSeries.SourceEntry>.toTrackerIds(): Map<MangaTracker, Long> = buildMap {
    val sites = this@toTrackerIds
    sites["anilist"]?.id?.toLongOrNull()?.let { put(MangaTracker.AniList, it) }
    sites["my_anime_list"]?.id?.toLongOrNull()?.let { put(MangaTracker.MyAnimeList, it) }
    sites["kitsu"]?.id?.toLongOrNull()?.let { put(MangaTracker.Kitsu, it) }
    sites["shikimori"]?.id?.toLongOrNull()?.let { put(MangaTracker.Shikimori, it) }
    sites["bangumi"]?.id?.toLongOrNull()?.let { put(MangaTracker.Bangumi, it) }
    sites["manga_updates"]?.id?.toLongOrNull(36)?.let { put(MangaTracker.MangaUpdates, it) }
}
