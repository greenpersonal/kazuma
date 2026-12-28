package mihon.feature.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueQuery.Sort
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import mihon.feature.discover.DiscoverCatalogueViewModel.Sheet
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.CollapsibleBox
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.components.SortItem
import tachiyomi.presentation.core.components.material.Button
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun CatalogueSheets(
    viewModel: DiscoverCatalogueViewModel,
    state: DiscoverCatalogueViewModel.State,
) {
    val onDismissRequest = { viewModel.showSheet(null) }
    when (state.sheet) {
        null -> Unit
        Sheet.Sort -> SortSheet(
            query = state.query,
            isOffline = state.isOffline,
            onChange = viewModel::setQuery,
            onShuffle = viewModel::shuffle,
            onDismissRequest = onDismissRequest,
        )
        Sheet.Tags -> TagSheet(
            state = state,
            onChange = viewModel::setQuery,
            onRetry = viewModel::loadTags,
            onDismissRequest = onDismissRequest,
        )
        Sheet.Filters -> FilterSheet(
            state = state,
            onChange = viewModel::setQuery,
            onSave = viewModel::saveSearch,
            onChooseTags = { viewModel.showSheet(Sheet.Tags) },
            onDismissRequest = onDismissRequest,
        )
    }
}

@Composable
private fun SortSheet(
    query: CatalogueQuery,
    isOffline: Boolean,
    onChange: (CatalogueQuery) -> Unit,
    onShuffle: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val current = query.sort ?: Sort(Sort.By.Popularity).takeIf { query.text.isEmpty() }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        LazyColumn(modifier = Modifier.padding(vertical = MaterialTheme.padding.small)) {
            if (query.text.isNotEmpty()) {
                item {
                    SortItem(
                        label = stringResource(MR.strings.discover_sort_best_match),
                        sortDescending = true.takeIf { current == null },
                        onClick = { onChange(query.copy(sort = null)) },
                    )
                }
            }
            Sort.By.entries.forEach { by ->
                item {
                    if (by.isOfflineOnly && !isOffline) {
                        NeedsDownloadItem(stringResource(by.titleRes))
                        return@item
                    }
                    SortItem(
                        label = stringResource(by.titleRes),
                        sortDescending = current?.isDescending.takeIf { current?.by == by },
                        onClick = {
                            val sort = if (current?.by == by) {
                                current.copy(isDescending = !current.isDescending)
                            } else {
                                Sort(by)
                            }
                            onChange(query.copy(sort = sort))
                            if (by == Sort.By.Random) onShuffle()
                        },
                    )
                }
            }
            if (!isOffline) item { NeedsDownloadInfo() }
        }
    }
}

@Composable
private fun TagSheet(
    state: DiscoverCatalogueViewModel.State,
    onChange: (CatalogueQuery) -> Unit,
    onRetry: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val query = state.query
    var text by remember { mutableStateOf("") }
    val chosen = (query.includedTags + query.excludedTags)
    val onToggle = { tag: CatalogueQuery.Tag -> onChange(query.toggleTag(tag)) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        LazyColumn {
            sheetHeader(state, isResetEnabled = chosen.isNotEmpty(), onDismissRequest, onReset = {
                onChange(query.copy(includedTags = emptyList(), excludedTags = emptyList(), matchAnyTag = false))
            })
            item(key = "search") {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsItemsPaddings.Horizontal, vertical = MaterialTheme.padding.small),
                    label = { Text(text = stringResource(MR.strings.discover_genres_search)) },
                    singleLine = true,
                )
            }
            // These stay the same height, so that the second tap lands on the same tag
            item(key = "chosen") {
                LazyRow(
                    modifier = Modifier.height(FilterChipDefaults.Height + MaterialTheme.padding.medium),
                    contentPadding = PaddingValues(horizontal = SettingsItemsPaddings.Horizontal),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (chosen.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(MR.strings.discover_genres_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(chosen) { TagChip(it, query, onToggle) }
                }
                MatchChips(query, onChange)
            }
            when (state.tags) {
                DiscoverCatalogueViewModel.Tags.Loading -> item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(MaterialTheme.padding.large),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                DiscoverCatalogueViewModel.Tags.Failed -> item(key = "failed") {
                    Row(
                        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = stringResource(MR.strings.discover_genres_failed), modifier = Modifier.weight(1f))
                        TextButton(onClick = onRetry) { Text(text = stringResource(MR.strings.action_retry)) }
                    }
                }
                is DiscoverCatalogueViewModel.Tags.Loaded -> if (text.isBlank()) {
                    allTags(state.allowedTags, query, onToggle)
                } else {
                    item(key = "found") {
                        val found = state.findTags(text.trim()).take(MAX_TAGS_SHOWN)
                        if (found.isEmpty()) {
                            Text(
                                text = stringResource(MR.strings.no_results_found),
                                modifier = Modifier.padding(SettingsItemsPaddings.Horizontal),
                            )
                        }
                        TagChips(tags = found.map { it.toQueryTag() }, query = query, onToggle = onToggle)
                    }
                }
            }
        }
    }
}

