package mihon.domain.discover.interactor

import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.ReadingSummary
import mihon.domain.discover.model.TrackerList
import mihon.domain.discover.model.TrackerListEntry
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.DiscoverRepository
import mihon.domain.discover.repository.TrackerListRepository
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.interactor.GetTracksPerManga
import tachiyomi.domain.track.model.Track
import kotlin.time.Clock

class GetTasteTest {

    private val catalogue = mockk<CatalogueRepository> {
        // Series 1 is 10 on AniList and 100 on MyAnimeList, series 2 is 20 and 200, and so on
        coEvery { getByTracker(MangaTracker.AniList, any()) } answers { entry(secondArg<Long>() / 10) }
        coEvery { getByTracker(MangaTracker.MyAnimeList, any()) } answers { entry(secondArg<Long>() / 100) }
        coEvery { getById(any()) } answers { entry(firstArg()) }
    }

    @Test
    fun `Counts a manga on several trackers once, with the average of its scores`() = runTest {
        val taste = taste(
            aniList = listOf(completed(10, score = 9.0), completed(20, score = 5.0)),
            myAnimeList = listOf(completed(100, score = 7.0), completed(200, score = 5.0)),
        )
        taste.entries.map { it.entry.id } shouldBe listOf(1L, 2L)
        // 8 and 5 are both one standard deviation from their average
        taste.entries.map { it.weight!! }.let { (first, second) ->
            first shouldBe (1.0 plusOrMinus 0.001)
            second shouldBe (-1.0 plusOrMinus 0.001)
        }
        coVerify(exactly = 0) { catalogue.getByTracker(MangaTracker.MyAnimeList, any()) }
    }

    @Test
    fun `Doesn't count a score twice when the library has it too`() = runTest {
        val taste = taste(
            aniList = listOf(completed(10, score = 9.0), completed(20, score = 5.0)),
            myAnimeList = listOf(completed(100, score = 3.0)),
            library = listOf(ReadingSummary(1, "Series 1", null, 50, null, seriesId = 1)),
            libraryTracks = mapOf(1L to listOf(track(remoteId = 10, score = 9.0))),
        )
        // An average of 9 and 3 is above the other's 5, and with another 9 it would be 7
        taste.entries.map { it.entry.id } shouldBe listOf(1L, 2L)
        taste.entries.first().weight!! shouldBe (1.0 plusOrMinus 0.001)
        taste.entries.last().weight!! shouldBe (-1.0 plusOrMinus 0.001)
    }

    @Test
    fun `Keeps planned manga away from the picks without looking it up`() = runTest {
        val taste = taste(aniList = listOf(TrackerListEntry(10, ReadingStatus.Planned)))
        taste.entries shouldBe emptyList()
        taste.listedIds shouldBe setOf(MangaTracker.AniList to 10L)
        coVerify(exactly = 0) { catalogue.getByTracker(any(), any()) }
    }

    @Test
    fun `Takes a dropped manga as a dislike`() = runTest {
        val taste = taste(aniList = listOf(TrackerListEntry(10, ReadingStatus.Dropped)))
        (taste.entries.single().weight!! < 0) shouldBe true
    }

    private suspend fun taste(
        aniList: List<TrackerListEntry> = emptyList(),
        myAnimeList: List<TrackerListEntry> = emptyList(),
        library: List<ReadingSummary> = emptyList(),
        libraryTracks: Map<Long, List<Track>> = emptyMap(),
    ): Taste {
        val now = Clock.System.now()
        val discover = mockk<DiscoverRepository> {
            coEvery { getReadingSummaries() } returns library
            every { getFeedbackAsFlow() } returns flowOf(emptyMap())
        }
        val tracker = mockk<BaseTracker>(relaxed = true) {
            every { get10PointScore(any()) } answers { firstArg<Track>().score }
        }
        val trackers = mockk<TrackerManager> {
            every { mangaBaka.id } returns 11
            every { this@mockk.aniList.id } returns ANILIST
            every { this@mockk.get(ANILIST) } returns tracker
        }
        return GetTaste(
            catalogueRepository = catalogue,
            discoverRepository = discover,
            getTracksPerManga = mockk<GetTracksPerManga> { coEvery { await() } returns libraryTracks },
            trackerManager = trackers,
            trackerListRepository = mockk<TrackerListRepository> {
                every { getAsFlow() } returns flowOf(
                    listOf(
                        TrackerList(MangaTracker.AniList, aniList, now),
                        TrackerList(MangaTracker.MyAnimeList, myAnimeList, now),
                    ),
                )
            },
        )
            .await(CatalogueLookups { _, _ -> })
    }

    private fun completed(remoteId: Long, score: Double) =
        TrackerListEntry(remoteId, ReadingStatus.Completed, score = score)

    private fun track(remoteId: Long, score: Double) = mockk<Track> {
        every { trackerId } returns ANILIST
        every { this@mockk.remoteId } returns remoteId
        every { this@mockk.score } returns score
        every { status } returns 2
    }

    private fun entry(id: Long) = CatalogueEntry(
        series = CatalogueSeries(
            id = id,
            title = "Series $id",
            altTitles = emptyList(),
            authors = emptyList(),
            artists = emptyList(),
            description = null,
            genres = emptyList(),
            status = MangaStatus.Completed,
            coverUrl = null,
            year = 2000,
        ),
        tags = emptyList(),
        rating = null,
        popularityRank = null,
        relatedIds = emptySet(),
        isFollowUp = false,
        isRecommendable = true,
        trackerIds = mapOf(MangaTracker.AniList to id * 10, MangaTracker.MyAnimeList to id * 100),
    )

    companion object {
        private const val ANILIST = 2L
    }
}
