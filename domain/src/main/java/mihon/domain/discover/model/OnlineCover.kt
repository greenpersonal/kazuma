package mihon.domain.discover.model

import tachiyomi.domain.manga.model.MangaTracker

enum class CoverProvider(val displayName: String, val tracker: MangaTracker? = null) {
    MangaBaka("MangaBaka", MangaTracker.MangaBaka),
    MangaDex("MangaDex"),
    AniList("AniList", MangaTracker.AniList),
    MyAnimeList("MyAnimeList", MangaTracker.MyAnimeList),
    MangaUpdates("MangaUpdates", MangaTracker.MangaUpdates),
    Kitsu("Kitsu", MangaTracker.Kitsu),
    Shikimori("Shikimori", MangaTracker.Shikimori),
    Bangumi("Bangumi", MangaTracker.Bangumi),
    Hikka("Hikka", MangaTracker.Hikka),
    Comick("Comick", MangaTracker.Comick),
}

enum class CoverType {
    Front,
    Back,
    Chapter,
    Season,
    Audiobook,
    Banner,
    Other,
}

data class OnlineCover(
    val provider: CoverProvider,
    val url: String,
    val thumbnailUrl: String = url,
    val language: String? = null,
    val type: CoverType = CoverType.Front,
    val index: String? = null,
)

data class TrackerTag(val name: String, val isSpoiler: Boolean = false)
