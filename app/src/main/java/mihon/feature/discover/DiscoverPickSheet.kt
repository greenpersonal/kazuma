package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.TabbedDialogPaddings
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.manga.components.MarkdownRender
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverPick
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Block
import mihon.icons.materialsymbols.rounded.DoneAll
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/** Tells more about a pick without opening it. */
@Composable
internal fun DiscoverPickSheet(
    pick: DiscoverPick,
    onDismissRequest: () -> Unit,
    onFeedback: (DiscoverFeedback) -> Unit,
) {
    val series = pick.series
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .padding(vertical = TabbedDialogPaddings.Vertical)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        ) {
            Row(
                modifier = Modifier.padding(
                    start = TabbedDialogPaddings.Horizontal,
                    top = MaterialTheme.padding.medium,
                    end = TabbedDialogPaddings.Horizontal,
                ),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            ) {
                MangaCover.Book(data = series.toMangaCover(), modifier = Modifier.width(96.dp))
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
                    Text(text = series.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = (series.authors + listOfNotNull(series.year?.toString())).joinToString(),
                        modifier = Modifier.secondaryItemAlpha(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(text = pick.reason(), style = MaterialTheme.typography.bodyMedium)
                }
            }
            series.description?.let {
                MarkdownRender(
                    content = it,
                    // Only the description scrolls, so that a long one leaves the actions in view
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = TabbedDialogPaddings.Horizontal)
                        .secondaryItemAlpha(),
                    loadImages = false,
                )
            }
            Column(modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal)) {
                HorizontalDivider()
                TextPreferenceWidget(
                    title = stringResource(MR.strings.discover_not_for_me),
                    icon = MaterialSymbols.Rounded.Block,
                    onPreferenceClick = { onFeedback(DiscoverFeedback.NotForMe) },
                    modifier = Modifier.clip(CircleShape),
                )
                TextPreferenceWidget(
                    title = stringResource(MR.strings.discover_already_read),
                    icon = MaterialSymbols.Rounded.DoneAll,
                    onPreferenceClick = { onFeedback(DiscoverFeedback.AlreadyRead) },
                    modifier = Modifier.clip(CircleShape),
                )
            }
        }
    }
}
