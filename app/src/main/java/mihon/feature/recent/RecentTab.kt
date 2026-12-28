package mihon.feature.recent

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.fastForEach
import androidx.navigation3.runtime.result.ResultEffect
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun RecentTab() {
    var page by rememberSaveable { mutableStateOf(RecentPage.Updates) }
    val pageSwitch = @Composable { RecentPageSwitch(page, onChange = { page = it }) }
    when (page) {
        RecentPage.Updates -> UpdatesTab(pageSwitch)
        RecentPage.History -> HistoryTab(pageSwitch)
    }

    ResultEffect<RecentPage> { page = it }
}

@Composable
private fun RecentPageSwitch(
    page: RecentPage,
    onChange: (RecentPage) -> Unit,
) {
    PrimaryTabRow(selectedTabIndex = page.ordinal) {
        RecentPage.entries.fastForEach {
            Tab(
                selected = it == page,
                onClick = { onChange(it) },
                text = { TabText(text = stringResource(it.titleRes)) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Sent as a result to show that page. */
enum class RecentPage(val titleRes: StringResource) {
    Updates(MR.strings.label_recent_updates),
    History(MR.strings.label_recent_manga),
}
