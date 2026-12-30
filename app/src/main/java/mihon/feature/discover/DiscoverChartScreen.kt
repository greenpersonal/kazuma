package mihon.feature.discover

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.ChartType
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

/** All of a chart, laid out like browsing a source. */
@Composable
fun DiscoverChartScreen(type: ChartType, randomSeed: Float) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<DiscoverChartViewModel, DiscoverChartViewModel.Factory> {
        create(type, randomSeed)
    }
    val storedFilter by viewModel.filter.collectAsStateWithLifecycle()
    val allowedRatings by viewModel.allowedRatings.collectAsStateWithLifecycle()
    val filter = storedFilter.copy(contentRatings = storedFilter.contentRatings intersect allowedRatings)
    val displayMode by viewModel.displayMode.collectAsStateWithLifecycle()
    var isFiltering by remember { mutableStateOf(false) }
    val library by viewModel.library.collectAsStateWithLifecycle(initialValue = null)
    val entries = viewModel.entries.collectAsLazyPagingItems()
    val snackbarHostState = remember { SnackbarHostState() }
    val discoverViewModel = metroViewModel<DiscoverViewModel>()
    val feedbackHandler = rememberDiscoverFeedbackHandler(discoverViewModel, snackbarHostState)
    var preview by remember { mutableStateOf<SeriesPreview?>(null) }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(type.titleRes),
                subtitle = listOfNotNull(
                    filter.tracker.name,
                    filter.seriesType?.let { stringResource(it.titleRes) },
                ).joinToString(" • "),
                navigateUp = navigator::pop,
                actions = {
                    AppBarActions(
                        listOf(
                            displayModeAction(displayMode, onClick = viewModel::cycleDisplayMode),
                            filterAction(filter.isActive, onClick = { isFiltering = true }),
                        ),
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        PagedMangaGrid(
            entries = entries,
            identity = { "${it.first}-${it.second.remoteId}" },
            contentPadding = contentPadding,
            displayMode = displayMode,
            listKey = filter,
        ) { index, (tracker, entry) ->
            SeriesItem(
                displayMode = displayMode,
                title = entry.title,
                coverData = entry.toMangaCover(),
                isInLibrary = remember(library, entry) { library?.has(tracker, entry) == true },
                badge = "#${index + 1}".takeIf { type != ChartType.Random },
                onClick = { navigator.push(DiscoverMangaRoute(entry.remoteId, tracker.name)) },
                onLongClick = { preview = SeriesPreview(tracker, entry.remoteId) },
            )
        }
    }

    if (isFiltering) {
        ChartFilterSheet(
            filter = filter,
            allowedRatings = allowedRatings,
            trackers = viewModel.trackers(filter.seriesType),
            seriesTypes = viewModel.seriesTypes(filter.tracker),
            onChange = viewModel::setFilter,
            onDismissRequest = { isFiltering = false },
        )
    }
    preview?.let {
        SeriesPreviewSheet(it, discoverViewModel, feedbackHandler, onDismissRequest = { preview = null })
    }
}
