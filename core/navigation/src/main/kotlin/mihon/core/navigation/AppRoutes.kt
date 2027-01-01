package mihon.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute : NavKey

@Serializable
data class DeepLinkRoute(val query: String) : NavKey

@Serializable
data class WebViewRoute(
    val url: String,
    val initialTitle: String? = null,
    val sourceId: Long? = null,
) : NavKey

@Serializable
data class MangaNotesRoute(val mangaId: Long) : NavKey

@Serializable
data class MangaRoute(
    val mangaId: Long,
    val fromSource: Boolean = false,
) : NavKey

/** All of one row of picks, where [subject] tells apart those of the same [type]. */
@Serializable
data class DiscoverRowRoute(val type: String, val subject: String?) : NavKey

@Serializable
data class DiscoverChartRoute(val type: String, val randomSeed: Float) : NavKey

@Serializable
data class MangaSeriesInfoRoute(val mangaId: Long) : NavKey

@Serializable
data class RelatedMangaRoute(val mangaId: Long) : NavKey

@Serializable
data object DiscoverQueueRoute : NavKey

@Serializable
data object DiscoverMoodRoute : NavKey

@Serializable
data class DiscoverFilterRoute(
    val term: String,
    val creator: Boolean,
    val fallbackToGlobalSearch: Boolean = true,
) : NavKey

/** A series by its ID on [tracker]. */
@Serializable
data class DiscoverMangaRoute(val remoteId: Long, val tracker: String = "MangaBaka") : NavKey

@Serializable
data class TrackInfoDialogRoute(
    val mangaId: Long,
    val mangaTitle: String,
    val sourceId: Long,
) : NavKey

@Serializable
data class GlobalSearchRoute(
    val searchQuery: String = "",
    val extensionFilter: String? = null,
    val mangaSelectionResultKey: String? = null,
) : NavKey

@Serializable
data object UpcomingRoute : NavKey

@Serializable
data class BrowseSourceRoute(
    val sourceId: Long,
    val listingQuery: String?,
    val mangaSelectionResultKey: String? = null,
) : NavKey

@Serializable
data class ExtensionDetailsRoute(val pkgName: String) : NavKey

@Serializable
data object ExtensionFilterRoute : NavKey

@Serializable
data class MigrateMangaRoute(val sourceId: Long) : NavKey

@Serializable
data class MigrateSearchRoute(val mangaId: Long) : NavKey

@Serializable
data class MigrateSourceSearchRoute(
    val currentMangaId: Long,
    val sourceId: Long,
    val query: String?,
) : NavKey

@Serializable
data class MigrationConfigRoute(val mangaIds: List<Long>) : NavKey {
    constructor(mangaId: Long) : this(listOf(mangaId))
}

@Serializable
data class MigrationListRoute(
    val mangaIds: List<Long>,
    val extraSearchQuery: String?,
) : NavKey

@Serializable
data object SourcesFilterRoute : NavKey

@Serializable
data class SourcePreferencesRoute(val sourceId: Long) : NavKey

@Serializable
data object CategoryRoute : NavKey

@Serializable
data object DownloadQueueRoute : NavKey

@Serializable
data class NewUpdateRoute(
    val versionName: String,
    val changelogInfo: String,
    val releaseLink: String,
    val downloadLink: String,
) : NavKey

@Serializable
data object OnboardingRoute : NavKey

@Serializable
data object StatsRoute : NavKey

@Serializable
data object SupportUsRoute : NavKey

@Serializable
data object AboutRoute : NavKey

@Serializable
data object AppLanguageRoute : NavKey

@Serializable
data object BackupSchemaRoute : NavKey {
    const val TITLE = "Backup file schema"
}

@Serializable
data object ClearDatabaseRoute : NavKey

@Serializable
data object CreateBackupRoute : NavKey

@Serializable
data object DebugInfoRoute : NavKey

@Serializable
data object ExtensionStoresRoute : NavKey

@Serializable
data object OpenSourceLicensesRoute : NavKey

@Serializable
data class RestoreBackupRoute(val uri: String) : NavKey

@Serializable
data object SettingsSearchRoute : NavKey

@Serializable
data object WorkerInfoRoute : NavKey {
    const val TITLE = "Worker info"
}

@Serializable
data object BulkLinkTrackersRoute : NavKey
