package mihon.data.discover.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MyAnimeListRecommendations(
    val recommendations: List<Recommendation> = emptyList(),
) {
    @Serializable
    data class Recommendation(
        val node: Node,
        @SerialName("num_recommendations")
        val votes: Int,
    )

    @Serializable
    data class Node(
        val id: Long,
    )
}
