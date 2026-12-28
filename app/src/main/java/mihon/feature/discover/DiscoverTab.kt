package mihon.feature.discover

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
import eu.kanade.tachiyomi.ui.main.MainActivity
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.DiscoverRowRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.DiscoverPick
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

@Composable
fun DiscoverTab() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val feedbackHandler = rememberDiscoverFeedbackHandler(viewModel, snackbarHostState)
    var pickInSheet by remember { mutableStateOf<DiscoverPick?>(null) }

    DiscoverScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onRefresh = viewModel::refresh,
        onClickPick = { navigator.push(DiscoverMangaRoute(it.series.id)) },
        onLongClickPick = { pickInSheet = it },
        onClickRow = { navigator.push(DiscoverRowRoute(it.type.name, it.seedTitle)) },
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
