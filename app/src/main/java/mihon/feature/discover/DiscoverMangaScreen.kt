package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.ResultEffect
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen

/**
 * The page of a series in the catalogue, which turns into the usual manga page once it's found on a source.
 */
@Composable
fun DiscoverMangaScreen(tracker: MangaTracker, remoteId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<DiscoverMangaViewModel, DiscoverMangaViewModel.Factory> {
        create(tracker, remoteId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selectionKey = "discover-source-${tracker.name}-$remoteId"
    val series = state.series
    val openSourcePicker: (CatalogueSeries) -> Unit = {
        navigator.push(GlobalSearchRoute(searchQuery = it.title, mangaSelectionResultKey = selectionKey))
    }
    ResultEffect<Long>(resultKey = selectionKey) { viewModel.choose(it) }

    LaunchedEffect(state.sourcePickerRequested, navigator.current) {
        if (state.sourcePickerRequested && series != null &&
            navigator.current == DiscoverMangaRoute(remoteId, tracker.name)
        ) {
            viewModel.sourcePickerOpened()
            openSourcePicker(series)
        }
    }

    val mangaId = state.mangaId
    if (mangaId != null) {
        MangaScreen(
            mangaId = mangaId,
            fromSource = true,
            onWrongMangaOrSource = {
                viewModel.prepareRematch(it)
                openSourcePicker(it)
            },
        )
        return
    }

    val messages = remember { SnackbarHostState() }
    val feedback = rememberDiscoverFeedbackHandler(metroViewModel<DiscoverViewModel>(), messages)
    Scaffold(
        snackbarHost = { SnackbarHost(messages) },
        topBar = {
            AppBar(
                title = null,
                backgroundColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                navigateUp = navigator::pop,
            )
        },
    ) { contentPadding ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            series == null -> EmptyScreen(
                stringRes = MR.strings.discover_series_failed,
                actions = listOf(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, viewModel::load),
                ),
                modifier = Modifier.padding(contentPadding),
            )
            else -> SeriesPage(
                state = state,
                series = series,
                contentPadding = contentPadding,
                onSearchSources = { openSourcePicker(series) },
                onGlobalSearch = { navigator.browseTerm(series, it) },
                onFeedback = { feedback.give(series, it) },
            )
        }
    }
}

@Composable
private fun SeriesPage(
    state: DiscoverMangaViewModel.State,
    series: CatalogueSeries,
    contentPadding: PaddingValues,
    onSearchSources: () -> Unit,
    onGlobalSearch: (String) -> Unit,
    onFeedback: (DiscoverFeedback) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    LazyColumn(
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding() + MaterialTheme.padding.medium,
        ),
    ) {
        item(key = "details") {
            SeriesDetails(
                series = series,
                pick = state.pick,
                appBarPadding = contentPadding.calculateTopPadding(),
                expandDescription = false,
                onGlobalSearch = onGlobalSearch,
                onFeedback = onFeedback,
            )
        }
        item(key = "sources") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                if (state.isSearching) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                    ) {
                        Text(
                            text = stringResource(MR.strings.discover_finding_source),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                } else {
                    Text(
                        text = stringResource(MR.strings.discover_no_source),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedButton(onClick = onSearchSources) {
                        Text(stringResource(MR.strings.discover_search_sources))
                    }
                }
            }
        }
    }
}
