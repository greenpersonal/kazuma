package eu.kanade.domain.track.interactor

import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.model.Track

class ImportTrackerProgressTest {
    private val chapters = (1L..5L).map {
        Chapter.create().copy(
            id = it,
            number = MangaOrdinal.parse("$it"),
            mangaId = 7,
            sourceOrder = 5 - it,
            read =
            it == 1L,
        )
    }
    private val paused = mockk<Preference<Boolean>>(relaxed = true) { every { get() } returns false }
    private val prefs = mockk<TrackPreferences> {
        every { importProgress.get() } returns true
        every { progressPaused(7) } returns paused
    }
    private val base = mockk<BasePreferences> { every { incognitoMode.get() } returns false }
    private val first = Track(1, 7, 1, 10, null, "Series", 0.0, 1.0, 0, 5, 1, 0.0, "", null, null, false)
    private val second = first.copy(id = 2, trackerId = 2, status = 0)
    private val tracks = mockk<GetTracks> { coEvery { requireTracks(7) } returns listOf(first, second) }
    private val repo = mockk<ChapterRepository> {
        coEvery { getChapterByMangaId(7) } returns chapters
        coEvery { updateReadIfUnchanged(7, any(), any(), any()) } returns true
    }

    private fun service(item: Track, progress: Double) = mockk<BaseTracker> {
        every { name } returns "Tracker ${item.trackerId}"
        every { isLoggedIn } returns true
        every { getReadingStatus() } returns item.status
        every { getRereadingStatus() } returns 6
        every { getCompletionStatus() } returns 2
        coEvery { readProgress(any()) } returns item.copy(lastReadChapter = progress).toDbTrack()
    }

    private val one = service(first, 3.0)
    private val two = service(second, 4.0)
    private val manager = mockk<TrackerManager> {
        every { this@mockk.get(1) } returns one
        every { this@mockk.get(2) } returns two
    }
    private val importer = ImportTrackerProgress(prefs, base, tracks, manager, repo)

    @Test
    fun highestProgressWinsOnceAndManualRefreshBypassesCooldown() = runTest {
        val change = requireNotNull(importer.await(7, false))
        change.service shouldBe "Tracker 2"
        change.ids shouldBe setOf(2L, 3L, 4L)
        importer.await(7, false) shouldBe null
        coVerify(exactly = 1) { val _ = repo.updateReadIfUnchanged(7, chapters, change.ids, true) }
        importer.await(7, true)?.ids shouldBe change.ids
        coVerify(exactly = 2) { val _ = one.readProgress(any()) }
        coVerify(exactly = 0) { val _ = two.update(any(), any()) }
        importer.undo(change) shouldBe true
        coVerify { val _ = repo.updateReadIfUnchanged(7, change.after, change.ids, false) }
        verify { paused.set(true) }
    }

    @Test
    fun rereadingOrMissingResultVetoesOtherTracker() = runTest {
        coEvery { two.readProgress(any()) } returns second.copy(status = 6).toDbTrack()
        importer.await(7, true) shouldBe null
        coEvery { two.readProgress(any()) } returns null
        importer.await(7, true) shouldBe null
        coVerify(exactly = 0) { val _ = repo.updateReadIfUnchanged(any(), any(), any(), any()) }
    }

    @Test
    fun pausedDisabledAndIncognitoAvoidNetwork() = runTest {
        every { paused.get() } returns true
        importer.await(7, true) shouldBe null
        every { paused.get() } returns false
        every { base.incognitoMode.get() } returns true
        importer.await(7, false) shouldBe null
        every { base.incognitoMode.get() } returns false
        every { prefs.importProgress.get() } returns false
        importer.await(7, true) shouldBe null
        coVerify(exactly = 0) { val _ = one.readProgress(any()) }
    }

    @Test
    fun manualMoveDuringLookupCancelsImport() = runTest {
        coEvery { two.readProgress(any()) } answers {
            every { paused.get() } returns true
            second.copy(lastReadChapter = 5.0).toDbTrack()
        }
        importer.await(7, true) shouldBe null
        coVerify(exactly = 0) { val _ = repo.updateReadIfUnchanged(any(), any(), any(), any()) }
    }

    @Test
    fun completedIsEligibleAndPlanToReadIsIgnored() = runTest {
        coEvery { one.readProgress(any()) } returns first.copy(lastReadChapter = 5.0, status = 2).toDbTrack()
        coEvery { two.readProgress(any()) } returns second.copy(lastReadChapter = 10.0, status = 4).toDbTrack()
        importer.await(7, false)?.service shouldBe "Tracker 1"
    }

    @Test
    fun changedSnapshotRejectsUndoWithoutPausing() = runTest {
        val change = requireNotNull(importer.await(7, true))
        coEvery { repo.updateReadIfUnchanged(7, any(), any(), false) } returns false
        importer.undo(change) shouldBe false
        verify(exactly = 0) { paused.set(any()) }
    }

    @Test
    fun cachedRereadingStopsAnotherServiceEvenWhenLoggedOut() = runTest {
        coEvery { tracks.requireTracks(7) } returns listOf(first, second.copy(status = 6))
        every { two.isLoggedIn } returns false
        importer.await(7, true) shouldBe null
        coVerify(exactly = 0) { val _ = one.readProgress(any()) }
    }

    @Test
    fun skipsGapsBehindLocalProgressResetsAndPartialChapters() {
        val gap = chapters.map { if (it.id == 3L) it.copy(read = true) else it }
        chaptersToImport(gap, 3.0) shouldBe emptyList()
        chaptersToImport(gap, 4.5) shouldBe listOf(chapters[3])
        chaptersToImport(chapters, Double.NaN) shouldBe emptyList()
        chaptersToImport(chapters + chapters.last().copy(number = MangaOrdinal("1")), 5.0) shouldBe emptyList()
        chaptersToImport(chapters.map { it.copy(lastPageRead = 2) }, 4.0) shouldBe emptyList()
    }
}