/** The genres, and the most used tags of every group. The rest is there for whoever searches for them. */
private fun LazyListScope.allTags(
    tags: List<BrowsableTag>,
    query: CatalogueQuery,
    onToggle: (CatalogueQuery.Tag) -> Unit,
) {
    val (genres, others) = tags.partition { it.isGenre }
    item(key = "genres") {
        HeadingItem(MR.strings.discover_genres)
        TagChips(tags = genres.sortedBy { it.name }.map { it.toQueryTag() }, query = query, onToggle = onToggle)
    }
    others.groupBy { it.group }.entries.sortedBy { it.key }.forEach { (group, groupTags) ->
        item(key = "group-$group") {
            CollapsibleBox(heading = group) {
                TagChips(
                    tags = groupTags.take(MAX_TAGS_SHOWN).map { it.toQueryTag() },
                    query = query,
                    onToggle = onToggle,
                )
            }
        }
    }
}

private fun BrowsableTag.toQueryTag() = CatalogueQuery.Tag(id, name)

@Composable
private fun TagChips(
    tags: List<CatalogueQuery.Tag>,
    query: CatalogueQuery,
    onToggle: (CatalogueQuery.Tag) -> Unit,
) {
    ChipFlow {
        tags.forEach { TagChip(it, query, onToggle) }
    }
}

