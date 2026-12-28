package mihon.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import eu.kanade.presentation.components.TabContent
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.SeriesType
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** Everything in the catalogue, whether or not it fits the reader's taste. */
@Composable
internal fun discoverCatalogueTab(viewModel: DiscoverCatalogueViewModel): TabContent {
    return TabContent(
        titleRes = MR.strings.discover_catalogue,
        searchEnabled = true,
        content = { contentPadding, _ -> DiscoverCatalogueContent(viewModel, contentPadding) },
    )
}

@Composable
private fun DiscoverCatalogueContent(
    viewModel: DiscoverCatalogueViewModel,
    contentPadding: PaddingValues,
) {
    val navigator = LocalNavigator.current
    val searchText by viewModel.searchText.collectAsStateWithLifecycle()
    val seriesType by viewModel.seriesType.collectAsStateWithLifecycle()

    BackHandler(enabled = searchText != null) { viewModel.search(null) }

    Column {
        ChipRow(
            options = listOf(null) + SeriesType.entries,
            selected = seriesType,
            label = { stringResource(it.titleRes) },
            onSelect = viewModel::setSeriesType,
            modifier = Modifier.padding(top = MaterialTheme.padding.small),
        )
        Text(
            text = stringResource(
                if (searchText.isNullOrBlank()) {
                    MR.strings.discover_catalogue_credit
                } else {
                    MR.strings.discover_catalogue_results
                },
            ),
            modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChartEntryGrid(
            entries = viewModel.entries.collectAsLazyPagingItems(),
            contentPadding = contentPadding,
            onClickEntry = { navigator.push(DiscoverMangaRoute(it.remoteId)) },
        )
    }
}
