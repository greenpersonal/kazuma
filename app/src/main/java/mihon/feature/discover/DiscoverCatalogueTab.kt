package mihon.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.SavedSearch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.active
import java.text.NumberFormat

/** Everything in the catalogue, whether or not it fits the reader's taste. */
@Composable
internal fun discoverCatalogueTab(viewModel: DiscoverCatalogueViewModel): TabContent {
    val state by viewModel.state.collectAsStateWithLifecycle()
    return TabContent(
        titleRes = MR.strings.discover_catalogue,
        searchEnabled = true,
        actions = listOf(
            AppBar.Action(
                title = stringResource(MR.strings.action_filter),
                icon = MaterialSymbols.Rounded.FilterList,
                iconTint = MaterialTheme.colorScheme.active.takeIf { state.query.isFiltered },
                onClick = { viewModel.showSheet(DiscoverCatalogueViewModel.Sheet.Filters) },
            ),
        ),
        content = { contentPadding, snackbarHostState ->
            DiscoverCatalogueContent(viewModel, state, contentPadding, snackbarHostState)
        },
    )
}

@Composable
private fun DiscoverCatalogueContent(
    viewModel: DiscoverCatalogueViewModel,
    state: DiscoverCatalogueViewModel.State,
    contentPadding: PaddingValues,
    snackbarHostState: SnackbarHostState,
) {
    val navigator = LocalNavigator.current
    val discoverViewModel = metroViewModel<DiscoverViewModel>()
    val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
    val entries = viewModel.entries.collectAsLazyPagingItems()
    var preview by remember { mutableStateOf<SeriesPreview?>(null) }

    BackHandler(enabled = state.searchText != null) { viewModel.search(null) }

    Column {
        QueryChips(
            query = state.query,
            onChange = viewModel::setQuery,
            onShowSheet = viewModel::showSheet,
        )
        PagedMangaGrid(
            entries = entries,
            contentPadding = contentPadding,
            listKey = state.query to state.randomSeed,
            header = {
                Column {
                    if (state.searchText?.isBlank() == true && state.savedSearches.isNotEmpty()) {
                        SavedSearches(
                            searches = state.savedSearches,
                            onOpen = viewModel::openSearch,
                            onRename = viewModel::renameSearch,
                            onDelete = viewModel::deleteSearch,
                        )
                    }
                    SearchSuggestions(state, onChange = viewModel::setQuery)
                    // Keeps its place while it isn't known
                    Text(
                        text = state.total
                            ?.let { stringResource(MR.strings.discover_catalogue_count, formatCount(it)) }
                            .orEmpty(),
                        modifier = Modifier.padding(horizontal = MaterialTheme.padding.small),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        ) { (listing, isInLibrary) ->
            val series = listing.series
            MangaComfortableGridItem(
                title = series.title,
                subtitle = listOfNotNull(series.year?.toString(), series.status.titleRes?.let { stringResource(it) })
                    .joinToString(" • "),
                coverData = series.toMangaCover(),
                coverBadgeStart = { InLibraryBadge(enabled = isInLibrary) },
                coverBadgeEnd = { listing.rating?.let { Badge(text = "★ %.1f".format(it / 10)) } },
                onClick = { navigator.push(DiscoverMangaRoute(series.id)) },
                onLongClick = { preview = SeriesPreview(MangaTracker.MangaBaka, series.id, series) },
            )
        }
    }

    preview?.let {
        SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
    }
    CatalogueSheets(viewModel, state)
}

/** The order, the genres, and whatever else narrows it down, each of which can be taken off. */
@Composable
private fun QueryChips(
    query: CatalogueQuery,
    onChange: (CatalogueQuery) -> Unit,
    onShowSheet: (DiscoverCatalogueViewModel.Sheet) -> Unit,
) {
    val activeFilters = query.activeFilters()
    LazyRow(
        modifier = Modifier.padding(top = MaterialTheme.padding.small),
        contentPadding = PaddingValues(horizontal = MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        item {
            AssistChip(
                onClick = { onShowSheet(DiscoverCatalogueViewModel.Sheet.Sort) },
                label = { Text(text = query.sortTitle()) },
                trailingIcon = { Icon(MaterialSymbols.Rounded.KeyboardArrowDown, contentDescription = null) },
            )
        }
        item {
            AssistChip(
                onClick = { onShowSheet(DiscoverCatalogueViewModel.Sheet.Tags) },
                label = { Text(text = stringResource(MR.strings.discover_genres)) },
                trailingIcon = { Icon(MaterialSymbols.Rounded.KeyboardArrowDown, contentDescription = null) },
            )
        }
        items(activeFilters) { filter ->
            InputChip(
                selected = true,
                onClick = { onChange(filter.queryWithout) },
                label = {
                    Text(
                        text = filter.label,
                        textDecoration = TextDecoration.LineThrough.takeIf { filter.isExcluded },
                    )
                },
                trailingIcon = { Icon(MaterialSymbols.Rounded.Close, contentDescription = null) },
            )
        }
    }
}

@Composable
private fun SearchSuggestions(
    state: DiscoverCatalogueViewModel.State,
    onChange: (CatalogueQuery) -> Unit,
) {
    val query = state.query
    if (state.suggestedCreators.isNotEmpty()) {
        SuggestionRow(
            title = stringResource(MR.strings.discover_authors),
            options = state.suggestedCreators,
            label = { it },
            onClick = { onChange(query.copy(text = "", creator = it)) },
        )
    }
    val tags = state.suggestedTags
    if (tags.isNotEmpty()) {
        SuggestionRow(
            title = stringResource(MR.strings.discover_genres_and_tags),
            options = tags,
            label = { it.name },
            onClick = {
                val tag = CatalogueQuery.Tag(it.id, it.name)
                onChange(query.withoutTag(tag).toggleTag(tag).copy(text = ""))
            },
        )
    }
}

@Composable
private fun <T> SuggestionRow(
    title: String,
    options: List<T>,
    label: (T) -> String,
    onClick: (T) -> Unit,
) {
    Text(
        text = title,
        modifier = Modifier.padding(start = MaterialTheme.padding.small),
        style = MaterialTheme.typography.titleSmall,
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        items(options) { option ->
            FilterChip(
                selected = false,
                onClick = { onClick(option) },
                label = { Text(text = label(option)) },
            )
        }
    }
}

@Composable
private fun SavedSearches(
    searches: List<SavedSearch>,
    onOpen: (SavedSearch) -> Unit,
    onRename: (SavedSearch, String) -> Unit,
    onDelete: (SavedSearch) -> Unit,
) {
    var renaming by remember { mutableStateOf<SavedSearch?>(null) }
    Text(
        text = stringResource(MR.strings.discover_saved_searches),
        modifier = Modifier.padding(start = MaterialTheme.padding.small),
        style = MaterialTheme.typography.titleSmall,
    )
    searches.forEach { search ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            AssistChip(
                onClick = { onOpen(search) },
                label = { Text(text = search.name, maxLines = 1) },
                leadingIcon = { Icon(MaterialSymbols.Rounded.Bookmark, contentDescription = null) },
                modifier = Modifier
                    .padding(start = MaterialTheme.padding.small)
                    .weight(1f, fill = false),
            )
            IconButton(onClick = { renaming = search }) {
                Icon(MaterialSymbols.Rounded.Edit, contentDescription = stringResource(MR.strings.action_edit))
            }
            IconButton(onClick = { onDelete(search) }) {
                Icon(MaterialSymbols.Rounded.Delete, contentDescription = stringResource(MR.strings.action_delete))
            }
        }
    }
    renaming?.let { search ->
        SearchNameDialog(
            initialName = search.name,
            onDismissRequest = { renaming = null },
            onConfirm = { onRename(search, it) },
        )
    }
}

private data class ActiveFilter(
    val label: String,
    val queryWithout: CatalogueQuery,
    val isExcluded: Boolean = false,
)

@Composable
private fun CatalogueQuery.activeFilters(): List<ActiveFilter> = buildList {
    creator?.let { add(ActiveFilter(it, copy(creator = null))) }
    includedTags.forEach { add(ActiveFilter(it.name, withoutTag(it))) }
    excludedTags.forEach { add(ActiveFilter(it.name, withoutTag(it), isExcluded = true)) }
    seriesTypes.sorted().forEach {
        add(ActiveFilter(stringResource(it.titleRes), copy(seriesTypes = seriesTypes - it)))
    }
    val years = when {
        yearFrom != null && yearTo != null ->
            stringResource(MR.strings.discover_filter_year_range, "$yearFrom", "$yearTo")
        yearFrom != null -> stringResource(MR.strings.discover_filter_year_from, "$yearFrom")
        yearTo != null -> stringResource(MR.strings.discover_filter_year_to, "$yearTo")
        else -> null
    }
    years?.let { add(ActiveFilter(it, copy(yearFrom = null, yearTo = null))) }
    statuses.sorted().forEach { status ->
        status.titleRes?.let { add(ActiveFilter(stringResource(it), copy(statuses = statuses - status))) }
    }
    val chapters = when {
        chaptersFrom != null && chaptersTo != null ->
            stringResource(MR.strings.discover_filter_chapters_range, "$chaptersFrom", "$chaptersTo")
        chaptersFrom != null -> stringResource(MR.strings.discover_filter_chapters_from, "$chaptersFrom")
        chaptersTo != null -> stringResource(MR.strings.discover_filter_chapters_to, "$chaptersTo")
        else -> null
    }
    chapters?.let { add(ActiveFilter(it, copy(chaptersFrom = null, chaptersTo = null))) }
    minRating?.let {
        add(ActiveFilter(stringResource(MR.strings.discover_filter_rating_chip, "$it"), copy(minRating = null)))
    }
    minTrackerRatings.toSortedMap().forEach { (tracker, rating) ->
        val label = stringResource(MR.strings.discover_filter_tracker_rating_chip, tracker.name, "$rating")
        add(ActiveFilter(label, copy(minTrackerRatings = minTrackerRatings - tracker)))
    }
    minRatingCount?.let {
        val label = stringResource(MR.strings.discover_filter_rating_count_chip, formatCount(it))
        add(ActiveFilter(label, copy(minRatingCount = null)))
    }
    val ranks = rankFrom?.let(::formatCount) to rankTo?.let(::formatCount)
    val rankLabel = when {
        ranks.first != null && ranks.second != null ->
            stringResource(MR.strings.discover_filter_rank_range, ranks.first!!, ranks.second!!)
        ranks.first != null -> stringResource(MR.strings.discover_filter_rank_from, ranks.first!!)
        ranks.second != null -> stringResource(MR.strings.discover_filter_rank_to, ranks.second!!)
        else -> null
    }
    rankLabel?.let { add(ActiveFilter(it, copy(rankFrom = null, rankTo = null))) }
    if (contentRatings.isNotEmpty()) {
        val names = contentRatings.sorted().map { stringResource(it.titleRes) }
        add(ActiveFilter(names.joinToString(), copy(contentRatings = emptySet())))
    }
    if (hideLibrary) {
        add(ActiveFilter(stringResource(MR.strings.discover_filter_hidden_library), copy(hideLibrary = false)))
    }
    hideStatuses.sorted().forEach { status ->
        val title = when (status) {
            ReadingStatus.Completed -> MR.strings.discover_filter_not_completed
            ReadingStatus.Dropped -> MR.strings.discover_filter_not_dropped
            ReadingStatus.Planned -> MR.strings.discover_filter_not_planned
            else -> return@forEach
        }
        add(ActiveFilter(stringResource(title), copy(hideStatuses = hideStatuses - status)))
    }
}

internal fun formatCount(count: Int): String = NumberFormat.getIntegerInstance().format(count)

internal val MangaStatus.titleRes
    get() = when (this) {
        MangaStatus.Ongoing -> MR.strings.ongoing
        MangaStatus.Completed -> MR.strings.completed
        MangaStatus.OnHiatus -> MR.strings.on_hiatus
        MangaStatus.Cancelled -> MR.strings.cancelled
        MangaStatus.Upcoming -> MR.strings.upcoming
        else -> null
    }