@Composable
private fun TagChip(
    tag: CatalogueQuery.Tag,
    query: CatalogueQuery,
    onToggle: (CatalogueQuery.Tag) -> Unit,
) {
    val isIncluded = query.includedTags.any { it.id == tag.id }
    val isExcluded = query.excludedTags.any { it.id == tag.id }
    FilterChip(
        selected = isIncluded || isExcluded,
        onClick = { onToggle(tag) },
        label = {
            Text(text = tag.name, textDecoration = TextDecoration.LineThrough.takeIf { isExcluded })
        },
        leadingIcon = if (isIncluded || isExcluded) {
            {
                Icon(
                    imageVector = if (isExcluded) {
                        MaterialSymbols.Rounded.Close
                    } else {
                        MaterialSymbols.Rounded.Check
                    },
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        colors = if (isExcluded) {
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        } else {
            FilterChipDefaults.filterChipColors()
        },
    )
}

@Composable
private fun MatchChips(query: CatalogueQuery, onChange: (CatalogueQuery) -> Unit) {
    ChipFlow {
        listOf(false to MR.strings.discover_match_all, true to MR.strings.discover_match_any).forEach { (any, title) ->
            FilterChip(
                selected = query.matchAnyTag == any,
                onClick = { onChange(query.copy(matchAnyTag = any)) },
                enabled = query.includedTags.size > 1,
                label = { Text(text = stringResource(title)) },
            )
        }
    }
}

@Composable
private fun FilterSheet(
    state: DiscoverCatalogueViewModel.State,
    onChange: (CatalogueQuery) -> Unit,
    onSave: (String) -> Unit,
    onChooseTags: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val query = state.query
    var isSaving by remember { mutableStateOf(false) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        LazyColumn {
            sheetHeader(
                state = state,
                isResetEnabled = query != query.withoutFilters(),
                onDismissRequest = onDismissRequest,
                onReset = { onChange(query.withoutFilters()) },
                onSave = { isSaving = true },
            )
            item(key = "type") {
                HeadingItem(MR.strings.discover_filter_type)
                ToggleChips(SeriesType.entries, query.seriesTypes, { it.titleRes }) {
                    onChange(query.copy(seriesTypes = it))
                }
            }
            item(key = "tags") {
                HeadingItem(MR.strings.discover_genres_and_tags)
                TagChips(query.includedTags + query.excludedTags, query) { onChange(query.toggleTag(it)) }
                if (query.includedTags.size > 1) MatchChips(query, onChange)
                ChipFlow {
                    AssistChip(
                        onClick = onChooseTags,
                        label = { Text(text = stringResource(MR.strings.discover_genres_choose)) },
                        trailingIcon = {
                            Icon(MaterialSymbols.Rounded.KeyboardArrowDown, contentDescription = null)
                        },
                    )
                }
            }
            item(key = "year") {
                HeadingItem(MR.strings.discover_filter_year)
                NumberRange(
                    from = query.yearFrom,
                    to = query.yearTo,
                    allowed = 1800..2100,
                    fromLabel = MR.strings.discover_filter_from,
                    toLabel = MR.strings.discover_filter_to,
                    onChange = { from, to -> onChange(query.copy(yearFrom = from, yearTo = to)) },
                )
                ChipFlow {
                    DECADES.forEach { decade ->
                        val isSelected = query.yearFrom == decade && query.yearTo == decade + 9
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onChange(
                                    query.copy(
                                        yearFrom = decade.takeIf { !isSelected },
                                        yearTo = (decade + 9).takeIf { !isSelected },
                                    ),
                                )
                            },
                            label = { Text(text = stringResource(MR.strings.discover_filter_decade, decade)) },
                        )
                    }
                }
            }
            item(key = "status") {
                HeadingItem(MR.strings.status)
                ToggleChips(STATUSES, query.statuses, { it.titleRes ?: MR.strings.unknown }) {
                    onChange(query.copy(statuses = it))
                }
            }
            item(key = "chapters") {
                HeadingItem(MR.strings.discover_filter_chapters)
                NumberRange(
                    from = query.chaptersFrom,
                    to = query.chaptersTo,
                    allowed = 1..99_999,
                    fromLabel = MR.strings.discover_filter_min,
                    toLabel = MR.strings.discover_filter_max,
                    onChange = { from, to -> onChange(query.copy(chaptersFrom = from, chaptersTo = to)) },
                )
            }
            item(key = "rating") {
                HeadingItem(MR.strings.discover_sort_rating)
                SliderItem(
                    value = query.minRating ?: 0,
                    valueRange = 0..9,
                    label = stringResource(MR.strings.discover_filter_rating),
                    valueString = query.minRating?.toString() ?: stringResource(MR.strings.discover_filter_rating_any),
                    onChange = { rating -> onChange(query.copy(minRating = rating.takeIf { it > 0 })) },
                )
                if (state.isOffline) {
                    CatalogueQuery.RATING_TRACKERS.forEach { tracker ->
                        val minRating = query.minTrackerRatings[tracker]
                        SliderItem(
                            value = minRating ?: 0,
                            valueRange = 0..9,
                            label = stringResource(MR.strings.discover_filter_tracker_rating, tracker.name),
                            valueString = minRating?.toString()
                                ?: stringResource(MR.strings.discover_filter_rating_any),
                            onChange = { rating ->
                                val others = query.minTrackerRatings - tracker
                                onChange(
                                    query.copy(
                                        minTrackerRatings = if (rating > 0) others + (tracker to rating) else others,
                                    ),
                                )
                            },
                        )
                    }
                } else {
                    NeedsDownloadItem(stringResource(MR.strings.discover_filter_other_ratings))
                }
            }
            item(key = "readers") {
                if (state.isOffline) {
                    HeadingItem(MR.strings.discover_filter_rating_count)
                    NumberField(
                        label = stringResource(MR.strings.discover_filter_min),
                        value = query.minRatingCount,
                        allowed = 1..MAX_NUMBER,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SettingsItemsPaddings.Horizontal),
                    ) { onChange(query.copy(minRatingCount = it)) }
                    HeadingItem(MR.strings.discover_filter_rank)
                    NumberRange(
                        from = query.rankFrom,
                        to = query.rankTo,
                        allowed = 1..MAX_NUMBER,
                        fromLabel = MR.strings.discover_filter_from,
                        toLabel = MR.strings.discover_filter_to,
                        onChange = { from, to -> onChange(query.copy(rankFrom = from, rankTo = to)) },
                    )
                } else {
                    NeedsDownloadItem(stringResource(MR.strings.discover_filter_rating_count))
                    NeedsDownloadItem(stringResource(MR.strings.discover_filter_rank))
                }
            }
            item(key = "content") {
                HeadingItem(MR.strings.discover_filter_content)
                val allowed = state.allowedRatings.sorted()
                val chosen = query.contentRatings.ifEmpty { state.allowedRatings } intersect state.allowedRatings
                allowed.forEach { rating ->
                    CheckboxItem(label = stringResource(rating.titleRes), checked = rating in chosen) {
                        val new = if (rating in chosen) chosen - rating else chosen + rating
                        // None of them would leave nothing to find
                        if (new.isNotEmpty()) {
                            onChange(query.copy(contentRatings = if (new.size == allowed.size) emptySet() else new))
                        }
                    }
                }
                if (allowed.size < SeriesContentRating.entries.size) {
                    SheetInfo(stringResource(MR.strings.discover_filter_content_info))
                }
            }
            item(key = "hide") {
                HeadingItem(MR.strings.discover_filter_hide)
                CheckboxItem(stringResource(MR.strings.discover_filter_hide_library), query.hideLibrary) {
                    onChange(query.copy(hideLibrary = !query.hideLibrary))
                }
                HIDEABLE_STATUSES.forEach { (status, title) ->
                    CheckboxItem(stringResource(title), status in query.hideStatuses) {
                        val statuses = query.hideStatuses
                        onChange(
                            query.copy(
                                hideStatuses = if (status in statuses) statuses - status else statuses + status,
                            ),
                        )
                    }
                }
                SheetInfo(
                    if (state.listTrackers.isEmpty()) {
                        stringResource(MR.strings.discover_filter_hide_no_lists)
                    } else {
                        stringResource(MR.strings.discover_filter_hide_lists, state.listTrackers.joinToString())
                    },
                )
                CheckboxItem(stringResource(MR.strings.discover_filter_hide_marked), query.hideMarked) {
                    onChange(query.copy(hideMarked = !query.hideMarked))
                }
                if (!state.isOffline) {
                    HorizontalDivider()
                    NeedsDownloadInfo()
                }
            }
        }
    }

    if (isSaving) {
        SearchNameDialog(
            initialName = "",
            onDismissRequest = { isSaving = false },
            onConfirm = onSave,
        )
    }
}

