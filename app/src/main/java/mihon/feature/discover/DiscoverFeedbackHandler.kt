package mihon.feature.discover

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/** Saves what the reader says about a pick, and offers to take it back. */
internal class DiscoverFeedbackHandler(
    private val viewModel: DiscoverViewModel,
    private val snackbarHostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val context: Context,
) {
    fun give(series: CatalogueSeries, feedback: DiscoverFeedback) {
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
}

@Composable
internal fun rememberDiscoverFeedbackHandler(
    viewModel: DiscoverViewModel,
    snackbarHostState: SnackbarHostState,
): DiscoverFeedbackHandler {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return remember(viewModel, snackbarHostState, scope, context) {
        DiscoverFeedbackHandler(viewModel, snackbarHostState, scope, context)
    }
}
