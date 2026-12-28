package mihon.feature.discover

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.components.TabbedScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.DiscoverQueueRoute
import mihon.core.navigation.DiscoverRowRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.DiscoverPick
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Explore
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DiscoverTab() {
    val context = LocalContext.current
    // Hoisted for the catalogue's search bar
    val catalogueViewModel = metroViewModel<DiscoverCatalogueViewModel>()
    val catalogueState by catalogueViewModel.state.collectAsStateWithLifecycle()
    TabbedScreen(
        titleRes = MR.strings.label_discover,
        tabs = listOf(discoverForYouTab(), discoverCatalogueTab(catalogueViewModel), discoverChartsTab()),
        searchQuery = catalogueState.searchText,
        onChangeSearchQuery = catalogueViewModel::search,
    )

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
    }
}

@Composable
private fun discoverForYouTab(): TabContent {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    return TabContent(
        titleRes = MR.strings.discover_for_you,
        actions = listOfNotNull(
            AppBar.Action(
                title = stringResource(MR.strings.discover_queue),
                icon = MaterialSymbols.Rounded.Explore,
                onClick = { navigator.push(DiscoverQueueRoute) },
            )
                .takeIf { !state.rows.isNullOrEmpty() },
            AppBar.Action(
                title = stringResource(MR.strings.action_webview_refresh),
                icon = MaterialSymbols.Rounded.Refresh,
                onClick = viewModel::refresh,
            ),
        ),
        content = { contentPadding, snackbarHostState ->
            ForYouContent(viewModel, state, contentPadding, snackbarHostState)
        },
    )
}

@Composable
private fun ForYouContent(
    viewModel: DiscoverViewModel,
    state: DiscoverViewModel.State,
    contentPadding: PaddingValues,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val feedbackHandler = rememberDiscoverFeedbackHandler(viewModel, snackbarHostState)
    var pickInSheet by remember { mutableStateOf<DiscoverPick?>(null) }

    DiscoverScreen(
        state = state,
        contentPadding = contentPadding,
        onRefresh = viewModel::refresh,
        onClickPick = { navigator.push(DiscoverMangaRoute(it.series.id)) },
        onLongClickPick = { pickInSheet = it },
        onClickRow = { navigator.push(DiscoverRowRoute(it.type.name, it.subject)) },
        onPickSeen = { viewModel.onPickSeen(it.series.id) },
    )

    pickInSheet?.let { pick ->
        DiscoverPickSheet(
            pick = pick,
            onDismissRequest = { pickInSheet = null },
            onFeedback = {
                pickInSheet = null
                feedbackHandler.give(pick.series, it)
            },
        )
    }

    LaunchedEffect(Unit) {
        viewModel.refreshIfOld()
    }

    val hasPicks = !state.rows.isNullOrEmpty()
    LaunchedEffect(state.refresh) {
        // Without any picks the failure takes up the screen instead
        if (state.refresh is DiscoverViewModel.Refresh.Failed && hasPicks) {
            val result = snackbarHostState.showSnackbar(
                message = context.stringResource(MR.strings.discover_refresh_failed),
                actionLabel = context.stringResource(MR.strings.action_retry),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.refresh()
        }
    }
}
