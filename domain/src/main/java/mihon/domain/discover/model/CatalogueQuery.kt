package mihon.domain.discover.model

/** What to look for in the catalogue. Without any [text] it's everything, the most popular first. */
data class CatalogueQuery(
    val text: String = "",
    /** Null for all of them. */
    val seriesType: SeriesType? = null,
)
