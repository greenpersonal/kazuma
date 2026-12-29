package eu.kanade.presentation.more.settings.screen

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.authenticate
import kotlinx.coroutines.launch
import kotlinx.datetime.toJavaLocalDate
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.core.navigation.ExtensionStoresRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.repository.OfflineCatalogueRepository
import mihon.domain.extension.model.ContentWarning
import mihon.feature.discover.CatalogueDownloadWorker
import mihon.feature.discover.formatCount
import mihon.feature.discover.titleRes
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Serializable
data object SettingsBrowseScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.label_sources

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val navigator = LocalNavigator.current

        val sourcePreferences = remember { context.appGraph.sourcePreferences }
        val discoverPreferences = remember { context.appGraph.discoverPreferences }
        val getExtensionStoreCountAsFlow = remember { context.appGraph.getExtensionStoreCountAsFlow }

        val scope = rememberCoroutineScope()
        val offlineCatalogue = remember { context.appGraph.offlineCatalogueRepository }
        val deleting = remember { androidx.compose.runtime.mutableStateOf(false) }
        if (deleting.value) {
            mihon.feature.discover.ConfirmRemoval(
                stringResource(MR.strings.discover_download_delete),
                { deleting.value = false },
            ) { scope.launch { offlineCatalogue.delete() } }
        }
        val catalogue by offlineCatalogue.info.collectAsState()
        val catalogueProgress by remember { CatalogueDownloadWorker.progressFlow(context) }.collectAsState(null)

        val reposCount by getExtensionStoreCountAsFlow().collectAsState(0)

        return listOf(
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.label_sources),
                preferenceItems = listOf(
                    Preference.PreferenceItem.SwitchPreference(
                        preference = sourcePreferences.hideInLibraryItems,
                        title = stringResource(MR.strings.pref_hide_in_library_items),
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.extensionStores),
                        subtitle = pluralStringResource(MR.plurals.num_repos, reposCount.toInt(), reposCount),
                        onClick = {
                            navigator.push(ExtensionStoresRoute)
                        },
                    ),
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.label_discover),
                preferenceItems = listOf(
                    Preference.PreferenceItem.MultiSelectListPreference(
                        preference = discoverPreferences.contentRatings,
                        entries = SeriesContentRating.entries.associateWith { stringResource(it.titleRes) },
                        title = stringResource(MR.strings.pref_discover_content_ratings),
                        subtitleProvider = { value, entries ->
                            entries.filterKeys { it in value }.values.joinToString()
                                .ifEmpty { stringResource(MR.strings.none) }
                        },
                        onValueChanged = { newValue ->
                            val added = newValue - discoverPreferences.contentRatings.get()
                            if (added.any { it.isAdult }) {
                                (context as FragmentActivity).authenticate(
                                    title = context.stringResource(MR.strings.pref_discover_content_ratings),
                                )
                            } else {
                                true
                            }
                        },
                    ),
                    Preference.PreferenceItem.InfoPreference(
                        stringResource(MR.strings.pref_discover_content_ratings_info),
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.discover_download_title),
                        subtitle = catalogueStatus(catalogue, catalogueProgress),
                        onClick = {
                            if (catalogueProgress == null) {
                                CatalogueDownloadWorker.start(context)
                            } else {
                                CatalogueDownloadWorker.stop(context)
                            }
                        },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.discover_download_delete),
                        visible = catalogue != null && catalogueProgress == null,
                        onClick = { deleting.value = true },
                    ),
                    Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.discover_download_credit)),
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.pref_category_extensions),
                preferenceItems = listOf(
                    Preference.PreferenceItem.MultiSelectListPreference(
                        preference = sourcePreferences.enabledContentWarnings,
                        entries = mapOf(
                            ContentWarning.SAFE to stringResource(MR.strings.ext_content_warning_safe),
                            ContentWarning.MIXED to stringResource(MR.strings.ext_content_warning_mixed),
                            ContentWarning.NSFW to stringResource(MR.strings.ext_content_warning_nsfw),
                        ),
                        title = stringResource(MR.strings.pref_allowed_content_warnings),
                        subtitleProvider = { value, entries ->
                            remember(value, entries) {
                                entries.filterKeys { it in value }.values.joinToString()
                            }
                                .takeUnless { it.isBlank() }
                                ?: stringResource(MR.strings.none)
                        },
                        onValueChanged = { newValue ->
                            val added = newValue - sourcePreferences.enabledContentWarnings.get()
                            if (added.any { it != ContentWarning.SAFE }) {
                                (context as FragmentActivity).authenticate(
                                    title = context.stringResource(MR.strings.pref_allowed_content_warnings),
                                )
                            } else {
                                true
                            }
                        },
                    ),
                    Preference.PreferenceItem.ListPreference(
                        preference = sourcePreferences.maxContentRating,
                        entries = mapOf(
                            ContentRating.Everyone to stringResource(MR.strings.content_rating_everyone),
                            ContentRating.Teen to stringResource(MR.strings.content_rating_teen),
                            ContentRating.Mature to stringResource(MR.strings.content_rating_mature),
                            ContentRating.Adults to stringResource(MR.strings.content_rating_adults),
                        ),
                        title = stringResource(MR.strings.pref_max_content_rating),
                        onValueChanged = { newValue ->
                            if (newValue > sourcePreferences.maxContentRating.get()) {
                                (context as FragmentActivity).authenticate(
                                    title = context.stringResource(MR.strings.pref_max_content_rating),
                                )
                            } else {
                                true
                            }
                        },
                    ),
                    Preference.PreferenceItem.SwitchPreference(
                        preference = sourcePreferences.applyContentWarningsToInstalled,
                        title = stringResource(MR.strings.pref_apply_content_warnings_to_installed),
                        subtitle = stringResource(MR.strings.pref_apply_content_warnings_to_installed_summary),
                        onValueChanged = { newValue ->
                            if (newValue) {
                                true
                            } else {
                                (context as FragmentActivity).authenticate(
                                    title = context.stringResource(
                                        MR.strings.pref_apply_content_warnings_to_installed,
                                    ),
                                )
                            }
                        },
                    ),
                    Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.content_warnings_info)),
                ),
            ),
        )
    }

    @Composable
    private fun catalogueStatus(
        catalogue: OfflineCatalogueRepository.Info?,
        progress: CatalogueDownloadWorker.Progress?,
    ): String {
        val context = LocalContext.current
        return when {
            progress != null -> stringResource(
                MR.strings.discover_download_progress,
                stringResource(progress.step.titleRes),
                progress.percent,
            )
            catalogue != null -> stringResource(
                MR.strings.discover_download_done,
                formatCount(catalogue.seriesCount),
                catalogue.date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                Formatter.formatShortFileSize(context, catalogue.size),
            )
            else -> stringResource(
                MR.strings.discover_download_offer,
                Formatter.formatShortFileSize(context, OfflineCatalogueRepository.DOWNLOAD_SIZE),
            )
        }
    }
}
