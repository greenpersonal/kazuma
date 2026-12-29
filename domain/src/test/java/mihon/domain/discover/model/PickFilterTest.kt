package mihon.domain.discover.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaStatus

class PickFilterTest {

    private val allowed = SeriesContentRating.DEFAULT

    @Test
    fun `lets everything that is allowed through when nothing is set`() {
        PickFilter().accepts(series(type = null), allowed) shouldBe true
        PickFilter().accepts(series(rating = SeriesContentRating.Erotica), allowed) shouldBe false
    }

    @Test
    fun `narrows by type and status together`() {
        val filter = PickFilter(setOf(SeriesType.Manhwa), setOf(MangaStatus.Completed))
        filter.accepts(series(SeriesType.Manhwa, MangaStatus.Completed), allowed) shouldBe true
        filter.accepts(series(SeriesType.Manhwa, MangaStatus.Ongoing), allowed) shouldBe false
        filter.accepts(series(type = null, MangaStatus.Completed), allowed) shouldBe false
    }

    @Test
    fun `ignores chosen ratings that are not allowed anymore`() {
        val filter = PickFilter(contentRatings = setOf(SeriesContentRating.Erotica))
        filter.accepts(series(rating = SeriesContentRating.Safe), allowed) shouldBe true
        filter.accepts(series(rating = SeriesContentRating.Erotica), allowed) shouldBe false
    }

    private fun series(
        type: SeriesType? = SeriesType.Manga,
        status: MangaStatus = MangaStatus.Ongoing,
        rating: SeriesContentRating? = SeriesContentRating.Safe,
    ) = CatalogueSeries(
        id = 1,
        title = "Title",
        altTitles = emptyList(),
        authors = emptyList(),
        artists = emptyList(),
        description = null,
        genres = emptyList(),
        status = status,
        coverUrl = null,
        year = null,
        contentRating = rating,
        type = type,
    )
}
