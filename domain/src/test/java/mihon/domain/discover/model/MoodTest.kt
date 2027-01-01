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
            Mood.entries.filter { it > first && it.canMix(first) }.forEach { second ->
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
        pairs shouldBe 268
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
    fun `mature moods need adult series allowed and always have an adult cast`() {
        val mature = Mood.entries.filter { it.isMature }
        Mood.available(SeriesContentRating.DEFAULT) shouldBe Mood.entries - mature.toSet()
        Mood.available(setOf(SeriesContentRating.Erotica)) shouldBe Mood.entries

        mature.forEach { mood ->
            mood.canMix(Mood.Nostalgia) shouldBe false
            Mood.Nostalgia.canMix(mood) shouldBe false
            val mixes = Mood.entries.filter { it != mood && it.canMix(mood) }.flatMap { queries(mood, it) }
            (queries(mood) + mixes).forEach { query ->
                query.includedTags.any { it.name == "Primarily Adult Cast" } shouldBe true
                query.excludedTags.map { it.name }
                    .containsAll(listOf("School Life", "High School", "Lolicon", "Shotacon", "Coming of Age")) shouldBe
                    true
            }
            // Even if something asks for it anyway
            queries(mood, Mood.Nostalgia) shouldBe emptyList()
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

    @Test
    fun `adult relationships narrow ratings even when mixed and never widen a conflicting filter`() {
        val adult = setOf(SeriesContentRating.Erotica, SeriesContentRating.Pornographic)
        val ratings = listOf(emptySet(), SeriesContentRating.DEFAULT, adult) +
            SeriesContentRating.entries.map { setOf(it) } + listOf(SeriesContentRating.entries.toSet())
        Mood.entries.filter { it.requiresAdultRating }.forEach { mood ->
            ratings.forEach { selected ->
                val filter = PickFilter(contentRatings = selected)
                val expected = selected.ifEmpty { adult } intersect adult
                listOf(setOf(mood), setOf(mood, Mood.Brutal)).forEach { moods ->
                    val queries = MoodSearch(moods, filter).queries(tags)
                    queries.isEmpty() shouldBe expected.isEmpty()
                    queries.forEach { it.contentRatings shouldBe expected }
                }
            }
        }
        listOf(Mood.Brutal, Mood.Butterflies).forEach { mood ->
            queries(mood).forEach { it.contentRatings shouldBe emptySet() }
        }
    }

    @Test
    fun `single moods separate overlapping themes without blocking deliberate mixes`() {
        val pairs = listOf(
            Mood.Danger to Mood.Desires,
            Mood.Casual to Mood.Hours,
            Mood.Heat to Mood.Messy,
            Mood.Guilty to Mood.Danger,
        )
        pairs.forEach { (first, second) ->
            queries(first).all { q -> q.excludedTags.any { it.name == second.mix.first } } shouldBe true
            queries(first, second).all { q -> q.excludedTags.none { it.name == second.mix.first } } shouldBe true
        }
    }

    @Test
    fun `mature best match puts rated alternatives before weak or unknown scores without dropping titles`() {
        val matches = listOf(match(1, 3, 47.0), match(2, 3, null), match(3, 2, 77.0))
        rankMoodMatches(matches, emptySet(), mature = true).map { it.listing.series.id } shouldBe listOf(3L, 1L, 2L)
        rankMoodMatches(matches, emptySet()) shouldBe matches
    }

    @Test
    fun `relationship exclusions apply to each alternative and mix independently of ratings`() {
        val relationships = listOf(
            tag(180, "Boys Love", "Themes"),
            tag(16, "Yaoi", "Themes"),
            tag(23, "Shounen Ai", "Themes"),
            tag(4, "Girls Love", "Themes"),
            tag(33, "Yuri", "Themes"),
            tag(108, "Heterosexual", "Relationship"),
        )
        val catalogue = tags + relationships
        val ids = relationships.map { it.id }
        listOf(setOf(Mood.Heat), setOf(Mood.Hours, Mood.Casual), setOf(Mood.Cozy)).forEach { moods ->
            val search = MoodSearch(moods, PickFilter())
            val base = search.queries(catalogue)
            base.size shouldBe 3
            base shouldBe search.queries(tags)
            val hidden = search.copy(hiddenRelationships = setOf(MoodRelationship.BoysLove))
            hidden.queries(catalogue).forEachIndexed { index, query ->
                query.excludedTags.map { it.id }.intersect(ids.toSet()) shouldBe setOf(180L, 16L, 23L)
                query.copy(excludedTags = query.excludedTags.filterNot { it.id in ids }) shouldBe base[index]
            }
            search.copy(hiddenRelationships = MoodRelationship.entries.toSet()).queries(catalogue).forEach { query ->
                query.excludedTags.map { it.id }.containsAll(ids) shouldBe true
            }
        }
    }

    @Test
    fun `regular and surprise opt ins are independent and never expand the global selection`() {
        val all = SeriesContentRating.entries.toSet()
        val adult = all - SeriesContentRating.DEFAULT
        val regular = setOf(Mood.Think)
        val options = MoodOptions()
        options.ratings(regular, all, false) shouldBe SeriesContentRating.DEFAULT
        options.ratings(regular, all, true) shouldBe SeriesContentRating.DEFAULT
        options.copy(adultRegular = true).ratings(regular, all, true) shouldBe SeriesContentRating.DEFAULT
        options.copy(adultSurprise = true).ratings(regular, all, false) shouldBe SeriesContentRating.DEFAULT
        options.copy(adultRegular = true).ratings(regular, all, false) shouldBe all
        options.copy(adultSurprise = true).ratings(regular, all, true) shouldBe all
        options.copy(adultRegular = true).ratings(regular, SeriesContentRating.DEFAULT, false) shouldBe
            SeriesContentRating.DEFAULT
        options.ratings(setOf(Mood.Heat, Mood.Think), all, false) shouldBe adult
        options.ratings(setOf(Mood.Brutal), all, false) shouldBe all
        options.ratings(regular, adult, false) shouldBe emptySet()
        options.copy(filter = PickFilter(contentRatings = adult)).ratings(regular, all, true) shouldBe emptySet()
    }

    @Test
    fun `reset keeps saved preferences and removes temporary filters and sorting`() {
        val saved = MoodOptions(
            hidden = setOf(MoodRelationship.BoysLove),
            fewer = setOf(MoodRelationship.GirlsLove),
            adultRegular = true,
        )
        val changed = saved.copy(
            filter = PickFilter(seriesTypes = setOf(SeriesType.Manhua)),
            sort = CatalogueQuery.Sort(CatalogueQuery.Sort.By.Rating),
        )
        changed.resetFilters() shouldBe saved
    }

    @Test
    fun `best match makes room for a different strong theme and keeps every candidate`() {
        val titles = (1L..5L).map { match(it, 3, 90.0) } + match(6L, 2, 78.0, "Slow Life")
        val order = rankMoodMatches(titles, emptySet()).map { it.listing.series.id }
        order shouldBe listOf(1L, 2L, 3L, 6L, 4L, 5L)
    }

    @Test
    fun `show less never moves a lower ranked nonpreferred pick ahead to meet a quota`() {
        val matches = (1L..8L).map { match(it, 3, 80.0) }
        val preferred = (1L..7L).toSet()
        rankMoodMatches(matches, emptySet(), preferred = preferred) shouldBe matches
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
        tag(2, "Gourmet", "Themes"),
        tag(669, "Cooking", "Activities"),
        tag(991, "Food and Beverage", "Themes"),
        tag(117, "Coming of Age", "Themes"),
        tag(42, "School Life", "Themes"),
        tag(242, "Friendship", "Relationship"),
        tag(265, "Survival", "Narrative Tropes"),
        tag(390, "Post-Apocalyptic", "Settings"),
        tag(520, "Death Game", "Narrative Tropes"),
        tag(395, "Monsters", "Species & Creatures"),
        tag(343, "Samurai", "Occupations"),
        tag(45, "Historical", "Time Period"),
        tag(3042, "Historical Fiction", "Themes"),
        tag(773, "Japanese Folklore", "Themes"),
        tag(241, "Mature Romance", "Themes"),
        tag(41, "Smut", "Sexual Content"),
        tag(1117, "Seduction", "Sexual Content"),
        tag(228, "Cohabitation", "Themes"),
        tag(272, "Workplace Romance", "Narrative Tropes"),
        tag(1152, "Office Romance", "Themes"),
        tag(429, "Office Worker", "Occupations"),
        tag(893, "Obsessive Love", "Themes"),
        tag(877, "Possessive Lovers", "Themes"),
        tag(699, "Forbidden Love", "Themes"),
        tag(315, "Yandere", "Character Archetype"),
        tag(841, "Secret Relationship", "Narrative Tropes"),
        tag(231, "Infidelity", "Relationship"),
        tag(881, "Jealousy", "Themes"),
        tag(125, "Love Triangle", "Narrative Tropes"),
        tag(842, "BDSM", "Sexual Content"),
        tag(668, "Sadomasochism", "Sexual Content"),
        tag(280, "Bondage", "Sexual Content"),
        tag(1118, "Sex Friends", "Relationship"),
        tag(245, "Sex Friends to Lovers", "Relationship"),
        tag(1550, "One-Night Stand", "Sexual Content"),
        tag(830, "Violence", "Themes"),
        tag(158, "Primarily Adult Cast", "Character Types"),
        tag(28, "Lolicon", "Sexual Content"),
        tag(35, "Shotacon", "Sexual Content"),
        tag(162, "High School", "Locations"),
    )

    private fun tag(id: Long, name: String, group: String) =
        BrowsableTag(id, name, group, false, 1, SeriesContentRating.Safe)
}
