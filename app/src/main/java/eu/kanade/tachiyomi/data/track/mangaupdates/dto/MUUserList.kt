package eu.kanade.tachiyomi.data.track.mangaupdates.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MUUserList(
    @SerialName("list_id")
    val id: Long,
    /** The built-in list it works like, for custom ones as well. */
    val type: String,
)

@Serializable
data class MUUserListPage(
    @SerialName("total_hits")
    val totalHits: Int,
    val results: List<Result> = emptyList(),
) {
    @Serializable
    data class Result(
        val record: MUListItem,
        val metadata: Metadata? = null,
    )

    @Serializable
    data class Metadata(
        @SerialName("user_rating")
        val userRating: Double? = null,
    )
}
