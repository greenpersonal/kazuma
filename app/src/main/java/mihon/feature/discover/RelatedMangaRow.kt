package mihon.feature.discover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import eu.kanade.presentation.manga.components.MangaCover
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

/** Keep the chapter list stable until the reader requests a preview. */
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
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(mangaId) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val preview = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<RelatedItem.InCatalogue?>(null)
    }
    preview.value?.let { item ->
        SeriesSheet(item.series, { preview.value = null }, null)
    }

    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(
            start = MaterialTheme.padding.small,
            end = MaterialTheme.padding.medium,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = stringResource(if (expanded) MR.strings.related_hide else MR.strings.related_show)
        Text(
            text = stringResource(MR.strings.related_manga) + if (expanded) "  −" else "  +",
            modifier = Modifier.weight(1f)
                .padding(
                    top = MaterialTheme.padding.extraSmall,
                    bottom = MaterialTheme.padding.extraSmall,
                    end = MaterialTheme.padding.extraSmall,
                )
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = label) { expanded = !expanded }
                .padding(horizontal = MaterialTheme.padding.small, vertical = 12.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        androidx.compose.material3.TextButton(onClick = { navigator.push(RelatedMangaRoute(mangaId)) }) {
            Text(stringResource(MR.strings.related_view_all))
        }
    }
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(animationSpec = tween(200), expandFrom = Alignment.Top),
        exit = shrinkVertically(animationSpec = tween(200), shrinkTowards = Alignment.Top),
    ) {
        // Reserve the same cover and three title lines during loading, errors and horizontal scrolling.
        val lines = with(androidx.compose.ui.platform.LocalDensity.current) {
            MaterialTheme.typography.titleSmall.lineHeight.toDp() * 3
        }
        val slot = Modifier.fillMaxWidth().height(152.dp + lines + MaterialTheme.padding.small * 2)
        if (items.isEmpty()) {
            val message = when {
                state.isLoading -> MR.strings.loading
                state.hasFailed -> MR.strings.related_failed
                else -> MR.strings.no_results_found
            }
            Box(modifier = slot, contentAlignment = Alignment.Center) {
                Text(stringResource(message), modifier = Modifier.padding(MaterialTheme.padding.medium))
            }
        } else {
            LazyRow(
                modifier = slot,
                contentPadding = PaddingValues(MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
            ) {
                items(items) { item ->
                    Box(modifier = Modifier.width(96.dp)) {
                        RelatedMangaItem(
                            item = item,
                            onClick = { navigator.open(item) },
                            onLongClick = {
                                if (item is RelatedItem.InCatalogue) preview.value = item else navigator.open(item)
                            },
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider()
}

@Composable
internal fun RelatedMangaItem(
    item: RelatedItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    asList: Boolean = false,
) {
    val cover = when (item) {
        is RelatedItem.InCatalogue -> item.series.toMangaCover()
        is RelatedItem.OnSource -> item.manga.asMangaCover()
    }
    if (asList) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            verticalAlignment = Alignment.Top,
        ) {
            Box {
                MangaCover.Book(data = cover, modifier = Modifier.width(88.dp))
                Row(Modifier.padding(4.dp)) { InLibraryBadge(enabled = item.isInLibrary) }
            }
            RelatedDetails(item, Modifier.weight(1f))
        }
        return
    }
    MangaComfortableGridItem(
        title = item.title,
        titleMaxLines = 3,
        coverData = cover,
        coverBadgeStart = { InLibraryBadge(enabled = item.isInLibrary) },
        coverBadgeBottomStart = {
            (item as? RelatedItem.InCatalogue)?.relation?.titleRes?.let {
                Badge(text = stringResource(it), maxLines = Int.MAX_VALUE)
            }
        },
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun RelatedDetails(item: RelatedItem, modifier: Modifier) {
    val listing = item as? RelatedItem.InCatalogue
    val series = listing?.series
    val source = (item as? RelatedItem.OnSource)?.manga
    val creators = series?.let { it.authors + it.artists }
        ?: listOfNotNull(source?.author, source?.artist)
    val genres = series?.genres ?: source?.genre.orEmpty()
    val details = listOfNotNull(
        listing?.rating?.takeIf { it > 0 }?.let { "★ %.1f".format(it / 10) },
        series?.year?.toString(),
        (series?.status ?: source?.status)?.titleRes?.let { stringResource(it) },
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        listing?.relation?.titleRes?.let {
            Text(
                text = stringResource(it),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        val author = creators.filter { it.isNotBlank() }.distinct().joinToString()
        if (author.isNotEmpty()) {
            Text(author, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (details.isNotEmpty()) {
            Text(
                text = details.joinToString("  ·  "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        val summary = genres.take(4).joinToString().ifBlank {
            (series?.description ?: source?.description).orEmpty().replace("*", "").trim()
        }
        if (summary.isNotBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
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
