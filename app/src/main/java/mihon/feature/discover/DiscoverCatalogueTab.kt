package mihon.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import kotlinx.coroutines.flow.first
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.Navigator
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.SavedSearch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import java.text.NumberFormat

/** Everything in the catalogue, whether or not it fits the reader's taste. */
@Composable
internal fun discoverCatalogueTab(viewModel: DiscoverCatalogueViewModel, searchAction: AppBar.Action): TabContent {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val displayMode by viewModel.displayMode.collectAsStateWithLifecycle()
    return TabContent(
        titleRes = MR.strings.discover_catalogue,
        leadingAction = displayModeAction(displayMode, onClick = viewModel::cycleDisplayMode),
        // The toolbar has buttons of its own while searching
        searchEnabled = state.searchText != null,
        actions = listOfNotNull(
            searchAction.takeIf { state.searchText == null },
            catalogueFilterAction(viewModel, state),
        ),
        content = { contentPadding, snackbarHostState ->
            DiscoverCatalogueContent(viewModel, state, contentPadding, snackbarHostState)
        },
    )
}

@Composable
private fun catalogueFilterAction(
    viewModel: DiscoverCatalogueViewModel,
    state: DiscoverCatalogueViewModel.State,
): AppBar.Action = filterAction(
    isFiltered = state.query.isFiltered,
    onClick = { viewModel.showFilters(true) },
)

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
    val displayMode by viewModel.displayMode.collectAsStateWithLifecycle()
    var preview by remember { mutableStateOf<SeriesPreview?>(null) }

    BackHandler(enabled = state.searchText != null) { viewModel.search(null) }

    Column {
        PagedMangaGrid(
            entries = entries,
            identity = { "series-${it.listing.series.id}" },
            contentPadding = contentPadding,
            displayMode = displayMode,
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
                }
            },
        ) { _, (listing, isInLibrary) ->
            val series = listing.series
            SeriesItem(
                displayMode = displayMode,
                title = series.title,
                subtitle = listOfNotNull(series.year?.toString(), series.status.titleRes?.let { stringResource(it) })
                    .joinToString(" • "),
                coverData = series.toMangaCover(),
                isInLibrary = isInLibrary,
                badge = listing.rating?.let { "★ %.1f".format(it / 10) },
                onClick = { navigator.push(DiscoverMangaRoute(series.id)) },
                onLongClick = { preview = SeriesPreview(MangaTracker.MangaBaka, series.id, series) },
            )
        }
    }

    preview?.let {
        SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
    }
    if (state.isFiltering) CatalogueFilterSheet(viewModel, state)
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
        modifier = Modifier.nestedScroll(ChipScrollBoundary),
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
internal fun SavedSearches(
    searches: List<SavedSearch>,
    onOpen: (SavedSearch) -> Unit,
    onRename: (SavedSearch, String) -> Unit,
    onDelete: (SavedSearch) -> Unit,
    showHeading: Boolean = true,
) {
    var deleting by remember { mutableStateOf<SavedSearch?>(null) }
    deleting?.let { search ->
        ConfirmRemoval(search.name, { deleting = null }) { onDelete(search) }
    }
    var renaming by remember { mutableStateOf<SavedSearch?>(null) }
    if (showHeading) {
        Text(
            text = stringResource(MR.strings.discover_saved_searches),
            modifier = Modifier.padding(start = MaterialTheme.padding.small),
            style = MaterialTheme.typography.titleSmall,
        )
    }
    searches.forEach { search ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpen(search) }
                .padding(start = SettingsItemsPaddings.Horizontal, end = MaterialTheme.padding.small),
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Bookmark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = search.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { renaming = search }) {
                Icon(MaterialSymbols.Rounded.Edit, contentDescription = stringResource(MR.strings.action_edit))
            }
            IconButton(onClick = { deleting = search }) {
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

internal fun Navigator.browseTerm(series: CatalogueSeries, term: String) {
    when (term) {
        in series.genres -> push(mihon.core.navigation.DiscoverFilterRoute(term, false))
        in series.authors, in series.artists -> push(mihon.core.navigation.DiscoverFilterRoute(term, true))
        else -> push(mihon.core.navigation.GlobalSearchRoute(term))
    }
}

@Composable
internal fun FilteredCatalogue(route: mihon.core.navigation.DiscoverFilterRoute) {
    val navigator = LocalNavigator.current
    val model = metroViewModel<DiscoverCatalogueViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val displayMode by model.displayMode.collectAsStateWithLifecycle()
    val messages = remember { SnackbarHostState() }
    var ready by remember { mutableStateOf(model.initialFilterApplied) }
    var tagUnavailable by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(route, retry) {
        if (!ready) {
            if (route.creator) {
                model.setQuery(state.query.copy(creator = route.term))
            } else {
                model.loadTags()
                val loaded = model.state.first { it.tags !is DiscoverCatalogueViewModel.Tags.Loading }
                val tag = loaded.allowedTags.find { it.name.equals(route.term, ignoreCase = true) }
                    ?: loaded.allowedTags.find {
                        it.name.equals(route.term.substringAfter(':').trim(), ignoreCase = true)
                    }
                if (tag == null) {
                    if (route.fallbackToGlobalSearch) {
                        navigator.pop()
                        navigator.push(mihon.core.navigation.GlobalSearchRoute(route.term))
                    } else {
                        tagUnavailable = true
                    }
                    return@LaunchedEffect
                }
                model.setQuery(loaded.query.toggleTag(CatalogueQuery.Tag(tag.id, tag.name)))
            }
            model.initialFilterApplied = true
            ready = true
        }
    }
    tachiyomi.presentation.core.components.material.Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.discover_catalogue),
                subtitle = state.query.creator ?: state.query.includedTags.firstOrNull()?.name ?: route.term,
                navigateUp = navigator::pop,
                actions = {
                    if (ready) {
                        eu.kanade.presentation.components.AppBarActions(
                            listOf(displayModeAction(displayMode, onClick = model::cycleDisplayMode)),
                        )
                        eu.kanade.presentation.components.AppBarActions(listOf(catalogueFilterAction(model, state)))
                    }
                },
            )
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(messages) },
    ) { padding ->
        if (ready) {
            Column(Modifier.padding(padding)) {
                DiscoverCatalogueContent(model, state, PaddingValues(0.dp), messages)
            }
        } else if (tagUnavailable) {
            val failed = state.tags is DiscoverCatalogueViewModel.Tags.Failed
            EmptyScreen(
                stringRes = if (failed) MR.strings.discover_genres_failed else MR.strings.no_results_found,
                modifier = Modifier.padding(padding),
                actions = if (failed) {
                    listOf(
                        EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh) {
                            tagUnavailable = false
                            retry++
                        },
                    )
                } else {
                    null
                },
            )
        } else {
            tachiyomi.presentation.core.screens.LoadingScreen(Modifier.padding(padding))
        }
    }
}

// Consume only horizontal overflow so dragging past a chip row cannot change the Discover tab.
internal object ChipScrollBoundary : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = Velocity(available.x, 0f)
}
