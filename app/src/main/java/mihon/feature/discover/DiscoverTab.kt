package mihon.feature.discover

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.launch
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.DiscoverMoodRoute
import mihon.core.navigation.DiscoverQueueRoute
import mihon.core.navigation.DiscoverRowRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.DiscoverPick
import mihon.icons.custommaterialsymbols.CustomMaterialSymbols
import mihon.icons.custommaterialsymbols.rounded.CardCarousel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DiscoverTab() {
    val context = LocalContext.current
    // Hoisted for the catalogue's search bar
    val catalogueViewModel = metroViewModel<DiscoverCatalogueViewModel>()
    val catalogueState by catalogueViewModel.state.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pager = androidx.compose.foundation.pager.rememberPagerState { 3 }
    androidx.navigation3.runtime.result.ResultEffect<Unit>(
        resultKey = eu.kanade.tachiyomi.ui.home.TopLevelRoute.Discover.reselectEventKey,
    ) {
        catalogueViewModel.search(null)
        scope.launch { pager.animateScrollToPage(0) }
    }
    // It's the catalogue that's searched, wherever the reader starts
    val searchAction = AppBar.Action(
        title = stringResource(MR.strings.action_search),
        icon = MaterialSymbols.Rounded.Search,
        onClick = {
            if (catalogueState.searchText == null) catalogueViewModel.search("")
            scope.launch { pager.animateScrollToPage(CATALOGUE_PAGE) }
        },
    )
    TabbedScreen(
        state = pager,
        titleRes = MR.strings.label_discover,
        tabs = listOf(
            discoverForYouTab(searchAction),
            discoverCatalogueTab(catalogueViewModel, searchAction),
            discoverChartsTab(searchAction),
        ),
        searchPlaceholder = stringResource(MR.strings.discover_search_hint),
        searchQuery = catalogueState.searchText,
        onChangeSearchQuery = catalogueViewModel::search,
    )

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
    }
}

@Composable
private fun discoverForYouTab(searchAction: AppBar.Action): TabContent {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isFiltering by remember { mutableStateOf(false) }

    return TabContent(
        titleRes = MR.strings.discover_for_you,
        leadingAction = AppBar.Action(
            title = stringResource(MR.strings.discover_queue),
            icon = CustomMaterialSymbols.Rounded.CardCarousel,
            onClick = { navigator.push(DiscoverQueueRoute) },
        )
            .takeIf { !state.rows.isNullOrEmpty() },
        actions = listOf(
            searchAction,
            filterAction(isFiltered = state.filter.isActive, onClick = { isFiltering = true }),
        ),
        content = { contentPadding, snackbarHostState ->
            val retry = rememberExpansionRetry(viewModel, state, enabled = !isFiltering)
            ForYouContent(viewModel, state, contentPadding, snackbarHostState, retry)
            if (isFiltering) {
                PickFilterSheet(
                    state = state,
                    // A pick is only in one row
                    count = state.rows.orEmpty().sumOf { it.picks.size },
                    onChange = viewModel::setFilter,
                    onDismissRequest = { isFiltering = false },
                )
            }
        },
    )
}

@Composable
internal fun rememberExpansionRetry(
    viewModel: DiscoverViewModel,
    state: DiscoverViewModel.State,
    enabled: Boolean,
): () -> Unit {
    val request = state.request.takeUnless { !enabled || state.refresh is DiscoverViewModel.Refresh.Running }
    var retry by remember(request) { mutableIntStateOf(0) }
    LaunchedEffect(request, retry) {
        if (request != null) viewModel.expand(request, retry > 0)
    }
    return { retry++ }
}

@Composable
private fun ForYouContent(
    viewModel: DiscoverViewModel,
    state: DiscoverViewModel.State,
    contentPadding: PaddingValues,
    snackbarHostState: SnackbarHostState,
    retry: () -> Unit,
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val feedbackHandler = rememberDiscoverFeedbackHandler(viewModel, snackbarHostState)
    var pickInSheet by remember { mutableStateOf<DiscoverPick?>(null) }

    DiscoverScreen(
        state = state,
        contentPadding = contentPadding,
        onRefresh = viewModel::refresh,
        onRetryExpansion = retry,
        onMood = { navigator.push(DiscoverMoodRoute) },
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

private const val CATALOGUE_PAGE = 1
