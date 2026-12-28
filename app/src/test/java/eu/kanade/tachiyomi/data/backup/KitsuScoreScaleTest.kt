package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import eu.kanade.tachiyomi.data.backup.restore.KitsuScoreScale
import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.track.model.TrackDate

@Execution(ExecutionMode.CONCURRENT)
class KitsuScoreScaleTest {

    @Test
    fun `Doubles scores out of 10 and leaves other trackers alone`() {
        val myAnimeList = track(8F, syncId = 1)
        restore(track(8F), track(6.5F), myAnimeList) shouldBe listOf(16F, 13F, 8F)
    }

    @Test
    fun `Doubles whole scores from a backup made before trackers had their own dates`() {
        restore(track(8F), track(10F)) shouldBe listOf(16F, 20F)
    }

    @Test
    fun `Keeps scores in Kitsu's own scale`() {
        restore(track(8F), track(17F)) shouldBe listOf(8F, 17F)
    }

    @Test
    fun `Keeps low scores from a newer backup`() {
        val dated = track(4F).copy(startDate = TrackDate.Day(LocalDate(2026, 12, 1)))
        restore(dated, track(10F)) shouldBe listOf(4F, 10F)
    }

    private fun restore(vararg tracks: BackupTracking): List<Float> {
        val scale = KitsuScoreScale()
        tracks.forEach { scale.add(listOf(it)) }
        return tracks.flatMap { scale.convert(listOf(it)) }.map { it.score }
    }

    private fun track(score: Float, syncId: Int = 3) = BackupTracking(syncId = syncId, libraryId = 1, score = score)
}
