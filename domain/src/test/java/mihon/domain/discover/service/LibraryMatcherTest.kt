package mihon.domain.discover.service

import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.LibraryTitle
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker

@Execution(ExecutionMode.CONCURRENT)
class LibraryMatcherTest {

    @Test
    fun `Finds what was opened from Discover`() {
        matcher(entry("Something else", seriesId = 1)).find(monster) shouldBe 1
    }

    @Test
    fun `Finds what's tracked`() {
        LibraryMatcher(emptyList(), mapOf((MangaTracker.MangaBaka to 1L) to 7L)).has(monster) shouldBe true
        LibraryMatcher(emptyList(), mapOf((MangaTracker.AniList to 30L) to 7L)).find(monster) shouldBe 7
        // The same number on another tracker is another manga
        LibraryMatcher(emptyList(), mapOf((MangaTracker.MyAnimeList to 30L) to 7L)).has(monster) shouldBe false
    }

    @Test
    fun `Finds the same title unless it's by someone else`() {
        matcher(entry("MONSTER!")).has(monster) shouldBe true
        matcher(entry("モンスター", author = "Urasawa Naoki")).has(monster) shouldBe true
        matcher(entry("Monster", author = "Somebody Different")).has(monster) shouldBe false
        matcher(entry("Monster Musume")).has(monster) shouldBe false
    }

    @Test
    fun `Leaves out one that's linked to another series`() {
        matcher(entry("Monster", seriesId = 2)).has(monster) shouldBe false
    }

    private fun matcher(vararg entries: LibraryTitle) = LibraryMatcher(entries.toList(), emptyMap())

    private fun entry(title: String, author: String? = null, seriesId: Long? = null) =
        LibraryTitle(mangaId = 1, title = title, author = author, seriesId = seriesId)

    private val monster = CatalogueListing(
        series = CatalogueSeries(
            id = 1,
            title = "Monster",
            altTitles = listOf("モンスター"),
            authors = listOf("Naoki Urasawa"),
            artists = emptyList(),
            description = null,
            genres = emptyList(),
            status = MangaStatus.Completed,
            coverUrl = null,
            year = 1994,
        ),
        rating = 89.0,
        trackerIds = mapOf(MangaTracker.AniList to 30L),
    )
}
