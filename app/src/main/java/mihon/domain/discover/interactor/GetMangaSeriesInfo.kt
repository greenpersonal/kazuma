package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import logcat.LogPriority
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.OwnSeriesReview
import mihon.domain.discover.model.SeriesTrackerInfo
import mihon.domain.discover.model.TrackerTag
import mihon.domain.discover.repository.SeriesCommunityRepository
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaTracker

@Inject
class GetMangaSeriesInfo(
    private val getManga: GetManga,
    private val getLinkedSeries: GetLinkedSeries,
    private val findCatalogueEntry: FindMangaCatalogueEntry,
    private val community: SeriesCommunityRepository,
    private val trackerManager: TrackerManager,
) {
    val aniListLoggedIn = trackerManager.aniList.isLoggedInFlow

    suspend fun await(mangaId: Long): Info = coroutineScope {
        val manga = getManga.await(mangaId) ?: error("Manga unavailable")
        val localIds = findCatalogueEntry.trackerIds(manga)
        val linked = getLinkedSeries.subscribe(mangaId).first()
        val catalogue = attempt { findCatalogueEntry.await(manga, linked?.id) }
        val entry = catalogue.getOrNull()
        val ids = entry?.trackerIds.orEmpty() + localIds
        val communityIds = listOf(
            MangaTracker.MyAnimeList,
            MangaTracker.AniList,
            MangaTracker.MangaUpdates,
            MangaTracker.Kitsu,
            MangaTracker.Shikimori,
            MangaTracker.Bangumi,
        )
        val trackerDetails = communityIds.mapNotNull { tracker ->
            ids[tracker]?.let { id -> async { attempt { community.getInfo(tracker, id) } } }
        }
        val hikkaDetails = async {
            attempt {
                findCatalogueEntry.hikkaLink(manga)?.let { (id, slug) -> community.getHikkaInfo(slug, id) }
            }
        }
        val details = (trackerDetails + hikkaDetails).awaitAll()
        val series = entry?.series ?: linked
        val catalogueInfo = series?.let {
            SeriesTrackerInfo(
                tracker = MangaTracker.MangaBaka,
                remoteId = it.id,
                score = entry?.rating?.takeIf { rating -> rating > 0 }?.div(10),
                popularityRank = entry?.popularityRank,
                tags = entry?.tags.orEmpty().sortedByDescending { tag -> tag.weight }.map { tag ->
                    TrackerTag(tag.tag.name, tag.isSpoiler)
                } + it.genres.map { genre -> TrackerTag(genre) },
            )
        }
        Info(
            manga = manga,
            catalogue = entry,
            series = series,
            trackerIds = ids,
            trackers = listOfNotNull(catalogueInfo) + details.mapNotNull { it.getOrNull() },
            hasFailed = catalogue.isFailure || details.any { it.isFailure },
        )
    }

    suspend fun reviews(tracker: MangaTracker, remoteId: Long, page: Int) = community.getReviews(
        tracker,
        remoteId,
        page,
    )

    suspend fun ownReview(aniListId: Long) = trackerManager.aniList.getOwnReview(aniListId)

    suspend fun saveReview(aniListId: Long, review: OwnSeriesReview) = trackerManager.aniList.saveReview(
        aniListId,
        review,
    )

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Couldn't load series information" }
        Result.failure(e)
    }

    data class Info(
        val manga: Manga,
        val catalogue: CatalogueEntry?,
        val trackerIds: Map<MangaTracker, Long>,
        val trackers: List<SeriesTrackerInfo>,
        val hasFailed: Boolean,
        val series: CatalogueSeries? = catalogue?.series,
    ) {
        val aniListId get() = trackerIds[MangaTracker.AniList]
    }
}
