package mihon.feature.discover

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.util.secondaryItemAlpha

/** One row of picks as a list, with room to say what each is about and why it was picked. */
@Composable
fun DiscoverRowScreen(type: DiscoverRow.Type, subject: String?) {
    val navigator = LocalNavigator.current
    val snackbarHostState = remember { SnackbarHostState() }
    val viewModel = metroViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val feedbackHandler = rememberDiscoverFeedbackHandler(viewModel, snackbarHostState)
    var pickInSheet by remember { mutableStateOf<DiscoverPick?>(null) }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = rowTitle(type, subject),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        FastScrollLazyColumn(contentPadding = contentPadding) {
            items(
                items = state.rows.orEmpty().find { it.type == type && it.subject == subject }?.picks.orEmpty(),
                key = { it.series.id },
            ) { pick ->
                PickListItem(
                    pick = pick,
                    onClick = { navigator.push(DiscoverMangaRoute(pick.series.id)) },
                    onLongClick = { pickInSheet = pick },
                    modifier = Modifier
                        .animateItem()
                        .onSeen { viewModel.onPickSeen(pick.series.id) },
                )
            }
        }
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
        MangaCover.Book(data = series.toMangaCover(), modifier = Modifier.width(72.dp))
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
            Text(
                text = series.title,
                style = MaterialTheme.typography.bodyMedium,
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
                text = listOfNotNull(series.year?.toString(), series.description?.replace("*", "")).joinToString(" • "),
                modifier = Modifier.secondaryItemAlpha(),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
