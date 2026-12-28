package mihon.feature.discover

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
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
internal fun discoverChartsTab(): TabContent {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DiscoverChartsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    return TabContent(
        titleRes = MR.strings.discover_charts,
        actions = listOf(
            AppBar.Action(
                title = stringResource(MR.strings.action_webview_refresh),
                icon = MaterialSymbols.Rounded.Refresh,
                onClick = viewModel::refresh,
            ),
        ),
        content = { contentPadding, snackbarHostState ->
            val discoverViewModel = metroViewModel<DiscoverViewModel>()
            val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
            var preview by remember { mutableStateOf<SeriesPreview?>(null) }
            DiscoverChartsContent(
                state = state,
                contentPadding = contentPadding,
                onSelectTracker = viewModel::setTracker,
                onSelectSeriesType = viewModel::setSeriesType,
                onShowChart = viewModel::load,
                onClickChart = {
                    navigator.push(
                        DiscoverChartRoute(it.tracker.name, it.type.name, it.seriesType?.name, it.randomSeed),
                    )
                },
                onClickEntry = { navigator.push(DiscoverMangaRoute(it.remoteId, state.tracker.name)) },
                onLongClickEntry = { preview = SeriesPreview(state.tracker, it.remoteId) },
            )
            preview?.let {
                SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
            }
        },
    )
}

@Composable
private fun DiscoverChartsContent(
    state: DiscoverChartsViewModel.State,
    contentPadding: PaddingValues,
    onSelectTracker: (MangaTracker) -> Unit,
    onSelectSeriesType: (SeriesType?) -> Unit,
    onShowChart: (Chart) -> Unit,
    onClickChart: (Chart) -> Unit,
    onClickEntry: (ChartEntry) -> Unit,
    onLongClickEntry: (ChartEntry) -> Unit,
) {
    LazyColumn(contentPadding = contentPadding) {
        item(key = "filters") {
            Column(modifier = Modifier.padding(vertical = MaterialTheme.padding.small)) {
                ChipRow(
                    options = state.trackers,
                    selected = state.tracker,
                    label = { it.name },
                    onSelect = onSelectTracker,
                )
                ChipRow(
                    options = listOf(null) + SeriesType.entries,
                    selected = state.seriesType,
                    label = { stringResource(it.titleRes) },
                    onSelect = onSelectSeriesType,
                )
            }
        }
        items(
            items = state.charts,
            key = { it.type },
        ) { chart ->
            LaunchedEffect(chart) { onShowChart(chart) }
            GlobalSearchResultItem(
                title = stringResource(chart.type.titleRes),
                subtitle = stringResource(chart.summaryRes),
                onClick = { onClickChart(chart) },
            ) {
                when (val result = state.results[chart]) {
                    null -> GlobalSearchLoadingResultItem()
                    is DiscoverChartsViewModel.Result.Failed -> GlobalSearchErrorResultItem(result.error.message)
                    is DiscoverChartsViewModel.Result.Success -> EntryRow(
                        entries = result.entries,
                        onClickEntry = onClickEntry,
                        onLongClickEntry = onLongClickEntry,
                    )
                }
            }
        }
        item(key = "credit") {
            Text(
                text = stringResource(MR.strings.discover_chart_credit, state.tracker.name),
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
internal fun <T> ChipRow(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(text = label(option)) },
            )
        }
    }
}

@Composable
private fun EntryRow(
    entries: List<ChartEntry>,
    onClickEntry: (ChartEntry) -> Unit,
    onLongClickEntry: (ChartEntry) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
    ) {
        items(entries) { entry ->
            Box(modifier = Modifier.width(96.dp)) {
                MangaComfortableGridItem(
                    title = entry.title,
                    titleMaxLines = 3,
                    coverData = entry.toMangaCover(),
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
