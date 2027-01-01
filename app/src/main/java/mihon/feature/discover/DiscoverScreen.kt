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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.withCatalogueDetails
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowForward
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun DiscoverScreen(
    state: DiscoverViewModel.State,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onRetryExpansion: () -> Unit,
    onMood: () -> Unit,
    onClickPick: (DiscoverPick) -> Unit,
    onLongClickPick: (DiscoverPick) -> Unit,
    onClickRow: (DiscoverRow) -> Unit,
    onPickSeen: (DiscoverPick) -> Unit,
) {
    val moodAction = EmptyScreenAction(MR.strings.mood_browse, MaterialSymbols.AutoMirroredRounded.ArrowForward, onMood)
    val refresh = state.refresh
    val rows = state.rows.orEmpty()
    // Another filter can bring back rows above the first one it shows
    val originalList = rememberLazyListState()
    val filteredList = rememberSaveable(state.filter, saver = LazyListState.Saver) { LazyListState() }
    val listState = if (state.filter.isActive) filteredList else originalList
    Column(modifier = Modifier.fillMaxSize()) {
        if (refresh is DiscoverViewModel.Refresh.Running && rows.isNotEmpty()) {
            RefreshProgress(
                progress = refresh.progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
            )
        }
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            rows.isNotEmpty() -> PullRefresh(
                // The bar at the top shows how far it is, as making new picks takes a while
                refreshing = false,
                enabled = refresh !is DiscoverViewModel.Refresh.Running,
                onRefresh = onRefresh,
                indicatorPadding = contentPadding,
            ) {
                DiscoverRows(
                    rows = rows,
                    expanding = state.expanding && refresh !is DiscoverViewModel.Refresh.Running,
                    expansionFailed = state.expansionFailed,
                    onRetryExpansion = onRetryExpansion,
                    onMood = onMood,
                    libraryIds = state.libraryIds,
                    listState = listState,
                    contentPadding = contentPadding,
                    onClickPick = onClickPick,
                    onLongClickPick = onLongClickPick,
                    onClickRow = onClickRow,
                    onPickSeen = onPickSeen,
                )
            }
            refresh is DiscoverViewModel.Refresh.Running -> MakingPicks(
                progress = refresh.progress,
                modifier = Modifier.padding(contentPadding),
            )
            state.expanding && refresh !is DiscoverViewModel.Refresh.Failed ->
                LoadingScreen(Modifier.padding(contentPadding))
            state.expansionFailed -> EmptyScreen(
                stringRes = MR.strings.discover_more_failed,
                actions = listOf(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, onRetryExpansion),
                    moodAction,
                ),
                modifier = Modifier.padding(contentPadding),
            )
            refresh is DiscoverViewModel.Refresh.Failed -> EmptyScreen(
                stringRes = MR.strings.discover_refresh_failed,
                modifier = Modifier.padding(contentPadding),
                actions = listOf(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, onRefresh),
                    moodAction,
                ),
            )
            // Nothing was made yet, and the first refresh is about to start
            state.rows == null -> LoadingScreen(Modifier.padding(contentPadding))
            else -> EmptyScreen(
                stringRes = if (state.filter.isActive) MR.strings.no_results_found else MR.strings.discover_empty,
                actions = listOf(moodAction),
                modifier = Modifier.padding(contentPadding),
            )
        }
    }
}

