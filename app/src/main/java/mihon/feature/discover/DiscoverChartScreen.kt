package mihon.feature.discover

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.Chart
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

/** All of a chart, laid out like browsing a source. */
@Composable
fun DiscoverChartScreen(chart: Chart) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<DiscoverChartViewModel, DiscoverChartViewModel.Factory> { create(chart) }
    val entries = viewModel.entries.collectAsLazyPagingItems()
    val snackbarHostState = remember { SnackbarHostState() }
    val discoverViewModel = metroViewModel<DiscoverViewModel>()
    val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
    var preview by remember { mutableStateOf<SeriesPreview?>(null) }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(chart.type.titleRes),
                subtitle = listOfNotNull(
                    chart.tracker.name,
                    chart.seriesType?.let { stringResource(it.titleRes) },
                ).joinToString(" • "),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        PagedMangaGrid(entries, contentPadding) { entry ->
            MangaComfortableGridItem(
                title = entry.title,
                coverData = entry.toMangaCover(),
                onClick = { navigator.push(DiscoverMangaRoute(entry.remoteId, chart.tracker.name)) },
                onLongClick = { preview = SeriesPreview(chart.tracker, entry.remoteId) },
            )
        }
    }

    preview?.let {
        SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
    }
}
