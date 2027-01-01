package mihon.feature.discover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.TabbedDialog
import eu.kanade.presentation.more.settings.screen.SettingsBrowseScreen
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueQuery.Sort
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.SavedSearch
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.CollapsibleBox
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.components.SortItem
import tachiyomi.presentation.core.components.material.Button
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.header

@Composable
internal fun CatalogueFilterSheet(
    viewModel: DiscoverCatalogueViewModel,
    state: DiscoverCatalogueViewModel.State,
) {
    val navigator = LocalNavigator.current
    val onDismissRequest = { viewModel.showFilters(false) }
    val onGetCatalogue = {
        // Otherwise it opens again as soon as the back gesture shows this screen, which cancels the gesture
        onDismissRequest()
        navigator.push(SettingsBrowseScreen)
    }
    TabbedDialog(
        onDismissRequest = onDismissRequest,
        tabTitles = listOf(stringResource(MR.strings.action_filter), stringResource(MR.strings.action_sort)),
        fillHeight = true,
    ) { page ->
        when (page) {
            0 -> FilterPage(
                state = state,
                onChange = viewModel::setQuery,
                onSave = viewModel::saveSearch,
                onOpenSearch = {
                    viewModel.openSearch(it)
                    onDismissRequest()
                },
                onRenameSearch = viewModel::renameSearch,
                onDeleteSearch = viewModel::deleteSearch,
                onRetryTags = viewModel::loadTags,
                onGetCatalogue = onGetCatalogue,
                onShow = onDismissRequest,
            )
            1 -> SortPage(
                query = state.query,
                isOffline = state.isOffline,
                onChange = viewModel::setQuery,
                onShuffle = viewModel::shuffle,
                onGetCatalogue = onGetCatalogue,
            )
        }
    }
}

@Composable
private fun SortPage(
    query: CatalogueQuery,
    isOffline: Boolean,
    onChange: (CatalogueQuery) -> Unit,
    onShuffle: () -> Unit,
    onGetCatalogue: () -> Unit,
) {
    val current = query.sort ?: Sort(Sort.By.Popularity).takeIf { query.text.isEmpty() }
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
        Sort.By.entries.filter { isOffline || !it.isOfflineOnly }.forEach { by ->
            item {
                when (by) {
                    Sort.By.Rating -> HeadingItem(MR.strings.discover_ratings)
                    Sort.By.StartDate -> HeadingItem(MR.strings.discover_publication)
                    Sort.By.Title -> HorizontalDivider()
                    else -> Unit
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
        if (!isOffline) item { GetCatalogueItem(onGetCatalogue) }
    }
}

/** The genres and a search for the rest, right in the list of filters. */
private fun LazyListScope.tagItems(
    state: DiscoverCatalogueViewModel.State,
    expanded: Boolean,
    text: String,
    onTextChange: (String) -> Unit,
    showAll: Boolean,
    onShowAllChange: (Boolean) -> Unit,
    onChange: (CatalogueQuery) -> Unit,
    onRetry: () -> Unit,
) {
    val query = state.query
    val chosen = query.includedTags + query.excludedTags
    val onToggle = { tag: CatalogueQuery.Tag -> onChange(query.toggleTag(tag)) }
    expandableItem(key = "tags-search", expanded = expanded) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsItemsPaddings.Horizontal),
            label = { Text(text = stringResource(MR.strings.discover_genres_search)) },
            singleLine = true,
        )
        // These stay the same height, so that the second tap lands on the same tag
        LazyRow(
            modifier = Modifier
                .height(FilterChipDefaults.Height + MaterialTheme.padding.medium)
                .nestedScroll(ChipScrollBoundary),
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
        DiscoverCatalogueViewModel.Tags.Loading -> expandableItem(key = "tags-loading", expanded = expanded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.padding.large),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        DiscoverCatalogueViewModel.Tags.Failed -> expandableItem(key = "tags-failed", expanded = expanded) {
            Row(
                modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = stringResource(MR.strings.discover_genres_failed), modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text(text = stringResource(MR.strings.action_retry)) }
            }
        }
        is DiscoverCatalogueViewModel.Tags.Loaded -> if (text.isBlank()) {
            allTags(state.allowedTags, query, onToggle, expanded, showAll, onShowAllChange)
        } else {
            expandableItem(key = "tags-found", expanded = expanded) {
                val found = state.findTags(text.trim()).take(MAX_TAGS_SHOWN)
                if (found.isEmpty()) {
                    Text(
                        text = stringResource(MR.strings.no_results_found),
                        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
                    )
                }
                TagChips(tags = found.map { it.toQueryTag() }, query = query, onToggle = onToggle)
            }
        }
    }
}

