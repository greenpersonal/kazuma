package mihon.domain.discover.model

/** What tells an entry in the library apart, for finding it in the catalogue. */
data class LibraryTitle(
    val mangaId: Long,
    val title: String,
    val author: String?,
    /** Set when the entry was opened from Discover. */
    val seriesId: Long?,
)
