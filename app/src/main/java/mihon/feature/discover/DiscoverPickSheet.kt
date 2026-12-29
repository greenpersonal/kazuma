package mihon.feature.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.TabbedDialogPaddings
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.manga.components.MarkdownRender
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverPick
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Block
import mihon.icons.materialsymbols.rounded.DoneAll
import tachiyomi.domain.manga.model.MangaTracker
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
    SeriesSheet(pick.series, onDismissRequest, onFeedback, pick.reason())
}

/** Tells more about a series that isn't a pick, once the catalogue has answered. */
@Composable
internal fun SeriesPreviewSheet(
    preview: SeriesPreview,
    viewModel: DiscoverViewModel,
    feedbackHandler: DiscoverFeedbackHandler,
    onDismissRequest: () -> Unit,
) {
    val loaded by produceState<Result<CatalogueSeries?>?>(null, preview) {
        value = viewModel.getSeries(preview.tracker, preview.remoteId)
    }
    val series = loaded?.getOrNull() ?: preview.series
    if (series != null) {
        SeriesSheet(
            series = series,
            onDismissRequest = onDismissRequest,
            onFeedback = {
                onDismissRequest()
                feedbackHandler.give(series, it)
            },
        )
    } else {
        AdaptiveSheet(onDismissRequest = onDismissRequest) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (loaded == null) {
                    CircularProgressIndicator()
                } else {
                    Text(text = stringResource(MR.strings.discover_series_failed))
                }
            }
        }
    }
}

/** @property series what's known already, to show until all of it is there */
internal data class SeriesPreview(
    val tracker: MangaTracker,
    val remoteId: Long,
    val series: CatalogueSeries? = null,
)

@Composable
internal fun SeriesSheet(
    series: CatalogueSeries,
    onDismissRequest: () -> Unit,
    onFeedback: ((DiscoverFeedback) -> Unit)?,
    reason: String? = null,
) {
    val navigator = mihon.core.navigation.LocalNavigator.current
    val open = {
        onDismissRequest()
        navigator.push(mihon.core.navigation.DiscoverMangaRoute(series.id))
        Unit
    }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .padding(vertical = TabbedDialogPaddings.Vertical)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        ) {
            Row(
                modifier = Modifier.clickable(onClick = open).padding(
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
                    if (series.genres.isNotEmpty()) {
                        Text(
                            text = series.genres.take(MAX_GENRES).joinToString(),
                            modifier = Modifier.secondaryItemAlpha(),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (reason != null) {
                Text(
                    text = reason,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal),
                )
            }
            series.description?.let { description ->
                val expanded = androidx.compose.runtime.remember(series.id) {
                    androidx.compose.runtime.mutableStateOf(false)
                }
                val overflow = androidx.compose.runtime.remember(description) {
                    androidx.compose.runtime.mutableStateOf(false)
                }
                val scroll = rememberScrollState()
                val fade = MaterialTheme.colorScheme.surfaceContainerHigh
                Box(
                    modifier = Modifier.weight(1f, fill = false)
                        .padding(horizontal = TabbedDialogPaddings.Horizontal),
                ) {
                    if (expanded.value) {
                        MarkdownRender(
                            content = description.replace(Regex("(?m)^ *- +"), "\n- "),
                            modifier = Modifier.verticalScroll(scroll),
                            loadImages = false,
                        )
                    } else {
                        Text(
                            text = description.replace(Regex("[*_]{1,3}"), "").trim(),
                            maxLines = 6,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            onTextLayout = { overflow.value = it.hasVisualOverflow },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (if (expanded.value) scroll.canScrollForward else overflow.value) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(20.dp)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, fade))),
                        )
                    }
                }
                if (overflow.value) {
                    androidx.compose.material3.TextButton(
                        modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal),
                        onClick = { expanded.value = !expanded.value },
                    ) {
                        Text(stringResource(if (expanded.value) MR.strings.discover_less else MR.strings.discover_more))
                        ExpansionArrow(expanded.value)
                    }
                }
            }
            Column(modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal)) {
                androidx.compose.material3.Button(onClick = open, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(MR.strings.discover_open))
                }
                if (onFeedback == null) return@Column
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

private const val MAX_GENRES = 6
