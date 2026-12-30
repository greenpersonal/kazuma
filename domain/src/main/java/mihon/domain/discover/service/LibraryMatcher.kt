package mihon.domain.discover.service

import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.LibraryTitle
import tachiyomi.domain.manga.model.MangaTracker

/** Tells which series are in the library, without asking the catalogue about each entry. */
class LibraryMatcher(
    entries: List<LibraryTitle>,
    /** The IDs on trackers, with the manga in the library that has them. */
    private val trackerIds: Map<Pair<MangaTracker, Long>, Long>,
) {
    /** Stable across database row order. Includes every input used by find(). */
    val cacheKey: String by lazy {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        fun field(value: Any?) {
            val bytes = value?.toString()?.toByteArray()
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes?.size ?: -1).array())
            if (bytes != null) digest.update(bytes)
        }
        field("unique-author-v2")
        field(entries.size)
        entries.sortedBy { it.mangaId }.forEach {
            field(it.mangaId)
            field(it.seriesId)
            field(it.title)
            field(it.author)
        }
        trackerIds.entries.sortedWith(compareBy({ it.key.first.name }, { it.key.second })).forEach {
            field(it.key.first.name)
            field(it.key.second)
            field(it.value)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private val bySeriesId = entries.filter { it.seriesId != null }.associate { it.seriesId to it.mangaId }

    // One that's linked to a series can't be another one with the same title
    private val byTitle = entries.filter { it.seriesId == null }.groupBy { TitleMatcher.normalize(it.title) } - ""

    // Other trackers don't have the ID of the series one is linked to, which leaves only its title
    private val allByTitle = entries.groupBy { TitleMatcher.normalize(it.title) } - ""

    fun has(tracker: MangaTracker, id: Long): Boolean =
        (tracker == MangaTracker.MangaBaka && id in bySeriesId) || (tracker to id) in trackerIds

    /** Only good enough for a badge, as not every chart says who made a series. */
    fun has(tracker: MangaTracker, entry: ChartEntry): Boolean {
        if ((entry.trackerIds + (tracker to entry.remoteId)).any { (tracker, id) -> has(tracker, id) }) return true
        val titles = if (tracker == MangaTracker.MangaBaka) byTitle else allByTitle
        val matches = (entry.altTitles + entry.title)
            .mapTo(HashSet()) { TitleMatcher.normalize(it) }
            .flatMap { titles[it].orEmpty() }
        // Without an author, one of several with the same title could be anything
        if (entry.authors.isEmpty()) return matches.size == 1
        return matches.bestMatch(entry.authors) != null
    }

    fun mayMatchTitle(title: String): Boolean = TitleMatcher.normalize(title) in byTitle

    fun has(listing: CatalogueListing): Boolean = find(listing) != null

    /** @return the ID of the manga in the library */
    fun find(listing: CatalogueListing): Long? {
        val series = listing.series
        return bySeriesId[series.id]
            ?: trackerIds[MangaTracker.MangaBaka to series.id]
            ?: listing.trackerIds.firstNotNullOfOrNull { trackerIds[it.toPair()] }
            ?: (series.altTitles + series.title)
                .flatMap { byTitle[TitleMatcher.normalize(it)].orEmpty() }
                .bestMatch(series.authors + series.artists)
                ?.mangaId
    }

    private fun List<LibraryTitle>.bestMatch(names: List<String>): LibraryTitle? {
        val candidates = distinctBy { it.mangaId }
        val exact = candidates.filter { candidate ->
            val author = TitleMatcher.nameWords(candidate.author.orEmpty())
            author.isNotEmpty() && names.any { TitleMatcher.nameWords(it) == author }
        }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        return candidates.singleOrNull()?.takeIf { TitleMatcher.hasAuthor(names, it.author) == null }
    }
}
