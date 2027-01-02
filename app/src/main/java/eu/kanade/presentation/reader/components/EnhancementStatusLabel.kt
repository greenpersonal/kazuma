package eu.kanade.presentation.reader.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.enhancement.EnhancementStatus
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
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small, color = containerColor) {
        Text(
            text = if (showsOriginal) stringResource(MR.strings.enhancement_showing_original) else status.text(),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = MaterialTheme.padding.small, vertical = 4.dp),
        )
    }
}

@Composable
fun EnhancementStatus.text(): String = when (this) {
    EnhancementStatus.Waiting -> stringResource(MR.strings.enhancement_waiting)
    EnhancementStatus.Working -> stringResource(MR.strings.enhancement_working)
    EnhancementStatus.Retrying -> stringResource(MR.strings.enhancement_retrying)
    EnhancementStatus.Failed -> stringResource(MR.strings.enhancement_failed)
    is EnhancementStatus.Paused -> stringResource(reason.titleRes)
    is EnhancementStatus.Skipped -> stringResource(reason.titleRes)
    is EnhancementStatus.Enhanced -> stringResource(MR.strings.enhancement_done, stringResource(mode.titleRes))
}
