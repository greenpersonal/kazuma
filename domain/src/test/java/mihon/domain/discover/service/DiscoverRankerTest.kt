package mihon.domain.discover.service

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.CatalogueTag
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.TasteEntry
import mihon.domain.discover.model.WeightedTag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker

@Execution(ExecutionMode.CONCURRENT)
class DiscoverRankerTest {

    private val sports = 0L..<10L
    private val horror = 100L..<110L

    private val likedSports = taste(entry(1, sports), weight = 1.0)

    @Test
    fun `Picks nothing without anything liked`() {
        rank(taste = listOf(likedSports.copy(weight = null)), entry(10, sports)) shouldBe emptyList()
    }

    @Test
    fun `Sorts series into rows by popularity and year`() {
        val rows = rank(
            listOf(likedSports),
            *(10L..<60L).map { entry(it, sports, rank = 5) }.toTypedArray(),
            *(100L..<120L).map { entry(it, sports, rank = 3000) }.toTypedArray(),
            *(200L..<230L).map { entry(it, sports, rank = 1000, year = 1990) }.toTypedArray(),
        )
        rows.map { it.type } shouldBe listOf(
            DiscoverRow.Type.ForYou,
            DiscoverRow.Type.BecauseOf,
            DiscoverRow.Type.HiddenGems,
            DiscoverRow.Type.TopIn,
            DiscoverRow.Type.Older,
        )
        rows.ids(DiscoverRow.Type.HiddenGems).all { it in 100L..<120L } shouldBe true
        rows.ids(DiscoverRow.Type.ForYou).none { it in 100L..<120L } shouldBe true
        rows.ids(DiscoverRow.Type.Older).all { it in 200L..<230L } shouldBe true
    }

    @Test
    fun `Puts what's closer to the taste first`() {
        val rows = rank(
            listOf(likedSports),
            entry(10, (0L..<4L) + (200L..<206L)),
            entry(11, sports),
        )
        rows.ids(DiscoverRow.Type.ForYou).first() shouldBe 11L
    }

    @Test
    fun `Leaves out what's on a tracker list`() {
        val picks = DiscoverRanker(
            taste = listOf(likedSports),
            suggestions = emptyMap(),
            candidates = listOf(
                entry(10, sports),
                entry(11, sports).copy(trackerIds = mapOf(MangaTracker.AniList to 7)),
                entry(12, sports).copy(trackerIds = mapOf(MangaTracker.AniList to 8)),
            ),
            listedIds = setOf(MangaTracker.MangaBaka to 10L, MangaTracker.AniList to 7L, MangaTracker.Kitsu to 8L),
        )
            .rank()
            .flatMap { it.picks }
        picks.map { it.series.id }.distinct() shouldBe listOf(12L)
    }

    @Test
    fun `Pushes down what's like a dropped series`() {
        val both = sports.take(5) + horror.take(5)
        val other = sports.take(5) + (200L..<205L)
        val taste = listOf(likedSports, taste(entry(2, horror), weight = -1.0))
        rank(taste, entry(10, both), entry(11, other)).ids(DiscoverRow.Type.ForYou).first() shouldBe 11L
    }

    @Test
    fun `Makes room for others when a pick was shown and left unopened`() {
        val candidates = arrayOf(
            entry(10, sports, rating = 82.0),
            entry(11, sports, rating = 80.0),
            // Fit is measured against the worst candidate
            entry(12, horror),
        )
        rank(listOf(likedSports), *candidates).ids(DiscoverRow.Type.ForYou).first() shouldBe 10L
        rank(listOf(likedSports), *candidates, timesShown = mapOf(10L to 2))
            .ids(DiscoverRow.Type.ForYou).first() shouldBe 11L
    }

    @Test
    fun `Leaves out what the reader knows and what isn't fit to recommend`() {
        val picked = rank(
            listOf(likedSports),
            entry(1, sports),
            entry(10, sports).copy(relatedIds = setOf(1)),
            entry(11, sports).copy(isFollowUp = true),
            entry(12, sports).copy(isRecommendable = false),
            entry(13, sports, rating = 50.0),
            entry(14, sports, title = "In the library!"),
            entry(15, sports),
            libraryTitles = listOf("In the Library"),
        )
            .flatMap { row -> row.picks.map { it.series.id } }
        picked shouldBe listOf(15L)
    }

    @Test
    fun `Leaves out what the reader turned down, even when it couldn't be looked up`() {
        val candidates = listOf(entry(10, sports), entry(11, sports))
        DiscoverRanker(listOf(likedSports), emptyMap(), candidates, rejectedIds = setOf(10L)).rank()
            .flatMap { row -> row.picks.map { it.series.id } } shouldBe listOf(11L)
    }

    @Test
    fun `Picks one series by the same author in a row`() {
        rank(
            listOf(likedSports),
            entry(10, sports, author = "Same Author"),
            entry(11, sports, author = "Same Author"),
        )
            .ids(DiscoverRow.Type.ForYou).size shouldBe 1
    }

    @Test
    fun `Says why it was picked without giving away spoilers`() {
        val spoiled = entry(10, sports).let { entry ->
            entry.copy(tags = entry.tags.map { if (it.tag.id == 0L) it.copy(isSpoiler = true) else it })
        }
        val pick = rank(listOf(likedSports), spoiled).single().picks.single()
        pick.seedTitle shouldBe "Series 1"
        pick.sharedTags.size shouldBe 3
        pick.sharedTags shouldNotContain "Tag 0"
    }

