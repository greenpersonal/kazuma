package mihon.domain.discover.interactor

import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import mihon.domain.discover.model.ReadingStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR

/** The tracker as the catalogue knows it, or null when it can't look up series by that one. */
internal fun TrackerManager.catalogueTracker(trackerId: Long): MangaTracker? = when (trackerId) {
    mangaBaka.id -> MangaTracker.MangaBaka
    aniList.id -> MangaTracker.AniList
    myAnimeList.id -> MangaTracker.MyAnimeList
    shikimori.id -> MangaTracker.Shikimori
    kitsu.id -> MangaTracker.Kitsu
    mangaUpdates.id -> MangaTracker.MangaUpdates
    bangumi.id -> MangaTracker.Bangumi
    else -> null
}

internal fun Tracker.toReadingStatus(status: Long): ReadingStatus? = when (status) {
    getReadingStatus(), getRereadingStatus() -> ReadingStatus.Reading
    getCompletionStatus() -> ReadingStatus.Completed
    else -> when (getStatus(status)) {
        null -> null
        MR.strings.dropped, MR.strings.unfinished_list -> ReadingStatus.Dropped
        MR.strings.plan_to_read, MR.strings.wish_list, MR.strings.considering -> ReadingStatus.Planned
        else -> ReadingStatus.Paused
    }
}
