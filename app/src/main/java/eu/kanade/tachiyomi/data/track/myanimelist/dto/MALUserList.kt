package eu.kanade.tachiyomi.data.track.myanimelist.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MALUserList(
    val data: List<Item>,
    val paging: Paging,
) {
    @Serializable
    data class Item(
        val node: Node,
        @SerialName("list_status")
        val listStatus: Status,
    )

    @Serializable
    data class Node(
        val id: Long,
        @SerialName("media_type")
        val mediaType: String? = null,
    )

    @Serializable
    data class Status(
        val status: String? = null,
        val score: Int = 0,
        @SerialName("is_rereading")
        val isRereading: Boolean = false,
        @SerialName("num_chapters_read")
        val chaptersRead: Long = 0,
        @SerialName("num_times_reread")
        val timesReread: Int = 0,
    )

    @Serializable
    data class Paging(
        val next: String? = null,
    )
}
