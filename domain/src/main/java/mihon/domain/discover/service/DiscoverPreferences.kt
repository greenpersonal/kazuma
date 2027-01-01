package mihon.domain.discover.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.ChartFilter
import mihon.domain.discover.model.MoodRelationship
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SavedSearch
import mihon.domain.discover.model.SeriesContentRating
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.core.common.preference.getEnumSet
import tachiyomi.domain.library.model.LibraryDisplayMode

@Inject
@SingleIn(AppScope::class)
class DiscoverPreferences(
    preferenceStore: PreferenceStore,
    json: Json,
) {

    /** What may show up anywhere in Discover. */
    private val globalContentRatings = preferenceStore.getEnumSet(
        "discover_content_ratings",
        SeriesContentRating.DEFAULT,
    )

    val contentRatings: Preference<Set<SeriesContentRating>> = object :
        Preference<Set<SeriesContentRating>> by globalContentRatings {
        override fun set(value: Set<SeriesContentRating>) {
            globalContentRatings.set(value)
            clearUnavailableRatings(value)
        }

        override fun delete() {
            globalContentRatings.delete()
            clearUnavailableRatings(globalContentRatings.get())
        }
    }

    val hiddenMoodRelationships = preferenceStore.getEnumSet<MoodRelationship>(
        "discover_mood_hidden_relationships",
        emptySet(),
    )

    val fewerMoodRelationships = preferenceStore.getEnumSet<MoodRelationship>(
        "discover_mood_fewer_relationships",
        emptySet(),
    )
    val adultRegularMoods = preferenceStore.getBoolean("discover_mood_adult_regular")
    val adultMoodSurprises = preferenceStore.getBoolean("discover_mood_adult_surprises")

    val pickFilter: Preference<PickFilter> = preferenceStore.getObjectFromString(
        "discover_pick_filter",
        PickFilter(),
        { json.encodeToString(it) },
        { json.decodeFromString(it) },
    )

    val chartFilter: Preference<ChartFilter> = preferenceStore.getObjectFromString(
        "discover_chart_filter",
        ChartFilter(),
        { json.encodeToString(it) },
        { json.decodeFromString(it) },
    )

    init {
        clearUnavailableRatings(contentRatings.get())
    }

    private fun clearUnavailableRatings(allowed: Set<SeriesContentRating>) {
        val picks = pickFilter.get()
        val charts = chartFilter.get()
        val pickRatings = picks.contentRatings intersect allowed
        val chartRatings = charts.contentRatings intersect allowed
        if (pickRatings != picks.contentRatings) pickFilter.set(picks.copy(contentRatings = pickRatings))
        if (chartRatings != charts.contentRatings) chartFilter.set(charts.copy(contentRatings = chartRatings))
    }

    /** How the catalogue and whole charts are laid out. */
    val displayMode: Preference<LibraryDisplayMode> = preferenceStore.getObjectFromString(
        "discover_display_mode",
        LibraryDisplayMode.ComfortableGrid,
        LibraryDisplayMode.Serializer::serialize,
        LibraryDisplayMode.Serializer::deserialize,
    )

    fun cycleDisplayMode() = displayMode.getAndSet { mode ->
        when (mode) {
            LibraryDisplayMode.ComfortableGrid -> LibraryDisplayMode.CompactGrid
            LibraryDisplayMode.CompactGrid, LibraryDisplayMode.CoverOnlyGrid -> LibraryDisplayMode.List
            LibraryDisplayMode.List -> LibraryDisplayMode.ComfortableGrid
        }
    }

    val savedSearches: Preference<List<SavedSearch>> = preferenceStore.getObjectFromString(
        "discover_saved_searches",
        emptyList(),
        { json.encodeToString(it) },
        { json.decodeFromString(it) },
    )

    val catalogueSort: Preference<CatalogueQuery.Sort?> = preferenceStore.getObjectFromString(
        "discover_catalogue_sort",
        null,
        { json.encodeToString(it) },
        { json.decodeFromString(it) },
    )
}