    @Test
    fun `Brings up another favourite and tag than last time`() {
        val taste = listOf(likedSports, taste(entry(2, horror), weight = 1.0))
        val candidates = (10L..<60L).map { entry(it, sports) } + (60L..<110L).map { entry(it, horror) }
        val first = DiscoverRanker(taste, emptyMap(), candidates).rank()
        val second = DiscoverRanker(
            taste,
            emptyMap(),
            candidates,
            pastSubjects = first.mapNotNull {
                it.subject
            },
        ).rank()
        listOf(first, second).forEach { rows ->
            rows.map { it.type } shouldContainAll listOf(DiscoverRow.Type.BecauseOf, DiscoverRow.Type.TopIn)
        }
        first.mapNotNull { it.subject }.intersect(second.mapNotNull { it.subject }.toSet()) shouldBe emptySet()
    }

    @Test
    fun `Fills the rows with every series in one of them only`() {
        val picked = rank(listOf(likedSports), *(10L..<50L).map { entry(it, sports) }.toTypedArray())
            .flatMap { row -> row.picks.map { it.series.id } }
        picked.size shouldBeGreaterThan 30
        picked.distinct() shouldBe picked
    }

    @Test
    fun `Leaves out a row that's too short`() {
        rank(
            listOf(likedSports),
            *(10L..<30L).map { entry(it, sports) }.toTypedArray(),
            *(30L..<33L).map { entry(it, sports, rank = 3000) }.toTypedArray(),
        )
            .ids(DiscoverRow.Type.HiddenGems) shouldBe emptyList()
    }

    @Test
    fun `Finds something different that others with the same taste like`() {
        val rows = DiscoverRanker(
            taste = listOf(likedSports),
            suggestions = mapOf(1L to Suggestions(coRead = (100L..<106L).map { it to 1.0 }, voted = emptyList())),
            candidates = (10L..<50L).map { entry(it, sports) } + (100L..<140L).map { entry(it, horror) },
        )
            .rank()
        rows.last().type shouldBe DiscoverRow.Type.Different
        rows.last().picks.map { it.series.id }.toSet() shouldBe (100L..<106L).toSet()
    }

    @Test
    fun `additional picks reuse quality and taste limits without changing the original shelves`() {
        val candidates = (10L..90L).map { entry(it, sports) } + listOf(
            entry(101, sports, rating = 60.0),
            entry(102, horror),
            entry(103, sports).copy(isFollowUp = true),
            entry(104, sports).copy(relatedIds = setOf(1L)),
        )
        val original = rank(listOf(likedSports), *candidates.toTypedArray())
        val used = original.flatMap { it.picks }.mapTo(hashSetOf()) { it.series.id }
        val ranker = DiscoverRanker(listOf(likedSports), emptyMap(), candidates)
        val extra = ranker.rankAdditional(used, 20)
        extra.size shouldBe 20
        extra.all { it.series.id !in used && it.series.id <= 90L } shouldBe true
        extra.all { it.seedTitle == likedSports.title && it.sharedTags.isNotEmpty() } shouldBe true
        ranker.rank() shouldBe original
    }

    @Test
    fun `additional picks can be sparse and never pad results with unrelated entries`() {
        val candidates = listOf(entry(2, sports), entry(3, horror), entry(4, sports, author = "Author 2"))
        val ranker = DiscoverRanker(listOf(likedSports), emptyMap(), candidates)
        ranker.rankAdditional(emptySet(), 16).size shouldBe 1
        DiscoverRanker(emptyList(), emptyMap(), candidates).rankAdditional(emptySet(), 16) shouldBe emptyList()
    }

    private fun rank(
        taste: List<TasteEntry>,
        vararg candidates: CatalogueEntry,
        libraryTitles: List<String> = emptyList(),
        timesShown: Map<Long, Int> = emptyMap(),
    ) = DiscoverRanker(taste, emptyMap(), candidates.toList(), libraryTitles, timesShown).rank()

    private fun List<DiscoverRow>.ids(type: DiscoverRow.Type): List<Long> {
        return filter { it.type == type }.flatMap { row -> row.picks.map { it.series.id } }
    }

    private fun taste(entry: CatalogueEntry, weight: Double) = TasteEntry(entry, entry.series.title, weight, null)

    private fun entry(
        id: Long,
        tagIds: Iterable<Long>,
        title: String = "Series $id",
        author: String = "Author $id",
        rank: Int = 500,
        year: Int = 2015,
        rating: Double = 80.0,
    ) = CatalogueEntry(
        series = CatalogueSeries(
            id = id,
            title = title,
            altTitles = emptyList(),
            authors = listOf(author),
            artists = emptyList(),
            description = null,
            genres = emptyList(),
            status = MangaStatus.Ongoing,
            coverUrl = null,
            year = year,
        ),
        tags = tagIds.map {
            WeightedTag(CatalogueTag(it, "Tag $it", seriesCount = 500, isTopic = true), weight = 1.0, isSpoiler = false)
        },
        rating = rating,
        popularityRank = rank,
        relatedIds = emptySet(),
        isFollowUp = false,
        isRecommendable = true,
        trackerIds = emptyMap(),
    )
}
