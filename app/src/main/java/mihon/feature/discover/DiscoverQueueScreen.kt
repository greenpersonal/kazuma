package mihon.feature.discover

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import kotlinx.coroutines.launch
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowForward
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

/** Goes through the picks one at a time, where giving feedback brings up the next one. */
@Composable
fun DiscoverQueueScreen() {
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val feedbackHandler = rememberDiscoverFeedbackHandler(viewModel, snackbarHostState)

    val retry = rememberExpansionRetry(viewModel, state, enabled = true)
    val picks = remember(state.rows) { state.rows.orEmpty().flatMap { it.picks } }
    // The last page says that there are no more
    val pagerState = rememberPagerState { picks.size + 1 }

    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.discover_queue),
                subtitle = if (pagerState.currentPage < picks.size) {
                    stringResource(MR.strings.discover_queue_position, pagerState.currentPage + 1, picks.size)
                } else {
                    null
                },
                navigateUp = navigator::pop,
                actions = {
                    if (pagerState.currentPage < picks.size) {
                        AppBarActions(
                            listOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.discover_queue_next),
                                    icon = MaterialSymbols.AutoMirroredRounded.ArrowForward,
                                    onClick = {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                    },
                                ),
                            ),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        if (state.isLoading) {
            LoadingScreen(Modifier.padding(contentPadding))
            return@Scaffold
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .padding(top = contentPadding.calculateTopPadding())
                .fillMaxSize(),
            key = { picks.getOrNull(it)?.series?.id ?: -1L },
            verticalAlignment = Alignment.Top,
        ) { page ->
            val pick = picks.getOrNull(page)
            if (pick == null) {
                if (state.expanding || state.expansionFailed) {
                    ExpansionStatus(state.expansionFailed, retry)
                } else {
                    EmptyScreen(stringRes = MR.strings.discover_queue_end)
                }
                return@HorizontalPager
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .onSeen { viewModel.onPickSeen(pick.series.id) },
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            ) {
                item {
                    SeriesDetails(
                        series = pick.series,
                        pick = pick,
                        appBarPadding = 0.dp,
                        expandDescription = true,
                        onGlobalSearch = { navigator.browseTerm(pick.series, it) },
                        onFeedback = { feedbackHandler.give(pick.series, it) },
                        onOpen = { navigator.push(DiscoverMangaRoute(pick.series.id)) },
                    )
                }
            }
        }
    }
}
