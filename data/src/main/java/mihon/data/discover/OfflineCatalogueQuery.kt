package mihon.data.discover

import mihon.data.discover.model.NetworkSeries
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueQuery.Sort
import mihon.domain.discover.model.SeriesType
import tachiyomi.domain.manga.model.MangaTracker

/** Puts a [query] in the words of [OfflineCatalogueSchema]. */
internal class OfflineCatalogueQuery(private val query: CatalogueQuery, private val randomSeed: Float) {

    private val conditions = mutableListOf<String>()
    private val conditionArguments = mutableListOf<Any>()
    private val orderArguments = mutableListOf<Any>()

    private val order: String

    init {
        val text = searchText(query.text)
        when {
            text != null -> where(
                "e.id IN (SELECT entry_id FROM title WHERE id IN " +
                    "(SELECT rowid FROM title_search WHERE title_search MATCH ?))",
                text,
            )
            // Nothing that can be searched for, such as only punctuation
            query.text.isNotEmpty() -> where("0")
        }
        query.creator?.let { creator ->
            where(
                "e.id IN (SELECT entry_id FROM entry_creator WHERE creator_id IN " +
                    "(SELECT rowid FROM creator_search WHERE creator_search MATCH ?))",
                searchText(creator, isPrefix = false) ?: "\"\"",
            )
        }
        whereIn("e.type", query.seriesTypes.takeIf { it.size < SeriesType.entries.size }?.map { it.name.lowercase() })
        whereIn("e.content_rating", query.contentRatings.map { it.name.lowercase() })
        whereIn("e.status", NetworkSeries.STATUSES.filterValues { it in query.statuses }.keys)
        whereTags()
        query.yearFrom?.let { where("e.start_date >= ?", "%04d".format(it)) }
        query.yearTo?.let { where("e.start_date < ?", "%04d".format(it + 1)) }
        query.chaptersFrom?.let { where("e.chapters >= ?", it.toLong()) }
        query.chaptersTo?.let { where("e.chapters <= ?", it.toLong()) }
        query.minRating?.let { where("e.rating >= ?", it * 10L) }
        query.minTrackerRatings.forEach { (tracker, rating) ->
            ratingColumn(tracker)?.let { where("$it >= ?", rating * 10L) }
        }
        query.minRatingCount?.let { where("e.rating_count >= ?", it.toLong()) }
        query.rankFrom?.let { where("e.rank >= ?", it.toLong()) }
        query.rankTo?.let { where("e.rank <= ?", it.toLong()) }
        order = orderBy()
    }

    /** What it's sorted by, when that's a rating. */
    val ratingColumn: String?
        get() = when (query.sort?.by) {
            Sort.By.Rating -> "rating"
            Sort.By.AniListRating -> "anilist_rating"
            Sort.By.MyAnimeListRating -> "my_anime_list_rating"
            Sort.By.MangaUpdatesRating -> "manga_updates_rating"
            Sort.By.KitsuRating -> "kitsu_rating"
            else -> null
        }

    val arguments: List<Any>
        get() = conditionArguments + orderArguments

    val countArguments: List<Any>
        get() = conditionArguments

    /** Gives the IDs. */
    fun pageSql(limit: Int, offset: Int): String {
        return "SELECT e.id FROM entry e ${whereClause()} ORDER BY $order LIMIT $limit OFFSET $offset"
    }

    fun countSql(excluded: Set<Long> = emptySet()): String {
        val sql = "SELECT count(*) FROM entry e " + whereClause()
        if (excluded.isEmpty()) return sql
        val join = if (conditions.isEmpty()) "WHERE" else "AND"
        return sql + " " + join + " e.id NOT IN (" + excluded.joinToString(",") + ")"
    }

    private fun whereClause(): String {
        return if (conditions.isEmpty()) "" else conditions.joinToString(" AND ", prefix = "WHERE ")
    }

    private fun where(condition: String, vararg arguments: Any) {
        conditions += condition
        conditionArguments.addAll(arguments)
    }

    private fun whereIn(column: String, values: Collection<String>?) {
        if (values.isNullOrEmpty()) return
        where("$column IN (${values.joinToString { "?" }})", *values.toTypedArray())
    }

    private fun whereTags() {
        val hasTag = "e.id IN (SELECT entry_id FROM entry_tag WHERE tag_id"
        val included = query.includedTags.map { it.id }
        when {
            included.isEmpty() -> Unit
            query.matchAnyTag -> where("$hasTag IN (${included.joinToString()}))")
            else -> included.forEach { where("$hasTag = $it)") }
        }
        query.excludedTags.forEach { where("NOT $hasTag = ${it.id})") }
    }

    private fun orderBy(): String {
        val sort = query.sort
        if (sort == null) {
            if (query.text.isEmpty()) return "e.rank, e.id"
            // Of everything with those words, it's most likely the one called just that, or else a well-known one
            orderArguments += query.text
            return "NOT EXISTS (SELECT 1 FROM title t WHERE t.entry_id = e.id AND t.title = ? COLLATE NOCASE), " +
                "e.rank, e.id"
        }
        val column = when (sort.by) {
            // The most popular is the lowest rank
            Sort.By.Popularity -> return if (sort.isDescending) "e.rank, e.id" else "e.rank DESC, e.id"
            // The same seed has to give the same order on every page
            Sort.By.Random -> return "(e.id * ${1 + (randomSeed * RANDOM_RANGE).toLong()}) % $RANDOM_PRIME, e.id"
            Sort.By.Title -> "(SELECT title FROM detail WHERE id = e.id) COLLATE NOCASE"
            Sort.By.Rating,
            Sort.By.AniListRating,
            Sort.By.MyAnimeListRating,
            Sort.By.MangaUpdatesRating,
            Sort.By.KitsuRating,
            -> "e.$ratingColumn"
            Sort.By.RatingCount -> "e.rating_count"
            Sort.By.StartDate -> "e.start_date"
            Sort.By.EndDate -> "e.end_date"
            Sort.By.Chapters -> "e.chapters"
            Sort.By.Volumes -> "e.volumes"
        }
        // A few readers can give anything the best or the worst rating there is
        val fewRatings = if (ratingColumn != null && query.minRatingCount == null) {
            "e.rating_count < $ENOUGH_RATINGS, "
        } else {
            ""
        }
        // Those where it isn't known come last either way
        val direction = if (sort.isDescending) "DESC" else "ASC"
        return "$column IS NULL, $fewRatings$column $direction, e.rank, e.id"
    }

    companion object {
        private const val ENOUGH_RATINGS = 500
        private const val RANDOM_RANGE = 1_000_000
        private const val RANDOM_PRIME = 1_000_003

        private val notLetterOrDigit = Regex("""[^\p{L}\p{N}\p{M}]+""")

        /** The words of [text], of which the last may still be being typed when [isPrefix]. */
        fun searchText(text: String, isPrefix: Boolean = true): String? {
            val words = text.split(notLetterOrDigit).filter { it.isNotEmpty() }
            if (words.isEmpty()) return null
            return words.joinToString(" ") { "\"$it\"" } + if (isPrefix) "*" else ""
        }

        fun ratingColumn(tracker: MangaTracker): String? = when (tracker) {
            MangaTracker.AniList -> "e.anilist_rating"
            MangaTracker.MyAnimeList -> "e.my_anime_list_rating"
            MangaTracker.MangaUpdates -> "e.manga_updates_rating"
            MangaTracker.Kitsu -> "e.kitsu_rating"
            else -> null
        }
    }
}
