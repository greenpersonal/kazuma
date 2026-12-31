package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.comick.toHid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import logcat.LogPriority
import mihon.domain.discover.model.CoverProvider
import mihon.domain.discover.model.OnlineCover
import mihon.domain.discover.repository.OnlineCoverRepository
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.interactor.GetTracks

@Inject
class GetOnlineCovers(
    private val findCatalogueEntry: FindMangaCatalogueEntry,
    private val getLinkedSeries: GetLinkedSeries,
    private val repository: OnlineCoverRepository,
    private val tracks: GetTracks,
    private val trackers: TrackerManager,
) {
    suspend fun await(manga: Manga): Result = coroutineScope {
        val localIds = findCatalogueEntry.trackerIds(manga)
        val tracked = tracks.await(manga.id)
        val catalogue = attempt { findCatalogueEntry.await(manga, getLinkedSeries.subscribe(manga.id).first()?.id) }
        val entry = catalogue.getOrNull()
        val ids = entry?.trackerIds.orEmpty() + localIds
        val providers = buildMap {
            (entry?.id ?: ids[MangaTracker.MangaBaka])?.let { put(CoverProvider.MangaBaka, it.toString()) }
            CoverProvider.entries.forEach { provider ->
                if (provider in listOf(CoverProvider.MangaBaka, CoverProvider.Hikka, CoverProvider.Comick)) {
                    return@forEach
                }
                provider.tracker?.let { ids[it] }?.let { put(provider, it.toString()) }
            }
            tracked.firstOrNull { it.trackerId == trackers.bangumi.id }?.let {
                put(CoverProvider.Bangumi, it.remoteId.toString())
            }
            val hikkaSlug = tracked.firstOrNull { it.trackerId == trackers.hikka.id }?.remoteUrl
                ?.substringAfterLast('/') ?: manga.trackers[MangaTracker.Hikka]
            hikkaSlug?.takeIf { it.isNotBlank() }?.let { put(CoverProvider.Hikka, it) }
        }
        val covers = providers.map { (provider, id) ->
            async { attempt { repository.getCovers(provider, id) } }
        }
        val dex = async {
            attempt {
                val links = manga.externalLinks.map { it.url } + manga.url
                val id = links.firstNotNullOfOrNull { MANGA_DEX_LINK.find(it)?.groupValues?.get(1) }
                    ?: repository.findMangaDexId(
                        listOfNotNull(entry?.series?.title, manga.title) + manga.altTitles +
                            entry?.series?.altTitles.orEmpty(),
                        ids,
                    )
                id?.let { repository.getCovers(CoverProvider.MangaDex, it) }.orEmpty()
            }
        }
        val comick = async {
            attempt {
                val track = tracked.firstOrNull { it.trackerId == trackers.comick.id }
                if (track == null || !trackers.comick.isLoggedIn) {
                    emptyList()
                } else {
                    trackers.comick.search("id:${track.remoteId.toHid()}").mapNotNull {
                        it.cover_url.takeIf(String::isNotBlank)?.let { url -> OnlineCover(CoverProvider.Comick, url) }
                    }
                }
            }
        }
        val results = (covers + dex + comick).awaitAll()
        Result(
            covers = results.flatMap { it.getOrNull().orEmpty() }.distinctBy { it.provider to it.url }
                .sortedBy { it.provider.ordinal },
            hasFailed = catalogue.isFailure || results.any { it.isFailure },
        )
    }

    private suspend fun <T> attempt(block: suspend () -> T): kotlin.Result<T> = try {
        kotlin.Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Couldn't load online covers" }
        kotlin.Result.failure(e)
    }

    data class Result(val covers: List<OnlineCover>, val hasFailed: Boolean)

    companion object {
        private val MANGA_DEX_LINK = Regex(
            "(?:https?://(?:www\\.)?mangadex\\.org)?/title/([0-9a-fA-F-]{36})(?:/|$|\\?)",
        )
    }
}
