package mihon.domain.discover.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.Mood
import mihon.domain.discover.model.MoodRelationship
import mihon.domain.discover.model.MoodSearch
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaStatus
import java.util.concurrent.atomic.AtomicInteger

class SearchMoodsTest {

    private val selection = MoodSearch(setOf(Mood.Cozy), PickFilter())
    private val tags = mockk<GetCatalogueTags> {
        coEvery { await() } returns listOf(
            BrowsableTag(1, "Iyashikei", "Themes", false, 3, SeriesContentRating.Safe),
            BrowsableTag(2, "Slow Life", "Tone", false, 3, SeriesContentRating.Safe),
            BrowsableTag(3, "Wholesome", "Tone", false, 3, SeriesContentRating.Safe),
            BrowsableTag(4, "Slice of Life", "Themes", false, 3, SeriesContentRating.Safe),
        )
    }
    private val catalogue = mockk<SearchCatalogue>()
    private val feed = mockk<GetDiscoverFeed> { coEvery { await() } returns null }
    private val search = SearchMoods(tags, catalogue, feed)

    @Test
    fun `loads only sources with another page and keeps their original weights`() = runTest {
        coEvery { catalogue.await(any(), any(), any()) } answers {
            val query = firstArg<CatalogueQuery>()
            val more = query.includedTags.first().id == 2L && secondArg<Int>() == 1
            CataloguePage(emptyList(), 0, more)
        }
        val first = search.await(selection, null)
        first.next.single().strength shouldBe 2
        first.next.single().page shouldBe 2
        search.await(selection, first.next).next shouldBe emptyList()
        coVerify(exactly = 1) { val _ = tags.await() }
        coVerify(exactly = 3) { val _ = catalogue.await(any(), 1, any()) }
        coVerify(exactly = 1) { val _ = catalogue.await(any(), 2, any()) }
    }

    @Test
    fun `cancelling the selection stops both active searches and the waiting one`() = runTest {
        val active = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        coEvery { catalogue.await(any(), any(), any()) } coAnswers {
            if (active.incrementAndGet() == 2) started.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                val _ = active.decrementAndGet()
            }
        }
        val job = launch { val _ = search.await(selection, null) }
        started.await()
        active.get() shouldBe 2
        job.cancelAndJoin()
        active.get() shouldBe 0
        coVerify(exactly = 2) { val _ = catalogue.await(any(), any(), any()) }
        coVerify(exactly = 0) { val _ = feed.await() }
    }

    @Test
    fun `keeps the chosen order across searches and pages`() = runTest {
        // By tag and page, in the order each search gives them
        val ratings = mapOf(
            1L to listOf(listOf(90.0, 70.0), listOf(60.0, 50.0)),
            2L to listOf(listOf(80.0, 75.0), listOf(74.0, null)),
            3L to listOf(listOf(90.0, 40.0)),
        )
        coEvery { catalogue.await(any(), any(), any()) } answers {
            val tag = firstArg<CatalogueQuery>().includedTags.first().id
            val pages = ratings.getValue(tag)
            val page = secondArg<Int>()
            CataloguePage(pages[page - 1].map(::listing), 0, page < pages.size)
        }
        val sorted = selection.copy(sort = CatalogueQuery.Sort(CatalogueQuery.Sort.By.Rating))
        val batches = generateSequence(runBlocking { search.await(sorted, null) }) { batch ->
            batch.next.ifEmpty { null }?.let { runBlocking { search.await(sorted, it) } }
        }.toList()

        batches.first().matches.map { it.listing.rating } shouldBe listOf(90.0, 80.0, 75.0)
        batches.first().matches.first().evidence shouldBe setOf("Iyashikei", "Wholesome", "Slice of Life")
        batches.flatMap { it.matches }.map { it.listing.rating } shouldBe
            listOf(90.0, 80.0, 75.0, 74.0, 70.0, 60.0, 50.0, 40.0, null)
        // Nothing is loaded twice
        coVerify(exactly = 5) { val _ = catalogue.await(any(), any(), any()) }
    }

    @Test
    fun `adult moods drop unexpected and unknown ratings even if the catalogue returns them`() = runTest {
        val adult = SeriesContentRating.Erotica
        val mood = MoodSearch(setOf(Mood.Casual), PickFilter(contentRatings = setOf(adult)))
        coEvery { tags.await() } returns listOf(
            BrowsableTag(1118, "Sex Friends", "Relationship", false, 1, adult),
            BrowsableTag(158, "Primarily Adult Cast", "Character Types", false, 1, SeriesContentRating.Safe),
        )
        val entries = (SeriesContentRating.entries + listOf(null)).mapIndexed { index, rating ->
            val item = listing(index.toDouble())
            item.copy(series = item.series.copy(contentRating = rating))
        }
        coEvery { catalogue.await(any(), 1, any()) } returns CataloguePage(entries, entries.size, false)
        val results = search.await(mood, null)
        results.matches.map { it.listing.series.contentRating } shouldBe listOf(adult)
    }

    @Test
    fun `show less blends alternatives without counting evidence twice or changing explicit sorts`() = runTest {
        coEvery { tags.await() } returns listOf(
            BrowsableTag(1, "Iyashikei", "Themes", false, 1, SeriesContentRating.Safe),
            BrowsableTag(16, "Yaoi", "Themes", false, 1, SeriesContentRating.Safe),
        )
        coEvery { catalogue.await(any(), 1, any()) } answers {
            val filtered = firstArg<CatalogueQuery>().excludedTags.isNotEmpty()
            val scores = if (filtered) listOf(80.0, 78.0, 74.0, 70.0) else listOf(90.0, 80.0)
            CataloguePage(scores.map(::listing), scores.size, false)
        }
        val choice = selection.copy(fewerRelationships = setOf(MoodRelationship.BoysLove))
        val results = search.await(choice, null).matches
        results.map { it.listing.rating } shouldBe listOf(80.0, 78.0, 74.0, 90.0, 70.0)
        results.first().strength shouldBe 3
        val sorted = choice.copy(sort = CatalogueQuery.Sort(CatalogueQuery.Sort.By.Rating))
        search.await(sorted, null).matches.map { it.listing.rating } shouldBe listOf(90.0, 80.0)
        coVerify(exactly = 3) { val _ = catalogue.await(any(), 1, any()) }
    }

    /** The same rating is the same series. */
    private fun listing(rating: Double?): CatalogueListing {
        val series = CatalogueSeries(
            id = rating?.toLong() ?: 0,
            title = "Title",
            altTitles = emptyList(),
            authors = emptyList(),
            artists = emptyList(),
            description = null,
            genres = emptyList(),
            status = MangaStatus.Ongoing,
            coverUrl = null,
            year = null,
        )
        return CatalogueListing(series, rating, emptyMap())
    }
}
