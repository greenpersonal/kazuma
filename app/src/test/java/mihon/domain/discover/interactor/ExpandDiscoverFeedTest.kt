package mihon.domain.discover.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.CatalogueTag
import mihon.domain.discover.model.DiscoverFeed
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.model.TasteEntry
import mihon.domain.discover.model.WeightedTag
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.service.DiscoverPreferences
import mihon.domain.discover.service.LibraryMatcher
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaStatus
import java.io.IOException
import kotlin.time.Clock

class ExpandDiscoverFeedTest {

    private val allowed = SeriesContentRating.DEFAULT
    private val filter = PickFilter(
        setOf(SeriesType.Manhwa),
        setOf(MangaStatus.Completed),
        setOf(SeriesContentRating.Safe),
    )
    private val base = (1L..4L).map { DiscoverPick(entry(it).series, "Seed", emptyList()) }
    private val feed = DiscoverFeed(
        rows = listOf(DiscoverRow(DiscoverRow.Type.ForYou, base)),
        createdAt = Clock.System.now(),
        timesShown = emptyMap(),
    )
    private val taste = Taste(
        listOf(TasteEntry(entry(0, SeriesType.Manga), "Seed", 1.0, null)),
        emptyList(),
        emptySet(),
    )
    private val catalogue = mockk<CatalogueRepository>()
    private val tasteLookup = mockk<GetTaste> { coEvery { await(any()) } returns taste }
    private val preferences = mockk<DiscoverPreferences> {
        every { contentRatings.get() } returns allowed
        every { pickFilter.get() } returns filter
    }
    private val expansion = ExpandDiscoverFeed(
        catalogue,
        mockk { coEvery { await() } returns feed },
        tasteLookup,
        mockk { every { subscribe() } returns flowOf(mapOf(5L to DiscoverFeedback.NotForMe)) },
        mockk { every { subscribe() } returns flowOf(LibraryMatcher(emptyList(), emptyMap())) },
        preferences,
        mockk { every { getTrackers() } returns emptyMap() },
    )
    private val request = requireNotNull(ExpandDiscoverFeed.request(feed, filter, allowed, base.size))

    @Test
    fun `normal and sufficiently full feeds never need expansion`() {
        ExpandDiscoverFeed.request(feed, PickFilter(), allowed, 4) shouldBe null
        ExpandDiscoverFeed.request(feed, filter, allowed, 20) shouldBe null
        ExpandDiscoverFeed.request(feed.copy(rows = emptyList()), filter, allowed, 0) shouldBe null
        ExpandDiscoverFeed.request(feed, filter, allowed, 0)?.needed shouldBe 20
        request.needed shouldBe 16
    }

    @Test
    fun `unused candidates satisfy the filter without lookups and remain separate from base picks`() = runTest {
        expansion.remember(feed, taste, emptyMap(), (1L..21L).map { entry(it) })
        expansion.await(request)
        val extras = expansion.results.value.getValue(request.key).picks
        extras.map { it.series.id }.toSet() shouldBe (6L..21L).toSet()
        expansion.findPick(6) shouldBe extras.first { it.series.id == 6L }
        feed.rows.single().picks shouldBe base
        coVerify(exactly = 0) { val _ = catalogue.getRecommendationCandidates(any()) }
        coVerify(exactly = 0) { val _ = tasteLookup.await(any()) }
        expansion.remember(feed.copy(createdAt = Clock.System.now()), taste, emptyMap(), emptyList())
        expansion.results.value.isEmpty() shouldBe true
    }

    @Test
    fun `cold searches enforce all filters and stop when enough candidates are found`() = runTest {
        coEvery { catalogue.getRecommendationCandidates(any()) } answers {
            val query = firstArg<CatalogueQuery>()
            query.statuses shouldBe filter.statuses
            query.seriesTypes shouldBe filter.seriesTypes
            query.contentRatings shouldBe filter.contentRatings
            query.includedTags.size shouldBe 1
            (6L..21L).map { entry(it) } + listOf(
                entry(22, SeriesType.Manga),
                entry(23, status = MangaStatus.Ongoing),
                entry(24, rating = SeriesContentRating.Suggestive),
            )
        }
        expansion.await(request)
        expansion.await(request)
        expansion.results.value.getValue(request.key).picks.map { it.series.id }.toSet() shouldBe (6L..21L).toSet()
        coVerify(exactly = 2) { val _ = catalogue.getRecommendationCandidates(any()) }
        coVerify(exactly = 1) { val _ = tasteLookup.await(any()) }
    }

    @Test
    fun `keeps local picks when offline and can retry`() = runTest {
        expansion.remember(feed, taste, emptyMap(), listOf(entry(6)))
        coEvery { catalogue.getRecommendationCandidates(any()) } throws IOException()
        expansion.await(request)
        val result = expansion.results.value.getValue(request.key)
        result.failed shouldBe true
        result.picks.single().series.id shouldBe 6L
        coVerify(exactly = 4) { val _ = catalogue.getRecommendationCandidates(any()) }
        coEvery { catalogue.getRecommendationCandidates(any()) } returns listOf(entry(7))
        expansion.await(request, retry = true)
        expansion.results.value.getValue(request.key).failed shouldBe false
        expansion.results.value.getValue(request.key).picks.size shouldBe 2
    }

    @Test
    fun `cancelled searches cannot publish completed results`() = runTest {
        val started = CompletableDeferred<Unit>()
        coEvery { catalogue.getRecommendationCandidates(any()) } coAnswers {
            started.complete(Unit)
            awaitCancellation()
        }
        val job = launch { expansion.await(request) }
        started.await()
        job.cancelAndJoin()
        expansion.results.value.getValue(request.key).finished shouldBe false
    }

    @Test
    fun `results stay bounded and filters never share their picks`() = runTest {
        expansion.remember(feed, taste, emptyMap(), (6L..26L).map { entry(it) })
        coEvery { catalogue.getRecommendationCandidates(any()) } returns emptyList()
        expansion.await(request)
        for (type in SeriesType.entries) {
            for (status in listOf(MangaStatus.Ongoing, MangaStatus.Completed, MangaStatus.OnHiatus)) {
                val selected = PickFilter(setOf(type), setOf(status))
                val other = requireNotNull(ExpandDiscoverFeed.request(feed, selected, allowed, 0))
                expansion.await(other)
                val picks = expansion.results.value.getValue(other.key).picks
                picks.all { selected.accepts(it.series, allowed) } shouldBe true
            }
        }
        expansion.results.value.size shouldBe 8
        (request.key in expansion.results.value) shouldBe false
    }

    @Test
    fun `no reading signal leaves the original feed alone`() = runTest {
        expansion.remember(feed, taste.copy(entries = emptyList()), emptyMap(), listOf(entry(6)))
        expansion.await(request)
        expansion.results.value.getValue(request.key).picks shouldBe emptyList()
        coVerify(exactly = 0) { val _ = catalogue.getRecommendationCandidates(any()) }
    }

    private fun entry(
        id: Long,
        type: SeriesType = SeriesType.Manhwa,
        status: MangaStatus = MangaStatus.Completed,
        rating: SeriesContentRating = SeriesContentRating.Safe,
    ) = CatalogueEntry(
        CatalogueSeries(
            id, "Book $id", emptyList(), emptyList(), emptyList(), null, emptyList(), status,
            null, 2020, rating, type,
        ),
        (1L..10L).map { WeightedTag(CatalogueTag(it, "Topic $it", 500, true), 1.0, false) },
        80.0,
        100,
        emptySet(),
        false,
        true,
        emptyMap(),
    )
}
