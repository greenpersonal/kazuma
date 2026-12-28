package mihon.domain.discover.service

import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.LibraryTitle
import tachiyomi.domain.manga.model.MangaTracker

/** Tells which series are in the library, without asking the catalogue about each entry. */
class LibraryMatcher(
    entries: List<LibraryTitle>,
    private val trackerIds: Set<Pair<MangaTracker, Long>>,
) {
    private val seriesIds = entries.mapNotNullTo(HashSet()) { it.seriesId }

    // One that's linked to a series can't be another one with the same title
    private val byTitle = entries.filter { it.seriesId == null }.groupBy { TitleMatcher.normalize(it.title) } - ""

    fun has(listing: CatalogueListing): Boolean {
        val series = listing.series
        return series.id in seriesIds ||
            MangaTracker.MangaBaka to series.id in trackerIds ||
            listing.trackerIds.any { it.toPair() in trackerIds } ||
            (series.altTitles + series.title)
                .flatMap { byTitle[TitleMatcher.normalize(it)].orEmpty() }
                .any { TitleMatcher.hasAuthor(series, it.author) != false }
    }
}
