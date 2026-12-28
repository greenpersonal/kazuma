package eu.kanade.tachiyomi.data.track.mangabaka.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MangaBakaLibrary(
    val data: List<Item>,
    val pagination: Pagination,
) {
    @Serializable
    data class Item(
        val entry: Entry,
    )

    @Serializable
    data class Entry(
        @SerialName("series_id")
        val seriesId: Long,
        val state: String? = null,
        val rating: Double? = null,
        @SerialName("progress_chapter")
        val progressChapter: Double? = null,
        @SerialName("number_of_rereads")
        val numberOfRereads: Int? = null,
    )

    @Serializable
    data class Pagination(
        val next: String? = null,
    )
}
