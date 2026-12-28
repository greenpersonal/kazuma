package mihon.feature.discover

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.launch
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

@Composable
fun DiscoverTab() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val giveFeedback: (CatalogueSeries, DiscoverFeedback) -> Unit = { series, feedback ->
        viewModel.setFeedback(series.id, feedback)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val message = when (feedback) {
                DiscoverFeedback.NotForMe -> MR.strings.discover_feedback_not_for_me
                DiscoverFeedback.AlreadyRead -> MR.strings.discover_feedback_already_read
            }
            val result = snackbarHostState.showSnackbar(
                message = context.stringResource(message, series.title),
                actionLabel = context.stringResource(MR.strings.discover_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.undoFeedback(series.id)
        }
    }

    DiscoverScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onRefresh = viewModel::refresh,
        onClickPick = { navigator.push(DiscoverMangaRoute(it.series.id)) },
        onFeedback = giveFeedback,
    )

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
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
