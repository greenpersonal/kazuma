package mihon.domain.discover.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaStatus

class MoodTest {

    @Test
    fun `all moods and every pair require evidence for each selection in either order`() {
        var pairs = 0
        Mood.entries.forEach { first ->
            queries(first).size shouldBe 3
            Mood.entries.filter { it > first }.forEach { second ->
                pairs++
                val searches = queries(first, second)
                searches shouldBe queries(second, first)
                (searches.size in 1..3) shouldBe true
                searches.forEach { query ->
                    val names = query.includedTags.map { it.name }
                    query.matchAnyTag shouldBe false
                    first.mix.toList().any { it in names } shouldBe true
                    second.mix.toList().any { it in names } shouldBe true
                    query.excludedTags.none { it.name in names } shouldBe true
                    query.forOnline() shouldBe query
                }
            }
        }
        pairs shouldBe 66
    }

    @Test
    fun `missing or ambiguous evidence never falls back to an unfiltered search`() {
        val search = MoodSearch(setOf(Mood.Cozy, Mood.Escape), PickFilter())
        val tag = tags.single { it.name == "Iyashikei" }
        search.queries(listOf(tag)) shouldBe emptyList()
        val single = search.copy(moods = setOf(Mood.Cozy))
        single.queries(listOf(tag, tag.copy(id = -1))) shouldBe emptyList()
        single.queries(listOf(tag.copy(group = "Other"))) shouldBe emptyList()
        single.queries(listOf(tag.copy(seriesCount = 0))) shouldBe emptyList()
    }

    @Test
    fun `gentle stories avoid tragedy and gore even when mixing with horror`() {
        queries(Mood.Cozy).all { q -> q.excludedTags.any { it.name == "Horror" } } shouldBe true
        queries(Mood.Cozy, Mood.Scare).forEach { query ->
            query.includedTags.any { it.name in setOf("Horror", "Ghosts") } shouldBe true
            query.excludedTags.map { it.name }.containsAll(listOf("Gore", "Tragedy")) shouldBe true
        }
    }

    @Test
    fun `filters and the order apply to every search`() {
        val filter = PickFilter(
            seriesTypes = setOf(SeriesType.Manga),
            statuses = setOf(MangaStatus.Completed),
            contentRatings = setOf(SeriesContentRating.Safe),
        )
        MoodSearch.SORTS.map { CatalogueQuery.Sort(it) }.forEach { sort ->
            MoodSearch(setOf(Mood.Warm), filter, sort).queries(tags).forEach {
                it.seriesTypes shouldBe filter.seriesTypes
                it.statuses shouldBe filter.statuses
                it.contentRatings shouldBe filter.contentRatings
                it.sort shouldBe sort
                it.forOnline() shouldBe it
            }
            listOf(listing(1), listing(2)).sortedWith(sort.comparator()).map { it.series.id } shouldBe listOf(1L, 2L)
        }
    }

    @Test
    fun `evidence beats taste then rating with deterministic ties and merged reasons`() {
        val matches = listOf(
            match(1, 2, 50.0, "Slow Life"),
            match(2, 3, 94.0),
            match(3, 3, null),
            match(1, 3, 50.0),
            match(4, 3, 94.0),
        )
        val ranked = rankMoodMatches(matches, setOf(3L))
        ranked.map { it.listing.series.id } shouldBe listOf(1L, 3L, 2L, 4L)
        ranked.first().evidence shouldBe setOf("Slow Life", "Iyashikei")
        rankMoodMatches(matches.reversed(), setOf(3L)) shouldBe ranked
    }

    private fun match(id: Long, strength: Int, rating: Double?, tag: String = "Iyashikei"): MoodMatch {
        return MoodMatch(listing(id, rating), setOf(tag), strength)
    }

    private fun listing(id: Long, rating: Double? = null): CatalogueListing {
        val series = CatalogueSeries(
            id, "Title", emptyList(), emptyList(), emptyList(), null, emptyList(), MangaStatus.Ongoing, null, null,
        )
        return CatalogueListing(series, rating, emptyMap())
    }

    private fun queries(vararg moods: Mood) = MoodSearch(moods.toSet(), PickFilter()).queries(tags)

    private val tags = listOf(
        tag(1081, "Investigation", "Activities"),
        tag(695, "Training", "Activities"),
        tag(1873, "Tournaments", "Activities"),
        tag(419, "Anti-Hero", "Character Archetype"),
        tag(2973, "Rivalry", "Character Types"),
        tag(879, "Character Growth", "Narrative Tropes"),
        tag(3448, "Mind Games", "Narrative Tropes"),
        tag(240, "Detectives", "Occupations"),
        tag(36, "Fantasy", "Settings"),
        tag(764, "Dark Fantasy", "Settings"),
        tag(94, "Isekai", "Settings"),
        tag(635, "Transported to Another World", "Settings"),
        tag(229, "Ghosts", "Species & Creatures"),
        tag(39, "Action", "Themes"),
        tag(37, "Adventure", "Themes"),
        tag(6, "Comedy", "Themes"),
        tag(321, "Gag Humor", "Themes"),
        tag(263, "Parody", "Themes"),
        tag(3099, "Romantic Comedy", "Themes"),
        tag(425, "Slapstick", "Themes"),
        tag(875, "First Love", "Themes"),
        tag(1041, "Secret Crush", "Themes"),
        tag(31, "Drama", "Themes"),
        tag(3306, "Grief", "Themes"),
        tag(44, "Horror", "Themes"),
        tag(421, "Body Horror", "Themes"),
        tag(1052, "Found Family", "Themes"),
        tag(3576, "Moral Dilemma", "Themes"),
        tag(32, "Mystery", "Themes"),
        tag(3976, "Murder Mystery", "Themes"),
        tag(3961, "Overcoming Adversity", "Themes"),
        tag(458, "Philosophy", "Themes"),
        tag(18, "Psychological", "Themes"),
        tag(9, "Romance", "Themes"),
        tag(7, "Slice of Life", "Themes"),
        tag(346, "Iyashikei", "Themes"),
        tag(30, "Sports", "Themes"),
        tag(5, "Tragedy", "Themes"),
        tag(262, "Gore", "Themes"),
        tag(227, "Revenge", "Themes"),
        tag(3035, "Heartwarming", "Tone"),
        tag(3234, "Melancholy", "Tone"),
        tag(3170, "Slow Life", "Tone"),
        tag(19, "Thriller", "Tone"),
        tag(3572, "Wholesome", "Tone"),
        tag(2759, "World Building", "World Building"),
    )

    private fun tag(id: Long, name: String, group: String) =
        BrowsableTag(id, name, group, false, 1, SeriesContentRating.Safe)
}
