package eu.kanade.presentation.reader.appbars

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

@Composable
fun ReaderAutoScrollDialog(
    interval: Int,
    onIntervalChange: (Int) -> Unit,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedInterval by rememberSaveable { mutableIntStateOf(interval) }
    val range = ReaderPreferences.AUTO_SCROLL_INTERVALS
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MR.strings.pref_auto_scroll)) },
        text = {
            Column {
                Text(stringResource(MR.strings.pref_auto_scroll_interval), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(MR.strings.seconds_short, selectedInterval),
                    style = MaterialTheme.typography.headlineSmall,
                )
                val slider = rememberSliderState(
                    value = selectedInterval.toFloat(),
                    trackRange = range.first.toFloat()..range.last.toFloat(),
                    steps = range.last - range.first - 1,
                )
                Slider(
                    state = slider,
                    onValueChange = {
                        slider.value = it
                        selectedInterval = it.roundToInt()
                    },
                    onValueChangeFinished = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onIntervalChange(selectedInterval)
                onStart()
            }) { Text(stringResource(MR.strings.action_start_auto_scroll)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
