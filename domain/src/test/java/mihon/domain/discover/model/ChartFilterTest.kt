package mihon.domain.discover.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaTracker

class ChartFilterTest {

    private val allowed = setOf(SeriesContentRating.Safe, SeriesContentRating.Suggestive)

    @Test
    fun `Only narrows the content ratings that are allowed`() {
        fun ratings(vararg chosen: SeriesContentRating) =
            ChartFilter(contentRatings = chosen.toSet()).toChart(ChartType.Popular, 0f, allowed).contentRatings

        ratings() shouldBe allowed
        ratings(SeriesContentRating.Safe) shouldBe setOf(SeriesContentRating.Safe)
        ratings(SeriesContentRating.Safe, SeriesContentRating.Erotica) shouldBe setOf(SeriesContentRating.Safe)
        ratings(SeriesContentRating.Erotica) shouldBe allowed
    }

    @Test
    fun `Only the random chart changes with the seed`() {
        val filter = ChartFilter(MangaTracker.AniList)
        filter.toChart(ChartType.Popular, 0.5f, allowed) shouldBe filter.toChart(ChartType.Popular, 0.1f, allowed)
        filter.toChart(ChartType.Random, 0.5f, allowed).randomSeed shouldBe 0.5f
    }
}
