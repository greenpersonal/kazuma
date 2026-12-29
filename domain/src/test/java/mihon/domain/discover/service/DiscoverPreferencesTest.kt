package mihon.domain.discover.service

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import mihon.domain.discover.model.ChartFilter
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.manga.model.MangaTracker

class DiscoverPreferencesTest {

    @Test
    fun `disabling ratings clears them from both independent filters permanently`() {
        val preferences = DiscoverPreferences(InMemoryPreferenceStore(), Json)
        val all = SeriesContentRating.entries.toSet()
        preferences.contentRatings.set(all)
        val picks = PickFilter(
            seriesTypes = setOf(SeriesType.Manga),
            contentRatings = setOf(SeriesContentRating.Safe, SeriesContentRating.Erotica),
        )
        val charts = ChartFilter(
            tracker = MangaTracker.AniList,
            contentRatings = setOf(SeriesContentRating.Pornographic),
        )
        preferences.pickFilter.set(picks)
        preferences.chartFilter.set(charts)

        preferences.contentRatings.set(SeriesContentRating.DEFAULT)
        preferences.pickFilter.get() shouldBe picks.copy(contentRatings = setOf(SeriesContentRating.Safe))
        preferences.chartFilter.get() shouldBe charts.copy(contentRatings = emptySet())

        preferences.contentRatings.set(all)
        preferences.pickFilter.get().contentRatings shouldBe setOf(SeriesContentRating.Safe)
        preferences.chartFilter.get().contentRatings shouldBe emptySet()
    }
}
