package eu.kanade.domain.track.interactor

import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.Tracker
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.track.interactor.UpsertTrack

class BulkProgressTest {
    private val chapters = mockk<GetChaptersByMangaId> {
        coEvery { await(7) } returns (1..4).map {
            Chapter.create().copy(number = MangaOrdinal.of(it.toDouble()), read = it != 3)
        }
    }
    private val history = mockk<GetHistory> { coEvery { await(7) } returns emptyList() }
    private val store = mockk<UpsertTrack>(relaxed = true)
    private val addTracks = AddTracks(store, mockk(relaxed = true), chapters, mockk(), history)
    private val item = Track.create(1).apply {
        title = "Title"
        remote_id = 12
        manga_id = 7
    }
    private val tracker = mockk<Tracker> {
        every { supportsReadingDates } returns false
        every { supportsVolumes } returns false
        every { supportsFractionalChapters } returns true
        coEvery { bind(any(), true) } returns item
        coEvery { update(any(), any()) } answers { firstArg() }
    }

    @Test
    fun `Uploads only continuous local progress when linking`() = runTest {
        addTracks.bind(tracker, item, 7)
        coVerify(exactly = 1) { val _ = tracker.update(match { it.last_chapter_read == 2.0 }, true) }
        coVerify { store.save(match { it.lastReadChapter == 2.0 && it.mangaId == 7L }) }
    }

    @Test
    fun `Never rewinds an existing remote entry on bind`() = runTest {
        item.last_chapter_read = 10.0
        addTracks.bind(tracker, item, 7)
        coVerify(exactly = 0) { val _ = tracker.update(any(), any()) }
        coVerify { store.save(match { it.lastReadChapter == 10.0 }) }
    }

    @Test
    fun `A failed save is reported to the caller`() = runTest {
        coEvery { store.save(any()) } throws IllegalStateException("storage full")
        runCatching { addTracks.bind(tracker, item, 7) }.exceptionOrNull()?.message shouldBe "storage full"
    }
}
