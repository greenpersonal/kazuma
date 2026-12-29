package mihon.domain.discover.model

/** What a series is to the one it's shown with, in the order they're shown. */
enum class SeriesRelation {
    Prequel,
    MainStory,
    Sequel,
    SideStory,
    SpinOff,
    Alternative,
    Adaptation,
    Other,
}

/**
 * What the catalogue has to go with a manga.
 *
 * @property sameSeries by what they are to it, and then by year
 * @property recommended the best ones first
 * @property byCreators others by its [creators]
 * @property hasFailed whether something is missing because it couldn't be loaded
 */
data class RelatedManga(
    val sameSeries: List<Pair<SeriesRelation, CatalogueListing>> = emptyList(),
    val recommended: List<CatalogueListing> = emptyList(),
    val creators: List<String> = emptyList(),
    val byCreators: List<CatalogueListing> = emptyList(),
    val hasFailed: Boolean = false,
    val expandableRecommendationsId: Long? = null,
    val catalogueRating: Double? = null,
)
