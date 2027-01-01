package mihon.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import mihon.core.navigation.DiscoverMangaRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.discover.model.Mood
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DiscoverMoodScreen() {
    val navigator = LocalNavigator.current
    val model = metroViewModel<DiscoverMoodViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLazyGridState()
    BackHandler(enabled = state.results) { model.edit() }
    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.mood_browse),
                navigateUp = { if (state.results) model.edit() else navigator.pop() },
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
            LazyVerticalGrid(
                columns = GridCells.Adaptive(width),
                state = picker,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(MR.strings.mood_question), style = MaterialTheme.typography.headlineSmall)
                }
                items(Mood.entries, key = { it.name }) { mood ->
                    MoodCard(mood, mood in selected, selected.size < 2 || mood in selected) { model.toggle(mood) }
                }
            }
            val hint = when (selected.size) {
                0 -> MR.strings.mood_hint
                1 -> MR.strings.mood_one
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
}

@Composable
private fun MoodCard(mood: Mood, checked: Boolean, enabled: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val tint = when (mood) {
        Mood.Cozy, Mood.Butterflies, Mood.Warm, Mood.Laugh -> colors.tertiary
        Mood.Guess, Mood.Think, Mood.Scare, Mood.Dark -> colors.secondary
        else -> colors.primary
    }
    val path = remember(mood) { PathParser().parsePathString(mood.drawing).toPath() }
    Surface(
        shape = shape,
        color = if (checked) colors.primaryContainer else colors.surfaceContainer,
        modifier = Modifier.then(if (checked) Modifier.border(2.dp, colors.primary, shape) else Modifier),
    ) {
        Column(
            Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { toggle() })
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
    val filter = state.filter
    val inherited = filter.seriesTypes.map { stringResource(it.titleRes) } +
        filter.statuses.mapNotNull { it.titleRes?.let { res -> stringResource(res) } } +
        filter.contentRatings.map { stringResource(it.titleRes) }
    val heading = state.selected.map { stringResource(it.label) }.joinToString(" + ")
    LazyVerticalGrid(
        columns = GridCells.Adaptive(COLUMN_WIDTH),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(heading, style = MaterialTheme.typography.headlineSmall)
                if (inherited.isNotEmpty()) {
                    Text(
                        stringResource(MR.strings.mood_filters, inherited.joinToString()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = model::edit, modifier = Modifier.weight(1f)) {
                        Text(stringResource(MR.strings.mood_change))
                    }
                    if (filter.statuses.isEmpty() ||
                        (MangaStatus.Completed in filter.statuses && filter.statuses.size > 1)
                    ) {
                        FilterChip(
                            selected = state.completed,
                            onClick = { model.show(state.selected, !state.completed) },
                            label = { Text(stringResource(MR.strings.mood_done)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        items(state.matches, key = { it.listing.series.id }) { match ->
            val series = match.listing.series
            MangaComfortableGridItem(
                title = series.title,
                titleMaxLines = 3,
                coverData = series.toMangaCover(),
                onClick = { navigator.push(DiscoverMangaRoute(series.id)) },
                onLongClick = { previewId = series.id },
            )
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
                        if (state.matches.size < 5 && state.selected.size == 2) {
                            Text(stringResource(MR.strings.mood_few))
                            state.selected.forEach { mood ->
                                TextButton(onClick = { model.show(setOf(mood)) }) {
                                    Text(stringResource(MR.strings.mood_alone, stringResource(mood.label)))
                                }
                            }
                        } else if (state.matches.isEmpty()) {
                            Text(
                                stringResource(if (state.more) MR.strings.mood_none_visible else MR.strings.mood_empty),
                            )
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
            reason = stringResource(MR.strings.mood_why, match.evidence.joinToString()),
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
    }
