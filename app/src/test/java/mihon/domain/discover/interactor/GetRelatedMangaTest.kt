package mihon.domain.discover.interactor

import eu.kanade.tachiyomi.data.track.TrackerManager
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.RelatedEntry
import mihon.domain.discover.model.SeriesContentRating.Safe
import mihon.domain.discover.model.SeriesRelation
import mihon.domain.discover.repository.CatalogueRepository
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import java.io.IOException

class GetRelatedMangaTest {

    private val catalogue = mockk<CatalogueRepository> {
        coEvery { getById(1) } returns entry(1, relatedIds = setOf(2, 3, 4))
        coEvery { getSameSeries(1) } returns listOf(
            SeriesRelation.SideStory to entry(4, year = 2001),
            SeriesRelation.Sequel to entry(3, year = 2010),
            SeriesRelation.Sequel to entry(2, year = 2005),
        )
        coEvery { getReadersAlsoLike(1) } returns listOf(RelatedEntry(entry(10), 0.5), RelatedEntry(entry(11), 0.4))
        coEvery { getSimilar(1) } returns listOf(RelatedEntry(entry(2), 0.9), RelatedEntry(entry(11), 0.8))
        coEvery { getVotedRecommendations(any(), any(), any()) } returns emptyMap()
        coEvery { search(any<CatalogueQuery>(), any(), any()) } returns CataloguePage(emptyList(), 0, false)
    }
    private val getRelatedManga = GetRelatedManga(
        catalogueRepository = catalogue,
        discoverRepository = mockk {
            every { getFeedbackAsFlow() } returns flowOf(mapOf(12L to DiscoverFeedback.NotForMe))
        },
        searchCatalogue = SearchCatalogue(catalogue, mockk { every { contentRatings.get() } returns setOf(Safe) }),
        findMangaCatalogueEntry = FindMangaCatalogueEntry(
            catalogue,
            mockk { coEvery { await(any()) } returns emptyList() },
            mockk<TrackerManager>(),
        ),
        sourceManager = mockk(),
        networkToLocalManga = mockk(),
    )
    private val manga = Manga.create().copy(id = 1, title = "Series 1", author = "Author")

