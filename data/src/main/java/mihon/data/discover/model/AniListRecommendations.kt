package mihon.data.discover.model

import kotlinx.serialization.Serializable

@Serializable
data class AniListRecommendations(
    val data: Data,
) {
    @Serializable
    data class Data(
        val Page: Page,
    )

    @Serializable
    data class Page(
        val media: List<Media>,
    )

    @Serializable
    data class Media(
        val id: Long,
        val recommendations: Recommendations? = null,
    )

    @Serializable
    data class Recommendations(
        val nodes: List<Recommendation>,
    )

    @Serializable
    data class Recommendation(
        val rating: Int? = null,
        val mediaRecommendation: RecommendedMedia? = null,
    )

    @Serializable
    data class RecommendedMedia(
        val id: Long,
        val type: String? = null,
        val format: String? = null,
    )
}
