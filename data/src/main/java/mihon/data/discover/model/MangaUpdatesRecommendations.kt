package mihon.data.discover.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MangaUpdatesRecommendations(
    val recommendations: List<Recommendation>? = null,
) {
    @Serializable
    data class Recommendation(
        @SerialName("series_id")
        val seriesId: Long,
        val weight: Int = 0,
    )
}
