package mihon.feature.bulklink

import eu.kanade.tachiyomi.data.track.model.TrackSearch
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

class BulkLinkTest {
    private fun row(id: Long, remote: Long = id): Match {
        val title = LibraryManga(Manga.create().copy(id = id), emptyList(), 0, 0, 0, null, null, null)
        val result = TrackSearch.create(1).apply {
            remote_id = remote
            this.title = "Test"
            tracking_url = "https://example.com/$remote"
        }
        return Match(title, result, Outcome.Found)
    }

    @Test
    fun `Bulk actions apply only to actionable matches on the current page`() {
        val a = row(1)
        val b = row(2).copy(approved = true)
        val outside = row(3).copy(approved = true)
        val miss = row(4).copy(result = null, outcome = Outcome.Miss)
        val done = row(5).copy(outcome = Outcome.Linked)
        val page = listOf(a, b, miss, done)
        val rows = page + outside
        fun selected(action: Selection) = rows.selectMatches(page, action).filter { it.approved }.map { it.manga.id }
        selected(Selection.All) shouldBe listOf(1L, 2L, 3L)
        selected(Selection.Clear) shouldBe listOf(3L)
        selected(Selection.Invert) shouldBe listOf(1L, 3L)
    }

    @Test
    fun `Results show failed and stopped work first and exclude unsubmitted titles`() {
        val rows = listOf(
            row(1).copy(outcome = Outcome.Linked),
            row(2),
            row(3).copy(outcome = Outcome.Failed),
            row(4).copy(outcome = Outcome.Conflict),
            row(5),
        )
        rows.resultsFor(setOf(1, 2, 3, 4)).map { it.manga.id } shouldBe listOf(3L, 2L, 4L, 1L)
    }

    @Test
    fun `Suggestions require approval and cannot duplicate a remote target`() {
        val suggestion = row(1)
        listOf(suggestion).linkPlan() shouldBe emptyList()
        val a = suggestion.copy(approved = true)
        val b = row(2, 1).copy(approved = true)
        listOf(a, b).linkPlan() shouldBe emptyList()
        listOf(a, b.copy(approved = false)).linkPlan().single().mangaId shouldBe 1L
    }

    @Test
    fun `Plan snapshots private choices and ignores committed rows`() {
        val a = row(1).copy(approved = true, private = true)
        val done = row(2).copy(outcome = Outcome.Linked, approved = true)
        val target = listOf(a, done).linkPlan().single()
        a.result!!.remote_id = 3
        target.remoteId shouldBe 1L
        target.private shouldBe true
    }
}