    @Test
    fun `Puts the same series in reading order, and leaves it out of what's similar`() = runTest {
        val related = getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = false)
        related.sameSeries.map { (_, listing) -> listing.series.id } shouldBe listOf(2L, 3L, 4L)
        // 11 is on both lists
        related.recommended.map { it.series.id } shouldBe listOf(11L, 10L)
        related.hasFailed shouldBe false
        coVerify(exactly = 0) { val _ = catalogue.getVotedRecommendations(any(), any()) }
    }

    @Test
    fun `Leaves out what isn't for the reader`() = runTest {
        coEvery { catalogue.getSimilar(1) } returns listOf(
            RelatedEntry(entry(12), 0.9),
            RelatedEntry(entry(13, isRecommendable = false), 0.8),
        )
        getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = false)
            .recommended.map { it.series.id } shouldBe listOf(10L, 11L)
    }

    @Test
    fun `Shows the rest when some of it fails`() = runTest {
        coEvery { catalogue.getReadersAlsoLike(1) } throws IOException()
        val related = getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = false)
        related.recommended.map { it.series.id } shouldBe listOf(11L)
        related.sameSeries.size shouldBe 3
        related.hasFailed shouldBe true
    }

    @Test
    fun `Loads all author pages including related titles with allowed ratings`() = runTest {
        val query = CatalogueQuery(creator = "Author", contentRatings = setOf(Safe))
        coEvery { catalogue.search(query, 1, 0f) } returns
            CataloguePage(listOf(entry(1).toListing(), entry(2).toListing()), 4, true)
        coEvery { catalogue.search(query, 2, 0f) } returns CataloguePage(emptyList(), 4, true)
        coEvery { catalogue.search(query, 3, 0f) } returns
            CataloguePage(listOf(entry(2).toListing(), entry(5).toListing()), 4, false)

        val related = getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = true)
        related.byCreators.map { it.series.id } shouldBe listOf(1L, 2L, 5L)
        related.hasFailed shouldBe false
        coVerify(exactly = 3) { val _ = catalogue.search(query, any(), 0f) }
    }

    @Test
    fun `Preserves author results when a later page fails`() = runTest {
        val query = CatalogueQuery(creator = "Author", contentRatings = setOf(Safe))
        coEvery { catalogue.search(query, 1, 0f) } returns CataloguePage(listOf(entry(2).toListing()), 2, true)
        coEvery { catalogue.search(query, 2, 0f) } throws IOException()

        val related = getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = true)
        related.byCreators.map { it.series.id } shouldBe listOf(2L)
        related.hasFailed shouldBe true
    }

    @Test
    fun `Includes the works of every credited creator`() = runTest {
        val original = entry(1)
        coEvery { catalogue.getById(1) } returns original.copy(
            series = original.series.copy(authors = listOf("Author", "Coauthor"), artists = listOf("Artist", "Author")),
        )
        val creators = listOf("Author", "Coauthor", "Artist")
        creators.forEachIndexed { index, creator ->
            val query = CatalogueQuery(creator = creator, contentRatings = setOf(Safe))
            coEvery { catalogue.search(query, 1, 0f) } returns
                CataloguePage(listOf(entry(index.toLong() + 2).toListing()), 1, false)
        }

        val related = getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = true)
        related.creators shouldBe creators
        related.byCreators.map { it.series.id } shouldBe listOf(2L, 3L, 4L)
    }

    @Test
    fun `Finds a manga that isn't linked by its title and author`() = runTest {
        coEvery { catalogue.search("Series 1") } returns listOf(
            entry(7, title = "Series 1", author = "Someone Else"),
            entry(1, title = "Series 1", relatedIds = setOf(2, 3, 4)),
        )
        getRelatedManga.fromCatalogue(manga, seriesId = null, isComplete = false).sameSeries.size shouldBe 3
        coEvery { catalogue.search("Series 1") } returns emptyList()
        getRelatedManga.fromCatalogue(manga, seriesId = null, isComplete = false).sameSeries shouldBe emptyList()
    }

    @Test
    fun `Asks what readers voted for without looking up many`() = runTest {
        coEvery { catalogue.getById(1) } returns entry(1, trackerIds = mapOf(MangaTracker.AniList to 100))
        coEvery { catalogue.getVotedRecommendations(MangaTracker.AniList, listOf(100)) } returns
            mapOf(100L to (201L..220L).map { it to 300 - it.toInt() })
        coEvery { catalogue.getByTracker(MangaTracker.AniList, any()) } answers { entry(secondArg()) }
        val related = getRelatedManga.fromCatalogue(manga, seriesId = 1, isComplete = true)
        related.recommended.map { it.series.id }.toSet() shouldBe setOf(2L, 10L, 11L, 201L, 202L, 203L, 204L)
        coVerify(exactly = 4) { val _ = catalogue.getByTracker(any(), any()) }
    }

    @Test
    fun `Expanded recommendations resolve all available votes and keep existing exclusions`() = runTest {
        coEvery { catalogue.getById(1) } returns entry(
            1,
            relatedIds = setOf(2),
            trackerIds = mapOf(MangaTracker.AniList to 100),
        )
        coEvery { catalogue.getSameSeries(1) } returns emptyList()
        coEvery { catalogue.getVotedRecommendations(MangaTracker.AniList, listOf(100), allPages = true) } returns
            mapOf(100L to (201L..220L).map { it to 300 - it.toInt() } + listOf(12L to 10, 2L to 8))
        coEvery { catalogue.getByTracker(MangaTracker.AniList, any()) } answers {
            val id = secondArg<Long>()
            entry(id, isRecommendable = id != 220L)
        }

        val recommendations = getRelatedManga.expandedRecommendations(1)
        recommendations.entries.map { it.series.id }.toSet() shouldBe ((201L..219L).toSet() + setOf(10L, 11L))
        recommendations.hasFailed shouldBe false
    }

    private fun entry(
        id: Long,
        title: String = "Series $id",
        author: String = "Author",
        year: Int? = null,
        relatedIds: Set<Long> = emptySet(),
        isRecommendable: Boolean = true,
        trackerIds: Map<MangaTracker, Long> = emptyMap(),
    ) = CatalogueEntry(
        series = CatalogueSeries(
            id = id,
            title = title,
            altTitles = emptyList(),
            authors = listOf(author),
            artists = emptyList(),
            description = null,
            genres = emptyList(),
            status = MangaStatus.Completed,
            coverUrl = null,
            year = year,
        ),
        tags = emptyList(),
        rating = null,
        popularityRank = null,
        relatedIds = relatedIds,
        isFollowUp = false,
        isRecommendable = isRecommendable,
        trackerIds = trackerIds,
    )
}