@Composable
internal fun ExpansionStatus(failed: Boolean, retry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (failed) {
            Text(stringResource(MR.strings.discover_more_failed))
            TextButton(onClick = retry) { Text(stringResource(MR.strings.action_retry)) }
        } else {
            Text(stringResource(MR.strings.discover_more_loading), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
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
    expanding: Boolean,
    expansionFailed: Boolean,
    onRetryExpansion: () -> Unit,
    onMood: () -> Unit,
    libraryIds: Set<Long>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onClickPick: (DiscoverPick) -> Unit,
    onLongClickPick: (DiscoverPick) -> Unit,
    onClickRow: (DiscoverRow) -> Unit,
    onPickSeen: (DiscoverPick) -> Unit,
) {
    LazyColumn(state = listState, contentPadding = contentPadding) {
        rows.forEachIndexed { index, row ->
            item(key = "${row.type}-${row.subject}") {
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
                                    .width(96.dp)
                                    .onSeen { onPickSeen(pick) },
                            ) {
                                MangaComfortableGridItem(
                                    title = pick.series.title,
                                    titleMaxLines = 3,
                                    coverData = pick.series.toMangaCover(),
                                    coverBadgeStart = { InLibraryBadge(enabled = pick.series.id in libraryIds) },
                                    onClick = { onClickPick(pick) },
                                    onLongClick = { onLongClickPick(pick) },
                                )
                            }
                        }
                    }
                }
            }
            if (index == minOf(1, rows.lastIndex)) {
                item(key = "browse-by-mood") {
                    FilledTonalButton(
                        onClick = onMood,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(MR.strings.mood_browse), Modifier.weight(1f))
                        Icon(MaterialSymbols.AutoMirroredRounded.ArrowForward, contentDescription = null)
                    }
                }
            }
        }
        if (expanding || expansionFailed) {
            item(key = "expansion") { ExpansionStatus(expansionFailed, onRetryExpansion) }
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

/** Calls [onSeen] once it was on screen long enough to be noticed, which scrolling past isn't. */
internal fun Modifier.onSeen(onSeen: () -> Unit): Modifier {
    // The bottom bar covers some of what this takes for visible
    return onVisibilityChanged(minDurationMs = 1000, minFractionVisible = 0.9f) { isVisible ->
        if (isVisible) onSeen()
    }
}

@Composable
internal fun DiscoverPick.reason(): String {
    return if (sharedTags.isEmpty()) {
        stringResource(MR.strings.discover_reason_untagged, seedTitle)
    } else {
        stringResource(MR.strings.discover_reason, seedTitle, sharedTags.take(2).joinToString())
    }
}

@Composable
internal fun rowTitle(type: DiscoverRow.Type, subject: String?): String {
    return when (type) {
        DiscoverRow.Type.MoreForYou -> stringResource(MR.strings.discover_more_for_you)
        DiscoverRow.Type.ForYou -> stringResource(MR.strings.discover_row_for_you)
        DiscoverRow.Type.BecauseOf -> stringResource(MR.strings.discover_row_because_of, subject.orEmpty())
        DiscoverRow.Type.TopIn -> stringResource(MR.strings.discover_row_top_in, subject.orEmpty())
        DiscoverRow.Type.HiddenGems -> stringResource(MR.strings.discover_row_hidden_gems)
        DiscoverRow.Type.Older -> stringResource(MR.strings.discover_row_older)
        DiscoverRow.Type.Different -> stringResource(MR.strings.discover_row_different)
    }
}

@Composable
private fun rowSubtitle(type: DiscoverRow.Type): String {
    if (type == DiscoverRow.Type.ForYou || type == DiscoverRow.Type.BecauseOf) return ""
    return stringResource(
        when (type) {
            DiscoverRow.Type.MoreForYou -> MR.strings.discover_more_summary
            DiscoverRow.Type.ForYou -> MR.strings.discover_row_for_you_summary
            DiscoverRow.Type.BecauseOf -> MR.strings.discover_row_because_of_summary
            DiscoverRow.Type.TopIn -> MR.strings.discover_row_top_in_summary
            DiscoverRow.Type.HiddenGems -> MR.strings.discover_row_hidden_gems_summary
            DiscoverRow.Type.Older -> MR.strings.discover_row_older_summary
            DiscoverRow.Type.Different -> MR.strings.discover_row_different_summary
        },
    )
}

internal fun CatalogueSeries.toMangaCover(): MangaCover {
    return Manga.create().withCatalogueDetails(this).asMangaCover()
}