/** The genres, and the most used tags of every group. The rest is there for whoever searches for them. */
private fun LazyListScope.allTags(
    tags: List<BrowsableTag>,
    query: CatalogueQuery,
    onToggle: (CatalogueQuery.Tag) -> Unit,
    expanded: Boolean,
    showAll: Boolean,
    onShowAllChange: (Boolean) -> Unit,
) {
    val (genres, others) = tags.partition { it.isGenre }
    expandableItem(key = "tags-genres", expanded = expanded) {
        TagChips(tags = genres.sortedBy { it.name }.map { it.toQueryTag() }, query = query, onToggle = onToggle)
        TextButton(
            onClick = { onShowAllChange(!showAll) },
            modifier = Modifier.padding(horizontal = MaterialTheme.padding.small),
        ) {
            Text(text = stringResource(MR.strings.discover_genres_more))
            ExpansionArrow(showAll)
        }
    }
    others.groupBy { it.group }.entries.sortedBy { it.key }.forEach { (group, groupTags) ->
        expandableItem(key = "tags-$group", expanded = expanded && showAll) {
            Column(modifier = Modifier.padding(start = MaterialTheme.padding.medium)) {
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
}

private fun LazyListScope.expandableItem(
    key: String,
    expanded: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    item(key = key) {
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = tween(200), expandFrom = Alignment.Top),
            exit = shrinkVertically(animationSpec = tween(200), shrinkTowards = Alignment.Top),
        ) {
            Column(content = content)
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
        border = if (isIncluded || isExcluded) {
            null
        } else {
            androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline,
            )
        },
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

/** What the less used filters are grouped by. Each tells what's chosen in it while it's closed. */
private enum class FilterSection(val titleRes: StringResource) {
    Type(MR.strings.discover_filter_type),
    Status(MR.strings.status),
    Tags(MR.strings.discover_genres_and_tags),
    Year(MR.strings.discover_filter_year),
    Chapters(MR.strings.discover_filter_chapters),
    Rating(MR.strings.discover_filter_rating),
    Content(MR.strings.discover_filter_content),
    Hide(MR.strings.discover_filter_hide),
}

@Composable
private fun FilterPage(
    state: DiscoverCatalogueViewModel.State,
    onChange: (CatalogueQuery) -> Unit,
    onSave: (String) -> Unit,
    onOpenSearch: (SavedSearch) -> Unit,
    onRenameSearch: (SavedSearch, String) -> Unit,
    onDeleteSearch: (SavedSearch) -> Unit,
    onRetryTags: () -> Unit,
    onGetCatalogue: () -> Unit,
    onShow: () -> Unit,
) {
    val query = state.query
    val showLabel = state.showLabel()
    var isSaving by remember { mutableStateOf(false) }
    var openSections by rememberSaveable { mutableStateOf(emptySet<FilterSection>()) }
    var tagText by rememberSaveable { mutableStateOf("") }
    var showAllTags by rememberSaveable { mutableStateOf(false) }
    var savedSearchesExpanded by rememberSaveable { mutableStateOf(false) }
    val headerColor = MaterialTheme.colorScheme.background

    LazyColumn {
        sheetHeader(
            showLabel = showLabel,
            isResetEnabled = query != query.withoutFilters(),
            onShow = onShow,
            onReset = { onChange(query.withoutFilters()) },
            backgroundColor = headerColor,
        )
        item(key = "saved-searches") {
            SectionHeading(
                title = stringResource(MR.strings.discover_saved_searches),
                summary = state.savedSearches.joinToString { it.name }.ifBlank { null },
                isOpen = savedSearchesExpanded,
                onClick = { savedSearchesExpanded = !savedSearchesExpanded },
            )
        }
        expandableItem(key = "saved-searches-content", expanded = savedSearchesExpanded) {
            ActionItem(
                icon = MaterialSymbols.Rounded.Bookmark,
                title = stringResource(MR.strings.discover_save_search),
                subtitle = null,
                onClick = { isSaving = true },
            )
            SavedSearches(
                searches = state.savedSearches,
                onOpen = onOpenSearch,
                onRename = onRenameSearch,
                onDelete = onDeleteSearch,
                showHeading = false,
            )
        }
        query.creator?.let { creator ->
            item(key = "creator") {
                HeadingItem(MR.strings.discover_authors)
                ChipFlow {
                    InputChip(
                        selected = true,
                        onClick = { onChange(query.copy(creator = null)) },
                        label = { Text(text = creator) },
                        trailingIcon = { Icon(MaterialSymbols.Rounded.Close, contentDescription = null) },
                    )
                }
            }
        }
        FilterSection.entries.forEach { section ->
            val isOpen = section in openSections
            item(key = section.name) {
                SectionHeading(
                    title = stringResource(section.titleRes),
                    summary = section.summary(query),
                    isOpen = isOpen,
                    onClick = { openSections = if (isOpen) openSections - section else openSections + section },
                )
            }
            if (section == FilterSection.Tags) {
                tagItems(
                    state = state,
                    expanded = isOpen,
                    text = tagText,
                    onTextChange = { tagText = it },
                    showAll = showAllTags,
                    onShowAllChange = { showAllTags = it },
                    onChange = onChange,
                    onRetry = onRetryTags,
                )
                return@forEach
            }
            expandableItem(key = "${section.name}-content", expanded = isOpen) {
                Column(modifier = Modifier.padding(bottom = MaterialTheme.padding.small)) {
                    when (section) {
                        FilterSection.Type -> ToggleChips(SeriesType.entries, query.seriesTypes, { it.titleRes }) {
                            onChange(query.copy(seriesTypes = it))
                        }
                        FilterSection.Status -> ToggleChips(
                            STATUSES,
                            query.statuses,
                            { it.titleRes ?: MR.strings.unknown },
                        ) { onChange(query.copy(statuses = it)) }
                        FilterSection.Tags -> Unit
                        FilterSection.Year -> YearFilter(query, onChange)
                        FilterSection.Chapters -> NumberRange(
                            from = query.chaptersFrom,
                            to = query.chaptersTo,
                            allowed = 1..99_999,
                            fromLabel = MR.strings.discover_filter_min,
                            toLabel = MR.strings.discover_filter_max,
                            onChange = { from, to -> onChange(query.copy(chaptersFrom = from, chaptersTo = to)) },
                        )
                        FilterSection.Rating -> RatingFilter(query, state.isOffline, onChange)
                        FilterSection.Content -> ContentFilter(
                            chosen = query.contentRatings,
                            allowed = state.allowedRatings,
                            onChange = { onChange(query.copy(contentRatings = it)) },
                        )
                        FilterSection.Hide -> HideFilter(query, state.listTrackers, onChange)
                    }
                }
            }
        }
        if (!state.isOffline) {
            item(key = "get-catalogue") {
                HorizontalDivider()
                GetCatalogueItem(onGetCatalogue)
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

/** @return null when it lets everything through */
@Composable
private fun FilterSection.summary(query: CatalogueQuery): String? {
    return when (this) {
        FilterSection.Type -> query.seriesTypes.sorted().map { stringResource(it.titleRes) }
        FilterSection.Status -> STATUSES.filter { it in query.statuses }
            .map { stringResource(it.titleRes ?: MR.strings.unknown) }
        FilterSection.Tags -> query.includedTags.map { it.name } +
            query.excludedTags.map { stringResource(MR.strings.discover_filter_not, it.name) }
        FilterSection.Year -> listOfNotNull(rangeLabel(query.yearFrom, query.yearTo))
        FilterSection.Chapters -> listOfNotNull(rangeLabel(query.chaptersFrom, query.chaptersTo))
        FilterSection.Rating -> listOfNotNull(
            query.minRating?.let { "MangaBaka $it+" },
            *query.minTrackerRatings.map { (tracker, rating) -> "${tracker.name} $rating+" }.toTypedArray(),
            query.minRatingCount?.let {
                stringResource(MR.strings.discover_filter_rating_count) + " ${formatCount(it)}+"
            },
            rangeLabel(query.rankFrom, query.rankTo)?.let { "#$it" },
        )
        FilterSection.Content -> query.contentRatings.sorted().map { stringResource(it.titleRes) }
        FilterSection.Hide -> listOfNotNull(
            MR.strings.discover_filter_hide_library.takeIf { query.hideLibrary },
            *HIDEABLE_STATUSES.filter { (status) -> status in query.hideStatuses }.map { it.second }.toTypedArray(),
            MR.strings.discover_filter_hide_marked.takeIf { query.hideMarked },
        )
            .map { stringResource(it) }
    }
        .joinToString()
        .ifEmpty { null }
}

private fun rangeLabel(from: Int?, to: Int?): String? = when {
    from != null && to != null -> "$from – $to"
    from != null -> "≥ $from"
    to != null -> "≤ $to"
    else -> null
}

@Composable
private fun SectionHeading(title: String, summary: String?, isOpen: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = SettingsItemsPaddings.Horizontal, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.header)
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = if (isOpen) {
                MaterialSymbols.Rounded.KeyboardArrowUp
            } else {
                MaterialSymbols.Rounded.KeyboardArrowDown
            },
            contentDescription = stringResource(if (isOpen) MR.strings.discover_less else MR.strings.discover_more),
        )
    }
}

@Composable
private fun YearFilter(query: CatalogueQuery, onChange: (CatalogueQuery) -> Unit) {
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
    NumberRange(
        from = query.yearFrom,
        to = query.yearTo,
        allowed = 1800..2100,
        fromLabel = MR.strings.discover_filter_from,
        toLabel = MR.strings.discover_filter_to,
        onChange = { from, to -> onChange(query.copy(yearFrom = from, yearTo = to)) },
    )
}

@Composable
private fun RatingFilter(query: CatalogueQuery, isOffline: Boolean, onChange: (CatalogueQuery) -> Unit) {
    MinRatingItem("MangaBaka", query.minRating) { onChange(query.copy(minRating = it)) }
    if (!isOffline) return
    CatalogueQuery.RATING_TRACKERS.forEach { tracker ->
        MinRatingItem(tracker.name, query.minTrackerRatings[tracker]) { rating ->
            val others = query.minTrackerRatings - tracker
            onChange(query.copy(minTrackerRatings = if (rating != null) others + (tracker to rating) else others))
        }
    }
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
}

@Composable
private fun MinRatingItem(site: String, rating: Int?, onChange: (Int?) -> Unit) {
    SliderItem(
        value = rating ?: 0,
        valueRange = 0..9,
        label = site,
        valueString = rating?.let { "$it+" } ?: stringResource(MR.strings.discover_filter_rating_any),
        onChange = { new -> onChange(new.takeIf { it > 0 }) },
    )
}

/** @param chosen empty for all that are [allowed] */
@Composable
internal fun ContentFilter(
    chosen: Set<SeriesContentRating>,
    allowed: Set<SeriesContentRating>,
    onChange: (Set<SeriesContentRating>) -> Unit,
) {
    ToggleChips(allowed.sorted(), chosen, { it.titleRes }, onChange)
    if (allowed.size < SeriesContentRating.entries.size) {
        SheetInfo(stringResource(MR.strings.discover_filter_content_info))
    }
}

@Composable
private fun HideFilter(
    query: CatalogueQuery,
    listTrackers: List<MangaTracker>,
    onChange: (CatalogueQuery) -> Unit,
) {
    CheckboxItem(stringResource(MR.strings.discover_filter_hide_library), query.hideLibrary) {
        onChange(query.copy(hideLibrary = !query.hideLibrary))
    }
    CheckboxItem(stringResource(MR.strings.discover_filter_hide_marked), query.hideMarked) {
        onChange(query.copy(hideMarked = !query.hideMarked))
    }
    HIDEABLE_STATUSES.forEach { (status, title) ->
        CheckboxItem(stringResource(title), status in query.hideStatuses) {
            val statuses = query.hideStatuses
            onChange(query.copy(hideStatuses = if (status in statuses) statuses - status else statuses + status))
        }
    }
    SheetInfo(
        if (listTrackers.isEmpty()) {
            stringResource(MR.strings.discover_filter_hide_no_lists)
        } else {
            stringResource(MR.strings.discover_filter_hide_lists, listTrackers.joinToString())
        },
    )
}

/** Results change while choosing, so the button tells how many there are. */
@Composable
private fun DiscoverCatalogueViewModel.State.showLabel(): String {
    return if (query.hasPersonalFilters && visibleTotal == null) {
        stringResource(MR.strings.discover_show_results)
    } else {
        stringResource(MR.strings.discover_filter_show, (visibleTotal ?: total)?.let(::formatCount) ?: "…")
    }
}

internal fun LazyListScope.sheetHeader(
    showLabel: String,
    isResetEnabled: Boolean,
    onShow: () -> Unit,
    onReset: () -> Unit,
    backgroundColor: Color? = null,
) {
    stickyHeader(key = "header") {
        Column(modifier = Modifier.background(backgroundColor ?: MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(modifier = Modifier.padding(MaterialTheme.padding.small)) {
                TextButton(onClick = onReset, enabled = isResetEnabled) {
                    Text(text = stringResource(MR.strings.action_reset))
                }
                Spacer(modifier = Modifier.weight(1f))
                Button(onClick = onShow) {
                    Text(text = showLabel)
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
internal fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        content()
    }
}

@Composable
internal fun <T> ToggleChips(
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

/** For what the online catalogue can't do. */
@Composable
private fun GetCatalogueItem(onClick: () -> Unit) {
    ActionItem(
        icon = MaterialSymbols.Rounded.Download,
        title = stringResource(MR.strings.discover_get_catalogue),
        subtitle = stringResource(MR.strings.discover_get_catalogue_summary),
        onClick = onClick,
    )
}

@Composable
private fun ActionItem(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = SettingsItemsPaddings.Horizontal, vertical = MaterialTheme.padding.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun SheetInfo(text: String) {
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
        title = {
            Text(
                stringResource(
                    if (initialName.isEmpty()) MR.strings.discover_save_search else MR.strings.discover_rename,
                ),
            )
        },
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

internal val Sort.By.titleRes: StringResource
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
internal val STATUSES = listOf(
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

internal val CatalogueQuery.hasPersonalFilters: Boolean
    get() = hideLibrary || hideStatuses.isNotEmpty() || (hideMarked && text.isEmpty())

@Composable
internal fun ConfirmRemoval(name: String, dismiss: () -> Unit, remove: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(MR.strings.action_delete)) },
        text = { Text(name) },
        confirmButton = {
            TextButton(onClick = {
                dismiss()
                remove()
            }) { Text(stringResource(MR.strings.action_delete)) }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
internal fun ExpansionArrow(expanded: Boolean) {
    Icon(
        imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
        contentDescription = stringResource(if (expanded) MR.strings.discover_less else MR.strings.discover_more),
        modifier = Modifier.rotate(if (expanded) 180f else 0f),
        tint = MaterialTheme.colorScheme.primary,
    )
}
