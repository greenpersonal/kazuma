package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.manga.components.MangaCover
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

@Composable
fun DiscoverScreen(
    state: DiscoverViewModel.State,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onClickPick: (DiscoverPick) -> Unit,
    onFeedback: (CatalogueSeries, DiscoverFeedback) -> Unit,
) {
    val refresh = state.refresh
    val rows = state.rows.orEmpty()
    Scaffold(
        topBar = { scrollBehavior ->
            Column {
                AppBar(
                    title = stringResource(MR.strings.label_discover),
                    actions = {
                        AppBarActions(
                            listOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_webview_refresh),
                                    icon = MaterialSymbols.Rounded.Refresh,
                                    onClick = onRefresh,
                                ),
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
                if (refresh is DiscoverViewModel.Refresh.Running && rows.isNotEmpty()) {
                    RefreshProgress(refresh.progress, Modifier.fillMaxWidth())
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            rows.isNotEmpty() -> PullRefresh(
                // The bar at the top shows how far it is, as making new picks takes a while
                refreshing = false,
                enabled = refresh !is DiscoverViewModel.Refresh.Running,
                onRefresh = onRefresh,
                indicatorPadding = contentPadding,
            ) {
                DiscoverRows(rows, contentPadding, onClickPick, onFeedback)
            }
            refresh is DiscoverViewModel.Refresh.Running -> MakingPicks(
                progress = refresh.progress,
                modifier = Modifier.padding(contentPadding),
            )
            refresh is DiscoverViewModel.Refresh.Failed -> EmptyScreen(
                stringRes = MR.strings.discover_refresh_failed,
                modifier = Modifier.padding(contentPadding),
                actions = listOf(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, onRefresh),
                ),
            )
            // Nothing was made yet, and the first refresh is about to start
            state.rows == null -> LoadingScreen(Modifier.padding(contentPadding))
            else -> EmptyScreen(
                stringRes = MR.strings.discover_empty,
                modifier = Modifier.padding(contentPadding),
            )
        }
    }
}

@Composable
private fun RefreshProgress(progress: Float?, modifier: Modifier = Modifier) {
    if (progress != null) {
        LinearProgressIndicator(progress = { progress }, modifier = modifier)
    } else {
        LinearProgressIndicator(modifier = modifier)
    }
}

@Composable
private fun MakingPicks(progress: Float?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = MaterialTheme.padding.extraLarge),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RefreshProgress(progress)
        Text(
            text = stringResource(MR.strings.discover_making_picks),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DiscoverRows(
    rows: List<DiscoverRow>,
    contentPadding: PaddingValues,
    onClickPick: (DiscoverPick) -> Unit,
    onFeedback: (CatalogueSeries, DiscoverFeedback) -> Unit,
) {
    LazyColumn(contentPadding = contentPadding + PaddingValues(vertical = MaterialTheme.padding.small)) {
        items(
            items = rows,
            key = { "${it.type}-${it.seedTitle}" },
        ) { row ->
            Column {
                Text(
                    text = row.title(),
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.padding.medium,
                        vertical = MaterialTheme.padding.small,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val listState = rememberLazyListState()
                DisposableEffect(row.picks) {
                    // The list stays at the first card it shows, which would hide one that an undo brings back before it
                    if (!listState.canScrollBackward) listState.requestScrollToItem(0)
                    onDispose {}
                }
                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = MaterialTheme.padding.medium),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    items(
                        items = row.picks,
                        key = { it.series.id },
                    ) { pick ->
                        PickCard(
                            pick = pick,
                            reason = if (row.type == DiscoverRow.Type.BecauseOf) {
                                pick.sharedTags.joinToString()
                            } else {
                                pick.reason()
                            },
                            onClick = { onClickPick(pick) },
                            onFeedback = { onFeedback(pick.series, it) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                Spacer(Modifier.height(MaterialTheme.padding.small))
            }
        }
        item(key = "credit") {
            Text(
                text = stringResource(MR.strings.discover_credit),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.padding.medium),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PickCard(
    pick: DiscoverPick,
    reason: String,
    onClick: () -> Unit,
    onFeedback: (DiscoverFeedback) -> Unit,
    modifier: Modifier = Modifier,
) {
    val series = pick.series
    Card(
        onClick = onClick,
        modifier = modifier.width(300.dp),
    ) {
        Row(
            modifier = Modifier
                .height(168.dp)
                .padding(
                    start = MaterialTheme.padding.small,
                    top = MaterialTheme.padding.small,
                    end = MaterialTheme.padding.small,
                ),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            MangaCover.Book(
                data = series.coverUrl,
                modifier = Modifier.width(104.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (reason.isNotEmpty()) {
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = listOfNotNull(series.year?.toString(), series.description).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FeedbackButtons(onFeedback)
    }
}

@Composable
internal fun FeedbackButtons(
    onFeedback: (DiscoverFeedback) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        TextButton(onClick = { onFeedback(DiscoverFeedback.NotForMe) }) {
            Text(stringResource(MR.strings.discover_not_for_me))
        }
        TextButton(onClick = { onFeedback(DiscoverFeedback.AlreadyRead) }) {
            Text(stringResource(MR.strings.discover_already_read))
        }
    }
}

@Composable
internal fun DiscoverPick.reason(): String {
    return if (sharedTags.isEmpty()) {
        stringResource(MR.strings.discover_reason_untagged, seedTitle)
    } else {
        stringResource(MR.strings.discover_reason, seedTitle, sharedTags.joinToString())
    }
}

@Composable
private fun DiscoverRow.title(): String {
    return when (type) {
        DiscoverRow.Type.ForYou -> stringResource(MR.strings.discover_row_for_you)
        DiscoverRow.Type.BecauseOf -> stringResource(MR.strings.discover_row_because_of, seedTitle.orEmpty())
        DiscoverRow.Type.HiddenGems -> stringResource(MR.strings.discover_row_hidden_gems)
        DiscoverRow.Type.Older -> stringResource(MR.strings.discover_row_older)
        DiscoverRow.Type.DeepCuts -> stringResource(MR.strings.discover_row_deep_cuts)
    }
}
