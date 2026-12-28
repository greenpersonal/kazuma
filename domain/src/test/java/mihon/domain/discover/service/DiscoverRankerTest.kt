package mihon.domain.discover.service

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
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
import kotlin.time.Instant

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
            entry(10, sports, rank = 500),
            entry(11, sports, rank = 3000),
            entry(12, sports, rank = 4000, year = 1990),
            entry(13, sports, rank = 9000),
        )
        rows.ids(DiscoverRow.Type.ForYou) shouldBe listOf(10L)
        rows.ids(DiscoverRow.Type.HiddenGems).toSet() shouldBe setOf(11L, 12L)
        rows.ids(DiscoverRow.Type.DeepCuts) shouldBe listOf(13L)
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
    fun `Makes a row for a recently read favourite`() {
        val rows = rank(
            listOf(likedSports.copy(lastRead = Instant.fromEpochSeconds(1))),
            *(10L..<20L).map { entry(it, sports) }.toTypedArray(),
        )
        val row = rows.single { it.type == DiscoverRow.Type.BecauseOf }
        row.subject shouldBe "Series 1"
        row.picks.map { it.series.id }.forEach { rows.ids(DiscoverRow.Type.ForYou) shouldNotContain it }
        rows.map { it.type } shouldContain DiscoverRow.Type.ForYou
    }

    @Test
    fun `Makes rows for liked tags, with every series in one row only`() {
        val rows = rank(
            listOf(likedSports),
            *(10L..<50L).map { entry(it, sports) }.toTypedArray(),
        )
        rows.first { it.type == DiscoverRow.Type.TopIn }.subject!! shouldStartWith "Tag "
        val picked = rows.flatMap { row -> row.picks.map { it.series.id } }
        picked.distinct() shouldBe picked
    }

    @Test
    fun `Leaves the picks of a row that's too short for the others`() {
        val sportsHorror = sports.take(5) + horror.take(5)
        val rows = rank(
            listOf(
                likedSports.copy(weight = 0.5, lastRead = Instant.fromEpochSeconds(1)),
                taste(entry(2, sportsHorror), weight = 1.5),
            ),
            // Too few for a row of their own, and the first row takes ones closer to the favourite
            *(10L..<13L).map { entry(it, sports) }.toTypedArray(),
            *(20L..<25L).map { entry(it, sportsHorror) }.toTypedArray(),
        )
        rows.map { it.type } shouldBe listOf(DiscoverRow.Type.ForYou, DiscoverRow.Type.TopIn)
        rows.ids(DiscoverRow.Type.TopIn).size shouldBe 4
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
            WeightedTag(CatalogueTag(it, "Tag $it", seriesCount = 500), weight = 1.0, isSpoiler = false)
        },
        rating = rating,
        popularityRank = rank,
        relatedIds = emptySet(),
        isFollowUp = false,
        isRecommendable = true,
        trackerIds = emptyMap(),
    )
}
