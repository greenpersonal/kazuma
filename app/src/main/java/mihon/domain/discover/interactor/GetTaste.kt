package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.flow.first
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.ReadingSummary
import mihon.domain.discover.model.TasteEntry
import mihon.domain.discover.model.TrackerListEntry
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.repository.TrackerListRepository
import mihon.domain.discover.service.TasteWeigher
import mihon.domain.discover.service.TitleMatcher
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.interactor.GetTracksPerManga
import tachiyomi.domain.track.model.Track
import kotlin.math.sqrt

/**
 * Looks up what the reader has in their library, history and tracker lists in the catalogue, with how much they liked
 * each.
 */
@Inject
class GetTaste(
    private val catalogueRepository: CatalogueRepository,
    private val discoverRepository: DiscoverRepository,
    private val getTracksPerManga: GetTracksPerManga,
    private val trackerManager: TrackerManager,
    private val trackerListRepository: TrackerListRepository,
) {

    suspend fun await(lookups: CatalogueLookups): Taste {
        val summaries = discoverRepository.getReadingSummaries()
        val tracksPerManga = getTracksPerManga.await()
        val lists = trackerListRepository.getAsFlow().first()
            .associate { list -> list.tracker to list.entries.associateBy { it.remoteId } }
        val readings = lookups.map(summaries) { summary ->
            val tracks = tracksPerManga[summary.mangaId].orEmpty()
            findEntry(summary, tracks)?.let { Reading(it, summary, tracks, lists) }
        }
            .filterNotNull()
        val covered = readings.flatMapTo(HashSet()) { reading ->
            reading.entry.allTrackerIds() + reading.tracks.mapNotNull { track ->
                trackerManager.catalogueTracker(track.trackerId)?.let { it to track.remoteId }
            }
        }
        val series = (readings + getListedReadings(lookups, lists, covered))
            .groupBy { it.entry.id }
            .values

        val scores = series.mapNotNull { it.score() }
        val average = scores.average()
        val deviation = sqrt(scores.sumOf { (it - average) * (it - average) } / scores.size)

        val feedback = discoverRepository.getFeedbackAsFlow().first()
        val fromLibrary = series.map { sameSeries ->
            val score = sameSeries.score()?.let { if (deviation > 0) (it - average) / deviation else 0.0 }
            val entry = sameSeries.first().entry
            TasteEntry(
                entry = entry,
                title = sameSeries.first().title,
                weight = TasteWeigher.weigh(
                    score = score,
                    isReread = sameSeries.any { it.isReread },
                    isDropped = sameSeries.any { it.isDropped },
                    readCount = sameSeries.maxOf { it.readCount },
                    feedback = feedback[entry.id],
                ),
                lastRead = sameSeries.mapNotNull { it.lastRead }.maxOrNull(),
            )
        }

        val knownIds = fromLibrary.mapTo(HashSet()) { it.entry.id }
        val unreadFeedback = feedback.filterKeys { it !in knownIds }.toList()
        val fromFeedback = lookups.map(unreadFeedback) { (seriesId, feedback) ->
            catalogueRepository.getById(seriesId)?.let { entry ->
                TasteEntry(
                    entry = entry,
                    title = entry.series.title,
                    weight = TasteWeigher.weigh(feedback = feedback),
                    lastRead = null,
                )
            }
        }
            .filterNotNull()

        return Taste(
            entries = fromLibrary + fromFeedback,
            libraryTitles = summaries.map { it.title },
            listedIds = lists.flatMapTo(HashSet()) { (tracker, entries) -> entries.keys.map { tracker to it } },
        )
    }

    /**
     * Looks up what's only on the reader's lists. The ones on several trackers are only looked up on the first, as the
     * catalogue then tells which they are on the others.
     *
     * @param covered what's known already
     */
    private suspend fun getListedReadings(
        lookups: CatalogueLookups,
        lists: Map<MangaTracker, Map<Long, TrackerListEntry>>,
        covered: MutableSet<Pair<MangaTracker, Long>>,
    ): List<Reading> {
        val readings = mutableListOf<Reading>()
        var remaining = MAX_LIST_LOOKUPS
        LIST_ORDER.forEach { tracker ->
            val wanted = lists[tracker].orEmpty().values
                .filter { it.saysSomething() && tracker to it.remoteId !in covered }
                .sortedByDescending { it.score != null || it.isReread || it.status == ReadingStatus.Dropped }
                .take(remaining)
            remaining -= wanted.size
            lookups.map(wanted, isOptional = true) { catalogueRepository.getByTracker(tracker, it.remoteId) }
                .filterNotNull()
                .forEach { entry ->
                    covered += entry.allTrackerIds()
                    readings += Reading(entry, summary = null, tracks = emptyList(), lists)
                }
        }
        return readings
    }

    private fun TrackerListEntry.saysSomething(): Boolean = when (status) {
        ReadingStatus.Planned -> false
        ReadingStatus.Completed, ReadingStatus.Dropped -> true
        else -> score != null || isReread || chaptersRead >= TasteWeigher.MIN_READ_CHAPTERS
    }

    private suspend fun findEntry(summary: ReadingSummary, tracks: List<Track>): CatalogueEntry? {
        summary.seriesId?.let { return catalogueRepository.getById(it) }

        tracks.forEach { track ->
            val tracker = trackerManager.catalogueTracker(track.trackerId) ?: return@forEach
            catalogueRepository.getByTracker(tracker, track.remoteId)?.let { return it }
        }

        // Searching is slow, as the catalogue only allows a few a minute, and one that was barely read says nothing
        if (summary.readCount < TasteWeigher.MIN_READ_CHAPTERS) return null
        return catalogueRepository.search(summary.title)
            .filter { TitleMatcher.hasTitle(it.series, summary.title) }
            .firstOrNull { TitleMatcher.hasAuthor(it.series, summary.author) != false }
    }

    private fun List<Reading>.score(): Double? = flatMap { it.scores }.takeIf { it.isNotEmpty() }?.average()

    /** @property summary null when it's only on the reader's lists */
    private inner class Reading(
        val entry: CatalogueEntry,
        private val summary: ReadingSummary?,
        val tracks: List<Track>,
        lists: Map<MangaTracker, Map<Long, TrackerListEntry>>,
    ) {
        private val listed = entry.allTrackerIds()
            .mapNotNull { (tracker, id) -> lists[tracker]?.get(id)?.let { tracker to it } }
            .toMap()

        // The rest is on the lists as well, and would count twice
        private val unlisted = tracks.filter { trackerManager.catalogueTracker(it.trackerId) !in listed }
            .mapNotNull { track -> trackerManager.get(track.trackerId)?.let { it to track } }

        val title = summary?.title ?: entry.series.title

        val lastRead = summary?.lastRead

        val readCount = maxOf(
            summary?.readCount ?: 0,
            // Some complete a series without saying how many chapters it has
            listed.values.maxOfOrNull {
                if (it.status == ReadingStatus.Completed) {
                    maxOf(it.chaptersRead, TasteWeigher.MIN_READ_CHAPTERS.toLong())
                } else {
                    it.chaptersRead
                }
            } ?: 0,
        )

        val scores = listed.values.mapNotNull { it.score } +
            unlisted.filter { (_, track) -> track.score > 0 }
                .map { (tracker, track) -> tracker.get10PointScore(track) }

        val isReread = listed.values.any { it.isReread } ||
            unlisted.any { (tracker, track) -> track.status == tracker.getRereadingStatus() }

        val isDropped = listed.values.any { it.status == ReadingStatus.Dropped } ||
            unlisted.any { (tracker, track) -> tracker.toReadingStatus(track.status) == ReadingStatus.Dropped }
    }

    companion object {
        /** Each takes a request, although they're kept for a week. */
        private const val MAX_LIST_LOOKUPS = 500

        private val LIST_ORDER = listOf(
            MangaTracker.MangaBaka,
            MangaTracker.AniList,
            MangaTracker.MyAnimeList,
            MangaTracker.MangaUpdates,
            MangaTracker.Kitsu,
        )
    }
}

/**
 * @property libraryTitles includes the titles that aren't in the catalogue
 * @property listedIds everything on the reader's tracker lists, whether or not it was looked up
 */
data class Taste(
    val entries: List<TasteEntry>,
    val libraryTitles: List<String>,
    val listedIds: Set<Pair<MangaTracker, Long>>,
)
