package eu.kanade.presentation.reader.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.setting.ReaderBarAction
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.readerBarActionOrder
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ReaderBarActionsDialog(preferences: ReaderPreferences, onDismiss: () -> Unit) {
    var order by remember { mutableStateOf(readerBarActionOrder(preferences.bottomBarOrder.get())) }
    var selected by remember { mutableStateOf(preferences.bottomBarActions.get()) }
    fun move(index: Int, target: Int) {
        order = order.toMutableList().apply { add(target, removeAt(index)) }
    }
    fun toggle(action: ReaderBarAction) {
        selected = if (action in selected) selected - action else selected + action
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MR.strings.pref_reader_bottom_bar)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                order.forEachIndexed { index, action ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier.weight(1f).clickable { toggle(action) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = action in selected, onCheckedChange = { toggle(action) })
                            Text(stringResource(action.titleRes), modifier = Modifier.padding(start = 8.dp))
                        }
                        IconButton(onClick = { move(index, index - 1) }, enabled = index > 0) {
                            Icon(MaterialSymbols.Rounded.KeyboardArrowUp, stringResource(MR.strings.action_move_up))
                        }
                        IconButton(onClick = { move(index, index + 1) }, enabled = index < order.lastIndex) {
                            Icon(MaterialSymbols.Rounded.KeyboardArrowDown, stringResource(MR.strings.action_move_down))
                        }
                    }
                }
                Text(stringResource(MR.strings.action_settings), modifier = Modifier.padding(16.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                preferences.bottomBarOrder.set(order.joinToString(",") { it.name })
                preferences.bottomBarActions.set(selected)
                onDismiss()
            }) { Text(stringResource(MR.strings.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
