package mihon.domain.discover.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaTracker

class TrackerTagsTest {
    @Test
    fun `Duplicates retain tracker provenance and spoilers are hidden across providers`() {
        val tags = mergeTrackerTags(
            listOf(
                SeriesTrackerInfo(
                    MangaTracker.MangaBaka,
                    1,
                    tags = listOf(TrackerTag("Magic"), TrackerTag("Secret identity", true)),
                ),
                SeriesTrackerInfo(
                    MangaTracker.AniList,
                    2,
                    tags = listOf(TrackerTag(" magic "), TrackerTag("Secret Identity"), TrackerTag("Demons")),
                ),
            ),
        )
        tags.map { it.name } shouldBe listOf("Magic", "Secret identity", "Demons")
        tags.first().trackers shouldBe setOf(MangaTracker.MangaBaka, MangaTracker.AniList)
        tags.filterNot { it.isSpoiler }.map { it.name } shouldBe listOf("Magic", "Demons")
        tags.filter { MangaTracker.MangaBaka in it.trackers }.map { it.name } shouldBe
            listOf("Magic", "Secret identity")
    }
}
