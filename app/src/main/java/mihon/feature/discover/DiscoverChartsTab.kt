package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.components.GlobalSearchErrorResultItem
import eu.kanade.presentation.browse.components.GlobalSearchLoadingResultItem
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverChartRoute
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.ChartType
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.service.LibraryMatcher
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** Lists from the trackers, for looking around without the reader's taste coming into it. */
@Composable
internal fun discoverChartsTab(searchAction: AppBar.Action): TabContent {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DiscoverChartsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isFiltering by remember { mutableStateOf(false) }

    return TabContent(
        titleRes = MR.strings.discover_charts,
        actions = listOf(
            searchAction,
            filterAction(isFiltered = state.filter.isActive, onClick = { isFiltering = true }),
        ),
        content = { contentPadding, snackbarHostState ->
            val library by viewModel.library.collectAsStateWithLifecycle(initialValue = null)
            val discoverViewModel = metroViewModel<DiscoverViewModel>()
            val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
            var preview by remember { mutableStateOf<SeriesPreview?>(null) }
            tachiyomi.presentation.core.components.material.PullRefresh(
                refreshing = false,
                enabled = true,
                onRefresh = viewModel::refresh,
            ) {
                DiscoverChartsContent(
                    state = state,
                    contentPadding = contentPadding,
                    library = library,
                    onShuffle = viewModel::shuffle,
                    onShowChart = viewModel::load,
                    onClickChart = {
                        navigator.push(DiscoverChartRoute(it.type.name, it.randomSeed))
                    },
                    onClickEntry = { navigator.push(DiscoverMangaRoute(it.remoteId, state.filter.tracker.name)) },
                    onLongClickEntry = { preview = SeriesPreview(state.filter.tracker, it.remoteId) },
                )
            }
            if (isFiltering) {
                ChartFilterSheet(
                    filter = state.filter,
                    allowedRatings = state.allowedRatings,
                    trackers = viewModel.trackers,
                    seriesTypes = listOf(null) + SeriesType.entries,
                    onChange = viewModel::setFilter,
                    onDismissRequest = { isFiltering = false },
                )
            }
            preview?.let {
                SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
            }
        },
    )
}

@Composable
private fun DiscoverChartsContent(
    library: LibraryMatcher?,
    state: DiscoverChartsViewModel.State,
    contentPadding: PaddingValues,
    onShuffle: () -> Unit,
    onShowChart: (Chart) -> Unit,
    onClickChart: (Chart) -> Unit,
    onClickEntry: (ChartEntry) -> Unit,
    onLongClickEntry: (ChartEntry) -> Unit,
) {
    LazyColumn(contentPadding = contentPadding) {
        items(
            items = state.charts,
            key = { it.type },
        ) { chart ->
            LaunchedEffect(chart) { onShowChart(chart) }
            GlobalSearchResultItem(
                title = stringResource(chart.type.titleRes),
                subtitle = stringResource(chart.summaryRes),
                onClick = { onClickChart(chart) },
                actions = {
                    if (chart.type == ChartType.Random) {
                        IconButton(onClick = onShuffle) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Refresh,
                                contentDescription = stringResource(MR.strings.action_webview_refresh),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
            ) {
                when (val result = state.results[chart]) {
                    null -> GlobalSearchLoadingResultItem()
                    is DiscoverChartsViewModel.Result.Failed -> GlobalSearchErrorResultItem(result.error.message)
                    is DiscoverChartsViewModel.Result.Success -> EntryRow(
                        entries = result.entries,
                        library = library,
                        tracker = state.filter.tracker,
                        onClickEntry = onClickEntry,
                        onLongClickEntry = onLongClickEntry,
                    )
                }
            }
        }
        item(key = "credit") {
            Text(
                text = stringResource(MR.strings.discover_chart_credit, state.filter.tracker.name),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.padding.medium),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun EntryRow(
    library: LibraryMatcher?,
    tracker: MangaTracker,
    entries: List<ChartEntry>,
    onClickEntry: (ChartEntry) -> Unit,
    onLongClickEntry: (ChartEntry) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
    ) {
        items(entries.distinctBy { it.remoteId }, key = { "$tracker-${it.remoteId}" }) { entry ->
            Box(modifier = Modifier.width(96.dp)) {
                MangaComfortableGridItem(
                    title = entry.title,
                    titleMaxLines = 3,
                    coverData = entry.toMangaCover(),
                    coverBadgeStart = {
                        InLibraryBadge(enabled = remember(library, entry) { library?.has(tracker, entry) == true })
                    },
                    onClick = { onClickEntry(entry) },
                    onLongClick = { onLongClickEntry(entry) },
                )
            }
        }
    }
}

internal fun ChartEntry.toMangaCover(): MangaCover {
    return Manga.create().copy(thumbnailUrl = coverUrl).asMangaCover()
}

internal val ChartType.titleRes: StringResource
    get() = when (this) {
        ChartType.Trending -> MR.strings.discover_chart_trending
        ChartType.Popular -> MR.strings.discover_chart_popular
        ChartType.TopRated -> MR.strings.discover_chart_top_rated
        ChartType.New -> MR.strings.discover_chart_new
        ChartType.Random -> MR.strings.action_sort_random
    }

private val Chart.summaryRes: StringResource
    get() = when (type) {
        ChartType.Trending -> MR.strings.discover_chart_trending_summary
        ChartType.Popular -> if (tracker == MangaTracker.MangaUpdates) {
            MR.strings.discover_chart_popular_year_summary
        } else {
            MR.strings.discover_chart_popular_summary
        }
        ChartType.TopRated -> MR.strings.discover_chart_top_rated_summary
        ChartType.New -> if (tracker == MangaTracker.MangaUpdates) {
            MR.strings.discover_chart_added_summary
        } else {
            MR.strings.discover_chart_new_summary
        }
        ChartType.Random -> MR.strings.discover_chart_random_summary
    }

internal val SeriesType?.titleRes: StringResource
    get() = when (this) {
        null -> MR.strings.all
        SeriesType.Manga -> MR.strings.discover_type_manga
        SeriesType.Manhwa -> MR.strings.discover_type_manhwa
        SeriesType.Manhua -> MR.strings.discover_type_manhua
    }
