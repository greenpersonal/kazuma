package eu.kanade.presentation.reader.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.appbars.compareTitle
import eu.kanade.presentation.reader.appbars.rememberComparison
import eu.kanade.tachiyomi.ui.reader.enhancement.EnhancementStatus
import mihon.core.enhancement.ImageEnhancementEngine.Step
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Tells how enhancing the current page is going, or that it's shown as it was with [showsOriginal].
 */
@Composable
fun EnhancementStatusLabel(
    status: EnhancementStatus,
    showsOriginal: Boolean,
    onShowOriginal: (Boolean) -> Unit,
    onEnhance: () -> Unit,
    showHint: Boolean,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    val action = if (status is EnhancementStatus.Enhanced) {
        val comparison = rememberComparison(showsOriginal, onShowOriginal)
        Modifier.clickable(
            interactionSource = comparison.source,
            indication = androidx.compose.foundation.LocalIndication.current,
            onClickLabel = stringResource(compareTitle(showsOriginal)),
            onClick = comparison.onClick,
        )
    } else if (status is EnhancementStatus.Skipped && status.canOverride) {
        Modifier.clickable(onClick = onEnhance)
    } else {
        Modifier
    }
    Surface(modifier = modifier.then(action), shape = MaterialTheme.shapes.small, color = containerColor) {
        Column {
            Text(
                text = when {
                    status is EnhancementStatus.Enhanced && showHint && !showsOriginal ->
                        status.text() + " · " + stringResource(MR.strings.enhancement_compare_hint)
                    status is EnhancementStatus.Enhanced -> status.text() + "  ⇄"
                    status is EnhancementStatus.Skipped && status.canOverride ->
                        status.text() + " · " + stringResource(MR.strings.enhancement_override)
                    else -> status.text()
                },
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = MaterialTheme.padding.small, vertical = 4.dp),
            )
            if (status is EnhancementStatus.Progress) LinearProgressIndicator(progress = { status.fraction })
        }
    }
}

@Composable
fun EnhancementStatus.text(): String = when (this) {
    EnhancementStatus.Waiting -> stringResource(MR.strings.enhancement_waiting)
    EnhancementStatus.Working, is EnhancementStatus.Progress -> stringResource(MR.strings.enhancement_working)
    EnhancementStatus.Retrying -> stringResource(MR.strings.enhancement_retrying)
    EnhancementStatus.Failed -> stringResource(MR.strings.enhancement_failed)
    is EnhancementStatus.Paused -> stringResource(reason.titleRes)
    is EnhancementStatus.Skipped -> stringResource(reason.titleRes)
    is EnhancementStatus.Enhanced -> if (original) {
        stringResource(MR.strings.enhancement_showing_original)
    } else {
        val operation = when (step) {
            Step.CLEAN -> MR.strings.enhancement_clean
            Step.UPSCALE -> MR.strings.enhancement_upscale
            Step.CLEAN_AND_UPSCALE -> MR.strings.enhancement_clean_upscale
            Step.REDRAW, Step.REDRAW_BLACK_AND_WHITE -> MR.strings.enhancement_redraw
        }
        stringResource(MR.strings.enhancement_done, stringResource(operation))
    }
}
