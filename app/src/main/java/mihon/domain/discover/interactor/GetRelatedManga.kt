package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import logcat.LogPriority
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.RelatedManga
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.repository.getByTitle
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

@Inject
class GetRelatedManga(
    private val catalogueRepository: CatalogueRepository,
    private val discoverRepository: DiscoverRepository,
    private val searchCatalogue: SearchCatalogue,
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
) {

    /**
     * @param seriesId of the series [manga] is linked to
     * @param isComplete whether to also ask the trackers and look for more by the same creators. That takes several
     * times the requests, which is too much for every manga that's opened.
     */
    suspend fun fromCatalogue(manga: Manga, seriesId: Long?, isComplete: Boolean): RelatedManga = coroutineScope {
        val attempts = Attempts()
        val entry = attempts.run { findEntry(manga, seriesId) }
            ?: return@coroutineScope RelatedManga(hasFailed = attempts.hasFailed)

        val sameSeries = async {
            if (entry.relatedIds.isEmpty()) return@async emptyList()
            attempts.run { catalogueRepository.getSameSeries(entry.id) }.orEmpty()
                .filter { (_, related) -> related.id != entry.id }
                .sortedWith(compareBy({ it.first }, { it.second.series.year ?: Int.MAX_VALUE }))
        }
        val recommended = async { getRecommended(entry, isComplete, attempts) }
        val creators = if (isComplete) {
            (entry.series.authors + entry.series.artists).distinct().take(MAX_CREATORS)
        } else {
            emptyList()
        }
        val byCreators = creators.map { creator ->
            async {
                attempts.run { searchCatalogue.await(CatalogueQuery(creator = creator), page = 1, randomSeed = 0f) }
                    ?.entries
                    .orEmpty()
            }
        }

        val knownIds = entry.relatedIds + entry.id
        RelatedManga(
            sameSeries = sameSeries.await().map { (relation, related) -> relation to related.toListing() },
            recommended = recommended.await().map { it.toListing() },
            creators = creators,
            byCreators = byCreators.awaitAll().flatten()
                .distinctBy { it.series.id }
                .filter { it.series.id !in knownIds },
            hasFailed = attempts.hasFailed,
        )
    }

    /** What the source of [manga] says is related, for the few that do. */
    suspend fun fromSource(manga: Manga): List<Manga> = withContext(Dispatchers.IO) {
        val source = sourceManager.get(manga.source) ?: return@withContext emptyList()
        try {
            withTimeout(SOURCE_TIMEOUT) {
                val related = source.getMangaUpdate(
                    manga = manga.toSManga(),
                    chapters = emptyList(),
                    // Some refuse to be asked for neither
                    fetchDetails = true,
                    fetchChapters = false,
                )
                    .related
                    ?.invoke()
                    .orEmpty()
                networkToLocalManga(related.map { it.toDomainManga(source.id) }.distinctBy { it.url })
                    .filter { it.id != manga.id }
            }
        } catch (e: TimeoutCancellationException) {
            logcat(LogPriority.WARN, e) { "${source.name} took too long to tell what's related" }
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Extensions can also fail with errors, such as for a method they were built without
            logcat(LogPriority.WARN, e) { "Failed to get what's related from ${source.name}" }
            emptyList()
        }
    }

    private suspend fun findEntry(manga: Manga, seriesId: Long?): CatalogueEntry? {
        if (seriesId != null) return catalogueRepository.getById(seriesId)

        val tracked = getTracks.await(manga.id).mapNotNull { track ->
            trackerManager.catalogueTracker(track.trackerId)?.let { it to track.remoteId }
        }
        val toldBySource = manga.trackers
            // Its IDs come in two kinds that can't be told apart
            .filterKeys { it != MangaTracker.MangaUpdates }
            .mapNotNull { (tracker, id) -> id.toLongOrNull()?.let { tracker to it } }
        (tracked + toldBySource).distinct().forEach { (tracker, id) ->
            catalogueRepository.getByTracker(tracker, id)?.let { return it }
        }
        return catalogueRepository.getByTitle(manga.title, manga.author)
    }

    private suspend fun getRecommended(
        entry: CatalogueEntry,
        isComplete: Boolean,
        attempts: Attempts,
    ): List<CatalogueEntry> = coroutineScope {
        val fromCatalogue = listOf(
            async { attempts.run { catalogueRepository.getReadersAlsoLike(entry.id) }.orEmpty() },
            async { attempts.run { catalogueRepository.getSimilar(entry.id) }.orEmpty() },
        )
            .awaitAll()
            .map { list -> list.map { it.entry to it.score } }
        val known = fromCatalogue.flatten().map { (candidate, _) -> candidate }
        val fromTrackers = if (isComplete) {
            CatalogueRepository.VOTING_TRACKERS
                .map { tracker -> async { getVoted(entry, tracker, known, attempts) } }
                .awaitAll()
        } else {
            emptyList()
        }

        val disliked = discoverRepository.getFeedbackAsFlow().first()
            .filterValues { it == DiscoverFeedback.NotForMe }
            .keys
        merge(fromCatalogue + fromTrackers).filter {
            it.isRecommendable && it.id != entry.id && it.id !in entry.relatedIds && it.id !in disliked
        }
    }

    /** What readers voted for on [tracker], where only a few that aren't [known] yet are worth a request each. */
    private suspend fun getVoted(
        entry: CatalogueEntry,
        tracker: MangaTracker,
        known: List<CatalogueEntry>,
        attempts: Attempts,
    ): List<Pair<CatalogueEntry, Double>> {
        val remoteId = entry.trackerIds[tracker] ?: return emptyList()
        val byRemoteId = known.associateBy { it.trackerIds[tracker] }
        var lookupsLeft = MAX_VOTED_LOOKUPS
        return attempts.run { catalogueRepository.getVotedRecommendations(tracker, listOf(remoteId)) }
            ?.get(remoteId)
            .orEmpty()
            .sortedByDescending { (_, votes) -> votes }
            .mapNotNull { (id, votes) ->
                val recommended = byRemoteId[id] ?: if (lookupsLeft > 0) {
                    lookupsLeft--
                    attempts.run { catalogueRepository.getByTracker(tracker, id) }
                } else {
                    null
                }
                recommended?.let { it to votes.toDouble() }
            }
    }

    private fun CatalogueEntry.toListing() = CatalogueListing(series, rating, trackerIds)

    /** One site or list being down shouldn't take the others with it. */
    private class Attempts {
        private val failed = AtomicBoolean()

        val hasFailed: Boolean
            get() = failed.get()

        suspend fun <T> run(block: suspend () -> T): T? = try {
            block()
        } catch (e: IOException) {
            onFailure(e)
        } catch (e: HttpException) {
            onFailure(e)
        } catch (e: SerializationException) {
            onFailure(e)
        }

        private fun onFailure(e: Exception): Nothing? {
            logcat(LogPriority.WARN, e) { "Failed to get some of what's related" }
            failed.set(true)
            return null
        }
    }

    companion object {
        private const val MAX_CREATORS = 2
        private const val MAX_VOTED_LOOKUPS = 4
        private val SOURCE_TIMEOUT = 30.seconds

        /** Those on several of the lists come first, as the scores of one list say nothing about another's. */
        internal fun merge(lists: List<List<Pair<CatalogueEntry, Double>>>): List<CatalogueEntry> {
            val scores = LinkedHashMap<Long, Double>()
            lists.forEach { list ->
                val best = list.maxOfOrNull { (_, score) -> score }?.takeIf { it > 0 } ?: return@forEach
                list.distinctBy { (entry, _) -> entry.id }.forEach { (entry, score) ->
                    scores[entry.id] = (scores[entry.id] ?: 0.0) + score / best
                }
            }
            return lists.flatten()
                .map { (entry, _) -> entry }
                .distinctBy { it.id }
                .sortedByDescending { scores[it.id] ?: 0.0 }
        }
    }
}
