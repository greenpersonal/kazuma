package mihon.domain.discover.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import mihon.domain.discover.model.CoverProvider
import mihon.domain.discover.model.CoverType
import mihon.domain.discover.model.OnlineCover
import mihon.domain.discover.repository.OnlineCoverRepository
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaTracker
import java.io.IOException

class GetOnlineCoversTest {
    @Test
    fun `Cover listings prioritize galleries and keep results when another provider fails`() = runTest {
        val manga = Manga.create().copy(id = 8, title = "Series")
        val ids = mapOf(MangaTracker.MangaBaka to 89L, MangaTracker.AniList to 20L)
        val front = OnlineCover(CoverProvider.MangaBaka, "https://example.org/1", language = "en", index = "1")
        val back = front.copy(url = "https://example.org/2", type = CoverType.Back)
        val dex = OnlineCover(CoverProvider.MangaDex, "https://example.org/3", language = "ja", index = "2")
        val repository = mockk<OnlineCoverRepository> {
            coEvery { getCovers(CoverProvider.MangaBaka, "89") } returns listOf(front, back, front)
            coEvery { getCovers(CoverProvider.AniList, "20") } throws IOException()
            coEvery { findMangaDexId(any(), ids) } returns "dex"
            coEvery { getCovers(CoverProvider.MangaDex, "dex") } returns listOf(dex)
        }
        val getCovers = GetOnlineCovers(
            findCatalogueEntry = mockk {
                coEvery { trackerIds(manga) } returns ids
                coEvery { await(manga, null) } returns null
            },
            getLinkedSeries = mockk { every { subscribe(manga.id) } returns flowOf(null) },
            repository = repository,
            tracks = mockk { coEvery { await(manga.id) } returns emptyList() },
            trackers = mockk(),
        )
        val result = getCovers.await(manga)
        result.hasFailed shouldBe true
        result.covers shouldBe listOf(front, back, dex)
    }
}
