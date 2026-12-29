package mihon.domain.discover.service

import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.CatalogueSeries
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.manga.model.MangaStatus

@Execution(ExecutionMode.CONCURRENT)
class TitleMatcherTest {

    @Test
    fun `Catalogue matching handles mixed scripts and compatibility characters`() {
        TitleMatcher.normalize("ＶＥＩＬ ③ – カフェ / café!") shouldBe "veil3カフェcafe"
        TitleMatcher.normalize("20th Century Boys!") shouldBe "20thcenturyboys"
        TitleMatcher.normalize("𠮷 — ば") shouldBe "𠮷ば"
    }

    @Test
    fun `Ignores case, punctuation and accents`() {
        TitleMatcher.normalize("Pokémon: Adventures!") shouldBe TitleMatcher.normalize("POKEMON Adventures")
    }

    @Test
    fun `Keeps voiced kana apart from unvoiced ones`() {
        (TitleMatcher.normalize("バカ") == TitleMatcher.normalize("ハカ")) shouldBe false
    }

    @Test
    fun `Finds any of the titles`() {
        val series = series(title = "Ping Pong", altTitles = listOf("ピンポン"))
        TitleMatcher.hasTitle(series, "ピンポン") shouldBe true
        TitleMatcher.hasTitle(series, "Ping Pong (Official Colored)") shouldBe true
        TitleMatcher.hasTitle(series, "Ping Pong Dash") shouldBe false
    }

    @Test
    fun `Never matches a title without letters or digits`() {
        TitleMatcher.hasTitle(series(title = "!!!"), "???") shouldBe false
    }

    @Test
    fun `Compares names in any order and romanization`() {
        val series = series(authors = listOf("Taiyou Matsumoto"))
        TitleMatcher.hasAuthor(series, "MATSUMOTO Taiyo") shouldBe true
        TitleMatcher.hasAuthor(series, "Naoki Urasawa, Taiyo Matsumoto") shouldBe true
        TitleMatcher.hasAuthor(series, "Naoki Urasawa") shouldBe false
    }

    @Test
    fun `Says nothing about the author when either side has none`() {
        TitleMatcher.hasAuthor(series(authors = listOf("Taiyou Matsumoto")), null) shouldBe null
        TitleMatcher.hasAuthor(series(), "Taiyou Matsumoto") shouldBe null
    }

    @Test
    fun `Finds names by the start of their words in any order`() {
        TitleMatcher.nameHas("Naoki Urasawa", "urasawa na") shouldBe true
        TitleMatcher.nameHas("Naoki Urasawa", "urasawa monster") shouldBe false
        TitleMatcher.nameHas("Naoki Urasawa", "!") shouldBe false
    }

    private fun series(
        title: String = "Title",
        altTitles: List<String> = emptyList(),
        authors: List<String> = emptyList(),
    ) = CatalogueSeries(
        id = 1,
        title = title,
        altTitles = altTitles,
        authors = authors,
        artists = emptyList(),
        description = null,
        genres = emptyList(),
        status = MangaStatus.Unknown,
        coverUrl = null,
        year = null,
    )
}
