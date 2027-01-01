package mihon.domain.discover.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.Mood
import mihon.domain.discover.model.MoodSearch
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger

class SearchMoodsTest {

    private val selection = MoodSearch(setOf(Mood.Cozy), PickFilter(), false)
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
}
