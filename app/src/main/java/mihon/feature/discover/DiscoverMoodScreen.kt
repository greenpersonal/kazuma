package mihon.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.Mood
import mihon.domain.discover.model.PickFilter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DiscoverMoodScreen() {
    val navigator = LocalNavigator.current
    val model = metroViewModel<DiscoverMoodViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLazyListState()
    var replacement by remember(state.selected) { mutableStateOf<Mood?>(null) }
    val choose: (Mood) -> Unit = { mood ->
        if (state.selected.size == 2 && mood !in state.selected) replacement = mood else model.toggle(mood)
    }
    replacement?.let { mood ->
        AlertDialog(
            onDismissRequest = { replacement = null },
            title = { Text(stringResource(MR.strings.mood_replace, stringResource(mood.label))) },
            text = {
                Column {
                    state.selected.forEach { previous ->
                        TextButton(
                            enabled = (state.selected - previous).all { it.canMix(mood) },
                            onClick = {
                                model.replace(previous, mood)
                                replacement = null
                            },
                        ) { Text(stringResource(previous.label)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { replacement = null }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
    BackHandler(enabled = state.results && !state.isFiltering) { model.edit() }
    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.mood_browse),
                navigateUp = { if (state.results) model.edit() else navigator.pop() },
                actions = {
                    AppBarActions(
                        listOf(
                            filterAction(
                                isFiltered = state.isFiltered,
                                onClick = { model.showFilters(true) },
                            ),
                        ),
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            if (state.results) {
                MoodResults(state, model, snackbar)
                return@Column
            }
            val selected = state.selected
            val width = (148 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val columns = ((maxWidth + 12.dp) / (width + 12.dp)).toInt().coerceAtLeast(1)
                LazyColumn(state = picker, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text(stringResource(MR.strings.mood_question), style = MaterialTheme.typography.headlineSmall)
                    }
                    item { MoodFilters(state, model) }
                    val (mature, general) = state.moods.partition { it.isMature }
                    moodRows(general, columns, state, choose)
                    if (mature.isNotEmpty()) {
                        item(key = "mature") {
                            Text(
                                stringResource(MR.strings.mood_mature),
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        moodRows(mature, columns, state, choose)
                    }
                }
            }
            if (selected.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selected.forEach { mood ->
                        RemoveChip(stringResource(mood.label), Modifier.weight(1f)) { model.toggle(mood) }
                    }
                }
            }
            val hint = when (selected.size) {
                0 -> MR.strings.mood_hint
                1 -> when {
                    selected.single().isMature -> MR.strings.mood_incompatible
                    selected.single() == Mood.Nostalgia && state.moods.any { it.isMature } -> MR.strings.mood_blocked
                    else -> MR.strings.mood_one
                }
                else -> MR.strings.mood_limit
            }
            Text(
                stringResource(hint),
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = { model.show(selected) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                Text(
                    when (selected.size) {
                        0 -> stringResource(MR.strings.mood_surprise)
                        1 -> stringResource(MR.strings.mood_show, stringResource(selected.first().label))
                        else -> stringResource(MR.strings.mood_both)
                    },
                )
            }
        }
    }
    if (state.isFiltering) {
        MoodFilterSheet(
            state = state,
            onApply = model::applyOptions,
            onDismissRequest = { model.showFilters(false) },
        )
    }
}

@Composable
private fun RemoveChip(label: String, modifier: Modifier = Modifier, remove: () -> Unit) {
    val description = stringResource(MR.strings.mood_remove, label)
    InputChip(
        selected = true,
        modifier = modifier.semantics { contentDescription = description },
        label = { Text(label) },
        trailingIcon = { Text("×", style = MaterialTheme.typography.titleMedium) },
        onClick = remove,
    )
}

@Composable
private fun MoodFilters(state: DiscoverMoodViewModel.State, model: DiscoverMoodViewModel) {
    val options = state.options
    val filter = options.filter
    val showScope = state.allowedRatings.any { it.isAdult } && state.selected.none { it.isMature }
    if (showScope) {
        val scope = when {
            state.surprise || state.selected.isEmpty() -> {
                if (options.adultSurprise) MR.strings.mood_surprise_adult else MR.strings.mood_surprise_safe
            }
            options.adultRegular -> MR.strings.mood_regular_adult
            else -> MR.strings.mood_regular_safe
        }
        Text(stringResource(scope), style = MaterialTheme.typography.bodySmall)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.sort?.let {
            val direction = if (it.isDescending) " ↓" else " ↑"
            RemoveChip(stringResource(it.by.titleRes) + direction) { model.applyOptions(options.copy(sort = null)) }
        }
        fun change(value: PickFilter) = model.applyOptions(options.copy(filter = value))
        filter.seriesTypes.sorted().forEach { type ->
            RemoveChip(stringResource(type.titleRes)) { change(filter.copy(seriesTypes = filter.seriesTypes - type)) }
        }
        filter.statuses.sorted().forEach { status ->
            RemoveChip(stringResource(status.titleRes ?: MR.strings.unknown)) {
                change(filter.copy(statuses = filter.statuses - status))
            }
        }
        filter.contentRatings.sorted().forEach { rating ->
            RemoveChip(stringResource(rating.titleRes)) {
                change(filter.copy(contentRatings = filter.contentRatings - rating))
            }
        }
        options.hidden.sorted().forEach { item ->
            RemoveChip(stringResource(MR.strings.mood_hidden, stringResource(item.titleRes))) {
                model.applyOptions(options.copy(hidden = options.hidden - item))
            }
        }
        if (options.sort == null) {
            options.fewer.sorted().forEach { item ->
                RemoveChip(stringResource(MR.strings.mood_less, stringResource(item.titleRes))) {
                    model.applyOptions(options.copy(fewer = options.fewer - item))
                }
            }
        }
    }
}

private fun LazyListScope.moodRows(
    moods: List<Mood>,
    columns: Int,
    state: DiscoverMoodViewModel.State,
    toggle: (Mood) -> Unit,
) {
    items(moods.chunked(columns), key = { it.first().name }) { row ->
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            row.forEach { mood ->
                MoodCard(mood, mood in state.selected, state.canPick(mood), Modifier.weight(1f).fillMaxHeight()) {
                    toggle(mood)
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun MoodCard(mood: Mood, checked: Boolean, enabled: Boolean, modifier: Modifier, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val tint = when (mood) {
        Mood.Cozy, Mood.Butterflies, Mood.Warm, Mood.Laugh, Mood.Hungry, Mood.Nostalgia -> colors.tertiary
        Mood.Guess, Mood.Think, Mood.Scare, Mood.Dark, Mood.Danger, Mood.Desires, Mood.Brutal -> colors.secondary
        else -> colors.primary
    }
    val path = remember(mood) { PathParser().parsePathString(mood.drawing).toPath() }
    Surface(
        shape = shape,
        color = if (checked) colors.primaryContainer else colors.surfaceContainer,
        modifier = modifier.alpha(
            if (enabled) 1f else 0.45f,
        ).then(if (checked) Modifier.border(2.dp, colors.primary, shape) else Modifier),
    ) {
        Column(
            Modifier.fillMaxSize()
                .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { toggle() })
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Canvas(Modifier.size(36.dp)) {
                    scale(size.width / 32f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                        drawPath(
                            path,
                            if (checked) colors.onPrimaryContainer else tint,
                            style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
                if (checked) Text("✓", style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(mood.label), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(mood.hint), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MoodResults(
    state: DiscoverMoodViewModel.State,
    model: DiscoverMoodViewModel,
    snackbar: SnackbarHostState,
) {
    val navigator = LocalNavigator.current
    val feedback = rememberDiscoverFeedbackHandler(metroViewModel<DiscoverViewModel>(), snackbar)
    var previewId by remember { mutableStateOf<Long?>(null) }
    val heading = state.selected.map { stringResource(it.label) }.joinToString(" + ")
    LazyVerticalGrid(
        columns = GridCells.Adaptive(COLUMN_WIDTH),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(heading, style = MaterialTheme.typography.headlineSmall)
                MoodFilters(state, model)
                TextButton(onClick = model::edit) {
                    Text(stringResource(MR.strings.mood_change))
                }
            }
        }
        items(state.matches, key = { it.listing.series.id }) { match ->
            val series = match.listing.series
            Column {
                MangaComfortableGridItem(
                    coverBadgeStart = {
                        series.contentRating?.takeIf { it.isAdult }?.let { Badge(text = stringResource(it.titleRes)) }
                    },
                    title = series.title,
                    titleMaxLines = 3,
                    coverData = series.toMangaCover(),
                    onClick = { navigator.push(DiscoverMangaRoute(series.id)) },
                    onLongClick = { previewId = series.id },
                )
                TextButton(onClick = { previewId = series.id }) { Text(stringResource(MR.strings.mood_why_button)) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 16.dp)) {
                when {
                    state.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.failed -> {
                        Text(stringResource(MR.strings.mood_error))
                        TextButton(onClick = model::load) { Text(stringResource(MR.strings.action_retry)) }
                    }
                    else -> {
                        val pair = state.selected.size == 2
                        val narrowed = state.options.filter.isActive
                        if (state.matches.isEmpty() || (state.matches.size < 5 && !state.more)) {
                            val message = when {
                                state.ratings.isEmpty() && state.selected.any { it.requiresAdultRating } ->
                                    MR.strings.mood_rating_conflict
                                state.ratings.isEmpty() -> MR.strings.mood_scope_conflict
                                state.more -> MR.strings.mood_none_visible
                                state.matches.isEmpty() && pair -> MR.strings.mood_no_pair
                                state.matches.isEmpty() && narrowed -> MR.strings.mood_no_single
                                state.matches.isEmpty() -> MR.strings.mood_no_visible
                                pair -> MR.strings.mood_few
                                else -> null
                            }
                            message?.let { Text(stringResource(it)) }
                            if (narrowed) {
                                TextButton(onClick = {
                                    model.applyOptions(state.options.copy(filter = PickFilter()))
                                }) {
                                    Text(stringResource(MR.strings.mood_relax))
                                }
                            }
                            TextButton(onClick = { model.showFilters(true) }) {
                                Text(stringResource(MR.strings.mood_adjust))
                            }
                            if (pair && !state.more) {
                                state.selected.forEach { mood ->
                                    TextButton(onClick = { model.show(setOf(mood)) }) {
                                        Text(stringResource(MR.strings.mood_alone, stringResource(mood.label)))
                                    }
                                }
                            }
                        }
                        if (state.more) {
                            TextButton(onClick = model::load, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(MR.strings.mood_more))
                            }
                        }
                    }
                }
            }
        }
    }
    state.matches.find { it.listing.series.id == previewId }?.let { match ->
        val series = match.listing.series
        SeriesSheet(
            series = series,
            onDismissRequest = { previewId = null },
            onFeedback = {
                previewId = null
                feedback.give(series, it)
            },
            reason = listOfNotNull(
                series.contentRating?.let { stringResource(it.titleRes) },
                stringResource(MR.strings.mood_why, match.evidence.joinToString()),
            ).joinToString(" · "),
        )
    }
}

private val Mood.drawing: String
    get() = when (this) {
        Mood.Cozy ->
            "M4 13H23V18Q23 26 14 26Q4 26 4 18Z " +
                "M23 14H26C31 14 30 22 23 21 M3 29H26 M10 9Q6 6 10 3 M17 9Q13 6 17 3"
        Mood.Laugh ->
            "M3 16A13 13 0 1 0 29 16A13 13 0 1 0 3 16 " +
                "M8 14L12 12L8 10 M24 14L20 12L24 10 M8 18H24Q16 32 8 18Z"
        Mood.Butterflies ->
            "M16 16C-2 -8 0 22 10 17C0 25 13 33 16 19C19 33 32 25 22 17C32 22 34 -8 16 16Z " +
                "M16 16Q16 6 12 4 M16 16Q16 6 20 4"
        Mood.Guess -> "M4 13A9 9 0 1 0 22 13A9 9 0 1 0 4 13 M20 20L29 29 M9 11Q11 8 14 8"
        Mood.Hype -> "M19 2L5 19H14L11 30L27 12H18Z M5 5L8 8 M24 24L27 27"
        Mood.Escape -> "M6 16A10 10 0 1 0 26 16A10 10 0 1 0 6 16 M6 16C-13 36 44 8 26 14 M25 2V8 M22 5H28"
        Mood.Cry -> "M16 3C13 10 6 15 6 20A10 10 0 0 0 26 20C26 15 19 10 16 3Z M11 20Q11 24 15 25"
        Mood.Think ->
            "M12 23C12 17 6 18 6 12A10 10 0 0 1 26 12C26 18 20 17 20 23Z " +
                "M13 26H19 M15 29H17 M16 23V14L12 10 M16 14L20 10"
        Mood.Scare -> "M5 28V14A11 11 0 0 1 27 14V28L22 24L16 28L10 24Z M12 13V16 M20 13V16"
        Mood.Inspire -> "M16 29V17Q15 4 29 4Q29 17 16 17 M16 23Q3 23 3 11Q16 11 16 23 M10 29H22"
        Mood.Dark -> "M20 3A13 13 0 1 0 29 21Q10 24 20 3Z M25 6V14 M21 10H29"
        Mood.Warm -> "M16 28L5 17C-4 5 11 0 16 10C21 0 36 5 27 17Z M10 16H14L16 13L18 19L20 16H23"
        Mood.Hungry -> "M4 15H28Q28 27 16 27Q4 27 4 15Z M12 15L18 3 M17 15L25 5"
        Mood.Nostalgia -> "M6 4H26V28H6Z M10 8H22V20H10Z M12 24H20"
        Mood.Edge ->
            "M16 3C17 9 24 12 24 17A8 7 0 0 1 8 17C8 13 11 12 12 9C14 11 16 8 16 3Z " +
                "M7 29L25 25 M7 25L25 29"
        Mood.Era -> "M3 5Q16 9 29 5 M6 13H26 M9 7V29 M23 7V29 M16 8V13"
        Mood.Heat -> "M13 6A3 3 0 0 1 19 6V18A6 6 0 1 1 13 18Z M16 12V23 M23 7H27 M23 12H27"
        Mood.Hours -> "M3 16A13 13 0 1 0 29 16A13 13 0 1 0 3 16 M16 8V16L21 20"
        Mood.Danger -> "M16 28L5 17C-4 5 11 0 16 10C21 0 36 5 27 17Z M16 10L12 15L19 18L15 23"
        Mood.Guilty -> "M5 4H27L16 17Z M16 17V28 M10 28H22 M10 9H22 M21 2L15 10"
        Mood.Messy -> "M3 6C3 20 29 12 29 21C29 31 12 30 12 17C12 4 20 4 20 17C20 30 3 31 3 21C3 12 29 20 29 6"
        Mood.Desires -> "M3 8Q16 13 29 8V16C29 25 21 27 16 20C11 27 3 25 3 16Z M8 15L13 17 M24 15L19 17"
        Mood.Casual ->
            "M13 21L10 24A5 5 0 0 1 3 17L9 11A5 5 0 0 1 16 11 " +
                "M19 11L22 8A5 5 0 0 1 29 15L23 21A5 5 0 0 1 16 21 M11 4V7 M21 25V28"
        Mood.Brutal -> "M5 4L23 22 M27 4L9 22 M19 26L27 18 M5 18L13 26 M23 22L28 28 M9 22L4 28"
    }

private val Mood.label: StringResource
    get() = when (this) {
        Mood.Cozy -> MR.strings.mood_cozy
        Mood.Laugh -> MR.strings.mood_laugh
        Mood.Butterflies -> MR.strings.mood_butterflies
        Mood.Guess -> MR.strings.mood_guess
        Mood.Hype -> MR.strings.mood_hype
        Mood.Escape -> MR.strings.mood_escape
        Mood.Cry -> MR.strings.mood_cry
        Mood.Think -> MR.strings.mood_think
        Mood.Scare -> MR.strings.mood_scare
        Mood.Inspire -> MR.strings.mood_inspire
        Mood.Dark -> MR.strings.mood_dark
        Mood.Warm -> MR.strings.mood_warm
        Mood.Hungry -> MR.strings.mood_hungry
        Mood.Nostalgia -> MR.strings.mood_nostalgia
        Mood.Edge -> MR.strings.mood_edge
        Mood.Era -> MR.strings.mood_era
        Mood.Heat -> MR.strings.mood_heat
        Mood.Hours -> MR.strings.mood_hours
        Mood.Danger -> MR.strings.mood_danger
        Mood.Guilty -> MR.strings.mood_guilty
        Mood.Messy -> MR.strings.mood_messy
        Mood.Desires -> MR.strings.mood_desires
        Mood.Casual -> MR.strings.mood_casual
        Mood.Brutal -> MR.strings.mood_brutal
    }

private val Mood.hint: StringResource
    get() = when (this) {
        Mood.Cozy -> MR.strings.mood_cozy_hint
        Mood.Laugh -> MR.strings.mood_laugh_hint
        Mood.Butterflies -> MR.strings.mood_butterflies_hint
        Mood.Guess -> MR.strings.mood_guess_hint
        Mood.Hype -> MR.strings.mood_hype_hint
        Mood.Escape -> MR.strings.mood_escape_hint
        Mood.Cry -> MR.strings.mood_cry_hint
        Mood.Think -> MR.strings.mood_think_hint
        Mood.Scare -> MR.strings.mood_scare_hint
        Mood.Inspire -> MR.strings.mood_inspire_hint
        Mood.Dark -> MR.strings.mood_dark_hint
        Mood.Warm -> MR.strings.mood_warm_hint
        Mood.Hungry -> MR.strings.mood_hungry_hint
        Mood.Nostalgia -> MR.strings.mood_nostalgia_hint
        Mood.Edge -> MR.strings.mood_edge_hint
        Mood.Era -> MR.strings.mood_era_hint
        Mood.Heat -> MR.strings.mood_heat_hint
        Mood.Hours -> MR.strings.mood_hours_hint
        Mood.Danger -> MR.strings.mood_danger_hint
        Mood.Guilty -> MR.strings.mood_guilty_hint
        Mood.Messy -> MR.strings.mood_messy_hint
        Mood.Desires -> MR.strings.mood_desires_hint
        Mood.Casual -> MR.strings.mood_casual_hint
        Mood.Brutal -> MR.strings.mood_brutal_hint
    }
