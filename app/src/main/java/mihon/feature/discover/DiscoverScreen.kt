package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.withCatalogueDetails
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun DiscoverScreen(
    state: DiscoverViewModel.State,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onClickPick: (DiscoverPick) -> Unit,
    onLongClickPick: (DiscoverPick) -> Unit,
    onClickRow: (DiscoverRow) -> Unit,
) {
    val refresh = state.refresh
    val rows = state.rows.orEmpty()
    Scaffold(
        topBar = { scrollBehavior ->
            Box {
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
                    RefreshProgress(
                        progress = refresh.progress,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(),
                    )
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
                DiscoverRows(rows, contentPadding, onClickPick, onLongClickPick, onClickRow)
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
    onLongClickPick: (DiscoverPick) -> Unit,
    onClickRow: (DiscoverRow) -> Unit,
) {
    LazyColumn(contentPadding = contentPadding) {
        items(
            items = rows,
            key = { "${it.type}-${it.subject}" },
        ) { row ->
            GlobalSearchResultItem(
                title = rowTitle(row.type, row.subject),
                subtitle = rowSubtitle(row.type),
                onClick = { onClickRow(row) },
            ) {
                val listState = rememberLazyListState()
                DisposableEffect(row.picks) {
                    // The list stays at the first card it shows, which would hide one that an undo brings back before it
                    if (!listState.canScrollBackward) listState.requestScrollToItem(0)
                    onDispose {}
                }
                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(MaterialTheme.padding.small),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
                ) {
                    items(
                        items = row.picks,
                        key = { it.series.id },
                    ) { pick ->
                        Box(
                            modifier = Modifier
                                .animateItem()
                                .width(96.dp),
                        ) {
                            MangaComfortableGridItem(
                                title = pick.series.title,
                                titleMaxLines = 3,
                                coverData = pick.series.toMangaCover(),
                                onClick = { onClickPick(pick) },
                                onLongClick = { onLongClickPick(pick) },
                            )
                        }
                    }
                }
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
internal fun DiscoverPick.reason(): String {
    return if (sharedTags.isEmpty()) {
        stringResource(MR.strings.discover_reason_untagged, seedTitle)
    } else {
        stringResource(MR.strings.discover_reason, seedTitle, sharedTags.joinToString())
    }
}

@Composable
internal fun rowTitle(type: DiscoverRow.Type, subject: String?): String {
    return when (type) {
        DiscoverRow.Type.ForYou -> stringResource(MR.strings.discover_row_for_you)
        DiscoverRow.Type.BecauseOf -> stringResource(MR.strings.discover_row_because_of, subject.orEmpty())
        DiscoverRow.Type.TopIn -> stringResource(MR.strings.discover_row_top_in, subject.orEmpty())
        DiscoverRow.Type.HiddenGems -> stringResource(MR.strings.discover_row_hidden_gems)
        DiscoverRow.Type.Older -> stringResource(MR.strings.discover_row_older)
        DiscoverRow.Type.DeepCuts -> stringResource(MR.strings.discover_row_deep_cuts)
    }
}

@Composable
private fun rowSubtitle(type: DiscoverRow.Type): String {
    return stringResource(
        when (type) {
            DiscoverRow.Type.ForYou -> MR.strings.discover_row_for_you_summary
            DiscoverRow.Type.BecauseOf -> MR.strings.discover_row_because_of_summary
            DiscoverRow.Type.TopIn -> MR.strings.discover_row_top_in_summary
            DiscoverRow.Type.HiddenGems -> MR.strings.discover_row_hidden_gems_summary
            DiscoverRow.Type.Older -> MR.strings.discover_row_older_summary
            DiscoverRow.Type.DeepCuts -> MR.strings.discover_row_deep_cuts_summary
        },
    )
}

internal fun CatalogueSeries.toMangaCover(): MangaCover {
    return Manga.create().withCatalogueDetails(this).asMangaCover()
}
