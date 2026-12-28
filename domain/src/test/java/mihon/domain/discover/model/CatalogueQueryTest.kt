package mihon.domain.discover.model

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class CatalogueQueryTest {

    private val action = CatalogueQuery.Tag(1, "Action")

    @Test
    fun `Tapping a tag includes it, then leaves it out, then drops it`() {
        val included = CatalogueQuery().toggleTag(action)
        included.includedTags shouldBe listOf(action)
        val excluded = included.toggleTag(action)
        excluded.includedTags shouldBe emptyList()
        excluded.excludedTags shouldBe listOf(action)
        excluded.toggleTag(action) shouldBe CatalogueQuery()
    }

    @Test
    fun `Only the text and the order don't count as filters`() {
        val query = CatalogueQuery(text = "monster", sort = CatalogueQuery.Sort(CatalogueQuery.Sort.By.Title))
        query.isFiltered shouldBe false
        query.toggleTag(action).isFiltered shouldBe true
        query.toggleTag(action).withoutFilters() shouldBe query
    }

    @Test
    fun `Starts with the highest of everything but titles`() {
        CatalogueQuery.Sort(CatalogueQuery.Sort.By.Rating).isDescending shouldBe true
        CatalogueQuery.Sort(CatalogueQuery.Sort.By.Title).isDescending shouldBe false
    }

    @Test
    fun `Saved searches come back the same`() {
        val query = CatalogueQuery(
            contentRatings = setOf(SeriesContentRating.Safe),
            minRating = 7,
            sort = CatalogueQuery.Sort(CatalogueQuery.Sort.By.Title, isDescending = true),
        ).toggleTag(action)
        Json.decodeFromString<CatalogueQuery>(Json.encodeToString(query)) shouldBe query
    }
}
