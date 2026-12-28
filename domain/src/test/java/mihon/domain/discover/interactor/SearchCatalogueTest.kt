package mihon.domain.discover.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesContentRating.Erotica
import mihon.domain.discover.model.SeriesContentRating.Safe
import mihon.domain.discover.model.SeriesContentRating.Suggestive
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.service.DiscoverPreferences
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class SearchCatalogueTest {

    @Test
    fun `Shows what the setting allows`() = runTest {
        ratingsAskedFor(allowed = setOf(Safe, Suggestive), chosen = emptySet()) shouldBe setOf(Safe, Suggestive)
    }

    @Test
    fun `Filters narrow the setting but never widen it`() = runTest {
        ratingsAskedFor(allowed = setOf(Safe, Suggestive), chosen = setOf(Safe, Erotica)) shouldBe setOf(Safe)
    }

    @Test
    fun `Asks for nothing when nothing is allowed`() = runTest {
        ratingsAskedFor(allowed = emptySet(), chosen = emptySet()) shouldBe null
        ratingsAskedFor(allowed = setOf(Safe), chosen = setOf(Erotica)) shouldBe null
    }

    private suspend fun ratingsAskedFor(
        allowed: Set<SeriesContentRating>,
        chosen: Set<SeriesContentRating>,
    ): Set<SeriesContentRating>? {
        var asked: Set<SeriesContentRating>? = null
        val repository = mockk<CatalogueRepository> {
            coEvery { search(any(), any(), any()) } answers {
                asked = firstArg<CatalogueQuery>().contentRatings
                CataloguePage(emptyList(), total = 0, hasNext = false)
            }
        }
        val preferences = mockk<DiscoverPreferences> { every { contentRatings.get() } returns allowed }
        SearchCatalogue(
            repository,
            preferences,
        ).await(CatalogueQuery(contentRatings = chosen), page = 1, 0f).total shouldBe
            0
        return asked
    }
}
