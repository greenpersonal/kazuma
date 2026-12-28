package mihon.feature.discover

import androidx.compose.runtime.Composable
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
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
    ) { contentPadding ->
        ChartEntryGrid(
            entries = entries,
            contentPadding = contentPadding,
            onClickEntry = { navigator.push(DiscoverMangaRoute(it.remoteId, chart.tracker.name)) },
        )
    }
}
