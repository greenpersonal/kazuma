package mihon.domain.discover.model

import kotlinx.serialization.Serializable
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStatus

/**
 * The details of a series in the catalogue, which describe it no matter which source it's read from.
 */
@Serializable
data class CatalogueSeries(
    val id: Long,
    val title: String,
    val altTitles: List<String>,
    val authors: List<String>,
    val artists: List<String>,
    val description: String?,
    val genres: List<String>,
    val status: MangaStatus,
    val coverUrl: String?,
    val year: Int?,
    /** Null when it isn't known, such as for picks from before it was kept. */
    val contentRating: SeriesContentRating? = null,
    /** Null when it isn't known, such as for picks from before it was kept. */
    val type: SeriesType? = null,
)

/**
 * Shows the catalogue's details in place of the source's, which fill in what the catalogue doesn't have.
 */
fun Manga.withCatalogueDetails(series: CatalogueSeries): Manga {
    return copy(
        title = series.title,
        author = series.authors.joinToString().ifEmpty { author },
        artist = series.artists.joinToString().ifEmpty { artist },
        description = series.description ?: description,
        genre = series.genres.ifEmpty { genre },
        status = series.status.takeIf { it != MangaStatus.Unknown } ?: status,
        thumbnailUrl = series.coverUrl ?: thumbnailUrl,
    )
}
