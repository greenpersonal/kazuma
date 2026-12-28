package mihon.domain.discover.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.SavedSearch
import mihon.domain.discover.model.SeriesContentRating
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnumSet

@Inject
@SingleIn(AppScope::class)
class DiscoverPreferences(
    preferenceStore: PreferenceStore,
    json: Json,
) {

    /** What may show up anywhere in Discover. */
    val contentRatings: Preference<Set<SeriesContentRating>> = preferenceStore.getEnumSet(
        "discover_content_ratings",
        SeriesContentRating.DEFAULT,
    )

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
