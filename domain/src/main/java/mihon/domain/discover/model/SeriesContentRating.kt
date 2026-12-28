package mihon.domain.discover.model

/** How the catalogue rates what a series shows. */
enum class SeriesContentRating {
    Safe,
    Suggestive,
    Erotica,
    Pornographic,
    ;

    /** Trackers only tell adult series from the rest. */
    val isAdult: Boolean
        get() = this == Erotica || this == Pornographic

    companion object {
        val DEFAULT = setOf(Safe, Suggestive)
    }
}
