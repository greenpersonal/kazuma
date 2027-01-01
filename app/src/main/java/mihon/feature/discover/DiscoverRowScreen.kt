package mihon.feature.discover

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.manga.components.MangaCover
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/** One row of picks as a list, with room to say what each is about and why it was picked. */
@Composable
fun DiscoverRowScreen(type: DiscoverRow.Type, subject: String?) {
    val navigator = LocalNavigator.current
    val snackbarHostState = remember { SnackbarHostState() }
    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val feedbackHandler = rememberDiscoverFeedbackHandler(viewModel, snackbarHostState)
    var isFiltering by remember { mutableStateOf(false) }
    val isExtra = type == DiscoverRow.Type.MoreForYou
    val retry = rememberExpansionRetry(viewModel, state, enabled = isExtra && !isFiltering)
    LaunchedEffect(isFiltering, state.isLoading, state.request) {
        if (isExtra && !isFiltering && !state.isLoading && state.request == null) {
            val _ = navigator.pop()
        }
    }
    val picks = state.rows.orEmpty().find { it.type == type && it.subject == subject }?.picks.orEmpty()
    var pickInSheet by remember { mutableStateOf<DiscoverPick?>(null) }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = rowTitle(type, subject),
                navigateUp = navigator::pop,
                actions = {
                    AppBarActions(
                        listOf(filterAction(isFiltered = state.filter.isActive, onClick = { isFiltering = true })),
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        if (picks.isEmpty() && state.rows != null) {
            if (isExtra && (state.expanding || state.expansionFailed)) {
                ExpansionStatus(state.expansionFailed, retry, Modifier.padding(contentPadding))
                return@Scaffold
            }
            tachiyomi.presentation.core.screens.EmptyScreen(
                stringRes = MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
            )
        }
        FastScrollLazyColumn(contentPadding = contentPadding) {
            if (isExtra && (state.expanding || state.expansionFailed)) {
                item { ExpansionStatus(state.expansionFailed, retry) }
            }
            items(
                items = picks,
                key = { it.series.id },
            ) { pick ->
                PickListItem(
                    pick = pick,
                    isInLibrary = pick.series.id in state.libraryIds,
                    onClick = { navigator.push(DiscoverMangaRoute(pick.series.id)) },
                    onLongClick = { pickInSheet = pick },
                    modifier = Modifier
                        .animateItem()
                        .onSeen { viewModel.onPickSeen(pick.series.id) },
                )
            }
        }
    }

    if (isFiltering) {
        PickFilterSheet(
            state = state,
            count = picks.size,
            onChange = viewModel::setFilter,
            onDismissRequest = { isFiltering = false },
        )
    }
    pickInSheet?.let { pick ->
        DiscoverPickSheet(
            pick = pick,
            onDismissRequest = { pickInSheet = null },
            onFeedback = {
                pickInSheet = null
                feedbackHandler.give(pick.series, it)
            },
        )
    }
}

@Composable
private fun PickListItem(
    pick: DiscoverPick,
    isInLibrary: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val series = pick.series
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        Box {
            MangaCover.Book(data = series.toMangaCover(), modifier = Modifier.width(72.dp))
            Row(Modifier.padding(4.dp)) { InLibraryBadge(enabled = isInLibrary) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
            Text(
                text = series.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pick.reason(),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    series.year?.toString(),
                    series.status.titleRes?.let {
                        stringResource(it)
                    },
                ).joinToString(" • "),
                modifier = Modifier.secondaryItemAlpha(),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
