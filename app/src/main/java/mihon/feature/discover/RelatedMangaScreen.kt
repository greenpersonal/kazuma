package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.library.components.CommonMangaItemDefaults
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ListGroupHeader
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

/** Everything that goes with a manga, by why it does. */
@Composable
fun RelatedMangaScreen(mangaId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<RelatedMangaViewModel, RelatedMangaViewModel.Factory> {
        create(mangaId = mangaId, isComplete = true)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val discoverViewModel = metroViewModel<DiscoverViewModel>()
    val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
    var preview by remember { mutableStateOf<SeriesPreview?>(null) }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.related_manga),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        if (state.isLoading) {
            LoadingScreen(Modifier.padding(contentPadding))
            return@Scaffold
        }
        if (state.isEmpty) {
            EmptyScreen(
                stringRes = if (state.hasFailed) MR.strings.related_failed else MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
                actions = listOf(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, viewModel::load),
                )
                    .filter { state.hasFailed },
            )
            return@Scaffold
        }

        val itemContent: @Composable (RelatedItem) -> Unit = { item ->
            RelatedMangaItem(
                item = item,
                onClick = { navigator.open(item) },
                onLongClick = {
                    when (item) {
                        is RelatedItem.InCatalogue -> {
                            preview = SeriesPreview(MangaTracker.MangaBaka, item.series.id, item.series)
                        }
                        is RelatedItem.OnSource -> navigator.open(item)
                    }
                },
            )
        }
        val sameSeriesTitle = stringResource(MR.strings.related_same_series)
        val recommendedTitle = stringResource(MR.strings.related_recommended)
        val sourceTitle = stringResource(MR.strings.related_from_source, state.sourceName)
        val creatorsTitle = stringResource(MR.strings.related_by_creators, state.creators.joinToString())
        LazyVerticalGrid(
            columns = GridCells.Adaptive(COLUMN_WIDTH),
            contentPadding = contentPadding + PaddingValues(CommonMangaItemDefaults.GridHorizontalSpacer * 2),
            verticalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridVerticalSpacer),
            horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
        ) {
            section(sameSeriesTitle, state.sameSeries, itemContent)
            section(recommendedTitle, state.recommended, itemContent)
            section(sourceTitle, state.fromSource, itemContent)
            section(creatorsTitle, state.byCreators, itemContent)
        }
    }

    preview?.let {
        SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
    }
}

private fun LazyGridScope.section(
    title: String,
    items: List<RelatedItem>,
    itemContent: @Composable (RelatedItem) -> Unit,
) {
    if (items.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }) { ListGroupHeader(text = title) }
    items(items) { itemContent(it) }
}
