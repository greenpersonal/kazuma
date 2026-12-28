package mihon.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.library.components.CommonMangaItemDefaults
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.core.navigation.Navigator
import mihon.core.navigation.RelatedMangaRoute
import mihon.domain.discover.model.SeriesRelation
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** What goes with a manga, for on its page. Leaves no trace when there's nothing. */
@Composable
fun RelatedMangaRow(mangaId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<RelatedMangaViewModel, RelatedMangaViewModel.Factory>(
        key = "related-$mangaId",
    ) {
        create(mangaId = mangaId, isComplete = false)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val items = state.preview
    if (items.isEmpty() && !state.isLoading) return

    GlobalSearchResultItem(
        title = stringResource(MR.strings.related_manga),
        subtitle = stringResource(
            if (state.sameSeries.isEmpty()) MR.strings.related_recommended else MR.strings.related_manga_summary,
        ),
        onClick = { navigator.push(RelatedMangaRoute(mangaId)) },
    ) {
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // About as high as the row, so the chapters don't move as much once it's there
                    .height(208.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@GlobalSearchResultItem
        }
        LazyRow(
            contentPadding = PaddingValues(MaterialTheme.padding.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        ) {
            items(items) { item ->
                Box(modifier = Modifier.width(96.dp)) {
                    RelatedMangaItem(
                        item = item,
                        onClick = { navigator.open(item) },
                        onLongClick = { navigator.open(item) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun RelatedMangaItem(
    item: RelatedItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    MangaComfortableGridItem(
        title = item.title,
        titleMaxLines = 3,
        coverData = when (item) {
            is RelatedItem.InCatalogue -> item.series.toMangaCover()
            is RelatedItem.OnSource -> item.manga.asMangaCover()
        },
        coverBadgeStart = {
            InLibraryBadge(enabled = item.isInLibrary)
            (item as? RelatedItem.InCatalogue)?.relation?.titleRes?.let { Badge(text = stringResource(it)) }
        },
        coverAlpha = if (item.isInLibrary) CommonMangaItemDefaults.BrowseFavoriteCoverAlpha else 1f,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

internal fun Navigator.open(item: RelatedItem) {
    push(
        when (item) {
            is RelatedItem.InCatalogue -> DiscoverMangaRoute(item.series.id)
            is RelatedItem.OnSource -> MangaRoute(item.manga.id, fromSource = true)
        },
    )
}

private val SeriesRelation.titleRes: StringResource?
    get() = when (this) {
        SeriesRelation.Prequel -> MR.strings.relation_prequel
        SeriesRelation.MainStory -> MR.strings.relation_main_story
        SeriesRelation.Sequel -> MR.strings.relation_sequel
        SeriesRelation.SideStory -> MR.strings.relation_side_story
        SeriesRelation.SpinOff -> MR.strings.relation_spin_off
        SeriesRelation.Alternative -> MR.strings.relation_alternative
        SeriesRelation.Adaptation -> MR.strings.relation_adaptation
        SeriesRelation.Other -> null
    }
