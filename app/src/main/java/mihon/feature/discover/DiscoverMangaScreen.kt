package mihon.feature.discover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.ExpandableMangaDescription
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.manga.components.MangaInfoBox
import eu.kanade.tachiyomi.source.displayName
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.interactor.SourceMatch
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.withCatalogueDetails
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Search
import mihon.presentation.core.util.isTabletUi
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

/**
 * The page of a series in the catalogue, which turns into the usual manga page once it's found on a source.
 */
@Composable
fun DiscoverMangaScreen(seriesId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<DiscoverMangaViewModel, DiscoverMangaViewModel.Factory> {
        create(seriesId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val mangaId = state.mangaId
    if (mangaId != null) {
        MangaScreen(mangaId = mangaId, fromSource = true)
        return
    }

    val series = state.series
    Scaffold(
        topBar = {
            AppBar(
                title = null,
                backgroundColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                navigateUp = navigator::pop,
            )
        },
    ) { contentPadding ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            series == null -> EmptyScreen(
                stringRes = MR.strings.discover_series_failed,
                modifier = Modifier.padding(contentPadding),
            )
            else -> SeriesPage(
                state = state,
                series = series,
                contentPadding = contentPadding,
                onSearchSources = viewModel::findSource,
                onChoose = viewModel::choose,
                onGlobalSearch = { navigator.push(GlobalSearchRoute(it)) },
                onFeedback = {
                    viewModel.setFeedback(it)
                    navigator.pop()
                },
            )
        }
    }
}

@Composable
private fun SeriesPage(
    state: DiscoverMangaViewModel.State,
    series: CatalogueSeries,
    contentPadding: PaddingValues,
    onSearchSources: (String) -> Unit,
    onChoose: (SourceMatch) -> Unit,
    onGlobalSearch: (String) -> Unit,
    onFeedback: (DiscoverFeedback) -> Unit,
) {
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    // Kept here as the search field isn't shown while searching
    var query by rememberSaveable { mutableStateOf(series.title) }
    val manga = remember(series) { Manga.create().withCatalogueDetails(series) }

    LazyColumn(
        modifier = Modifier.imePadding(),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding() + MaterialTheme.padding.medium,
        ),
    ) {
        item(key = "info") {
            MangaInfoBox(
                isTabletUi = isTabletUi(),
                appBarPadding = contentPadding.calculateTopPadding(),
                manga = manga,
                source = remember { StubSource(id = manga.source, language = "", name = CATALOGUE_NAME) },
                sourceName = CATALOGUE_NAME,
                isStubSource = false,
                onCoverClick = {},
                doSearch = { query, _ -> onGlobalSearch(query) },
            )
        }
        item(key = "reason") {
            Column {
                state.pick?.let {
                    Text(
                        text = it.reason(),
                        modifier = Modifier.padding(
                            start = MaterialTheme.padding.medium,
                            top = MaterialTheme.padding.small,
                            end = MaterialTheme.padding.medium,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                FeedbackButtons(
                    onFeedback = onFeedback,
                    modifier = Modifier.padding(horizontal = MaterialTheme.padding.extraSmall),
                )
            }
        }
        item(key = "description") {
            ExpandableMangaDescription(
                defaultExpandState = false,
                description = manga.description,
                tagsProvider = { manga.genre },
                notes = "",
                onTagSearch = onGlobalSearch,
                onCopyTagToClipboard = { context.copyToClipboard(it, it) },
                onEditNotes = {},
            )
        }
        item(key = "sources") {
            SourceSection(
                state = state,
                query = query,
                onQueryChange = { query = it },
                onSearch = { onSearchSources(query) },
            )
        }
        items(
            items = state.matches,
            key = { "match-${it.source.id}-${it.manga.url}" },
        ) { match ->
            MatchItem(match, onClick = { onChoose(match) })
        }
    }
}

@Composable
private fun SourceSection(
    state: DiscoverMangaViewModel.State,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        val (title, summary) = when {
            state.matches.isNotEmpty() ->
                MR.strings.discover_choose_source to MR.strings.discover_choose_source_summary
            state.isSearching -> MR.strings.discover_finding_source to null
            else -> MR.strings.discover_no_source to MR.strings.discover_no_source_summary
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (state.isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
        }
        if (summary != null) {
            Text(
                text = stringResource(summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!state.isSearching || state.matches.isNotEmpty()) {
            SourceSearchField(query, onQueryChange, onSearch)
        }
    }
}

@Composable
private fun SourceSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val search = {
        keyboardController?.hide()
        onSearch()
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        trailingIcon = {
            IconButton(onClick = search) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Search,
                    contentDescription = stringResource(MR.strings.action_search),
                )
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }),
    )
}

@Composable
private fun MatchItem(
    match: SourceMatch,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        MangaCover.Book(data = match.manga, modifier = Modifier.width(48.dp))
        Column {
            Text(
                text = match.manga.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = match.source.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val CATALOGUE_NAME = "MangaBaka"
