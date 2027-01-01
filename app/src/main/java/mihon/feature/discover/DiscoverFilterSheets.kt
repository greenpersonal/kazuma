package mihon.feature.discover

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabbedDialog
import mihon.domain.discover.model.CatalogueQuery.Sort
import mihon.domain.discover.model.ChartFilter
import mihon.domain.discover.model.MoodRelationship
import mihon.domain.discover.model.MoodSearch
import mihon.domain.discover.model.PickFilter
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredroundedfilled.ViewList
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.roundedfilled.ViewCompact
import mihon.icons.materialsymbols.roundedfilled.ViewModule
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SortItem
import tachiyomi.presentation.core.i18n.stringResource

/** The same button on every tab, which shows when something is left out. */
@Composable
internal fun filterAction(isFiltered: Boolean, onClick: () -> Unit) = AppBar.Action(
    title = stringResource(MR.strings.action_filter),
    icon = MaterialSymbols.Rounded.FilterList,
    iconTint = MaterialTheme.colorScheme.primary.takeIf { isFiltered },
    onClick = onClick,
)

@Composable
internal fun PickFilterSheet(
    state: DiscoverViewModel.State,
    count: Int,
    onChange: (PickFilter) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val filter = state.filter
    val showLabel = if (state.expanding) {
        stringResource(MR.strings.discover_show_results)
    } else {
        stringResource(MR.strings.discover_filter_show, formatCount(count))
    }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        LazyColumn {
            sheetHeader(
                showLabel = showLabel,
                isResetEnabled = filter.isActive,
                onShow = onDismissRequest,
                onReset = { onChange(PickFilter()) },
            )
            pickFilterItems(filter, state.allowedRatings, onChange)
        }
    }
}

private fun LazyListScope.pickFilterItems(
    filter: PickFilter,
    allowedRatings: Set<SeriesContentRating>,
    onChange: (PickFilter) -> Unit,
) {
    item(key = "type") {
        HeadingItem(MR.strings.discover_filter_type)
        ToggleChips(SeriesType.entries, filter.seriesTypes, { it.titleRes }) {
            onChange(filter.copy(seriesTypes = it))
        }
    }
    item(key = "status") {
        HeadingItem(MR.strings.status)
        ToggleChips(STATUSES, filter.statuses, { it.titleRes ?: MR.strings.unknown }) {
            onChange(filter.copy(statuses = it))
        }
    }
    if (allowedRatings.size > 1) {
        item(key = "content") {
            HeadingItem(MR.strings.discover_filter_content)
            ToggleChips(allowedRatings.sorted(), filter.contentRatings, { it.titleRes }) {
                onChange(filter.copy(contentRatings = it))
            }
        }
    }
}

/** Changes apply once it's closed, as each of them means several searches. */
@Composable
internal fun MoodFilterSheet(
    state: DiscoverMoodViewModel.State,
    onHideRelationships: (Set<MoodRelationship>) -> Unit,
    onFilterChange: (PickFilter) -> Unit,
    onSortChange: (Sort?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val showLabel = stringResource(if (state.results) MR.strings.discover_show_results else MR.strings.action_apply)
    TabbedDialog(
        onDismissRequest = onDismissRequest,
        tabTitles = listOf(stringResource(MR.strings.action_filter), stringResource(MR.strings.action_sort)),
    ) { page ->
        LazyColumn {
            if (page == 0) {
                sheetHeader(
                    showLabel = showLabel,
                    isResetEnabled = state.isFiltered,
                    onShow = onDismissRequest,
                    onReset = {
                        onFilterChange(PickFilter())
                        onHideRelationships(emptySet())
                    },
                )
                item(key = "relationships") {
                    HeadingItem(MR.strings.mood_hide_relationships)
                    ToggleChips(
                        options = MoodRelationship.entries,
                        selected = state.hiddenRelationships,
                        titleRes = {
                            when (it) {
                                MoodRelationship.BoysLove -> MR.strings.mood_bl
                                MoodRelationship.GirlsLove -> MR.strings.mood_gl
                                MoodRelationship.Heterosexual -> MR.strings.mood_heterosexual
                            }
                        },
                        onChange = onHideRelationships,
                    )
                }
                pickFilterItems(state.filter, state.allowedRatings, onFilterChange)
            } else {
                moodSortItems(state.sort, onSortChange)
            }
        }
    }
}

private fun LazyListScope.moodSortItems(current: Sort?, onChange: (Sort?) -> Unit) {
    item(key = "best_match") {
        SortItem(
            label = stringResource(MR.strings.discover_sort_best_match),
            sortDescending = true.takeIf { current == null },
            onClick = { onChange(null) },
        )
    }
    items(MoodSearch.SORTS, key = { it.name }) { by ->
        val selected = current?.takeIf { it.by == by }
        SortItem(
            label = stringResource(by.titleRes),
            sortDescending = selected?.isDescending,
            onClick = { onChange(selected?.copy(isDescending = !selected.isDescending) ?: Sort(by)) },
        )
    }
}

/**
 * @param trackers those that have the charts
 * @param seriesTypes those that the tracker can narrow them down to, with null for all
 */
@Composable
internal fun ChartFilterSheet(
    filter: ChartFilter,
    allowedRatings: Set<SeriesContentRating>,
    trackers: List<MangaTracker>,
    seriesTypes: List<SeriesType?>,
    onChange: (ChartFilter) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val showLabel = stringResource(MR.strings.discover_show_results)
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        LazyColumn {
            sheetHeader(
                showLabel = showLabel,
                isResetEnabled = filter.isActive,
                onShow = onDismissRequest,
                onReset = { onChange(ChartFilter()) },
            )
            item(key = "site") {
                HeadingItem(MR.strings.discover_filter_site)
                ChoiceChips(trackers, filter.tracker, { it.name }) { onChange(filter.copy(tracker = it)) }
            }
            item(key = "type") {
                HeadingItem(MR.strings.discover_filter_type)
                ChoiceChips(
                    options = seriesTypes,
                    selected = filter.seriesType,
                    label = { stringResource(it.titleRes) },
                    onSelect = { onChange(filter.copy(seriesType = it)) },
                )
            }
            if (allowedRatings.size > 1) {
                item(key = "content") {
                    HeadingItem(MR.strings.discover_filter_content)
                    ContentFilter(filter.contentRatings, allowedRatings) { onChange(filter.copy(contentRatings = it)) }
                    if (filter.tracker != MangaTracker.MangaBaka) {
                        SheetInfo(stringResource(MR.strings.discover_filter_site_content_info, filter.tracker.name))
                    }
                }
            }
        }
    }
}

/** Lays out series like browsing a source does. */
@Composable
internal fun displayModeAction(mode: LibraryDisplayMode, onClick: () -> Unit) = AppBar.Action(
    title = stringResource(MR.strings.action_display_mode),
    icon = when (mode) {
        LibraryDisplayMode.List -> MaterialSymbols.AutoMirroredRoundedFilled.ViewList
        LibraryDisplayMode.ComfortableGrid -> MaterialSymbols.RoundedFilled.ViewModule
        else -> MaterialSymbols.RoundedFilled.ViewCompact
    },
    onClick = onClick,
)

@Composable
private fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    ChipFlow {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(text = label(option)) },
            )
        }
    }
}
