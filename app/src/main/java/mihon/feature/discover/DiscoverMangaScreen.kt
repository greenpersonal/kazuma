package mihon.feature.discover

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.components.GlobalSearchCardRow
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.manga.components.ExpandableMangaDescription
import eu.kanade.presentation.manga.components.MangaActionButton
import eu.kanade.presentation.manga.components.MangaInfoBox
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.LocaleHelper
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.interactor.SourceMatch
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.withCatalogueDetails
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Block
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.Search
import mihon.presentation.core.util.isTabletUi
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.secondaryItemAlpha

/**
 * The page of a series in the catalogue, which turns into the usual manga page once it's found on a source.
 */
@Composable
fun DiscoverMangaScreen(tracker: MangaTracker, remoteId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<DiscoverMangaViewModel, DiscoverMangaViewModel.Factory> {
        create(tracker, remoteId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val mangaId = state.mangaId
    if (mangaId != null) {
        MangaScreen(mangaId = mangaId, fromSource = true)
        return
    }

    val series = state.series
    var searchQuery by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(
        topBar = {
            if (searchQuery != null) {
                SearchToolbar(
                    searchQuery = searchQuery,
                    onChangeSearchQuery = { searchQuery = it },
                    navigateUp = { searchQuery = null },
                    placeholderText = stringResource(MR.strings.action_search_hint),
                    onSearch = viewModel::findSource,
                )
            } else {
                AppBar(
                    title = null,
                    backgroundColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                    navigateUp = navigator::pop,
                    actions = {
                        if (series != null) {
                            AppBarActions(
                                listOf(
                                    AppBar.Action(
                                        title = stringResource(MR.strings.action_search),
                                        icon = MaterialSymbols.Rounded.Search,
                                        onClick = { searchQuery = series.title },
                                    ),
                                ),
                            )
                        }
                    },
                )
            }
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
                onClickSource = { navigator.push(BrowseSourceRoute(it.id, series.title)) },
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
    onClickSource: (Source) -> Unit,
    onChoose: (SourceMatch) -> Unit,
    onGlobalSearch: (String) -> Unit,
    onFeedback: (DiscoverFeedback) -> Unit,
) {
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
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
        item(key = "actions") {
            val color = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
            Row(modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
                MangaActionButton(
                    title = stringResource(MR.strings.discover_not_for_me),
                    icon = MaterialSymbols.Rounded.Block,
                    color = color,
                    onClick = { onFeedback(DiscoverFeedback.NotForMe) },
                )
                MangaActionButton(
                    title = stringResource(MR.strings.discover_already_read),
                    icon = MaterialSymbols.Rounded.DoneAll,
                    color = color,
                    onClick = { onFeedback(DiscoverFeedback.AlreadyRead) },
                )
            }
        }
        state.pick?.let { pick ->
            item(key = "reason") {
                Text(
                    text = pick.reason(),
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.padding.medium,
                        vertical = MaterialTheme.padding.small,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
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
            SourceSection(state)
        }
        state.matches.groupBy { it.source }.forEach { (source, matches) ->
            item(key = "source-${source.id}") {
                GlobalSearchResultItem(
                    title = source.name,
                    subtitle = LocaleHelper.getLocalizedDisplayName(source.legacyLang),
                    onClick = { onClickSource(source) },
                ) {
                    GlobalSearchCardRow(
                        titles = matches.map { it.manga },
                        getManga = { rememberUpdatedState(it) },
                        onClick = { manga -> onChoose(matches.first { it.manga.url == manga.url }) },
                        onLongClick = { manga -> onChoose(matches.first { it.manga.url == manga.url }) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceSection(state: DiscoverMangaViewModel.State) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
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
                modifier = Modifier.secondaryItemAlpha(),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private const val CATALOGUE_NAME = "MangaBaka"
