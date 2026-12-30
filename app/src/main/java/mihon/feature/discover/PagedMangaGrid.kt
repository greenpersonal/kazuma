package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import eu.kanade.presentation.browse.components.BrowseSourceLoadingItem
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.library.components.CommonMangaItemDefaults
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import eu.kanade.presentation.library.components.MangaCompactGridItem
import eu.kanade.presentation.library.components.MangaListItem
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

/**
 * Series of any number of pages, laid out like browsing a source.
 *
 * @param listKey goes back to the top when it changes
 */
@Composable
internal fun <T : Any> PagedMangaGrid(
    entries: LazyPagingItems<T>,
    identity: (T) -> String,
    contentPadding: PaddingValues,
    displayMode: LibraryDisplayMode,
    listKey: Any? = null,
    header: (@Composable () -> Unit)? = null,
    itemContent: @Composable (Int, T) -> Unit,
) {
    val gridState = rememberSaveable(listKey, saver = LazyGridState.Saver) { LazyGridState() }
    val refresh = entries.loadState.refresh
    // Those that don't pass the filters are left out, so there can be more after an empty page
    val isLoading = refresh is LoadState.Loading ||
        (refresh is LoadState.NotLoading && !entries.loadState.append.endOfPaginationReached)
    if (entries.itemCount == 0) {
        Column {
            header?.invoke()
            when {
                refresh is LoadState.Error -> EmptyScreen(
                    message = refresh.error.message ?: stringResource(MR.strings.unknown_error),
                    modifier = Modifier.padding(contentPadding),
                    actions = listOf(
                        EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, entries::retry),
                    ),
                )
                isLoading -> LoadingScreen(Modifier.padding(contentPadding))
                else -> EmptyScreen(
                    stringRes = MR.strings.no_results_found,
                    modifier = Modifier.padding(contentPadding),
                )
            }
        }
        return
    }

    // Paging can replace the list between composition and the grid's next measure pass.
    val snapshot = entries.itemSnapshotList
    val keys = androidx.compose.runtime.remember(snapshot) {
        val used = mutableSetOf<String>()
        snapshot.mapIndexed { index, item ->
            val id = item?.let(identity)
            if (id != null && used.add(id)) id else "slot-$index"
        }
    }
    val isList = displayMode == LibraryDisplayMode.List
    LazyVerticalGrid(
        columns = if (isList) GridCells.Fixed(1) else GridCells.Adaptive(COLUMN_WIDTH),
        state = gridState,
        contentPadding = contentPadding + if (isList) PaddingValues(vertical = 8.dp) else PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else CommonMangaItemDefaults.GridVerticalSpacer),
        horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
    ) {
        if (header != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        items(count = keys.size, key = { keys[it] }) { index ->
            // Only send paging access hints for the generation these keys belong to.
            val item = if (entries.itemSnapshotList === snapshot) entries[index] else snapshot[index]
            item?.let { itemContent(index, it) }
        }
        when (entries.loadState.append) {
            is LoadState.Loading -> item(span = { GridItemSpan(maxLineSpan) }) { BrowseSourceLoadingItem() }
            is LoadState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = entries::retry, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(MR.strings.action_retry))
                }
            }
            is LoadState.NotLoading -> Unit
        }
    }
}

internal val COLUMN_WIDTH = 112.dp

/** A series in any of the ways that browsing a source can show one. */
@Composable
internal fun SeriesItem(
    displayMode: LibraryDisplayMode,
    title: String,
    coverData: MangaCover,
    isInLibrary: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    subtitle: String? = null,
    badge: String? = null,
) {
    when (displayMode) {
        LibraryDisplayMode.List -> MangaListItem(
            title = title,
            coverData = coverData,
            badge = {
                InLibraryBadge(enabled = isInLibrary)
                if (badge != null) Badge(text = badge)
            },
            onClick = onClick,
            onLongClick = onLongClick,
        )
        LibraryDisplayMode.ComfortableGrid -> MangaComfortableGridItem(
            title = title,
            subtitle = subtitle,
            coverData = coverData,
            coverBadgeStart = { InLibraryBadge(enabled = isInLibrary) },
            coverBadgeEnd = { if (badge != null) Badge(text = badge) },
            onClick = onClick,
            onLongClick = onLongClick,
        )
        LibraryDisplayMode.CompactGrid, LibraryDisplayMode.CoverOnlyGrid -> MangaCompactGridItem(
            title = title,
            coverData = coverData,
            coverBadgeStart = { InLibraryBadge(enabled = isInLibrary) },
            coverBadgeEnd = { if (badge != null) Badge(text = badge) },
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }
}
