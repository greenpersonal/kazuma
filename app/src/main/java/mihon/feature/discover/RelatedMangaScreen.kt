package mihon.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.theme.MangaTheme
import mihon.core.navigation.LocalNavigator
import mihon.feature.discover.RelatedMangaViewModel.RecommendationLoad
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import soup.compose.material.motion.animation.materialSharedAxisX
import soup.compose.material.motion.animation.rememberSlideDistance
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen

/** Everything that goes with a manga, by why it does. */
@Composable
fun RelatedMangaScreen(mangaId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<RelatedMangaViewModel, RelatedMangaViewModel.Factory> {
        create(mangaId = mangaId, isComplete = true)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val discoverViewModel = metroViewModel<DiscoverViewModel>()
    val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
    var preview by remember { mutableStateOf<SeriesPreview?>(null) }

    val shelves = listOf(
        Shelf(Section.Series, stringResource(MR.strings.related_same_series), state.sameSeries),
        Shelf(Section.Similar, stringResource(MR.strings.related_recommended), state.recommended),
        Shelf(Section.Source, stringResource(MR.strings.related_from_source, state.sourceName), state.fromSource),
        Shelf(
            Section.Creators,
            stringResource(MR.strings.related_by_creators, state.creators.joinToString()),
            state.byCreators,
        ),
    ).filter { it.entries.isNotEmpty() || (it.section == Section.Similar && state.canExpandRecommendations) }
    var selected by rememberSaveable(mangaId) { mutableStateOf<Section?>(null) }
    LaunchedEffect(selected, state.canExpandRecommendations) {
        if (selected == Section.Similar && state.canExpandRecommendations) viewModel.loadExpandedRecommendations()
    }
    val active = shelves.firstOrNull { it.section == selected }
    val shelfScroll = rememberLazyListState()
    val rowScroll = Section.entries.associateWith { rememberLazyListState() }
    BackHandler(enabled = active != null && preview == null) { selected = null }

    val manga by viewModel.coverManga.collectAsStateWithLifecycle()
    val slideDistance = rememberSlideDistance()
    MangaTheme(manga, cacheOnly = true) {
        AnimatedContent(
            targetState = active?.section,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                materialSharedAxisX(forward = targetState != null, slideDistance = slideDistance)
            },
            label = "Related shelf",
        ) { section ->
            val displayedShelf = shelves.firstOrNull { it.section == section }
            Scaffold(
                topBar = { scrollBehavior ->
                    AppBar(
                        title = displayedShelf?.title ?: stringResource(MR.strings.related_manga),
                        navigateUp = {
                            if (active != null) selected = null else navigator.pop()
                        },
                        scrollBehavior = scrollBehavior,
                        actions = {
                            if (displayedShelf?.section == Section.Similar) {
                                when (state.recommendationLoad) {
                                    RecommendationLoad.Loading -> Box(
                                        Modifier.size(48.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                    }
                                    RecommendationLoad.Failed -> IconButton(
                                        onClick = viewModel::loadExpandedRecommendations,
                                    ) {
                                        Icon(MaterialSymbols.Rounded.Refresh, stringResource(MR.strings.action_retry))
                                    }
                                    else -> Unit
                                }
                            }
                        },
                    )
                },
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            ) { contentPadding ->
                if (state.isLoading) {
                    LoadingScreen(Modifier.padding(contentPadding))
                    return@Scaffold
                }
                if (state.isEmpty) {
                    EmptyScreen(
                        stringRes = if (state.hasFailed) MR.strings.related_failed else MR.strings.no_results_found,
                        modifier = Modifier.padding(contentPadding),
                        actions = listOf(
                            EmptyScreenAction(
                                MR.strings.action_retry,
                                MaterialSymbols.Rounded.Refresh,
                                viewModel::load,
                            ),
                        )
                            .filter { state.hasFailed },
                    )
                    return@Scaffold
                }

                val itemContent: @Composable (RelatedItem) -> Unit = { item ->
                    RelatedMangaItem(
                        item = item,
                        asList = displayedShelf != null,
                        onClick = { navigator.open(item) },
                        onLongClick = {
                            when (item) {
                                is RelatedItem.InCatalogue -> {
                                    preview = SeriesPreview(MangaTracker.MangaBaka, item.series.id, item.series)
                                }
                                is RelatedItem.OnSource -> navigator.open(item)
                            }
                        },
                    )
                }
                if (displayedShelf != null) {
                    if (displayedShelf.section == Section.Similar && displayedShelf.entries.isEmpty() &&
                        state.recommendationLoad == RecommendationLoad.Loaded
                    ) {
                        EmptyScreen(
                            stringRes = MR.strings.no_results_found,
                            modifier = Modifier.padding(contentPadding),
                        )
                        return@Scaffold
                    }
                    FastScrollLazyColumn(contentPadding = contentPadding) {
                        items(displayedShelf.entries) { itemContent(it) }
                    }
                } else {
                    LazyColumn(state = shelfScroll, contentPadding = contentPadding) {
                        items(shelves, key = { it.section.name }) { shelf ->
                            GlobalSearchResultItem(
                                title = shelf.title,
                                subtitle = "",
                                onClick = { selected = shelf.section },
                            ) {
                                LazyRow(
                                    state = rowScroll.getValue(shelf.section),
                                    contentPadding = PaddingValues(MaterialTheme.padding.small),
                                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
                                ) {
                                    items(shelf.entries) { item ->
                                        Box(Modifier.width(96.dp)) { itemContent(item) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        preview?.let {
            SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
        }
    }
}

private enum class Section { Series, Similar, Source, Creators }

private data class Shelf(val section: Section, val title: String, val entries: List<RelatedItem>)
