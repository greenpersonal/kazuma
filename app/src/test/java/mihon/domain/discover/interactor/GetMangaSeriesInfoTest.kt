package mihon.domain.discover.interactor

import androidx.lifecycle.viewModelScope
import eu.kanade.tachiyomi.data.track.TrackerManager
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.SeriesReview
import mihon.domain.discover.model.SeriesReviewPage
import mihon.domain.discover.model.SeriesTrackerInfo
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.repository.SeriesCommunityRepository
import mihon.feature.discover.MangaSeriesInfoViewModel
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import java.io.IOException
import kotlin.time.Instant

class GetMangaSeriesInfoTest {
    private val manga = Manga.create().copy(
        id = 8,
        title = "Series",
        author = "Author",
        genre = listOf("Source tag"),
        favoriteAt = Instant.fromEpochSeconds(1),
    )
    private val entry = CatalogueEntry(
        series = CatalogueSeries(
            10, "Series", emptyList(),
            listOf(
                "Author",
            ),
            emptyList(), null, emptyList(), MangaStatus.Completed, null, 2000,
        ),
        tags = emptyList(),
        rating = 85.0,
        popularityRank = 5,
        relatedIds = emptySet(),
        isFollowUp = false,
        isRecommendable = true,
        trackerIds = mapOf(MangaTracker.AniList to 20L, MangaTracker.MyAnimeList to 30L),
    )
    private val repository = mockk<CatalogueRepository> {
        coEvery { search("Series") } returns listOf(entry)
    }
    private val community = mockk<SeriesCommunityRepository> {
        coEvery { getInfo(MangaTracker.AniList, 20) } returns SeriesTrackerInfo(MangaTracker.AniList, 20, score = 9.0)
        coEvery { getInfo(MangaTracker.MyAnimeList, 30) } returns
            SeriesTrackerInfo(MangaTracker.MyAnimeList, 30, score = 8.0)
    }
    private val trackers = mockk<TrackerManager> {
        every { aniList.isLoggedInFlow } returns flowOf(false)
    }
    private val linkedSeries = mockk<GetLinkedSeries> { every { subscribe(manga.id) } returns flowOf(null) }
    private val interactor = GetMangaSeriesInfo(
        getManga = mockk { coEvery { await(manga.id) } returns manga },
        getLinkedSeries = linkedSeries,
        findCatalogueEntry = FindMangaCatalogueEntry(
            repository,
            mockk {
                coEvery { await(any()) } returns emptyList()
            },
            trackers,
        ),
        community = community,
        trackerManager = trackers,
    )

    @Test
    fun `Existing unlinked library manga resolves by title and shows tracker ratings`() = runTest {
        val info = interactor.await(manga.id)
        info.catalogue?.id shouldBe 10L
        info.aniListId shouldBe 20L
        info.trackers.associate { it.tracker to it.score } shouldBe mapOf(
            MangaTracker.MangaBaka to 8.5,
            MangaTracker.AniList to 9.0,
            MangaTracker.MyAnimeList to 8.0,
        )
    }

    @Test
    fun `Linked catalogue details remain separate when offline`() = runTest {
        val linked = entry.series.copy(title = "Catalogue title", genres = listOf("Catalogue tag"))
        every { linkedSeries.subscribe(manga.id) } returns flowOf(linked)
        coEvery { repository.getById(linked.id) } throws IOException()

        val info = interactor.await(manga.id)
        info.manga shouldBe manga
        info.manga.genre shouldBe listOf("Source tag")
        info.series shouldBe linked
        info.trackers.single().tags.map { it.name } shouldBe listOf("Catalogue tag")
        info.hasFailed shouldBe true
    }

    @Test
    fun `Keeps other tracker data when one request fails`() = runTest {
        coEvery { community.getInfo(MangaTracker.MyAnimeList, 30) } throws IOException()
        val info = interactor.await(manga.id)
        info.hasFailed shouldBe true
        info.trackers.map { it.tracker } shouldBe listOf(MangaTracker.MangaBaka, MangaTracker.AniList)
    }

    @Test
    fun `Review providers keep independent pages and errors`() = runTest {
        val aniList = MangaTracker.AniList
        val mal = MangaTracker.MyAnimeList
        val first = SeriesReview(1, "first", "", "", 80, 1, 1)
        val second = first.copy(id = 2)
        val malReview = first.copy(author = "MAL reviewer", bodyText = "Review")
        coEvery { community.getReviews(aniList, 20, 1) } returns SeriesReviewPage(listOf(first), true)
        coEvery { community.getReviews(aniList, 20, 2) } returns SeriesReviewPage(listOf(first, second), false)
        coEvery { community.getReviews(mal, 30, 1) } throws IOException()

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = MangaSeriesInfoViewModel(manga.id, interactor)
        try {
            advanceUntilIdle()
            model.loadReviews(aniList)
            model.loadReviews(mal)
            advanceUntilIdle()
            model.state.value.reviews(aniList).entries shouldBe listOf(first)
            model.state.value.reviews(mal).hasFailed shouldBe true

            coEvery { community.getReviews(mal, 30, 1) } returns SeriesReviewPage(listOf(malReview), false)
            model.loadReviews(mal)
            model.loadReviews(aniList)
            advanceUntilIdle()
            model.state.value.reviews(aniList).entries shouldBe listOf(first, second)
            model.state.value.reviews(aniList).hasMore shouldBe false
            model.state.value.reviews(mal).entries shouldBe listOf(malReview)
            model.state.value.reviews(mal).hasFailed shouldBe false
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
