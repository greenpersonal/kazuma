package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.components.BrowseSourceLoadingItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.library.components.CommonMangaItemDefaults
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.Chart
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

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
        val refresh = entries.loadState.refresh
        if (entries.itemCount == 0) {
            when (refresh) {
                is LoadState.Loading -> LoadingScreen(Modifier.padding(contentPadding))
                is LoadState.Error -> EmptyScreen(
                    message = refresh.error.message ?: stringResource(MR.strings.unknown_error),
                    modifier = Modifier.padding(contentPadding),
                    actions = listOf(
                        EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, entries::retry),
                    ),
                )
                is LoadState.NotLoading -> EmptyScreen(
                    stringRes = MR.strings.no_results_found,
                    modifier = Modifier.padding(contentPadding),
                )
            }
            return@Scaffold
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(128.dp),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridVerticalSpacer),
            horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
        ) {
            items(count = entries.itemCount) { index ->
                val entry = entries[index] ?: return@items
                val open = { navigator.push(DiscoverMangaRoute(entry.remoteId, chart.tracker.name)) }
                MangaComfortableGridItem(
                    title = entry.title,
                    coverData = entry.toMangaCover(),
                    onClick = open,
                    onLongClick = open,
                )
            }
            when (entries.loadState.append) {
                is LoadState.Loading -> item(span = { GridItemSpan(maxLineSpan) }) { BrowseSourceLoadingItem() }
                is LoadState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = entries::retry, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(MR.strings.action_retry))
                    }
                }
                is LoadState.NotLoading -> Unit
            }
        }
    }
}