/** Results change while choosing, so the button tells how many there are. */
private fun LazyListScope.sheetHeader(
    state: DiscoverCatalogueViewModel.State,
    isResetEnabled: Boolean,
    onDismissRequest: () -> Unit,
    onReset: () -> Unit,
    onSave: (() -> Unit)? = null,
) {
    stickyHeader(key = "header") {
        Column(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(modifier = Modifier.padding(MaterialTheme.padding.small)) {
                TextButton(onClick = onReset, enabled = isResetEnabled) {
                    Text(text = stringResource(MR.strings.action_reset))
                }
                Spacer(modifier = Modifier.weight(1f))
                if (onSave != null) {
                    TextButton(onClick = onSave) {
                        Text(text = stringResource(MR.strings.discover_save_search))
                    }
                }
                Button(onClick = onDismissRequest) {
                    Text(
                        text = stringResource(
                            MR.strings.discover_filter_show,
                            state.total?.let(::formatCount) ?: "…",
                        ),
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        content()
    }
}

@Composable
private fun <T> ToggleChips(
    options: List<T>,
    selected: Set<T>,
    titleRes: (T) -> StringResource,
    onChange: (Set<T>) -> Unit,
) {
    ChipFlow {
        options.forEach { option ->
            FilterChip(
                selected = option in selected,
                onClick = { onChange(if (option in selected) selected - option else selected + option) },
                label = { Text(text = stringResource(titleRes(option))) },
            )
        }
    }
}

@Composable
private fun NumberRange(
    from: Int?,
    to: Int?,
    allowed: IntRange,
    fromLabel: StringResource,
    toLabel: StringResource,
    onChange: (from: Int?, to: Int?) -> Unit,
) {
    Row(
        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        NumberField(stringResource(fromLabel), from, allowed, Modifier.weight(1f)) { onChange(it, to) }
        NumberField(stringResource(toLabel), to, allowed, Modifier.weight(1f)) { onChange(from, it) }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: Int?,
    allowed: IntRange,
    modifier: Modifier = Modifier,
    onChange: (Int?) -> Unit,
) {
    var text by remember { mutableStateOf(value?.toString().orEmpty()) }
    fun parse() = text.toIntOrNull()?.takeIf { it in allowed }
    LaunchedEffect(value) {
        // It was changed by something else, such as a reset
        if (parse() != value) text = value?.toString().orEmpty()
    }
    OutlinedTextField(
        value = text,
        onValueChange = { new ->
            text = new.filter { it.isDigit() }.take(6)
            onChange(parse())
        },
        modifier = modifier,
        label = { Text(text = label) },
        isError = text.isNotEmpty() && parse() == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
    )
}

/** Something the online catalogue can't do. */
@Composable
private fun NeedsDownloadItem(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SettingsItemsPaddings.Horizontal,
                vertical = SettingsItemsPaddings.Vertical,
            )
            .alpha(DISABLED_ALPHA),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Icon(imageVector = MaterialSymbols.Rounded.Download, contentDescription = null)
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun NeedsDownloadInfo() {
    Row(
        modifier = Modifier.padding(
            horizontal = SettingsItemsPaddings.Horizontal,
            vertical = MaterialTheme.padding.medium,
        ),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Download,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(MR.strings.discover_needs_download),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SheetInfo(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun SearchNameDialog(
    initialName: String,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.discover_save_search)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(text = stringResource(MR.strings.name)) },
                supportingText = { Text(text = stringResource(MR.strings.discover_save_search_summary)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onConfirm(name.trim())
                    onDismissRequest()
                },
            ) {
                Text(text = stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

/** What the order is called where there's no arrow to tell its direction. */
@Composable
internal fun CatalogueQuery.sortTitle(): String {
    val sort = sort ?: return stringResource(
        if (text.isEmpty()) MR.strings.discover_sort_most_popular else MR.strings.discover_sort_best_match,
    )
    if (sort.by == Sort.By.Popularity) {
        return stringResource(
            if (sort.isDescending) MR.strings.discover_sort_most_popular else MR.strings.discover_sort_least_popular,
        )
    }
    val title = stringResource(sort.by.titleRes)
    return if (sort.by == Sort.By.Random) title else title + if (sort.isDescending) " ↓" else " ↑"
}

private val Sort.By.titleRes: StringResource
    get() = when (this) {
        Sort.By.Popularity -> MR.strings.discover_sort_popularity
        Sort.By.Rating -> MR.strings.discover_sort_rating
        Sort.By.RatingCount -> MR.strings.discover_filter_rating_count
        Sort.By.AniListRating -> MR.strings.discover_sort_anilist
        Sort.By.MyAnimeListRating -> MR.strings.discover_sort_my_anime_list
        Sort.By.MangaUpdatesRating -> MR.strings.discover_sort_manga_updates
        Sort.By.KitsuRating -> MR.strings.discover_sort_kitsu
        Sort.By.StartDate -> MR.strings.discover_sort_start
        Sort.By.EndDate -> MR.strings.discover_sort_end
        Sort.By.Chapters -> MR.strings.discover_sort_chapters
        Sort.By.Volumes -> MR.strings.discover_sort_volumes
        Sort.By.Title -> MR.strings.discover_sort_title
        Sort.By.Random -> MR.strings.action_sort_random
    }

internal val SeriesContentRating.titleRes: StringResource
    get() = when (this) {
        SeriesContentRating.Safe -> MR.strings.discover_rating_safe
        SeriesContentRating.Suggestive -> MR.strings.discover_rating_suggestive
        SeriesContentRating.Erotica -> MR.strings.discover_rating_erotica
        SeriesContentRating.Pornographic -> MR.strings.discover_rating_pornographic
    }

private const val MAX_TAGS_SHOWN = 60
private val DECADES = 1970..2020 step 10
private val STATUSES = listOf(
    MangaStatus.Ongoing,
    MangaStatus.Completed,
    MangaStatus.OnHiatus,
    MangaStatus.Cancelled,
)
private val HIDEABLE_STATUSES = listOf(
    ReadingStatus.Completed to MR.strings.discover_filter_hide_completed,
    ReadingStatus.Dropped to MR.strings.discover_filter_hide_dropped,
    ReadingStatus.Planned to MR.strings.discover_filter_hide_planned,
)
private const val MAX_NUMBER = 999_999
