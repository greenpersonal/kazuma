package mihon.data.discover.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.SeriesContentRating
import tachiyomi.domain.manga.model.MangaStatus

@Serializable
data class NetworkPage<T>(
    val data: List<T>,
    val pagination: Pagination,
) {
    @Serializable
    data class Pagination(
        val count: Int = 0,
        val next: String? = null,
    )
}

/** What the newer search answers with, which leaves out the tags and takes much less data. */
@Serializable
data class NetworkListing(
    val id: Long,
    val state: String,
    val titles: List<NetworkSeries.Title> = emptyList(),
    val cover: Cover? = null,
    val authors: List<String>? = null,
    val artists: List<String>? = null,
    val description: String? = null,
    val published: Published? = null,
    val status: String? = null,
    @SerialName("content_rating")
    val contentRating: String? = null,
    val rating: Double? = null,
    val popularity: NetworkSeries.Popularity? = null,
    @SerialName("total_chapters")
    @Serializable(with = LenientStringSerializer::class)
    val totalChapters: String? = null,
    val source: Map<String, NetworkSeries.SourceEntry>? = null,
) {

    fun toListing(): CatalogueListing {
        val title = titles.english()
            // How it's read in its own language
            ?: titles.firstOrNull { it.language.endsWith("-Latn") }?.title
            ?: titles.firstOrNull { it.isPrimary }?.title
            ?: titles.firstOrNull()?.title.orEmpty()
        return CatalogueListing(
            series = CatalogueSeries(
                id = id,
                title = title,
                altTitles = titles.map { it.title }.distinct().minus(title),
                authors = authors.orEmpty(),
                artists = artists.orEmpty(),
                description = description?.trim()?.ifEmpty { null },
                genres = emptyList(),
                status = NetworkSeries.STATUSES[status] ?: MangaStatus.Unknown,
                coverUrl = cover?.x350 ?: cover?.raw,
                year = published?.startDate?.take(4)?.toIntOrNull(),
                contentRating = NetworkSeries.CONTENT_RATINGS[contentRating],
            ),
            rating = rating,
            trackerIds = source.orEmpty().toTrackerIds(),
            popularityRank = popularity?.global?.current,
            startDate = published?.startDate,
            chapters = totalChapters?.toIntOrNull(),
        )
    }

    @Serializable
    data class Cover(
        val raw: String? = null,
        val x350: String? = null,
    )

    @Serializable
    data class Published(
        @SerialName("start_date")
        val startDate: String? = null,
    )
}

@Serializable
data class NetworkBrowsableTag(
    val id: Long,
    val name: String,
    @SerialName("name_path")
    val path: String,
    @SerialName("is_genre")
    val isGenre: Boolean = false,
    @SerialName("series_count")
    val seriesCount: Int = 0,
    @SerialName("content_rating")
    val contentRating: String? = null,
) {

    fun toBrowsableTag() = BrowsableTag(
        id = id,
        name = name,
        group = path.substringBefore(" > "),
        isGenre = isGenre,
        seriesCount = seriesCount,
        contentRating = if (name == ADULT) {
            // The catalogue has this one as safe, although what it's for isn't
            SeriesContentRating.Erotica
        } else {
            NetworkSeries.CONTENT_RATINGS[contentRating] ?: SeriesContentRating.Safe
        },
    )

    companion object {
        private const val ADULT = "Adult"
    }
}
