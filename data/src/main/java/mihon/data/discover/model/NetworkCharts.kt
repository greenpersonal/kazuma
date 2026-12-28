package mihon.data.discover.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AniListChart(
    val data: Data,
) {
    @Serializable
    data class Data(
        val Page: Page,
    )

    @Serializable
    data class Page(
        val pageInfo: PageInfo,
        val media: List<Media>,
    )

    @Serializable
    data class PageInfo(
        val hasNextPage: Boolean,
    )

    @Serializable
    data class Media(
        val id: Long,
        val title: Title,
        val coverImage: Cover? = null,
    )

    @Serializable
    data class Title(
        val english: String? = null,
        val userPreferred: String,
    )

    @Serializable
    data class Cover(
        val large: String? = null,
    )
}

@Serializable
data class MyAnimeListChart(
    val data: List<Item>,
    val paging: Paging? = null,
) {
    @Serializable
    data class Item(
        val node: Node,
    )

    @Serializable
    data class Node(
        val id: Long,
        val title: String,
        @SerialName("main_picture")
        val cover: Cover? = null,
        @SerialName("media_type")
        val mediaType: String? = null,
        /** White, gray or black, from nothing explicit to explicit. */
        val nsfw: String? = null,
        @SerialName("alternative_titles")
        val alternativeTitles: AlternativeTitles? = null,
    )

    @Serializable
    data class Cover(
        val large: String? = null,
        val medium: String? = null,
    )

    @Serializable
    data class AlternativeTitles(
        val en: String? = null,
    )

    @Serializable
    data class Paging(
        val next: String? = null,
    )
}

@Serializable
data class MangaUpdatesChart(
    @SerialName("total_hits")
    val total: Int,
    val page: Int,
    @SerialName("per_page")
    val pageSize: Int,
    val results: List<Result>,
) {
    @Serializable
    data class Result(
        val record: Record,
    )

    @Serializable
    data class Record(
        @SerialName("series_id")
        val id: Long,
        val title: String,
        val image: Image? = null,
    )

    @Serializable
    data class Image(
        val url: Url? = null,
    )

    @Serializable
    data class Url(
        val original: String? = null,
    )
}
