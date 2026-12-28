package mihon.domain.discover.service

import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.LibraryTitle
import tachiyomi.domain.manga.model.MangaTracker

/** Tells which series are in the library, without asking the catalogue about each entry. */
class LibraryMatcher(
    entries: List<LibraryTitle>,
    /** The IDs on trackers, with the manga in the library that has them. */
    private val trackerIds: Map<Pair<MangaTracker, Long>, Long>,
) {
    private val bySeriesId = entries.filter { it.seriesId != null }.associate { it.seriesId to it.mangaId }

    // One that's linked to a series can't be another one with the same title
    private val byTitle = entries.filter { it.seriesId == null }.groupBy { TitleMatcher.normalize(it.title) } - ""

    fun has(listing: CatalogueListing): Boolean = find(listing) != null

    /** @return the ID of the manga in the library */
    fun find(listing: CatalogueListing): Long? {
        val series = listing.series
        return bySeriesId[series.id]
            ?: trackerIds[MangaTracker.MangaBaka to series.id]
            ?: listing.trackerIds.firstNotNullOfOrNull { trackerIds[it.toPair()] }
            ?: (series.altTitles + series.title)
                .flatMap { byTitle[TitleMatcher.normalize(it)].orEmpty() }
                .firstOrNull { TitleMatcher.hasAuthor(series, it.author) != false }
                ?.mangaId
    }
}
