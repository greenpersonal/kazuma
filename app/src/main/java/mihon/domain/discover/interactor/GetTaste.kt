package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.flow.first
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.ReadingSummary
import mihon.domain.discover.model.TasteEntry
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.service.TitleMatcher
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.interactor.GetTracksPerManga
import tachiyomi.domain.track.model.Track
import tachiyomi.i18n.MR
import kotlin.math.sqrt

/**
 * Looks up what the reader has in their library and history in the catalogue, with how much they liked each.
 */
@Inject
class GetTaste(
    private val catalogueRepository: CatalogueRepository,
    private val discoverRepository: DiscoverRepository,
    private val getTracksPerManga: GetTracksPerManga,
    private val trackerManager: TrackerManager,
) {

    suspend fun await(lookups: CatalogueLookups): Taste {
        val summaries = discoverRepository.getReadingSummaries()
        val tracksPerManga = getTracksPerManga.await()
        val readings = lookups.map(summaries) { summary ->
            val tracks = tracksPerManga[summary.mangaId].orEmpty()
            findEntry(summary, tracks)?.let { Reading(it, summary, tracks) }
        }
            .filterNotNull()
            .groupBy { it.entry.id }
            .values

        val scores = readings.mapNotNull { it.score() }
        val average = scores.average()
        val deviation = sqrt(scores.sumOf { (it - average) * (it - average) } / scores.size)

        val fromLibrary = readings.map { sameSeries ->
            val score = sameSeries.score()?.let { if (deviation > 0) (it - average) / deviation else 0.0 }
            TasteEntry(
                entry = sameSeries.first().entry,
                title = sameSeries.first().summary.title,
                weight = weigh(score, sameSeries),
                lastRead = sameSeries.mapNotNull { it.summary.lastRead }.maxOrNull(),
            )
        }

        val knownIds = fromLibrary.mapTo(HashSet()) { it.entry.id }
        val feedback = discoverRepository.getFeedbackAsFlow().first().filterKeys { it !in knownIds }
        val fromFeedback = lookups.map(feedback.toList()) { (seriesId, feedback) ->
            catalogueRepository.getById(seriesId)?.let { entry ->
                TasteEntry(
                    entry = entry,
                    title = entry.series.title,
                    weight = DISLIKED_WEIGHT.takeIf { feedback == DiscoverFeedback.NotForMe },
                    lastRead = null,
                )
            }
        }
            .filterNotNull()

        return Taste(fromLibrary + fromFeedback, summaries.map { it.title })
    }

    private fun weigh(score: Double?, readings: List<Reading>): Double? {
        val weight = when {
            score != null -> score
            readings.any { it.isReread } -> REREAD_WEIGHT
            readings.maxOf { it.summary.readCount } >= MIN_READ_CHAPTERS -> READ_WEIGHT
            else -> null
        }
        return if (readings.any { it.isDropped }) minOf(weight ?: 0.0, DISLIKED_WEIGHT) else weight
    }

    private suspend fun findEntry(summary: ReadingSummary, tracks: List<Track>): CatalogueEntry? {
        summary.seriesId?.let { return catalogueRepository.getById(it) }

        tracks.forEach { track ->
            val tracker = catalogueTracker(track.trackerId) ?: return@forEach
            catalogueRepository.getByTracker(tracker, track.remoteId)?.let { return it }
        }

        // Searching is slow, as the catalogue only allows a few a minute, and one that was barely read says nothing
        if (summary.readCount < MIN_READ_CHAPTERS) return null
        return catalogueRepository.search(summary.title)
            .filter { TitleMatcher.hasTitle(it.series, summary.title) }
            .firstOrNull { TitleMatcher.hasAuthor(it.series, summary.author) != false }
    }

    private fun catalogueTracker(trackerId: Long): MangaTracker? = when (trackerId) {
        trackerManager.mangaBaka.id -> MangaTracker.MangaBaka
        trackerManager.aniList.id -> MangaTracker.AniList
        trackerManager.myAnimeList.id -> MangaTracker.MyAnimeList
        trackerManager.shikimori.id -> MangaTracker.Shikimori
        trackerManager.kitsu.id -> MangaTracker.Kitsu
        trackerManager.mangaUpdates.id -> MangaTracker.MangaUpdates
        else -> null
    }

    private fun List<Reading>.score(): Double? = flatMap { it.scores }.takeIf { it.isNotEmpty() }?.average()

    private inner class Reading(
        val entry: CatalogueEntry,
        val summary: ReadingSummary,
        tracks: List<Track>,
    ) {
        private val statuses = tracks.mapNotNull { track ->
            trackerManager.get(track.trackerId)?.let { it to track.status }
        }

        val scores = tracks.filter { it.score > 0 }
            .mapNotNull { trackerManager.get(it.trackerId)?.get10PointScore(it) }

        val isReread = statuses.any { (tracker, status) -> status == tracker.getRereadingStatus() }

        val isDropped = statuses.any { (tracker, status) -> tracker.getStatus(status) == MR.strings.dropped }
    }

    companion object {
        private const val DISLIKED_WEIGHT = -0.5
        private const val REREAD_WEIGHT = 0.8
        private const val READ_WEIGHT = 0.3
        private const val MIN_READ_CHAPTERS = 5
    }
}

/**
 * @property libraryTitles includes the titles that aren't in the catalogue
 */
data class Taste(
    val entries: List<TasteEntry>,
    val libraryTitles: List<String>,
)
