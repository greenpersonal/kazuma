package mihon.domain.discover.interactor

import eu.kanade.tachiyomi.data.track.TrackerManager
import tachiyomi.domain.manga.model.MangaTracker

/** The tracker as the catalogue knows it, or null when it can't look up series by that one. */
internal fun TrackerManager.catalogueTracker(trackerId: Long): MangaTracker? = when (trackerId) {
    mangaBaka.id -> MangaTracker.MangaBaka
    aniList.id -> MangaTracker.AniList
    myAnimeList.id -> MangaTracker.MyAnimeList
    shikimori.id -> MangaTracker.Shikimori
    kitsu.id -> MangaTracker.Kitsu
    mangaUpdates.id -> MangaTracker.MangaUpdates
    else -> null
}
