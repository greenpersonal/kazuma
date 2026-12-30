package mihon.domain.discover.service

import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.LibraryTitle
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker

@Execution(ExecutionMode.CONCURRENT)
class LibraryMatcherTest {

    @Test
    fun `Library match cache is stable across row order and changes with matching inputs`() {
        val a = entry("Monster")
        val b = entry("Pluto").copy(mangaId = 2)
        val key = matcher(a, b).cacheKey
        matcher(b, a).cacheKey shouldBe key
        (matcher(a).cacheKey == key) shouldBe false
        (matcher(a.copy(author = "Urasawa"), b).cacheKey == key) shouldBe false
        (matcher(a.copy(seriesId = 7), b).cacheKey == key) shouldBe false
        val linked = LibraryMatcher(listOf(a, b), mapOf((MangaTracker.AniList to 20L) to 1L))
        (linked.cacheKey == key) shouldBe false
    }

    @Test
    fun `Chart badges use linked series and tracker scoped IDs`() {
        val library = LibraryMatcher(
            listOf(entry("Monster", seriesId = 1)),
            mapOf((MangaTracker.AniList to 30L) to 7L),
        )
        library.has(MangaTracker.MangaBaka, ChartEntry(1, "Other", null)) shouldBe true
        library.has(MangaTracker.AniList, ChartEntry(30, "Other", null)) shouldBe true
        library.has(MangaTracker.MyAnimeList, ChartEntry(30, "Other", null)) shouldBe false
        library.has(MangaTracker.AniList, ChartEntry(1, "Other", null)) shouldBe false
        library.has(
            MangaTracker.MangaBaka,
            ChartEntry(2, "Other", null, trackerIds = mapOf(MangaTracker.AniList to 30L)),
        ) shouldBe true
    }

    @Test
    fun `Chart badges use every title and the author`() {
        val berserk = ChartEntry(2, "Berserk", null)
        matcher(entry("BERSERK")).has(MangaTracker.MangaBaka, berserk) shouldBe true
        // Linked to another series of the catalogue, but AniList can't tell
        matcher(entry("Berserk", seriesId = 1)).has(MangaTracker.MangaBaka, berserk) shouldBe false
        matcher(entry("Berserk", seriesId = 1)).has(MangaTracker.AniList, berserk) shouldBe true
        // Twice in the library, such as from two sources
        val twice = matcher(entry("Berserk", author = "Kentarou Miura"), entry("Berserk"))
        twice.has(MangaTracker.AniList, berserk) shouldBe false
        twice.has(MangaTracker.AniList, berserk.copy(authors = listOf("Miura Kentaro"))) shouldBe true
        val other = matcher(entry("Berserk", author = "Somebody Different"))
        other.has(MangaTracker.AniList, berserk.copy(authors = listOf("Miura Kentaro"))) shouldBe false
        matcher(entry("ベルセルク"))
            .has(MangaTracker.AniList, berserk.copy(altTitles = listOf("ベルセルク"))) shouldBe true
    }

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

    @Test
    fun `Prefers full author and rejects ambiguous titles`() {
        val unknown = entry("Monster")
        val known = entry("Monster", "Naoki Urasawa").copy(mangaId = 2)
        matcher(unknown, known).find(monster) shouldBe 2L
        matcher(unknown, unknown.copy(mangaId = 2)).find(monster) shouldBe null
        matcher(entry("Monster", "Urasawa")).find(monster) shouldBe null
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
